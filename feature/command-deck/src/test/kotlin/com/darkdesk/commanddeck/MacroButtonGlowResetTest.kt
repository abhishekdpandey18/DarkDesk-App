package com.darkdesk.commanddeck

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression suite proving DarkDesk macro buttons NEVER remain stuck glowing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MacroButtonGlowResetTest {

    @Test
    fun fireAndForgetTapResetsIdleToFiringToIdleWithin600msWithoutHostReply() = runTest {
        val controller = MacroButtonController(scope = this)
        assertEquals(MacroButtonUiState.Idle, controller.currentState("deploy"))

        controller.triggerOneClick(
            macroId = "deploy",
            trackRemoteCompletion = false,
            execId = "exec_01",
            dispatchAction = { true }
        )
        assertTrue(controller.currentState("deploy") is MacroButtonUiState.Firing)
        assertTrue(controller.currentState("deploy").isGlowing)

        // Advance past 250ms firing pulse (well under 600ms budget) — must auto-reset to Idle!
        advanceTimeBy(300L)
        runCurrent()
        assertEquals(MacroButtonUiState.Idle, controller.currentState("deploy"))
        assertFalse(controller.currentState("deploy").isGlowing)
    }

    @Test
    fun trackedCommandAutoResetsAfter3SecondHardWatchdogWhenHostNeverReplies() = runTest {
        val controller = MacroButtonController(scope = this)
        controller.triggerOneClick(
            macroId = "build",
            trackRemoteCompletion = true,
            execId = "exec_02",
            dispatchAction = { true }
        )
        assertTrue(controller.currentState("build") is MacroButtonUiState.Firing)

        // At 1500ms still within watchdog
        advanceTimeBy(1_500L)
        runCurrent()
        assertTrue(controller.currentState("build") is MacroButtonUiState.Firing)

        // Past 3000ms hard watchdog -> guaranteed Idle via finally reset
        advanceTimeBy(1_600L)
        runCurrent()
        assertEquals(MacroButtonUiState.Idle, controller.currentState("build"))
    }

    @Test
    fun dispatchFailureFlashesFailedBrieflyThenResetsToIdle() = runTest {
        val controller = MacroButtonController(scope = this)
        controller.triggerOneClick(
            macroId = "reboot",
            trackRemoteCompletion = false,
            execId = "exec_03",
            dispatchAction = { false }
        )
        runCurrent()
        assertTrue(controller.currentState("reboot") is MacroButtonUiState.Failed)

        advanceTimeBy(450L)
        runCurrent()
        assertEquals(MacroButtonUiState.Idle, controller.currentState("reboot"))
    }

    @Test
    fun remoteSuccessFlashesBrieflyThenResetsAndOnStopClearsAll() = runTest {
        val controller = MacroButtonController(scope = this)
        controller.triggerOneClick("m1", trackRemoteCompletion = true, execId = "e1") { true }
        controller.triggerOneClick("m2", trackRemoteCompletion = true, execId = "e2") { true }
        controller.recordResult("m1", "e1", ok = true, durationMs = 42L)
        runCurrent()
        assertTrue(controller.currentState("m1") is MacroButtonUiState.Success)

        advanceTimeBy(350L)
        runCurrent()
        assertEquals(MacroButtonUiState.Idle, controller.currentState("m1"))
        assertTrue(controller.currentState("m2") is MacroButtonUiState.Firing)

        // Simulates Lifecycle.Event.ON_STOP
        controller.resetAllToIdle()
        assertEquals(MacroButtonUiState.Idle, controller.currentState("m2"))
    }

    @Test
    fun hungDispatchActionIsKilledByWatchdogTimeout() = runTest {
        val controller = MacroButtonController(scope = this)
        controller.triggerOneClick(
            macroId = "hung",
            trackRemoteCompletion = false,
            execId = "exec_hung",
            dispatchAction = {
                delay(60_000L)
                true
            }
        )
        advanceTimeBy(3_500L)
        runCurrent()
        assertEquals(MacroButtonUiState.Idle, controller.currentState("hung"))
    }

    @Test
    fun ansiTextParserStripsEscapeCodesCleanly() {
        val raw = "\u001B[32mPASS\u001B[0m \u001B[1;36mDarkDesk\u001B[0m"
        assertEquals("PASS DarkDesk", AnsiTextParser.stripAnsi(raw))
    }
}
