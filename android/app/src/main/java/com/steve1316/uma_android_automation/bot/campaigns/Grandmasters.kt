package com.steve1316.uma_android_automation.bot.campaigns

import com.steve1316.automation_library.data.SharedData
import com.steve1316.automation_library.utils.MessageLog
import com.steve1316.automation_library.utils.SettingsHelper
import com.steve1316.uma_android_automation.MainActivity
import com.steve1316.uma_android_automation.bot.Campaign
import com.steve1316.uma_android_automation.bot.DialogHandlerResult
import com.steve1316.uma_android_automation.bot.Game
import com.steve1316.uma_android_automation.bot.Racing
import com.steve1316.uma_android_automation.components.ButtonClose
import com.steve1316.uma_android_automation.components.ButtonNext
import com.steve1316.uma_android_automation.components.ButtonRace
import com.steve1316.uma_android_automation.components.ButtonTryAgain
import com.steve1316.uma_android_automation.components.DialogInterface
import com.steve1316.uma_android_automation.components.IconOneFreePerDayTooltip
import com.steve1316.uma_android_automation.utils.GrandmastersGeometry
import com.steve1316.uma_android_automation.utils.GrandmastersTryAgainAction
import com.steve1316.uma_android_automation.utils.ScreenBand
import com.steve1316.uma_android_automation.utils.SparkPixelSampler
import com.steve1316.uma_android_automation.utils.decideGrandmastersTryAgain
import com.steve1316.uma_android_automation.utils.gameY
import com.steve1316.uma_android_automation.utils.grandmastersSpecialRaceMainPresent

/**
 * Grandmasters scenario ("Grandmasters: Legacies Immortal"): extends the shared [Campaign] loop
 * with post-Late-Dec special races (GR, WBC, SWBC), the 5-turn Grandmasters phase and finale, and
 * alarm-clock-safe Try Again handling for non-fatal scenario races.
 */
class Grandmasters(game: Game) : Campaign(game) {
    override val capturesFinaleWins: Boolean = false

    /** True while driving a standalone post-Late-Dec special race (GR, WBC, or SWBC). */
    private var inSpecialRace: Boolean = false

    override fun checkCampaignSpecificConditions(): Boolean {
        val bitmap = game.imageUtils.getSourceBitmap()
        val sampler = SparkPixelSampler { x, y -> bitmap.getPixel(x, y) }
        if (grandmastersSpecialRaceMainPresent(sampler, bitmap.width, bitmap.height)) {
            return runSpecialRace(bitmap.width, bitmap.height)
        }
        return false
    }

    /**
     * Drives a standalone GR / WBC / SWBC special race day from its main screen through direct
     * Race Details (there is no Race List screen), paddock/race, results, and the post-race
     * Special Race Progress / GM tutorial screen.
     */
    private fun runSpecialRace(width: Int, height: Int): Boolean {
        MessageLog.i(TAG, "[GRANDMASTERS] Special race day (GR/WBC/SWBC) detected; entering race.")
        inSpecialRace = true
        try {
            val tapX = GrandmastersGeometry.SPECIAL_RACE_BUTTON_X * width / 1080.0
            val tapY = gameY(GrandmastersGeometry.SPECIAL_RACE_BUTTON_Y.toDouble(), ScreenBand.BOTTOM, width, height)
            game.tap(tapX, tapY)
            game.wait(1.5, skipWaitingForLoading = true)

            // Special races open Race Details directly (no Race List): confirm entry with the green Race button.
            var entered = false
            for (attempt in 1..4) {
                if (ButtonRace.click(game.imageUtils)) {
                    MessageLog.i(TAG, "[GRANDMASTERS] Confirmed special race entry from Race Details.")
                    entered = true
                    break
                }
                game.wait(1.0, skipWaitingForLoading = true)
            }
            if (!entered) {
                MessageLog.w(TAG, "[GRANDMASTERS] Special race Race Details confirmation did not appear; returning to main loop.")
                return true
            }

            game.waitForLoading()
            val completed = racing.runRaceWithRetries()
            if (completed) {
                racing.finalizeRaceResults(isExtra = false)
            }
            // Advance Special Race Progress (Next) or the Grandmasters tutorial overlay (Close) if shown right after.
            game.wait(1.5, skipWaitingForLoading = true)
            for (step in 1..4) {
                if (checkMainScreen() || checkTrainingEventScreen() || checkEndScreen()) break
                when {
                    ButtonNext.click(game.imageUtils) -> {
                        MessageLog.i(TAG, "[GRANDMASTERS] Advanced post-special-race progress screen (Next).")
                        game.wait(1.5, skipWaitingForLoading = true)
                    }
                    ButtonClose.click(game.imageUtils) -> {
                        MessageLog.i(TAG, "[GRANDMASTERS] Closed post-special-race overlay (Close).")
                        game.wait(1.5, skipWaitingForLoading = true)
                    }
                    else -> break
                }
            }
            return true
        } finally {
            inSpecialRace = false
        }
    }

    /**
     * Handles the auto-opening Try Again dialog on non-fatal Grandmasters races (GR, WBC, SWBC, and
     * the Grandmasters finale). Strictly follows the user's Alarm Clock / retry settings and never
     * spends an Alarm Clock without permission or aborts the career on Cancel.
     */
    override fun handleScenarioTryAgain(dialog: DialogInterface, args: Map<String, Any>): DialogHandlerResult? {
        val nonFatalRace = inSpecialRace || date.bIsFinaleSeason
        val freeRetryShown = IconOneFreePerDayTooltip.check(game.imageUtils)
        val action =
            decideGrandmastersTryAgain(
                isNonFatalScenarioRace = nonFatalRace,
                disableRaceRetries = racing.disableRaceRetries,
                enableFreeRaceRetry = racing.enableFreeRaceRetry,
                freeRetryShown = freeRetryShown,
                alarmClockPolicySkipped = racing.bAlarmClockPolicySkippedThisRace,
                retriesThisRace = racing.retriesThisRace,
                raceRetriesRemaining = racing.raceRetries,
                maxRetriesPerRace = racing.maxRetriesPerRace,
            )
        val policy = SettingsHelper.getStringSetting("racing", "alarmClockPolicy", "Never")
        when (action) {
            GrandmastersTryAgainAction.DEFER_TO_STANDARD -> return null
            GrandmastersTryAgainAction.USE_FREE_RETRY -> {
                MessageLog.i(TAG, "[GRANDMASTERS] Scenario race loss: using daily free race retry.")
                racing.raceRetries--
                racing.retriesThisRace++
                dialog.ok(game.imageUtils)
                game.wait(0.5)
                return DialogHandlerResult.Handled(dialog)
            }
            GrandmastersTryAgainAction.USE_ALARM_CLOCK -> {
                val raceLimit = Racing.raceRetryLimit(false, racing.retriesThisRace, racing.raceRetries, racing.maxRetriesPerRace)
                MessageLog.i(
                    TAG,
                    "[GRANDMASTERS] " +
                        Racing.raceRetryText(freeRetryShown, racing.retriesThisRace + 1, raceLimit, racing.raceRetries - 1, policy, racing.lastRaceGrade, false),
                )
                racing.raceRetries--
                racing.retriesThisRace++
                game.wait(0.5)
                ButtonTryAgain.click(game.imageUtils)
                game.wait(0.5)
                return DialogHandlerResult.Handled(dialog)
            }
            GrandmastersTryAgainAction.CANCEL_AND_CONTINUE -> {
                MessageLog.i(
                    TAG,
                    "[GRANDMASTERS] Scenario race Try Again declined per retry/Alarm Clock settings " +
                        "(disableRaceRetries=${racing.disableRaceRetries}, retriesThisRace=${racing.retriesThisRace}, " +
                        "raceRetries=${racing.raceRetries}, policy=$policy); tapping Cancel and continuing career.",
                )
                dialog.close(game.imageUtils)
                game.wait(0.5)
                return DialogHandlerResult.Handled(dialog)
            }
        }
    }

    companion object {
        private val TAG: String = "[${MainActivity.loggerTag}]Grandmasters"
    }
}
