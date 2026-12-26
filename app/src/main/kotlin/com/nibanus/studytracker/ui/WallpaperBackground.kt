package com.nibanus.studytracker.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Abstraction for app-private custom background wallpaper storage so ViewModels stay
 * 100% pure-JVM unit-testable without Android framework dependencies.
 */
interface WallpaperStorage {
    suspend fun importWallpaper(openStream: () -> InputStream?): Result<String>
    suspend fun clearWallpaper(path: String?)
}

/**
 * Computes a power-of-2 [BitmapFactory.Options.inSampleSize] so decoded dimensions stay strictly
 * within [maxWidth] x [maxHeight] (zero OOM / GPU texture bloat on mid-range Adreno GPUs).
 */
internal fun computeWallpaperInSampleSize(
    srcWidth: Int,
    srcHeight: Int,
    maxWidth: Int = WallpaperImageStore.MAX_WALLPAPER_WIDTH,
    maxHeight: Int = WallpaperImageStore.MAX_WALLPAPER_HEIGHT,
): Int {
    if (srcWidth <= 0 || srcHeight <= 0 || maxWidth <= 0 || maxHeight <= 0) return 1
    var sampleSize = 1
    while (
        (srcWidth + sampleSize - 1) / sampleSize > maxWidth ||
        (srcHeight + sampleSize - 1) / sampleSize > maxHeight
    ) {
        sampleSize *= 2
    }
    return sampleSize
}

/**
 * App-private local custom wallpaper importer and cleaner.
 *
 * - Runs strictly on [ioDispatcher] (zero main-thread disk or decode work).
 * - Decodes image bounds first (`inJustDecodeBounds = true`) and computes a power-of-2
 *   `inSampleSize` capping decoded output to `<= 1080×2400`.
 * - Normalizes EXIF orientation and saves a clean compressed JPEG to
 *   `filesDir/wallpapers/active_wallpaper_<timestamp>.jpg`, deleting prior wallpaper files so
 *   path changes automatically invalidate Compose remember/produceState caches.
 */
@Singleton
class WallpaperImageStore internal constructor(
    private val wallpapersDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : WallpaperStorage {

    @Inject
    constructor(@ApplicationContext context: Context) : this(
        wallpapersDir = File(context.filesDir, WALLPAPERS_DIR_NAME),
        ioDispatcher = Dispatchers.IO,
    )

    override suspend fun importWallpaper(openStream: () -> InputStream?): Result<String> =
        withContext(ioDispatcher) {
            if (!wallpapersDir.exists() && !wallpapersDir.mkdirs()) {
                return@withContext Result.failure(
                    IOException("Unable to create local wallpaper directory."),
                )
            }

            val tempFile = File(wallpapersDir, "tmp_import_${System.nanoTime()}.bin")
            try {
                // 1. Copy SAF stream to a bounded temp file so EXIF + bounds + decode need only
                //    one ContentResolver open and never fail on non-seekable SAF pipes.
                val input = openStream()
                    ?: return@withContext Result.failure(IOException("Unable to open selected photo."))
                val copiedBytes = input.use { stream ->
                    copyBoundedToFile(stream, tempFile, MAX_IMPORT_BYTES)
                }
                if (copiedBytes <= 0L) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Selected photo file is empty."),
                    )
                }

                // 2. Read EXIF orientation safely (non-JPEG formats simply default to NORMAL).
                val orientation = runCatching {
                    ExifInterface(tempFile.absolutePath).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

                // 3. Decode bounds ONLY first (zero pixel memory allocated).
                val boundsOptions = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                BitmapFactory.decodeFile(tempFile.absolutePath, boundsOptions)
                val rawWidth = boundsOptions.outWidth
                val rawHeight = boundsOptions.outHeight
                if (rawWidth <= 0 || rawHeight <= 0) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Selected file is not a valid image."),
                    )
                }

                val swapsAxes = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                    orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
                    orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
                    orientation == ExifInterface.ORIENTATION_TRANSVERSE
                val orientedWidth = if (swapsAxes) rawHeight else rawWidth
                val orientedHeight = if (swapsAxes) rawWidth else rawHeight
                val sampleSize = computeWallpaperInSampleSize(
                    srcWidth = orientedWidth,
                    srcHeight = orientedHeight,
                    maxWidth = MAX_WALLPAPER_WIDTH,
                    maxHeight = MAX_WALLPAPER_HEIGHT,
                )

                // 4. Decode downsampled bitmap within <= 1080×2400 budget.
                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = BitmapFactory.decodeFile(tempFile.absolutePath, decodeOptions)
                    ?: return@withContext Result.failure(
                        IllegalArgumentException("Unable to decode selected image."),
                    )

                val finalBitmap = try {
                    applyExifOrientation(decoded, orientation)
                } catch (e: Throwable) {
                    if (!decoded.isRecycled) decoded.recycle()
                    throw e
                }

                try {
                    val destFile = nextUniqueWallpaperFile()
                    val compressed = BufferedOutputStream(FileOutputStream(destFile)).use { out ->
                        finalBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                    }
                    if (!compressed || destFile.length() <= 0L) {
                        runCatching { destFile.delete() }
                        return@withContext Result.failure(
                            IOException("Unable to save optimized wallpaper."),
                        )
                    }

                    // 5. Delete previous active_wallpaper_* files so storage stays lean.
                    deleteOtherWallpapers(keepFileName = destFile.name)
                    Result.success(destFile.absolutePath)
                } finally {
                    if (!finalBitmap.isRecycled) {
                        finalBitmap.recycle()
                    }
                }
            } catch (e: OutOfMemoryError) {
                Result.failure(IOException("Selected image is too large to process safely.", e))
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching {
                    if (tempFile.exists()) tempFile.delete()
                }
            }
        }

    override suspend fun clearWallpaper(path: String?) {
        withContext(ioDispatcher) {
            val canonicalRoot = runCatching { wallpapersDir.canonicalFile }.getOrNull()
                ?: return@withContext
            if (!path.isNullOrBlank()) {
                runCatching {
                    val target = File(path).canonicalFile
                    if (target.parentFile == canonicalRoot && target.isFile) {
                        target.delete()
                    }
                }
            }
            deleteOtherWallpapers(keepFileName = null)
        }
    }

    private fun nextUniqueWallpaperFile(): File {
        val timestamp = System.currentTimeMillis()
        val candidate = File(wallpapersDir, "${FILE_PREFIX}${timestamp}${FILE_EXTENSION}")
        return if (!candidate.exists()) {
            candidate
        } else {
            File(wallpapersDir, "${FILE_PREFIX}${timestamp}_${System.nanoTime()}${FILE_EXTENSION}")
        }
    }

    private fun deleteOtherWallpapers(keepFileName: String?) {
        runCatching {
            wallpapersDir.listFiles()?.forEach { file ->
                if (file.isFile &&
                    file.name.startsWith(FILE_PREFIX) &&
                    file.name != keepFileName
                ) {
                    file.delete()
                }
            }
        }
    }

    private fun copyBoundedToFile(
        input: InputStream,
        dest: File,
        maxBytes: Long,
    ): Long {
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        BufferedOutputStream(FileOutputStream(dest)).use { out ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw IOException("Selected image exceeds ${maxBytes / (1024 * 1024)} MB limit.")
                }
                out.write(buffer, 0, read)
            }
            out.flush()
        }
        return total
    }

    private fun applyExifOrientation(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return source
        }
        val transformed = Bitmap.createBitmap(
            source,
            0,
            0,
            source.width,
            source.height,
            matrix,
            true,
        )
        if (transformed !== source && !source.isRecycled) {
            source.recycle()
        }
        return transformed
    }

    companion object {
        const val WALLPAPERS_DIR_NAME: String = "wallpapers"
        const val FILE_PREFIX: String = "active_wallpaper_"
        const val FILE_EXTENSION: String = ".jpg"
        const val MAX_WALLPAPER_WIDTH: Int = 1080
        const val MAX_WALLPAPER_HEIGHT: Int = 2400
        const val JPEG_QUALITY: Int = 88
        const val MAX_IMPORT_BYTES: Long = 32L * 1024L * 1024L
        const val MIN_RENDER_SCRIM_ALPHA: Float = 0.30f
        const val MAX_RENDER_SCRIM_ALPHA: Float = 0.92f
    }
}

private fun decodeWallpaperImageBitmap(path: String): ImageBitmap? {
    val file = File(path)
    if (!file.isFile) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val sampleSize = computeWallpaperInSampleSize(
        srcWidth = bounds.outWidth,
        srcHeight = bounds.outHeight,
        maxWidth = WallpaperImageStore.MAX_WALLPAPER_WIDTH,
        maxHeight = WallpaperImageStore.MAX_WALLPAPER_HEIGHT,
    )
    val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)?.asImageBitmap()
}

/**
 * Single-pass root background layer shared across Today, Timeline, Insights, and Studio.
 *
 * - When [wallpaperPath] is `null` or blank: draws a single solid `background(groundColor)`
 *   with ZERO extra allocation, coroutine, or overdraw cost.
 * - When [wallpaperPath] is active: loads the pre-downsampled [ImageBitmap] once on
 *   [Dispatchers.IO] via [produceState], draws it `ContentScale.Crop`, and applies a single
 *   legibility scrim (`groundColor.copy(alpha = scrimAlpha.coerceIn(0.30f, 0.92f))`) in the same
 *   node — ZERO 4× overdraw and ZERO offscreen FBOs.
 */
@Composable
fun RootBackgroundLayer(
    wallpaperPath: String?,
    scrimAlpha: Float,
    groundColor: Color,
    modifier: Modifier = Modifier,
) {
    val activePath = wallpaperPath?.trim()?.takeIf { it.isNotEmpty() }
    if (activePath == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(groundColor),
        )
        return
    }

    val imageBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = activePath) {
        value = withContext(Dispatchers.IO) {
            runCatching { decodeWallpaperImageBitmap(activePath) }.getOrNull()
        }
    }

    val bitmap = imageBitmap
    if (bitmap == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(groundColor),
        )
    } else {
        val clampedScrim = if (scrimAlpha.isNaN()) {
            0.65f
        } else {
            scrimAlpha.coerceIn(
                WallpaperImageStore.MIN_RENDER_SCRIM_ALPHA,
                WallpaperImageStore.MAX_RENDER_SCRIM_ALPHA,
            )
        }
        val scrimColor = groundColor.copy(alpha = clampedScrim)
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .fillMaxSize()
                .drawWithContent {
                    drawContent()
                    drawRect(color = scrimColor)
                },
        )
    }
}
