package com.steve1316.uma_android_automation.bot.campaigns

import com.steve1316.uma_android_automation.bot.Training
import com.steve1316.uma_android_automation.types.StatName
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.io.File

@DisplayName("Trackblazer Good-Luck Charm energy suppression")
class TrackblazerCharmSuppressionTest {
    @Test
    fun `conserving Charm on a low-gain turn does not suppress energy items`() {
        assertFalse(
            isCharmPlannedThisTurn(
                usedCharmToday = false,
                day = 25,
                failureChance = 35,
                charmCount = 1,
                conserveTrainingEffectItems = true,
            ),
        )
    }

    @Test
    fun `eligible Charm in inventory suppresses energy items on high-failure turns`() {
        assertTrue(
            isCharmPlannedThisTurn(
                usedCharmToday = false,
                day = 13,
                failureChance = 20,
                charmCount = 1,
                conserveTrainingEffectItems = false,
            ),
        )
    }

    @Test
    fun `already queued Charm still suppresses energy items`() {
        assertTrue(
            isCharmPlannedThisTurn(
                usedCharmToday = true,
                day = 25,
                failureChance = 5,
                charmCount = 0,
                conserveTrainingEffectItems = true,
            ),
        )
    }

    @Test
    fun `pre-debut, low failure chance or empty Charm stock do not suppress energy items`() {
        assertFalse(isCharmPlannedThisTurn(usedCharmToday = false, day = 12, failureChance = 30, charmCount = 1, conserveTrainingEffectItems = false))
        assertFalse(isCharmPlannedThisTurn(usedCharmToday = false, day = 20, failureChance = 19, charmCount = 1, conserveTrainingEffectItems = false))
        assertFalse(isCharmPlannedThisTurn(usedCharmToday = false, day = 20, failureChance = 30, charmCount = 0, conserveTrainingEffectItems = false))
    }

    @Test
    fun `handleInlineUsage routes charmBeingUsedThisTurn through isCharmPlannedThisTurn`() {
        val source = source("android/app/src/main/java/com/steve1316/uma_android_automation/bot/campaigns/Trackblazer.kt")
        val start = source.indexOf("private fun handleInlineUsage(")
        assertTrue(start > 0)
        val end = source.indexOf("private fun shouldConserveTrainingEffectItems(", start)
        val body = source.substring(start, end)
        assertTrue(body.contains("isCharmPlannedThisTurn("))
        assertTrue(body.contains("conserveTrainingEffectItems = conserveTrainingEffectItems"))
    }

    @Test
    fun `uncharmed training over the failure limit requires revalidation`() {
        assertTrue(needsUncharmedRevalidation(StatName.SPEED, usedCharmToday = false, selectedExceedsFailureLimit = true))
        assertFalse(needsUncharmedRevalidation(StatName.SPEED, usedCharmToday = true, selectedExceedsFailureLimit = true))
        assertFalse(needsUncharmedRevalidation(StatName.SPEED, usedCharmToday = false, selectedExceedsFailureLimit = false))
        assertFalse(needsUncharmedRevalidation(null, usedCharmToday = false, selectedExceedsFailureLimit = true))
    }

    @Test
    fun `effectiveFailureChanceLimit applies risky threshold only when enabled and main gain meets floor`() {
        assertEquals(20, Training.effectiveFailureChanceLimit(mainStatGain = 35, maximumFailureChance = 20, enableRiskyTraining = false, riskyTrainingMinStatGain = 30, riskyTrainingMaxFailureChance = 35))
        assertEquals(20, Training.effectiveFailureChanceLimit(mainStatGain = 29, maximumFailureChance = 20, enableRiskyTraining = true, riskyTrainingMinStatGain = 30, riskyTrainingMaxFailureChance = 35))
        assertEquals(35, Training.effectiveFailureChanceLimit(mainStatGain = 30, maximumFailureChance = 20, enableRiskyTraining = true, riskyTrainingMinStatGain = 30, riskyTrainingMaxFailureChance = 35))
    }

    @Test
    fun `exceedsFailureThreshold keeps exact limit and flags limit plus one or unreadable failure chance`() {
        assertFalse(Training.exceedsFailureThreshold(failureChance = 20, mainStatGain = 25, maximumFailureChance = 20, enableRiskyTraining = false, riskyTrainingMinStatGain = 30, riskyTrainingMaxFailureChance = 35))
        assertTrue(Training.exceedsFailureThreshold(failureChance = 21, mainStatGain = 25, maximumFailureChance = 20, enableRiskyTraining = false, riskyTrainingMinStatGain = 30, riskyTrainingMaxFailureChance = 35))
        assertTrue(Training.exceedsFailureThreshold(failureChance = -1, mainStatGain = 25, maximumFailureChance = 20, enableRiskyTraining = false, riskyTrainingMinStatGain = 30, riskyTrainingMaxFailureChance = 35))
        // Risky training raises the bar only when main gain meets the floor.
        assertFalse(Training.exceedsFailureThreshold(failureChance = 35, mainStatGain = 30, maximumFailureChance = 20, enableRiskyTraining = true, riskyTrainingMinStatGain = 30, riskyTrainingMaxFailureChance = 35))
        assertTrue(Training.exceedsFailureThreshold(failureChance = 36, mainStatGain = 30, maximumFailureChance = 20, enableRiskyTraining = true, riskyTrainingMinStatGain = 30, riskyTrainingMaxFailureChance = 35))
        assertTrue(Training.exceedsFailureThreshold(failureChance = 21, mainStatGain = 29, maximumFailureChance = 20, enableRiskyTraining = true, riskyTrainingMinStatGain = 30, riskyTrainingMaxFailureChance = 35))
    }

    @Test
    fun `handleTrackblazerTraining revalidates before items when no charm is planned and reads failure chance from skipped trainings too`() {
        val source = source("android/app/src/main/java/com/steve1316/uma_android_automation/bot/campaigns/Trackblazer.kt")
        val revalidateStart = source.indexOf("private fun revalidateIfUncharmed(")
        assertTrue(revalidateStart > 0)
        val start = source.indexOf("private fun handleTrackblazerTraining(): Boolean {", revalidateStart)
        assertTrue(start > revalidateStart)
        val revalidateBody = source.substring(revalidateStart, start)
        assertTrue(revalidateBody.contains("if (!training.analysisCompleted)"), "early-aborted re-analysis must not return stale over-limit picks")
        assertTrue(revalidateBody.contains("private fun revalidateBeforeItemsIfNoCharmPlanned("))
        assertTrue(revalidateBody.contains("if (!charmPlanned)"))

        val end = source.indexOf("override fun onScheduledRacePrepScreen()", start)
        assertTrue(end > start)
        val body = source.substring(start, end)
        assertEquals(3, Regex("revalidateBeforeItemsIfNoCharmPlanned\\(").findAll(body).count(), "all 3 paths must revalidate before useItems when no charm is planned")
        assertEquals(3, Regex("revalidateIfUncharmed\\(").findAll(body).count(), "irregular, initial, and Reset Whistle paths must all keep post-useItems phantom-charm revalidation")
        assertTrue(body.contains("bHasCheckedIrregularTrainingThisTurn = true"), "irregular back-out must mark irregular training checked for this turn")
        assertTrue(body.contains("val hasCharmForWhistle ="), "Reset Whistle must recompute charm availability from currentInventory")
        assertFalse(body.contains("training.analyzeTrainings(mapOf(\"ignoreFailureChance\" to hasCharm))\n                        trainingSelected = training.recommendTraining(forceSelection = whistleForcesTraining)"))
        assertTrue(body.contains("whistleWasForced && !bUsedCharmToday") && body.contains("forcedFailBeforeItems >= 50"))

        // Whistle forced picks come from skippedTrainingMap, so Trackblazer must use failureChanceFor everywhere.
        assertFalse(source.contains("training.trainingMap[trainingSelected]?.failureChance"), "must read accepted and skipped trainings via failureChanceFor")
        assertTrue(source.contains("training.failureChanceFor(trainingSelected)"))

        val trainingSrc = source("android/app/src/main/java/com/steve1316/uma_android_automation/bot/Training.kt")
        assertTrue(trainingSrc.contains("(trainingMap[it] ?: skippedTrainingMap[it])?.failureChance"))
        assertTrue(trainingSrc.contains("val option = trainingMap[statName] ?: skippedTrainingMap[statName] ?: return false"))
    }

    private fun source(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val file = File(dir, relative)
            if (file.isFile) return file.readText().replace("\r\n", "\n")
            dir = dir.parentFile
        }
        error("source file not found: $relative")
    }
}
