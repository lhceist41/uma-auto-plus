package com.steve1316.uma_android_automation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.io.File

/**
 * A rotation run re-applies its slot only at run start, after the cold-start and between-run launches have already picked a scenario. A
 * live setting that drifted since the slot switch launched one scenario's career and built the slot's campaign for it, and the slot check
 * then compared two settings values that agreed. Scenario Select now picks the slot's scenario and re-applies the slot first.
 */
@DisplayName("Scenario a rotation launch picks")
class SlotLaunchScenarioTest {
    @Test
    fun `a live scenario that drifted from the slot launches the slot's scenario`() {
        assertEquals("Trackblazer", scenarioForSlotLaunch("URA Finale", "Trackblazer"))
        assertEquals("Grand Concert", scenarioForSlotLaunch("Unity Cup", "Grand Concert"))
        assertEquals("URA Finale", scenarioForSlotLaunch("", "URA Finale"))
    }

    @Test
    fun `a matching or unknown slot scenario keeps the live one`() {
        assertEquals("Unity Cup", scenarioForSlotLaunch("Unity Cup", "Unity Cup"))
        assertEquals("Unity Cup", scenarioForSlotLaunch("Unity Cup", ""))
    }

    @Test
    fun `two spellings of Grand Concert are the same scenario`() {
        assertEquals("Grand Concert", scenarioForSlotLaunch("Grand Concert", "Grand Live"))
    }

    @Test
    fun `Scenario Select picks through the slot check, for every launch path`() {
        val handler = navigator.substring(navigator.indexOf("private fun handleScenarioSelect(): TransitionResult {"))
        assertTrue(handler.startsWith("private fun handleScenarioSelect(): TransitionResult {\n        val target = scenarioToLaunch()"))
        assertEquals(1, Regex("LaunchScreenState.SCENARIO_SELECT -> handleScenarioSelect\\(\\)").findAll(navigator).count(), "the one place a launch picks the scenario")
    }

    @Test
    fun `the slot is re-applied before the pick, only in a rotation queue`() {
        val body = navigator.substring(navigator.indexOf("private fun scenarioToLaunch(): String {"), navigator.indexOf("private fun handleScenarioSelect(): TransitionResult {"))
        val gate = body.indexOf("$rotationQueueGate return live")
        val slot = body.indexOf("val slot = StartModule.liveRotationSlot()")
        val apply = body.indexOf("StartModule.applyRotationSnapshot(context, slot)")
        assertTrue(gate in 0 until slot, "a single run never applies a rotation slot")
        assertTrue(body.indexOf("if (slot < 0) return live") > slot)
        assertTrue(apply > body.indexOf("if (target == live) return live"), "re-applied only on a drift")
        assertTrue(body.indexOf("return target") > apply, "the rest of the launch reads the slot")
        assertTrue(campaign.contains("$rotationQueueGate return\n"), "the same gate as the career-start slot check")
    }

    @Test
    fun `the run start still re-applies the slot and the career-start check still compares it`() {
        assertTrue(startModule.contains("if (enableRunQueue && rotation.enabled) reapplyLiveRotationSlot(i)"))
        assertTrue(campaign.contains("if (rotationSlotScenarioMismatch(slotScenario, game.scenario)) stopOnSlotScenarioMismatch(slotIndex, slotScenario)"))
    }

    private val rotationQueueGate =
        "if (!SettingsHelper.getBooleanSetting(\"runQueue\", \"enableRunQueue\", true) || " +
            "!SettingsHelper.getBooleanSetting(\"runQueue\", \"enableTraineeRotation\", false))"
    private val main = "android/app/src/main/java/com/steve1316/uma_android_automation"
    private val navigator by lazy { source("$main/CareerLaunchNavigator.kt") }
    private val campaign by lazy { source("$main/bot/Campaign.kt") }
    private val startModule by lazy { source("$main/StartModule.kt") }

    private fun source(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(8) {
            if (File(dir, relative).isFile) return File(dir, relative).readText().replace("\r\n", "\n")
            dir = dir?.parentFile
        }
        throw AssertionError("$relative not found from the test working directory")
    }
}
