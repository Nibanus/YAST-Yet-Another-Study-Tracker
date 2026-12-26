package com.nibanus.studytracker.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.SystemClock
import androidx.annotation.RawRes
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Immutable snapshot of ambient background audio playback for UI observation.
 */
data class AmbientPlaybackState(
    val activeSoundId: String? = null,
    val activeTitle: String? = null,
    val isPlaying: Boolean = false,
    val volume: Float = DEFAULT_AMBIENT_VOLUME,
) {
    companion object {
        const val DEFAULT_AMBIENT_VOLUME: Float = 0.65f
    }
}

/**
 * Central real-audio playback controller for Yet Another Study Tracker (YAST).
 *
 * - Plays bundled real-world interval chimes ([AudioCueType]) via [SoundPool]
 *   (`USAGE_ASSISTANCE_SONIFICATION`, `CONTENT_TYPE_SONIFICATION`), lazily loaded and non-blocking.
 * - Plays bundled real ambient recordings ([BuiltInSoundCatalog]) and user-imported local files
 *   via [MediaPlayer] (`isLooping = true`, `USAGE_MEDIA`, `CONTENT_TYPE_MUSIC`), with a smooth
 *   ~300 ms fade-in ramp and full API 31+ [AudioFocusRequest] ducking / transient pause handling.
 * - Performs zero main-thread disk or audio I/O during Hilt injection / app startup.
 */
@Singleton
class YastAudioController @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val audioManager: AudioManager? =
        runCatching { context.getSystemService(AudioManager::class.java) }.getOrNull()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val playerMutex = Mutex()
    private val soundPoolLock = Any()
    private val playbackGeneration = AtomicLong(0L)

    private val _playbackState = MutableStateFlow(AmbientPlaybackState())
    val playbackState: StateFlow<AmbientPlaybackState> = _playbackState.asStateFlow()

    // SoundPool state for real chime cues
    @Volatile
    private var soundPool: SoundPool? = null
    private val cueSampleIds = ConcurrentHashMap<AudioCueType, Int>()
    private val sampleIdToCue = ConcurrentHashMap<Int, AudioCueType>()
    private val loadedCues = ConcurrentHashMap<AudioCueType, Boolean>()
    private val pendingCues = ConcurrentHashMap<AudioCueType, PendingCuePlay>()

    // MediaPlayer & AudioFocus state (guarded by playerMutex)
    private var mediaPlayer: MediaPlayer? = null
    private var activeFocusRequest: AudioFocusRequest? = null
    private var rampJob: Job? = null
    private var activeCommandJob: Job? = null
    private var lastAmbientRequest: AmbientPlaybackRequest? = null
    private var isDucked: Boolean = false
    private var pausedByTransientFocusLoss: Boolean = false

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        scope.launch {
            handleAudioFocusChange(focusChange)
        }
    }

    /**
     * Preloads the 3 bundled real chime recordings asynchronously on [Dispatchers.IO].
     * Safe to call multiple times or omit entirely ([playCue] initializes lazily on first use).
     */
    fun preloadCues() {
        scope.launch {
            runCatching { ensureSoundPoolLocked() }
        }
    }

    /**
     * Plays one of the 3 real recorded interval cue chimes via [SoundPool].
     * Non-blocking and safe if the device is muted or the audio subsystem returns an error.
     */
    fun playCue(
        type: AudioCueType,
        volume: Float = 1f,
    ) {
        val clampedVolume = volume.coerceIn(0f, 1f)
        if (clampedVolume <= 0f) return

        val existingPool = soundPool
        val existingSampleId = cueSampleIds[type]
        if (existingPool != null && existingSampleId != null && loadedCues[type] == true) {
            runCatching {
                existingPool.play(
                    existingSampleId,
                    clampedVolume,
                    clampedVolume,
                    /* priority = */ 1,
                    /* loop = */ 0,
                    /* rate = */ 1f,
                )
            }
            return
        }

        // Queue pending playback so the very first playCue() fires as soon as decoding completes.
        pendingCues[type] = PendingCuePlay(
            volume = clampedVolume,
            requestedAtElapsedMs = SystemClock.elapsedRealtime(),
        )
        scope.launch {
            runCatching {
                val pool = ensureSoundPoolLocked()
                val sampleId = cueSampleIds[type]
                if (sampleId != null && loadedCues[type] == true) {
                    pendingCues.remove(type)?.let { pending ->
                        if (SystemClock.elapsedRealtime() - pending.requestedAtElapsedMs <= PENDING_CUE_TTL_MS) {
                            pool.play(sampleId, pending.volume, pending.volume, 1, 0, 1f)
                        }
                    }
                }
            }
        }
    }

    /**
     * Starts seamless looping playback of a built-in real ambient sound from [BuiltInSoundCatalog].
     */
    fun playBuiltInAmbient(
        soundId: String,
        volume: Float = _playbackState.value.volume,
    ) {
        val sound = BuiltInSoundCatalog.findById(soundId) ?: return
        val clampedVolume = volume.coerceIn(0f, 1f)
        enqueueAmbientStart(
            AmbientPlaybackRequest(
                soundId = sound.id,
                title = sound.title,
                source = AmbientSource.RawResource(sound.rawResId),
                volume = clampedVolume,
            ),
        )
    }

    /**
     * Starts seamless looping playback of a user-imported local audio file.
     */
    fun playCustomFileAmbient(
        soundId: String,
        title: String,
        filePath: String,
        volume: Float = _playbackState.value.volume,
    ) {
        if (soundId.isBlank() || filePath.isBlank()) return
        val clampedVolume = volume.coerceIn(0f, 1f)
        val safeTitle = title.ifBlank { CustomAudioImporter.DEFAULT_DISPLAY_NAME }
        enqueueAmbientStart(
            AmbientPlaybackRequest(
                soundId = soundId,
                title = safeTitle,
                source = AmbientSource.LocalFile(filePath),
                volume = clampedVolume,
            ),
        )
    }

    /**
     * Updates ambient volume in `[0f..1f]` immediately (respecting active audio-focus ducking).
     */
    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _playbackState.update { it.copy(volume = clamped) }
        scope.launch {
            playerMutex.withLock {
                lastAmbientRequest = lastAmbientRequest?.copy(volume = clamped)
                cancelRampLocked()
                applyEffectiveVolumeLocked(clamped)
            }
        }
    }

    /**
     * Pauses active ambient playback while preserving the selected track for [resumeAmbient].
     */
    fun pauseAmbient() {
        val generation = playbackGeneration.incrementAndGet()
        activeCommandJob?.cancel()
        activeCommandJob = scope.launch {
            playerMutex.withLock {
                if (playbackGeneration.get() != generation) return@withLock
                cancelRampLocked()
                pausedByTransientFocusLoss = false
                mediaPlayer?.let { player ->
                    runCatching {
                        if (player.isPlaying) {
                            player.pause()
                        }
                    }
                }
                _playbackState.update { it.copy(isPlaying = false) }
            }
        }
    }

    /**
     * Resumes paused ambient playback with a smooth ~300 ms fade-in ramp.
     */
    fun resumeAmbient() {
        val generation = playbackGeneration.incrementAndGet()
        activeCommandJob?.cancel()
        activeCommandJob = scope.launch {
            playerMutex.withLock {
                if (playbackGeneration.get() != generation) return@withLock
                val player = mediaPlayer
                if (player != null) {
                    val alreadyPlaying = runCatching { player.isPlaying }.getOrDefault(false)
                    if (alreadyPlaying) {
                        _playbackState.update { it.copy(isPlaying = true) }
                        return@withLock
                    }
                    if (!requestAudioFocusLocked()) {
                        _playbackState.update { it.copy(isPlaying = false) }
                        return@withLock
                    }
                    pausedByTransientFocusLoss = false
                    val started = runCatching {
                        player.setVolume(0f, 0f)
                        player.start()
                        true
                    }.getOrDefault(false)
                    if (started) {
                        _playbackState.update { it.copy(isPlaying = true) }
                        startVolumeRampLocked(player)
                    } else {
                        val fallback = lastAmbientRequest
                        releaseMediaPlayerLocked(abandonFocus = true)
                        if (fallback != null) {
                            startAmbientLocked(
                                request = fallback.copy(volume = _playbackState.value.volume),
                                generation = generation,
                            )
                        } else {
                            _playbackState.update {
                                it.copy(activeSoundId = null, activeTitle = null, isPlaying = false)
                            }
                        }
                    }
                } else {
                    val savedRequest = lastAmbientRequest
                    if (savedRequest != null) {
                        startAmbientLocked(
                            request = savedRequest.copy(volume = _playbackState.value.volume),
                            generation = generation,
                        )
                    }
                }
            }
        }
    }

    /**
     * Stops ambient playback, releases the underlying [MediaPlayer], and abandons audio focus.
     */
    fun stopAmbient() {
        val generation = playbackGeneration.incrementAndGet()
        activeCommandJob?.cancel()
        activeCommandJob = scope.launch {
            playerMutex.withLock {
                if (playbackGeneration.get() != generation) return@withLock
                lastAmbientRequest = null
                releaseMediaPlayerLocked(abandonFocus = true)
                _playbackState.update {
                    it.copy(
                        activeSoundId = null,
                        activeTitle = null,
                        isPlaying = false,
                    )
                }
            }
        }
    }

    /**
     * Releases all audio resources ([MediaPlayer] and [SoundPool]).
     */
    fun release() {
        stopAmbient()
        synchronized(soundPoolLock) {
            runCatching { soundPool?.release() }
            soundPool = null
            cueSampleIds.clear()
            sampleIdToCue.clear()
            loadedCues.clear()
            pendingCues.clear()
        }
    }

    private fun enqueueAmbientStart(request: AmbientPlaybackRequest) {
        val generation = playbackGeneration.incrementAndGet()
        activeCommandJob?.cancel()
        activeCommandJob = scope.launch {
            playerMutex.withLock {
                if (playbackGeneration.get() != generation) return@withLock
                startAmbientLocked(request, generation)
            }
        }
    }

    private fun startAmbientLocked(
        request: AmbientPlaybackRequest,
        generation: Long,
    ) {
        if (playbackGeneration.get() != generation) return

        // If the exact same track is already loaded, simply resume / update volume seamlessly.
        val existingPlayer = mediaPlayer
        val currentState = _playbackState.value
        if (existingPlayer != null &&
            lastAmbientRequest?.soundId == request.soundId &&
            lastAmbientRequest?.source == request.source &&
            currentState.activeSoundId == request.soundId
        ) {
            lastAmbientRequest = request
            _playbackState.update { it.copy(volume = request.volume, activeTitle = request.title) }
            val isCurrentlyPlaying = runCatching { existingPlayer.isPlaying }.getOrDefault(false)
            if (isCurrentlyPlaying) {
                cancelRampLocked()
                applyEffectiveVolumeLocked(request.volume)
                return
            }
            if (requestAudioFocusLocked()) {
                val resumed = runCatching {
                    existingPlayer.setVolume(0f, 0f)
                    existingPlayer.start()
                    true
                }.getOrDefault(false)
                if (resumed) {
                    pausedByTransientFocusLoss = false
                    _playbackState.update { it.copy(isPlaying = true) }
                    startVolumeRampLocked(existingPlayer)
                    return
                }
            }
        }

        // Validate custom file existence before replacing an active player.
        if (request.source is AmbientSource.LocalFile) {
            val file = File(request.source.filePath)
            if (!file.exists() || !file.isFile || file.length() <= 0L) {
                lastAmbientRequest = null
                releaseMediaPlayerLocked(abandonFocus = true)
                _playbackState.update {
                    it.copy(
                        activeSoundId = null,
                        activeTitle = null,
                        isPlaying = false,
                        volume = request.volume,
                    )
                }
                return
            }
        }

        releaseMediaPlayerLocked(abandonFocus = false)

        if (!requestAudioFocusLocked()) {
            lastAmbientRequest = request
            _playbackState.update {
                it.copy(
                    activeSoundId = request.soundId,
                    activeTitle = request.title,
                    isPlaying = false,
                    volume = request.volume,
                )
            }
            return
        }

        val player = MediaPlayer()
        val prepared = runCatching {
            player.setAudioAttributes(buildMediaAudioAttributes())
            when (val source = request.source) {
                is AmbientSource.RawResource -> {
                    val afd = context.resources.openRawResourceFd(source.rawResId)
                        ?: error("Missing raw audio resource ${source.rawResId}")
                    afd.use { descriptor ->
                        player.setDataSource(
                            descriptor.fileDescriptor,
                            descriptor.startOffset,
                            descriptor.length,
                        )
                    }
                }

                is AmbientSource.LocalFile -> {
                    player.setDataSource(source.filePath)
                }
            }
            player.isLooping = true
            player.setOnErrorListener { _, _, _ ->
                scope.launch {
                    playerMutex.withLock {
                        if (mediaPlayer === player) {
                            releaseMediaPlayerLocked(abandonFocus = true)
                            _playbackState.update { it.copy(isPlaying = false) }
                        }
                    }
                }
                true
            }
            player.prepare()
            if (playbackGeneration.get() != generation) {
                runCatching { player.release() }
                return
            }
            player.setVolume(0f, 0f)
            player.start()
            true
        }.getOrElse {
            runCatching { player.release() }
            false
        }

        if (!prepared) {
            abandonAudioFocusLocked()
            lastAmbientRequest = null
            _playbackState.update {
                it.copy(
                    activeSoundId = null,
                    activeTitle = null,
                    isPlaying = false,
                    volume = request.volume,
                )
            }
            return
        }

        mediaPlayer = player
        lastAmbientRequest = request
        pausedByTransientFocusLoss = false
        _playbackState.value = AmbientPlaybackState(
            activeSoundId = request.soundId,
            activeTitle = request.title,
            isPlaying = true,
            volume = request.volume,
        )
        startVolumeRampLocked(player)
    }

    private suspend fun handleAudioFocusChange(focusChange: Int) {
        playerMutex.withLock {
            when (focusChange) {
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    isDucked = true
                    cancelRampLocked()
                    applyEffectiveVolumeLocked(_playbackState.value.volume)
                }

                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    val player = mediaPlayer ?: return@withLock
                    val wasPlaying = runCatching { player.isPlaying }.getOrDefault(false)
                    if (wasPlaying) {
                        cancelRampLocked()
                        runCatching { player.pause() }
                        pausedByTransientFocusLoss = true
                        _playbackState.update { it.copy(isPlaying = false) }
                    }
                }

                AudioManager.AUDIOFOCUS_GAIN -> {
                    isDucked = false
                    val player = mediaPlayer ?: return@withLock
                    if (pausedByTransientFocusLoss) {
                        pausedByTransientFocusLoss = false
                        val resumed = runCatching {
                            player.setVolume(0f, 0f)
                            player.start()
                            true
                        }.getOrDefault(false)
                        if (resumed) {
                            _playbackState.update { it.copy(isPlaying = true) }
                            startVolumeRampLocked(player)
                        }
                    } else {
                        cancelRampLocked()
                        applyEffectiveVolumeLocked(_playbackState.value.volume)
                    }
                }

                AudioManager.AUDIOFOCUS_LOSS -> {
                    isDucked = false
                    pausedByTransientFocusLoss = false
                    cancelRampLocked()
                    mediaPlayer?.let { player ->
                        runCatching {
                            if (player.isPlaying) {
                                player.pause()
                            }
                        }
                    }
                    abandonAudioFocusLocked()
                    _playbackState.update { it.copy(isPlaying = false) }
                }
            }
        }
    }

    private fun startVolumeRampLocked(
        player: MediaPlayer,
    ) {
        cancelRampLocked()
        val generation = playbackGeneration.get()
        rampJob = scope.launch {
            for (step in 1..VOLUME_RAMP_STEPS) {
                delay(VOLUME_RAMP_STEP_MS)
                val shouldContinue = playerMutex.withLock {
                    if (playbackGeneration.get() != generation || mediaPlayer !== player) {
                        return@withLock false
                    }
                    val progress = step.toFloat() / VOLUME_RAMP_STEPS.toFloat()
                    val desired = _playbackState.value.volume * currentDuckMultiplierLocked()
                    val stepped = (desired * progress).coerceIn(0f, 1f)
                    runCatching { player.setVolume(stepped, stepped) }.isSuccess
                }
                if (!shouldContinue) break
            }
        }
    }

    private fun cancelRampLocked() {
        rampJob?.cancel()
        rampJob = null
    }

    private fun applyEffectiveVolumeLocked(baseVolume: Float) {
        val player = mediaPlayer ?: return
        val effective = (baseVolume * currentDuckMultiplierLocked()).coerceIn(0f, 1f)
        runCatching { player.setVolume(effective, effective) }
    }

    private fun currentDuckMultiplierLocked(): Float =
        if (isDucked) DUCK_VOLUME_MULTIPLIER else 1f

    private fun requestAudioFocusLocked(): Boolean {
        val manager = audioManager ?: return true
        if (activeFocusRequest != null) return true
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(buildMediaAudioAttributes())
            .setAcceptsDelayedFocusGain(false)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(focusChangeListener)
            .build()
        val result = runCatching { manager.requestAudioFocus(request) }
            .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        return if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            activeFocusRequest = request
            true
        } else {
            false
        }
    }

    private fun abandonAudioFocusLocked() {
        val request = activeFocusRequest ?: return
        activeFocusRequest = null
        runCatching { audioManager?.abandonAudioFocusRequest(request) }
    }

    private fun releaseMediaPlayerLocked(abandonFocus: Boolean) {
        cancelRampLocked()
        isDucked = false
        pausedByTransientFocusLoss = false
        val player = mediaPlayer
        mediaPlayer = null
        if (player != null) {
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
            }
            runCatching { player.reset() }
            runCatching { player.release() }
        }
        if (abandonFocus) {
            abandonAudioFocusLocked()
        }
    }

    private fun ensureSoundPoolLocked(): SoundPool = synchronized(soundPoolLock) {
        soundPool?.let { return it }

        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val pool = SoundPool.Builder()
            .setMaxStreams(MAX_CUE_STREAMS)
            .setAudioAttributes(attributes)
            .build()

        pool.setOnLoadCompleteListener { loadedPool, sampleId, status ->
            if (status != 0) return@setOnLoadCompleteListener
            val cueType = sampleIdToCue[sampleId] ?: return@setOnLoadCompleteListener
            loadedCues[cueType] = true
            pendingCues.remove(cueType)?.let { pending ->
                if (SystemClock.elapsedRealtime() - pending.requestedAtElapsedMs <= PENDING_CUE_TTL_MS) {
                    runCatching {
                        loadedPool.play(sampleId, pending.volume, pending.volume, 1, 0, 1f)
                    }
                }
            }
        }

        for (cue in AudioCueType.entries) {
            val sampleId = pool.load(context, cue.rawResId, /* priority = */ 1)
            if (sampleId != 0) {
                cueSampleIds[cue] = sampleId
                sampleIdToCue[sampleId] = cue
            }
        }

        soundPool = pool
        pool
    }

    private fun buildMediaAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

    private data class PendingCuePlay(
        val volume: Float,
        val requestedAtElapsedMs: Long,
    )

    private sealed interface AmbientSource {
        data class RawResource(@RawRes val rawResId: Int) : AmbientSource
        data class LocalFile(val filePath: String) : AmbientSource
    }

    private data class AmbientPlaybackRequest(
        val soundId: String,
        val title: String,
        val source: AmbientSource,
        val volume: Float,
    )

    companion object {
        private const val MAX_CUE_STREAMS: Int = 3
        private const val PENDING_CUE_TTL_MS: Long = 2_000L
        private const val VOLUME_RAMP_STEPS: Int = 12
        private const val VOLUME_RAMP_STEP_MS: Long = 25L // 12 * 25 ms = 300 ms smooth fade-in
        private const val DUCK_VOLUME_MULTIPLIER: Float = 0.25f
    }
}
