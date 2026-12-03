package com.steve1316.uma_android_automation.bot

import com.steve1316.uma_android_automation.types.GameDate
import com.steve1316.uma_android_automation.utils.FixturePng
import com.steve1316.uma_android_automation.utils.GrandmastersTryAgainAction
import com.steve1316.uma_android_automation.utils.SparkPixelSampler
import com.steve1316.uma_android_automation.utils.decideGrandmastersTryAgain
import com.steve1316.uma_android_automation.utils.grandmastersSpecialRaceMainPresent
import com.steve1316.uma_android_automation.utils.grandmastersThoseWhoRanBeforeCharmedRows
import com.steve1316.uma_android_automation.utils.grandmastersThoseWhoRanBeforeScreenPresent
import com.steve1316.uma_android_automation.utils.grandmastersViewResultsLocked
import com.steve1316.uma_android_automation.utils.selectThoseWhoRanBeforeOption
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@DisplayName("Grandmasters turn loop, special races, finale, and Try Again handling")
class GrandmastersTurnLoopTest {
    private fun loadFixture(dir: String, name: String): FixturePng {
        val stream =
            requireNotNull(javaClass.getResourceAsStream("/fixtures/$dir/$name.png")) {
                "missing fixture: /fixtures/$dir/$name.png"
            }
        return stream.use { FixturePng.read(it) }
    }

    private fun sampler(png: FixturePng): SparkPixelSampler = SparkPixelSampler { x, y -> png.getRGB(x, y) }

    @Nested
    @DisplayName("special race main screen probe (GR / WBC / SWBC)")
    inner class SpecialRaceMain {
        @Test
        fun `matches Growth Race, WBC, and SWBC special race day main screens`() {
            for (name in listOf("special_race_gr_main", "special_race_wbc_main", "special_race_swbc_main")) {
                val png = loadFixture("grandmasters", name)
                assertTrue(grandmastersSpecialRaceMainPresent(sampler(png), png.width, png.height), name)
            }
        }

        @Test
        fun `rejects normal main screens, GM finale race day, dialogs, and non-GM fixtures`() {
            for (name in listOf(
                "main_turn_predebut",
                "main_gm_phase_5turns",
                "main_gm_finale_race_day",
                "try_again_gm_dialog",
                "event_those_who_ran_before",
                "paddock_wbc_locked",
            )) {
                val png = loadFixture("grandmasters", name)
                assertFalse(grandmastersSpecialRaceMainPresent(sampler(png), png.width, png.height), name)
            }
            val quit = loadFixture("postcareer", "quit_game_dialog")
            assertFalse(grandmastersSpecialRaceMainPresent(sampler(quit), quit.width, quit.height))
        }
    }

    @Nested
    @DisplayName("paddock View Results lock probe")
    inner class ViewResultsLock {
        @Test
        fun `detects locked View Results on WBC, SWBC, and Grandmasters finale paddocks`() {
            for (name in listOf("paddock_wbc_locked", "paddock_swbc_locked", "paddock_gm_locked")) {
                val png = loadFixture("grandmasters", name)
                assertTrue(grandmastersViewResultsLocked(sampler(png), png.width, png.height), name)
            }
        }

        @Test
        fun `reports unlocked on Growth Race paddock and non-paddock screens`() {
            val gr = loadFixture("grandmasters", "paddock_gr_unlocked")
            assertFalse(grandmastersViewResultsLocked(sampler(gr), gr.width, gr.height))

            for (name in listOf("main_turn_predebut", "special_race_wbc_main", "try_again_gm_dialog")) {
                val png = loadFixture("grandmasters", name)
                assertFalse(grandmastersViewResultsLocked(sampler(png), png.width, png.height), name)
            }
        }
    }

    @Nested
    @DisplayName("5-turn GM phase calendar and Those Who Ran Before goddess choice")
    inner class FinaleAndGoddessChoice {
        @Test
        fun `maps GM Underway remaining turns 5 to 0 to turns 73 to 78 and leaves unreadable turns inexact`() {
            assertEquals(73, GameDate.parseGrandmastersFinaleDay(5))
            assertEquals(74, GameDate.parseGrandmastersFinaleDay(4))
            assertEquals(75, GameDate.parseGrandmastersFinaleDay(3))
            assertEquals(76, GameDate.parseGrandmastersFinaleDay(2))
            assertEquals(77, GameDate.parseGrandmastersFinaleDay(1))
            assertEquals(78, GameDate.parseGrandmastersFinaleDay(0))
            assertNull(GameDate.parseGrandmastersFinaleDay(-1))
            assertNull(GameDate.parseGrandmastersFinaleDay(6))

            val exact =
                GameDate.resolveFinalsDayRead(
                    dayString = "GM Underway",
                    scenario = GrandmastersScenario.KEY,
                    readTrackblazerText = { null },
                    readGoalText = { "" },
                    readTurnsRemaining = { 5 },
                )
            assertEquals(73, exact.day)
            assertTrue(exact.exact)

            val inexact =
                GameDate.resolveFinalsDayRead(
                    dayString = "GM Underway",
                    scenario = GrandmastersScenario.KEY,
                    readTrackblazerText = { null },
                    readGoalText = { "" },
                    readTurnsRemaining = { -1 },
                )
            assertEquals(73, inexact.day)
            assertFalse(inexact.exact)
        }

        @Test
        fun `recognizes Those Who Ran Before fixture and detects the Level 4+ charmed goddess row`() {
            val event = loadFixture("grandmasters", "event_those_who_ran_before")
            assertTrue(grandmastersThoseWhoRanBeforeScreenPresent(sampler(event), event.width, event.height))
            assertEquals(setOf(0), grandmastersThoseWhoRanBeforeCharmedRows(sampler(event), event.width, event.height))

            val main = loadFixture("grandmasters", "main_gm_phase_5turns")
            assertFalse(grandmastersThoseWhoRanBeforeScreenPresent(sampler(main), main.width, main.height))
        }

        @Test
        fun `selects charmed goddess in priority Red then Yellow then Blue, defaulting to Red when none charmed`() {
            assertEquals(1, selectThoseWhoRanBeforeOption(setOf(0, 1, 2)))
            assertEquals(1, selectThoseWhoRanBeforeOption(setOf(0, 1)))
            assertEquals(2, selectThoseWhoRanBeforeOption(setOf(0, 2)))
            assertEquals(0, selectThoseWhoRanBeforeOption(setOf(0)))
            assertEquals(1, selectThoseWhoRanBeforeOption(emptySet()))
        }
    }

    @Nested
    @DisplayName("Try Again Alarm Clock safety for non-fatal Grandmasters races")
    inner class TryAgainPolicy {
        @Test
        fun `never spends an Alarm Clock when retries are disabled and cancels cleanly`() {
            assertEquals(
                GrandmastersTryAgainAction.CANCEL_AND_CONTINUE,
                decideGrandmastersTryAgain(
                    isNonFatalScenarioRace = true,
                    disableRaceRetries = true,
                    enableFreeRaceRetry = false,
                    freeRetryShown = true,
                    alarmClockPolicySkipped = false,
                    retriesThisRace = 0,
                    raceRetriesRemaining = 3,
                    maxRetriesPerRace = 2,
                ),
            )
            assertEquals(
                GrandmastersTryAgainAction.CANCEL_AND_CONTINUE,
                decideGrandmastersTryAgain(
                    isNonFatalScenarioRace = true,
                    disableRaceRetries = true,
                    enableFreeRaceRetry = true,
                    freeRetryShown = false,
                    alarmClockPolicySkipped = false,
                    retriesThisRace = 0,
                    raceRetriesRemaining = 3,
                    maxRetriesPerRace = 2,
                ),
            )
        }

        @Test
        fun `uses daily free retry only when both enabled and shown`() {
            assertEquals(
                GrandmastersTryAgainAction.USE_FREE_RETRY,
                decideGrandmastersTryAgain(
                    isNonFatalScenarioRace = true,
                    disableRaceRetries = true,
                    enableFreeRaceRetry = true,
                    freeRetryShown = true,
                    alarmClockPolicySkipped = false,
                    retriesThisRace = 0,
                    raceRetriesRemaining = 3,
                    maxRetriesPerRace = 2,
                ),
            )
        }

        @Test
        fun `spends Alarm Clock only within retry budget and cancels when exhausted or declined by policy`() {
            assertEquals(
                GrandmastersTryAgainAction.USE_ALARM_CLOCK,
                decideGrandmastersTryAgain(
                    isNonFatalScenarioRace = true,
                    disableRaceRetries = false,
                    enableFreeRaceRetry = false,
                    freeRetryShown = false,
                    alarmClockPolicySkipped = false,
                    retriesThisRace = 0,
                    raceRetriesRemaining = 2,
                    maxRetriesPerRace = 1,
                ),
            )
            assertEquals(
                GrandmastersTryAgainAction.CANCEL_AND_CONTINUE,
                decideGrandmastersTryAgain(
                    isNonFatalScenarioRace = true,
                    disableRaceRetries = false,
                    enableFreeRaceRetry = false,
                    freeRetryShown = false,
                    alarmClockPolicySkipped = false,
                    retriesThisRace = 1,
                    raceRetriesRemaining = 2,
                    maxRetriesPerRace = 1,
                ),
            )
            assertEquals(
                GrandmastersTryAgainAction.CANCEL_AND_CONTINUE,
                decideGrandmastersTryAgain(
                    isNonFatalScenarioRace = true,
                    disableRaceRetries = false,
                    enableFreeRaceRetry = false,
                    freeRetryShown = false,
                    alarmClockPolicySkipped = true,
                    retriesThisRace = 0,
                    raceRetriesRemaining = 2,
                    maxRetriesPerRace = 2,
                ),
            )
        }

        @Test
        fun `defers normal career goal races to standard Campaign handling`() {
            assertEquals(
                GrandmastersTryAgainAction.DEFER_TO_STANDARD,
                decideGrandmastersTryAgain(
                    isNonFatalScenarioRace = false,
                    disableRaceRetries = true,
                    enableFreeRaceRetry = false,
                    freeRetryShown = false,
                    alarmClockPolicySkipped = false,
                    retriesThisRace = 0,
                    raceRetriesRemaining = 0,
                    maxRetriesPerRace = 1,
                ),
            )
        }
    }
}
