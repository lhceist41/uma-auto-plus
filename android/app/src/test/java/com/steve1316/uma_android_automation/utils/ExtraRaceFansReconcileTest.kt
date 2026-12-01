package com.steve1316.uma_android_automation.utils

import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.io.File

@DisplayName("Extra race fans OCR reconciliation")
class ExtraRaceFansReconcileTest {
    private fun repoFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(8) {
            if (File(dir, relative).isFile) return File(dir, relative)
            dir = dir?.parentFile
        }
        throw AssertionError("$relative not found from test working directory")
    }

    @Test
    fun `resolves every observed stray leading-4 and trailing-digit value against turn catalogs`() {
        val racesJson = JSONObject(repoFile("src/data/races.json").readText())
        val fansByTurn = mutableMapOf<Int, MutableSet<Int>>()
        val keys = racesJson.keys()
        while (keys.hasNext()) {
            val race = racesJson.getJSONObject(keys.next())
            val turn = race.getInt("turnNumber")
            val fans = race.getInt("fans")
            fansByTurn.getOrPut(turn) { mutableSetOf() }.add(fans)
        }

        val observedToExpected =
            listOf(
                "433003" to 3300,
                "410002" to 1000,
                "431003" to 3100,
                "16002" to 1600,
                "10002" to 1000,
                "100001" to 10000,
                "416002" to 1600,
                "70002" to 7000,
                "467002" to 6700,
                "462002" to 6200,
                "455002" to 5500,
                "433002" to 3300,
                "431002" to 3100,
                "421002" to 2100,
                "21003" to 2100,
                "454002" to 5400,
                "420002" to 2000,
                "1000" to 1000,
            )

        for ((raw, expected) in observedToExpected) {
            val matchingTurns = fansByTurn.filterValues { expected in it }
            assertTrue(matchingTurns.isNotEmpty(), "races.json should contain turns with $expected fans")
            for ((turn, turnFans) in matchingTurns) {
                assertEquals(
                    expected,
                    reconcileExtraRaceFans(raw, turnFans),
                    "raw=$raw on turn $turn (turnFans=$turnFans)",
                )
            }
        }

        // 410000 maps to 1000 (lead 4 + trailing 0) or 10000 (lead 4); those two never share a turn in races.json.
        for ((turn, turnFans) in fansByTurn) {
            when {
                1000 in turnFans -> assertEquals(1000, reconcileExtraRaceFans("410000", turnFans), "turn $turn")
                10000 in turnFans -> assertEquals(10000, reconcileExtraRaceFans("410000", turnFans), "turn $turn")
            }
        }
    }

    @Test
    fun `exact match wins, fewest digit edits break cross-tier ties, and same-tier ties keep raw value`() {
        val derbyTurnFans = setOf(1900, 2000, 3800, 11000, 20000)
        assertEquals(20000, reconcileExtraRaceFans("20000", derbyTurnFans))
        assertEquals(2000, reconcileExtraRaceFans("+2,000 fans", derbyTurnFans))
        // Turn 34: Derby misread as "4200002" (2 edits -> 20,000) and a row misread as "420000" (1 edit -> 20,000, beats 2-edit 2,000).
        // Neither returns raw 420000, so the lower row cannot outscore the Derby.
        val derbyFans = reconcileExtraRaceFans("4200002", derbyTurnFans)
        val lowerRowFans = reconcileExtraRaceFans("420000", derbyTurnFans)
        assertEquals(20000, derbyFans)
        assertEquals(20000, lowerRowFans)
        assertTrue(derbyFans >= lowerRowFans)
        // Same-tier ambiguity (both 1-digit strips match: dropLast -> 4400, drop leading '4' -> 4000) stays raw.
        assertEquals(44000, reconcileExtraRaceFans("44000", setOf(4400, 4000)))
    }

    @Test
    fun `leading zero slices are rejected and empty or unknown inputs stay conservative`() {
        assertEquals(401000, reconcileExtraRaceFans("401000", setOf(1000)))
        assertEquals(467002, reconcileExtraRaceFans("467002", emptySet()))
        assertEquals(99999, reconcileExtraRaceFans("99999", setOf(3300, 6700)))
        assertEquals(-1, reconcileExtraRaceFans("", setOf(3300)))
        assertEquals(-1, reconcileExtraRaceFans("+fans", setOf(3300)))
        assertEquals(-1, reconcileExtraRaceFans("999999999999", setOf(3300)))
    }

    @Test
    fun `processStandardRacing refreshes date and passes current turn fan values to determineExtraRaceFans`() {
        val racing = repoFile("android/app/src/main/java/com/steve1316/uma_android_automation/bot/Racing.kt").readText().replace("\r\n", "\n")
        val fn = racing.substring(racing.indexOf("private fun processStandardRacing("))
        val fanValuesIdx = fn.indexOf("val currentTurnFanValues = turnFanValues(campaign.date.day)")
        val updateDateIdx = fn.lastIndexOf("campaign.updateDate(isOnMainScreen = false)", fanValuesIdx)
        assertTrue(updateDateIdx in 0 until fanValuesIdx, "date must refresh from race list before looking up turn fan values")
        assertTrue(fn.contains("turnFanValues = currentTurnFanValues"))
    }
}
