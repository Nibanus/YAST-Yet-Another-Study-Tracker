package com.nibanus.studytracker.benchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until

internal const val TARGET_PACKAGE = "com.nibanus.studytracker"
internal const val DEFAULT_UI_TIMEOUT_MS = 5_000L

/**
 * Waits until the Study Tracker root `MainAppShell` navigation dock or rail is visible and idle.
 */
internal fun MacrobenchmarkScope.waitForAppShell(timeoutMs: Long = DEFAULT_UI_TIMEOUT_MS) {
    device.wait(Until.hasObject(By.pkg(TARGET_PACKAGE).depth(0)), timeoutMs)
    val foundNavTab = device.wait(Until.hasObject(By.desc("Today").clickable(true)), timeoutMs)
    if (!foundNavTab) {
        device.wait(Until.hasObject(By.text("Today")), timeoutMs)
    }
    device.waitForIdle()
}

/**
 * Taps one of the 4 root navigation tabs (`Today`, `Timeline`, `Insights`, `Studio`) across BOTH
 * compact-width `FloatingBottomNavBar` (`< 600.dp`) and medium/expanded `FloatingNavigationRail`
 * (`>= 600.dp`, landscape phones / foldables / tablets).
 *
 * `MainShell.kt` attaches `contentDescription = tab.label` + `clickable(role = Role.Tab)` on all
 * 4 nav tabs in both dock and rail (while in-screen chips like Insights' "Today" jump chip use
 * distinct descriptions), so `By.desc(label).clickable(true)` uniquely identifies the nav tab.
 */
internal fun MacrobenchmarkScope.tapBottomTab(
    label: String,
    timeoutMs: Long = DEFAULT_UI_TIMEOUT_MS,
): Boolean {
    val navByDesc = device.wait(Until.findObject(By.desc(label).clickable(true)), timeoutMs)
    if (navByDesc != null) {
        navByDesc.click()
        device.waitForIdle()
        return true
    }

    device.wait(Until.hasObject(By.text(label).clickable(true)), timeoutMs)
    val fallbackTab = device.findObjects(By.text(label).clickable(true))
        .maxByOrNull { it.visibleBounds.centerY() }
        ?: return false
    fallbackTab.click()
    device.waitForIdle()
    return true
}

/**
 * Taps a clickable in-content control matching [label] (such as a `SegmentedPillBar` option like
 * `"Timeline"`, `"10-Min Grid"`, `"Pomodoro"`, or `"Month"`), ignoring non-clickable screen
 * headlines and excluding root navigation tabs (`contentDescription == label`) across both bottom
 * dock and side navigation rail layouts.
 */
internal fun MacrobenchmarkScope.tapClickableContentText(
    label: String,
    timeoutMs: Long = 2_000L,
): Boolean {
    device.wait(Until.hasObject(By.text(label).clickable(true)), timeoutMs)
    val candidates = device.findObjects(By.text(label).clickable(true))
    val inContent = candidates.filter { it.contentDescription != label }
    val target = inContent.minByOrNull { it.visibleBounds.centerY() }
        ?: candidates.minByOrNull { it.visibleBounds.centerY() }
        ?: return false
    target.click()
    device.waitForIdle()
    return true
}

/**
 * Taps a tab inside `StudioEditorTabBar` (`Presets`, `Surfaces`, `Colors`, `Type`, `Clock`),
 * scrolling the horizontal tab strip in [scrollDirectionIfMissing] when a tab (e.g. `"Clock"` or
 * `"Presets"`) is clipped off-screen on compact `360–393.dp` phones or large font scales.
 */
internal fun MacrobenchmarkScope.tapStudioEditorTab(
    label: String,
    scrollDirectionIfMissing: Direction = Direction.RIGHT,
    timeoutMs: Long = 2_000L,
): Boolean {
    val tabDesc = "$label studio tab"

    fun findTab(): UiObject2? =
        device.findObject(By.desc(tabDesc).clickable(true))
            ?: device.findObject(By.text(label).clickable(true))

    fun UiObject2.isComfortablyClickable(): Boolean {
        val bounds = visibleBounds
        return bounds.width() >= 40 && bounds.left >= 0 && bounds.right <= device.displayWidth
    }

    device.wait(Until.hasObject(By.descEndsWith(" studio tab")), timeoutMs)
    findTab()?.takeIf { it.isComfortablyClickable() }?.let { tab ->
        tab.click()
        device.waitForIdle()
        return true
    }

    // Locate the horizontal scrollable StudioEditorTabBar via any visible sibling tab.
    repeat(2) {
        val visibleTab = device.findObject(By.descEndsWith(" studio tab"))
            ?: device.findObject(By.text("Colors").clickable(true))
            ?: device.findObject(By.text("Surfaces").clickable(true))
            ?: device.findObject(By.text("Type").clickable(true))
        if (visibleTab != null) {
            val scrollableRow = findScrollableAncestor(visibleTab)
            if (scrollableRow != null) {
                scrollableRow.scroll(scrollDirectionIfMissing, 0.85f)
            } else {
                val stripBounds = visibleTab.parent?.visibleBounds ?: visibleTab.visibleBounds
                val stripY = visibleTab.visibleBounds.centerY()
                val leftEdge = (stripBounds.left + stripBounds.width() * 0.15f).toInt()
                    .coerceIn(0, device.displayWidth - 1)
                val rightEdge = (stripBounds.left + stripBounds.width() * 0.85f).toInt()
                    .coerceIn(0, device.displayWidth - 1)
                val startX = if (scrollDirectionIfMissing == Direction.RIGHT) rightEdge else leftEdge
                val endX = if (scrollDirectionIfMissing == Direction.RIGHT) leftEdge else rightEdge
                device.swipe(startX, stripY, endX, stripY, 16)
            }
            device.waitForIdle()
        }

        findTab()?.takeIf { it.isComfortablyClickable() }?.let { tab ->
            tab.click()
            device.waitForIdle()
            return true
        }
    }

    // Final best-effort tap if node is present after scrolling.
    val fallback = findTab() ?: return false
    fallback.click()
    device.waitForIdle()
    return true
}

private fun findScrollableAncestor(node: UiObject2): UiObject2? {
    var cursor = node.parent
    var hops = 0
    while (cursor != null && hops < 4) {
        if (cursor.isScrollable) return cursor
        cursor = cursor.parent
        hops++
    }
    return null
}

/**
 * Taps the first visible node matching content description [desc] if present within [timeoutMs].
 */
internal fun MacrobenchmarkScope.tapDescIfPresent(
    desc: String,
    timeoutMs: Long = 2_000L,
): Boolean {
    val node = device.wait(Until.findObject(By.desc(desc)), timeoutMs) ?: return false
    node.click()
    device.waitForIdle()
    return true
}

/**
 * Performs a smooth fling down and back up on the primary scrollable container (falling back to a
 * centered display vertical gesture when the screen has few items on a fresh install).
 */
internal fun MacrobenchmarkScope.flingVerticalRoundTrip(speed: Int = 3_500) {
    val scrollable: UiObject2? = device.findObject(By.scrollable(true))
    if (scrollable != null) {
        scrollable.setGestureMargin(device.displayWidth / 5)
        scrollable.fling(Direction.DOWN, speed)
        device.waitForIdle()
        scrollable.fling(Direction.UP, speed)
        device.waitForIdle()
    } else {
        val centerX = device.displayWidth / 2
        val bottomY = (device.displayHeight * 0.72f).toInt()
        val topY = (device.displayHeight * 0.28f).toInt()
        device.swipe(centerX, bottomY, centerX, topY, 18)
        device.waitForIdle()
        device.swipe(centerX, topY, centerX, bottomY, 18)
        device.waitForIdle()
    }
}

/**
 * Performs a controlled scrub-style vertical scroll down and up on a canvas/list surface.
 */
internal fun MacrobenchmarkScope.scrollVerticalRoundTrip(percent: Float = 0.75f, speed: Int = 1_800) {
    val scrollable: UiObject2? = device.findObject(By.scrollable(true))
    if (scrollable != null) {
        scrollable.setGestureMargin(device.displayWidth / 5)
        scrollable.scroll(Direction.DOWN, percent, speed)
        device.waitForIdle()
        scrollable.scroll(Direction.UP, percent, speed)
        device.waitForIdle()
    } else {
        val centerX = device.displayWidth / 2
        val bottomY = (device.displayHeight * 0.70f).toInt()
        val topY = (device.displayHeight * 0.30f).toInt()
        device.swipe(centerX, bottomY, centerX, topY, 32)
        device.waitForIdle()
        device.swipe(centerX, topY, centerX, bottomY, 32)
        device.waitForIdle()
    }
}
