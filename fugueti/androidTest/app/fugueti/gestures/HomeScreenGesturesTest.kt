/*
 * Fugueti Launcher, an Android launcher based on Lawnchair.
 * Copyright (C) 2026 Fugueti Launcher contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package app.fugueti.gestures

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Intent
import android.os.Process
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.fugueti.gestures.engine.GestureKind
import app.lawnchair.LawnchairLauncher
import app.lawnchair.gestures.config.GestureHandlerConfig
import app.lawnchair.gestures.handlers.OpenAppTarget
import app.lawnchair.gestures.type.GestureType
import app.lawnchair.preferences2.PreferenceManager2
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.LauncherState
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.util.ComponentKey
import java.io.FileInputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * End to end: the debug build must be the default home app. Each test maps one gesture to an
 * action, injects the gesture on the real home screen through UiAutomation and checks the
 * Fugueti engine fired it (or, for the native app drawer swipe, that the drawer opened).
 * A screenshot of the result is written to /sdcard/Download/fugueti/.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class HomeScreenGesturesTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val automation = instrumentation.uiAutomation
    private val prefs = PreferenceManager2.getInstance(context)

    private fun shell(cmd: String): String {
        val pfd = automation.executeShellCommand(cmd)
        return FileInputStream(pfd.fileDescriptor).use { it.readBytes().decodeToString() }.also { pfd.close() }
    }

    private fun goHome() {
        automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        SystemClock.sleep(1200)
        automation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        SystemClock.sleep(900)
    }

    private fun launcher(): LawnchairLauncher {
        var l: Launcher? = null
        val deadline = SystemClock.uptimeMillis() + 15_000
        var started = false
        while (l == null && SystemClock.uptimeMillis() < deadline) {
            l = Launcher.ACTIVITY_TRACKER.getCreatedContext()
            if (l == null && !started) {
                // After the instrumentation restarts the process the home activity must be recreated.
                context.startActivity(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .setPackage(context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                started = true
            }
            if (l == null) SystemClock.sleep(250)
        }
        assertNotNull("Fugueti debug build must be the default home app", l)
        return l as LawnchairLauncher
    }

    /**
     * Waits until the home screen is resumed, loaded and idle in its normal state. Gestures
     * injected while the launcher is still being (re)created are partly delivered to the window
     * transition instead, which made the end-to-end test flaky on a loaded emulator.
     */
    private fun waitUntilHomeIsReady() {
        val deadline = SystemClock.uptimeMillis() + 20_000
        var ready = false
        while (!ready && SystemClock.uptimeMillis() < deadline) {
            val l = launcher()
            instrumentation.runOnMainSync {
                ready = l.hasBeenResumed() && !l.isWorkspaceLoading && l.isInState(LauncherState.NORMAL)
            }
            if (!ready) SystemClock.sleep(250)
        }
        assertTrue("home screen never became ready", ready)
        instrumentation.waitForIdleSync()
        SystemClock.sleep(1500)
    }

    private fun app(pkg: String, cls: String, label: String) = GestureHandlerConfig.OpenApp(
        appName = label,
        target = OpenAppTarget.App(ComponentKey(ComponentName(pkg, cls), Process.myUserHandle())),
    )

    /** The action each gesture gets during the test (chosen so every screenshot looks different). */
    private val mapping: Map<GestureKind, GestureHandlerConfig> = mapOf(
        GestureKind.SWIPE_UP to GestureHandlerConfig.OpenAppDrawer,
        GestureKind.SWIPE_DOWN to GestureHandlerConfig.OpenAppSearch,
        GestureKind.SWIPE_LEFT to app("com.android.settings", "com.android.settings.Settings", "Settings"),
        GestureKind.SWIPE_RIGHT to GestureHandlerConfig.OpenIntent("Wi-Fi", "intent:#Intent;action=android.settings.WIFI_SETTINGS;end"),
        GestureKind.DOUBLE_TAP to GestureHandlerConfig.OpenNotifications,
        GestureKind.DOUBLE_TAP_SWIPE_UP to GestureHandlerConfig.OpenIntent("Date & time", "intent:#Intent;action=android.settings.DATE_SETTINGS;end"),
        GestureKind.DOUBLE_TAP_SWIPE_DOWN to GestureHandlerConfig.OpenActivity("Display", "com.android.settings", "com.android.settings.Settings\$DisplaySettingsActivity"),
        GestureKind.TWO_FINGER_SWIPE_UP to GestureHandlerConfig.OpenIntent("Battery", "intent:#Intent;action=android.intent.action.POWER_USAGE_SUMMARY;end"),
        GestureKind.TWO_FINGER_SWIPE_DOWN to GestureHandlerConfig.OpenNotifications,
        GestureKind.PINCH_IN to GestureHandlerConfig.OpenIntent("Sound", "intent:#Intent;action=android.settings.SOUND_SETTINGS;end"),
        GestureKind.PINCH_OUT to GestureHandlerConfig.OpenIntent("Apps", "intent:#Intent;action=android.settings.APPLICATION_SETTINGS;end"),
        GestureKind.ROTATE_CW to GestureHandlerConfig.OpenIntent("Dial", "tel:5511999999999"),
        GestureKind.ROTATE_CCW to GestureHandlerConfig.OpenIntent("Location", "intent:#Intent;action=android.settings.LOCATION_SOURCE_SETTINGS;end"),
    )

    @Before
    fun setUp() {
        runBlocking {
            GestureKind.entries.forEach { prefs.gestureHandler(it).set(mapping.getValue(it)) }
            prefs.gestureHaptics.set(false)
        }
        shell("mkdir -p /sdcard/Download/fugueti")
        // Changing the default home recreates the launcher, so only do it when needed.
        val home = shell("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME")
        if (!home.contains(context.packageName + "/")) {
            shell("cmd package set-home-activity ${context.packageName}/app.lawnchair.LawnchairLauncher")
        }
        goHome()
        waitUntilHomeIsReady()
    }

    @After
    fun tearDown() {
        runBlocking {
            GestureKind.entries.forEach {
                prefs.gestureHandler(it).set(prefs.gestureHandler(it).defaultValue)
            }
            prefs.gestureHaptics.set(true)
        }
        goHome()
    }

    private fun perform(kind: GestureKind, index: Int) {
        val dm = context.resources.displayMetrics
        val cx = dm.widthPixels / 2f
        // Empty band of the default home screen: below the smartspace, above the first icon row.
        val cy = dm.heightPixels * 0.42f
        val unit = dm.density * 32f

        // On a loaded emulator an injected gesture is sometimes partly lost before reaching the
        // app (it even happens to upstream's native swipe). One retry keeps the check meaningful.
        var fired = false
        for (attempt in 1..2) {
            if (attempt == 2) {
                goHome()
                waitUntilHomeIsReady()
            }
            if (kind == GestureKind.SWIPE_LEFT) {
                // Swipe left belongs to Fugueti only on the last page (elsewhere it turns the page).
                instrumentation.runOnMainSync {
                    val ws = launcher().workspace
                    ws.snapToPageImmediately(ws.pageCount - 1)
                }
                SystemClock.sleep(800)
            }
            val before = SystemClock.uptimeMillis()
            GestureScripts.play(GestureScripts.script(kind, cx, cy, unit)) { ev ->
                automation.injectInputEvent(ev, true)
                ev.recycle()
            }
            fired = waitFor(3_000) { hasFired(kind, before) }
            if (fired) break
        }
        assertTrue("gesture $kind had no effect", fired)

        SystemClock.sleep(1200)
        val name = "%02d-%s".format(index, kind.name.lowercase().replace('_', '-'))
        shell("screencap -p /sdcard/Download/fugueti/$name.png")
    }

    private fun hasFired(kind: GestureKind, since: Long): Boolean {
        if (kind == GestureKind.SWIPE_UP) {
            // Native animated drawer, like upstream Lawnchair.
            var open = false
            instrumentation.runOnMainSync { open = launcher().isInState(LauncherState.ALL_APPS) }
            return open
        }
        val last = launcher().gestureController.lastTriggered ?: return false
        return last.first == kind && last.second >= since
    }

    private fun waitFor(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return true
            SystemClock.sleep(100)
        }
        return condition()
    }

    @Test fun g01_swipeUp() = perform(GestureKind.SWIPE_UP, 1)

    @Test fun g02_swipeDown() = perform(GestureKind.SWIPE_DOWN, 2)

    @Test fun g03_swipeLeft() = perform(GestureKind.SWIPE_LEFT, 3)

    @Test fun g04_swipeRight() = perform(GestureKind.SWIPE_RIGHT, 4)

    @Test fun g05_doubleTap() = perform(GestureKind.DOUBLE_TAP, 5)

    @Test fun g06_doubleTapSwipeUp() = perform(GestureKind.DOUBLE_TAP_SWIPE_UP, 6)

    @Test fun g07_doubleTapSwipeDown() = perform(GestureKind.DOUBLE_TAP_SWIPE_DOWN, 7)

    @Test fun g08_twoFingerSwipeUp() = perform(GestureKind.TWO_FINGER_SWIPE_UP, 8)

    @Test fun g09_twoFingerSwipeDown() = perform(GestureKind.TWO_FINGER_SWIPE_DOWN, 9)

    @Test fun g10_pinchIn() = perform(GestureKind.PINCH_IN, 10)

    @Test fun g11_pinchOut() = perform(GestureKind.PINCH_OUT, 11)

    @Test fun g12_rotateClockwise() = perform(GestureKind.ROTATE_CW, 12)

    @Test fun g13_rotateCounterClockwise() = perform(GestureKind.ROTATE_CCW, 13)

    /** Plays [touches] on the home screen; returns the gesture Fugueti fired, if any. */
    private fun fire(touches: (cx: Float, cy: Float, unit: Float) -> List<GestureScripts.Touch>): GestureKind? {
        val dm = context.resources.displayMetrics
        val before = SystemClock.uptimeMillis()
        play(touches(dm.widthPixels / 2f, dm.heightPixels * 0.42f, dm.density * 32f))
        waitFor(1_500) { (launcher().gestureController.lastTriggered?.second ?: 0) >= before }
        return launcher().gestureController.lastTriggered?.takeIf { it.second >= before }?.first
    }

    /** Does not wait for each event: on a slow emulator the wait turns a swipe into a long press. */
    private fun play(touches: List<GestureScripts.Touch>) = GestureScripts.play(touches) { ev ->
        automation.injectInputEvent(ev, false)
        ev.recycle()
    }

    private fun runWith(kind: GestureKind, action: GestureHandlerConfig) {
        runBlocking { prefs.gestureHandler(kind).set(action) }
        waitFor(3_000) { launcher().gestureController.configOf(kind) == action }
        instrumentation.runOnMainSync { launcher().gestureController.trigger(kind) }
        SystemClock.sleep(2500)
    }

    private fun focus() = shell("dumpsys window").lineSequence().filter { "mCurrentFocus" in it }.joinToString()

    /** The exception used to close the launcher (and this test process with it). */
    @Test
    fun g18_actionOfARemovedAppDoesNotCrash() {
        runWith(GestureKind.ROTATE_CW, app("com.example.removed", "com.example.removed.Main", "Removed"))
        assertTrue(focus(), context.packageName in focus())
    }

    @Test
    fun g19_appWithARenamedStartScreenStillOpens() {
        runWith(GestureKind.ROTATE_CCW, app("com.android.settings", "com.android.settings.OldName", "Settings"))
        assertTrue(focus(), "com.android.settings" in focus())
    }

    /** Like [perform], tries twice: a loaded emulator sometimes loses part of a gesture. */
    private fun assertFires(kind: GestureKind, touches: (Float, Float, Float) -> List<GestureScripts.Touch>) {
        var fired = fire(touches)
        if (fired == null) {
            goHome()
            waitUntilHomeIsReady()
            fired = fire(touches)
        }
        assertEquals(kind, fired)
    }

    @Test
    fun g14_thirdFingerDoesNotCancelAPinch() =
        assertFires(GestureKind.PINCH_OUT, GestureScripts::pinchOutWithThirdFinger)

    @Test
    fun g15_doubleTapSwipeInOneEvent() =
        assertFires(GestureKind.DOUBLE_TAP_SWIPE_UP, GestureScripts::instantDoubleTapSwipeUp)

    /** The touch was taken for the custom swipe down; swipe up is the native drawer, not ours. */
    @Test
    fun g16_swipeThatTurnsAroundRunsNothing() = assertNull(fire(GestureScripts::downThenUp))

    @Test
    fun g17_iconSwipeWinsOverTheHomeScreenOne() {
        val center = IntArray(2)
        var key: ComponentKey? = null
        instrumentation.runOnMainSync {
            val workspace = launcher().workspace
            val icon = workspace.mapOverItems { info, view ->
                view is BubbleTextView && info?.targetComponent != null && info.container == Favorites.CONTAINER_DESKTOP
            }
            if (icon != null) {
                val info = icon.tag as ItemInfo
                key = ComponentKey(info.targetComponent!!, info.user)
                workspace.snapToPageImmediately(workspace.getPageIndexForScreenId(info.screenId))
                icon.getLocationOnScreen(center)
                center[0] += icon.width / 2
                center[1] += icon.height / 3
            }
        }
        val iconKey = key
        assumeTrue("no app icon on the home screen", iconKey != null)
        val settings = GestureHandlerConfig.OpenIntent("Settings", "intent:#Intent;action=android.settings.SETTINGS;end")
        try {
            runBlocking { prefs.setGestureForApp(iconKey!!, GestureType.SWIPE_DOWN, settings) }
            SystemClock.sleep(1500)
            waitUntilHomeIsReady()
            val before = SystemClock.uptimeMillis()
            play(GestureScripts.swipeDown(center[0].toFloat(), center[1].toFloat(), context.resources.displayMetrics.density * 32f))
            val opened = waitFor(3_000) {
                shell("dumpsys window").lineSequence().any { "mCurrentFocus" in it && "com.android.settings" in it }
            }
            val home = launcher().gestureController.lastTriggered?.takeIf { it.second >= before }?.first
            assertNull("the home screen took the icon's swipe", home)
            assertTrue("the icon's action did not run", opened)
        } finally {
            runBlocking { prefs.setGestureForApp(iconKey!!, GestureType.SWIPE_DOWN, GestureHandlerConfig.NoOp) }
        }
    }
}
