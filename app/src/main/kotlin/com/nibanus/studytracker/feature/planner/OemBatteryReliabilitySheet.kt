package com.nibanus.studytracker.feature.planner

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nibanus.studytracker.core.designsystem.components.HairlineDivider
import com.nibanus.studytracker.core.designsystem.haptics.LocalHapticEngine
import com.nibanus.studytracker.core.designsystem.motion.tactilePressScale
import com.nibanus.studytracker.core.designsystem.theme.StudyTrackerThemeTokens
import java.util.Locale

/**
 * Recognized Android OEM battery-management families for tailored background-timer guidance.
 */
enum class OemFamily {
    SAMSUNG,
    XIAOMI,
    ONEPLUS_OPPO_REALME,
    VIVO,
    HUAWEI_HONOR,
    PIXEL_STOCK,
}

/**
 * Deterministic 2-step battery reliability guidance for a detected device manufacturer.
 */
@Immutable
data class OemBatteryGuide(
    val family: OemFamily,
    val oemDisplayName: String,
    val summary: String,
    val steps: List<String>,
)

/**
 * Pure-JVM OEM detector mapping `Build.MANUFACTURER` / `Build.BRAND` to concise 2-step
 * background battery guidance so multi-hour study sessions survive aggressive OEM killers.
 */
object OemBatteryGuideResolver {

    fun resolve(
        manufacturer: String = Build.MANUFACTURER.orEmpty(),
        brand: String = Build.BRAND.orEmpty(),
    ): OemBatteryGuide {
        val m = manufacturer.trim().lowercase(Locale.ROOT)
        val b = brand.trim().lowercase(Locale.ROOT)
        val combined = "$m $b"

        return when {
            "samsung" in combined -> OemBatteryGuide(
                family = OemFamily.SAMSUNG,
                oemDisplayName = "Samsung One UI",
                summary = "One UI can pause timers after extended screen-off unless set to Unrestricted.",
                steps = listOf(
                    "Open App Info below, tap Battery, and select Unrestricted.",
                    "In Settings > Battery > Background usage limits, add Study Tracker to Never auto sleeping apps.",
                ),
            )

            "xiaomi" in combined || "redmi" in combined || "poco" in combined -> OemBatteryGuide(
                family = OemFamily.XIAOMI,
                oemDisplayName = "Xiaomi / HyperOS & MIUI",
                summary = "HyperOS / MIUI restricts background services by default during screen-off.",
                steps = listOf(
                    "Open App Info below, tap Battery saver, and choose No restrictions.",
                    "In App Info, enable Background autostart so long sessions and widgets stay accurate.",
                ),
            )

            "oneplus" in combined || "oppo" in combined || "realme" in combined -> OemBatteryGuide(
                family = OemFamily.ONEPLUS_OPPO_REALME,
                oemDisplayName = "OnePlus / OxygenOS & ColorOS",
                summary = "OxygenOS and ColorOS optimize background foreground timers aggressively.",
                steps = listOf(
                    "Open App Info below, tap Battery usage, and enable Allow background activity.",
                    "Enable Allow auto launch if shown, or set Study Tracker to Don't optimize in Battery Optimization Settings.",
                ),
            )

            "vivo" in combined || "iqoo" in combined -> OemBatteryGuide(
                family = OemFamily.VIVO,
                oemDisplayName = "Vivo / Funtouch & OriginOS",
                summary = "OriginOS / Funtouch OS limits background battery consumption by default.",
                steps = listOf(
                    "Open App Info below, tap Battery, and switch to High background power consumption or Unrestricted.",
                    "Confirm Study Tracker is excluded in All Battery Optimization Settings.",
                ),
            )

            "huawei" in combined || "honor" in combined -> OemBatteryGuide(
                family = OemFamily.HUAWEI_HONOR,
                oemDisplayName = "Huawei / Honor EMUI & MagicOS",
                summary = "EMUI and MagicOS automatically manage app launch unless set manually.",
                steps = listOf(
                    "Open App Info below, tap Power usage details > App launch, and toggle Manage automatically OFF.",
                    "Keep Auto-launch, Secondary launch, and Run in background enabled.",
                ),
            )

            else -> OemBatteryGuide(
                family = OemFamily.PIXEL_STOCK,
                oemDisplayName = "Pixel / Stock Android",
                summary = "Android Doze is gentle on foreground timers, and Unrestricted guarantees zero interruption.",
                steps = listOf(
                    "Open App Info below, tap App battery usage, and choose Unrestricted.",
                    "Confirm notifications remain allowed so the ongoing timer chronometer stays pinned.",
                ),
            )
        }
    }
}

/**
 * Safely checks whether Android currently exempts this package from background battery optimization.
 * Requires zero manifest permissions.
 */
fun isIgnoringBatteryOptimizationsSafe(context: Context): Boolean = runCatching {
    val pm = context.getSystemService(PowerManager::class.java)
    pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
}.getOrDefault(false)

/**
 * Live-refreshing Composable state tracking [PowerManager.isIgnoringBatteryOptimizations]
 * whenever the user returns from system Settings (`Lifecycle.Event.ON_RESUME`).
 */
@Composable
fun rememberIsBatteryUnrestricted(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isUnrestricted by remember(context) {
        mutableStateOf(isIgnoringBatteryOptimizationsSafe(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isUnrestricted = isIgnoringBatteryOptimizationsSafe(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    return isUnrestricted
}

/**
 * Launches Android's standard App Info screen (`Settings.ACTION_APPLICATION_DETAILS_SETTINGS`)
 * for this app package without requiring any extra manifest permissions.
 */
fun openAppBatteryDetailsSettings(context: Context): Boolean = runCatching {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
    true
}.getOrDefault(false)

/**
 * Launches Android's standard Battery Optimization list (`Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`)
 * without requesting any restricted direct-exemption permission.
 */
fun openAllBatteryOptimizationSettings(context: Context): Boolean = runCatching {
    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
    true
}.getOrDefault(false)

/**
 * Non-blurred modal bottom sheet showing live background battery status, OEM-specific 2-step
 * reliability guidance, and safe deep-links to Android system Settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OemBatteryReliabilitySheet(
    onDismiss: () -> Unit,
) {
    val palette = StudyTrackerThemeTokens.palette
    val typography = StudyTrackerThemeTokens.typography
    val haptic = LocalHapticEngine.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val isUnrestricted = rememberIsBatteryUnrestricted()
    val guide = remember { OemBatteryGuideResolver.resolve() }
    var launchFallbackMessage by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (palette.isDark) palette.elevated else palette.raised,
        contentColor = palette.inkPrimary,
        scrimColor = palette.scrim,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Background Timer Reliability",
                style = typography.headline,
                color = palette.inkPrimary,
            )

            // Live status strip (flat tonal row, zero nested cards)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (isUnrestricted) {
                            palette.positive.copy(alpha = if (palette.isDark) 0.14f else 0.10f)
                        } else {
                            palette.warning.copy(alpha = if (palette.isDark) 0.14f else 0.10f)
                        },
                    )
                    .border(
                        width = 0.5.dp,
                        color = if (isUnrestricted) {
                            palette.positive.copy(alpha = 0.45f)
                        } else {
                            palette.warning.copy(alpha = 0.45f)
                        },
                        shape = RoundedCornerShape(16.dp),
                    )
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = if (isUnrestricted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = if (isUnrestricted) palette.positive else palette.warning,
                    modifier = Modifier.size(22.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (isUnrestricted) {
                            "Unrestricted — Optimal"
                        } else {
                            "Optimized — May sleep during multi-hour sessions"
                        },
                        style = typography.sectionLabel,
                        color = palette.inkPrimary,
                    )
                    Text(
                        text = if (isUnrestricted) {
                            "Android will keep your active chronometer uninterrupted during screen-off."
                        } else {
                            "Detected: ${guide.oemDisplayName}. Follow the 2 quick steps below."
                        },
                        style = typography.bodyCompact,
                        color = palette.inkSecondary,
                    )
                }
            }

            HairlineDivider()

            // OEM 2-step guidance
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = guide.oemDisplayName,
                    style = typography.title,
                    color = palette.inkPrimary,
                )
                Text(
                    text = guide.summary,
                    style = typography.bodyCompact,
                    color = palette.inkSecondary,
                )

                guide.steps.forEachIndexed { index, stepText ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(palette.accentContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${index + 1}",
                                style = typography.caption,
                                color = palette.accent,
                            )
                        }
                        Text(
                            text = stepText,
                            style = typography.body,
                            color = palette.inkPrimary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (launchFallbackMessage != null) {
                Text(
                    text = launchFallbackMessage!!,
                    style = typography.bodyCompact,
                    color = palette.warning,
                )
            }

            // Safe standard Android Settings launchers (zero extra permissions)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        haptic.subtleTap()
                        val opened = openAppBatteryDetailsSettings(context)
                        launchFallbackMessage = if (opened) {
                            null
                        } else {
                            "Open Android Settings > Apps > Nibanus's Study Tracker > Battery."
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .tactilePressScale(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent,
                    ),
                ) {
                    Text(
                        text = "Open App Battery Settings",
                        style = typography.label,
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.interactive.copy(alpha = 0.65f))
                        .border(0.5.dp, palette.hairline, RoundedCornerShape(16.dp))
                        .tactilePressScale(pressedScale = 0.98f)
                        .clickable(role = Role.Button) {
                            haptic.subtleTap()
                            val opened = openAllBatteryOptimizationSettings(context)
                            launchFallbackMessage = if (opened) {
                                null
                            } else {
                                "Open Android Settings > Battery > Battery Optimization."
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "Battery Optimization List",
                        style = typography.label,
                        color = palette.inkPrimary,
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = palette.inkSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Text(
                text = "Monotonic heartbeats protect your recorded time even if your phone reboots, and zero special permissions are required.",
                style = typography.bodyCompact,
                color = palette.inkTertiary,
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
