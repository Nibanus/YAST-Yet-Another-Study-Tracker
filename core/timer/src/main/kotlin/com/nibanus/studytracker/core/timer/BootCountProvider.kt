package com.nibanus.studytracker.core.timer

import android.content.Context
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Deterministic abstraction over Android's persistent boot counter (`Settings.Global.BOOT_COUNT`),
 * used to distinguish lossless same-boot process death from a device reboot mid-session.
 */
interface BootCountProvider {
    /**
     * Returns the current monotonic device boot count, or `-1` if unavailable.
     */
    fun currentBootCount(): Int
}

@Singleton
class AndroidBootCountProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : BootCountProvider {
    override fun currentBootCount(): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)
}
