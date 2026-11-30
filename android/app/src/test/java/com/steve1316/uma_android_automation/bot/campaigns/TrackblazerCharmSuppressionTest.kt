package com.steve1316.uma_android_automation.bot.campaigns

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
