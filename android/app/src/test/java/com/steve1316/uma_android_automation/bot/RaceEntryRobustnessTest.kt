package com.steve1316.uma_android_automation.bot

import com.steve1316.uma_android_automation.utils.FixturePng
import com.steve1316.uma_android_automation.utils.SparkPixelSampler
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Mandatory-race navigation robustness (selective upstream v5.8.6 port).
 *
 * Two runtime races were still open in this fork:
 *  - the race-day button tap can be swallowed by the turn's intro animation, so the mandatory flow ran
 *    against the main screen (no prediction OCR, no race list) instead of the race list; and
 *  - the skip lock was judged on a bitmap captured before the strategy dialog, so a mid-transition fade
 *    darkened every button and a genuinely skippable race was run manually (a full live playback).
 *
 * These decisions live inside device-coupled tap/screen code that cannot be unit-exercised without an
 * emulator, so the ported structure is pinned with source guards: a bounded re-tap gated on the factual
 * race-list-open signal, and a fresh-frame re-check of the skip lock. Nothing here alters race selection,
 * strategy, mandatory intent, or the entered-race telemetry boundary.
 */
@DisplayName("Mandatory-race navigation robustness")
class RaceEntryRobustnessTest {
    private val racing by lazy { sourceFile("bot/Racing.kt").readText().replace("\r\n", "\n") }

    /** Body of a method from its signature to the start of the next declaration, so nested blocks are included. */
    private fun methodBody(signature: String, nextSignature: String): String {
        val start = racing.indexOf(signature)
        require(start >= 0) { "missing $signature" }
        val end = racing.indexOf(nextSignature, start + signature.length)
        require(end > start) { "missing $nextSignature after $signature" }
        return racing.substring(start, end)
    }

    @Nested
    @DisplayName("race-day entry retry")
    inner class RaceDayEntryRetry {
        @Test
        fun `the race-day tap is factored into a shared helper that taps below the un-clickable ribbon`() {
            val helper = methodBody("private fun tapRaceDayButton(ribbonLocation: Point? = null) {", "private fun handleMandatoryRace(")
            assertTrue(
                helper.contains("game.tap(loc.x, loc.y + 100, IconRaceDayRibbon.template.path, ignoreWaiting = true)"),
                "the helper taps 100px below the race-day ribbon",
            )
        }

        @Test
        fun `the helper reuses an already-found ribbon location before searching again`() {
            val helper = methodBody("private fun tapRaceDayButton(ribbonLocation: Point? = null) {", "private fun handleMandatoryRace(")
            assertTrue(
                helper.contains("ribbonLocation ?: IconRaceDayRibbon.find(game.imageUtils).first ?: return"),
                "a supplied ribbon location is used as-is; the search (and an early return when absent) is the fallback",
            )
        }

        @Test
        fun `handleRaceEvents enters mandatory racing through the shared helper (no duplicated tap site)`() {
            val handler = methodBody("fun handleRaceEvents(", "fun handleStandaloneRace(")
            assertTrue(handler.contains("tapRaceDayButton(loc)"), "the caller taps via the helper, passing its pre-found ribbon location")
        }

        @Test
        fun `the mandatory handler re-taps only until the race list factually opens`() {
            val handler = mandatoryBody()
            assertTrue(handler.contains("for (attempt in 1..3) {"), "the retry is bounded to three attempts")
            assertTrue(
                handler.contains("if (ButtonRaceListFullStats.check(game.imageUtils, tries = 10)) break"),
                "the loop breaks on the strongest race-list-open signal already used elsewhere in this file",
            )
            assertTrue(handler.contains("tapRaceDayButton()"), "it re-taps through the shared helper, not raw coordinates")
        }

        @Test
        fun `the open check precedes the re-tap so a successful first tap never taps twice`() {
            val handler = mandatoryBody()
            val loopStart = handler.indexOf("for (attempt in 1..3) {")
            val open = handler.indexOf("ButtonRaceListFullStats.check(game.imageUtils, tries = 10)", loopStart)
            val retap = handler.indexOf("tapRaceDayButton()", loopStart)
            assertTrue(open in loopStart until retap, "each iteration verifies the list is open before tapping again (no blind tap spam)")
        }

        @Test
        fun `the entry retry runs before any race-list read (prediction OCR, confirmation)`() {
            val handler = mandatoryBody()
            val loop = handler.indexOf("for (attempt in 1..3) {")
            val ocr = handler.indexOf("findPredictionAnchors")
            val confirm = handler.indexOf("ButtonRace.click(game.imageUtils, tries = 3)")
            assertTrue(loop in 0 until ocr, "the list is confirmed open before the mandatory-race name OCR")
            assertTrue(loop in 0 until confirm, "the list is confirmed open before the Race-button confirmation")
        }

        @Test
        fun `no unbounded entry loop was introduced`() {
            val handler = mandatoryBody()
            assertFalse(handler.contains("while (true)"), "the re-tap is a bounded for-loop, never a spin loop")
        }
    }

    @Nested
    @DisplayName("skip-lock freshness")
    inner class SkipLockFreshness {
        @Test
        fun `isSkipLocked returns other reads immediately and only re-checks a locked read on a fresh frame`() {
            val helper = methodBody("private fun isSkipLocked(sourceBitmap: Bitmap): Boolean? {", "Executes the race with retry logic")
            assertTrue(helper.contains("ButtonViewResults.checkDisabled(game.imageUtils, sourceBitmap)"), "the first read is made against the supplied frame")
            assertTrue(helper.contains("if (bIsLocked != true) {"), "only a locked (true) read is re-checked; false and null return straight through")
            assertTrue(helper.contains("return bIsLocked"), "a non-locked read is returned as-is")
            val settle = helper.indexOf("game.wait(game.dialogWaitDelay, skipWaitingForLoading = true)")
            val fresh = helper.indexOf("return ButtonViewResults.checkDisabled(game.imageUtils)")
            assertTrue(settle in 0 until fresh, "the re-check settles, then reads a fresh capture (no sourceBitmap)")
        }

        @Test
        fun `the race-prep bitmap is refreshed after the strategy dialog, gated on the dialog actually opening`() {
            val loop = methodBody("fun runRaceWithRetries(", "private fun tapRaceDayButton(")
            assertTrue(loop.contains("var bitmap: Bitmap = game.imageUtils.getSourceBitmap()"), "the frame is recapturable")
            val strategy = loop.indexOf("bDidSelectRaceStrategy = selectRaceStrategy()")
            val gate = loop.indexOf("if (bHasSetTemporaryRunningStyle) {", strategy)
            val recapture = loop.indexOf("bitmap = game.imageUtils.getSourceBitmap()", strategy)
            assertTrue(strategy >= 0)
            assertTrue(gate in strategy until recapture, "the recapture is guarded by the flag that is set only when the dialog changed a running style")
            assertTrue(recapture in gate until (gate + 200), "the guarded branch settles and re-captures the frame")
        }

        @Test
        fun `the skip decision consults isSkipLocked instead of the stale one-shot check`() {
            val loop = methodBody("fun runRaceWithRetries(", "private fun tapRaceDayButton(")
            assertTrue(loop.contains("when (isSkipLocked(bitmap)) {"), "the lock is judged through the fresh-frame helper")
            assertFalse(
                loop.contains("when (ButtonViewResults.checkDisabled(game.imageUtils, bitmap)) {"),
                "the pre-fix stale one-shot check is gone",
            )
        }

        @Test
        fun `the locked branch runs the race manually on a fresh frame`() {
            val loop = methodBody("fun runRaceWithRetries(", "private fun tapRaceDayButton(")
            val locked = loop.indexOf("when (isSkipLocked(bitmap)) {")
            val trueBranch = loop.indexOf("true -> {", locked)
            val manual = loop.indexOf("if (ButtonRaceManual.click(game.imageUtils)) {", trueBranch)
            assertTrue(manual in trueBranch until (trueBranch + 120), "the manual-race click no longer reuses the pre-check bitmap")
        }
    }

    @Nested
    @DisplayName("intent + telemetry preservation")
    inner class Preservation {
        @Test
        fun `the mandatory confirmation still uses the Race button (already-present upstream behavior, unchanged)`() {
            val handler = mandatoryBody()
            assertEquals(
                2,
                Regex("ButtonRace\\.click\\(game\\.imageUtils, tries = 3\\)").findAll(handler).count(),
                "the two-tap Race-button confirmation on the race-list path is preserved",
            )
        }

        @Test
        fun `entered-race telemetry still records only at the successful-completion boundary`() {
            val handler = mandatoryBody()
            val succeeded = handler.indexOf("val succeeded = raceCompleted && resultsFinalized")
            val record = handler.indexOf("campaign.recordEnteredRace(enteredRaceFact")
            assertTrue(succeeded >= 0)
            assertTrue(record > succeeded, "the completed-race record still fires after the success determination")
            val loop = handler.indexOf("for (attempt in 1..3) {")
            val recordFromLoop = handler.indexOf("recordEnteredRace", loop)
            assertTrue(recordFromLoop >= record, "the entry retry records no telemetry of its own")
        }

        @Test
        fun `no scenario-aware raceDayButton dependency was pulled in from upstream`() {
            assertFalse(
                racing.contains("campaign.raceDayButton"),
                "the scenario-aware race-day component (Campaign accessor) is deliberately not ported; this fork taps the ribbon offset",
            )
        }

        @Test
        fun `the skip policy semantics are unchanged (manual when locked, skip when unlocked)`() {
            val loop = methodBody("fun runRaceWithRetries(", "private fun tapRaceDayButton(")
            assertTrue(loop.contains("[RACE] Skip is locked. Running race manually."), "locked still runs manually")
            assertTrue(loop.contains("[RACE] Clicked ViewResults button to skip race."), "unlocked still skips")
        }
    }

    @Nested
    @DisplayName("skip-locked race stall detector")
    inner class SkipLockedStall {
        @Test
        fun `restarts at most once when a skip-locked race stalls on a still scene and never on a playing race even with Photo visible`() {
            val tracker = Racing.SkipLockedRaceStallTracker()
            tracker.onRaceStart(nowMs = 1_000L, restartAlreadyUsedForRace = false)
            tracker.onSkipLockedDetected(nowMs = 2_000L)
            tracker.onSkipPressed(nowMs = 5_000L)

            // Before 15s: no Photo probe, no restart.
            assertFalse(tracker.shouldProbePhoto(nowMs = 19_000L))
            assertFalse(tracker.shouldRestartNow(nowMs = 19_000L))

            // At 20s: Photo probe activates; Photo alone WITHOUT a still scene must NOT restart
            // even past 30s (covers normal long 3000m-3200m first-time races where tapping reveals Photo).
            assertTrue(tracker.shouldProbePhoto(nowMs = 20_000L))
            assertTrue(Racing.isRacePhotoOverlayText("Photo"))
            assertTrue(Racing.isRacePhotoOverlayText("  PHOTO  "))
            assertFalse(Racing.isRacePhotoOverlayText("Camera 1  Off"))
            tracker.onPhotoVisible()
            tracker.recordNoControlFrame(IntArray(16) { 20 }, nowMs = 20_000L)
            tracker.recordNoControlFrame(IntArray(16) { 75 }, nowMs = 25_000L)
            tracker.recordNoControlFrame(IntArray(16) { 130 }, nowMs = 30_000L)
            tracker.recordNoControlFrame(IntArray(16) { 190 }, nowMs = 35_000L)
            assertFalse(tracker.shouldRestartNow(nowMs = 35_000L), "moving race with Photo visible must never restart")
            tracker.recordNoControlFrame(IntArray(16) { 40 }, nowMs = 60_000L)
            assertFalse(tracker.shouldRestartNow(nowMs = 60_000L), "still playing at 60s with Photo visible must never restart")

            // Once the frame freezes on a still scene across the stillness window (>=3 captures, >=8s),
            // restart triggers once and stays capped.
            val frozenGrid = IntArray(16) { 12 }
            tracker.recordNoControlFrame(frozenGrid, nowMs = 65_000L)
            tracker.recordNoControlFrame(frozenGrid, nowMs = 69_000L)
            assertFalse(tracker.shouldRestartNow(nowMs = 72_999L), "must wait for full stillness window")
            tracker.recordNoControlFrame(frozenGrid, nowMs = 73_000L)
            assertTrue(tracker.shouldRestartNow(nowMs = 73_000L), "frozen scene past 30s must trigger restart")
            tracker.markRestartTriggered()
            assertFalse(tracker.shouldRestartNow(nowMs = 90_000L), "must restart at most once per race")

            // On a resumed attempt of the same race where a restart was already used, never triggers again.
            tracker.onRaceStart(nowMs = 100_000L, restartAlreadyUsedForRace = true)
            tracker.onSkipLockedDetected(nowMs = 101_000L)
            tracker.onSkipPressed(nowMs = 102_000L)
            tracker.onPhotoVisible()
            tracker.recordNoControlFrame(frozenGrid, nowMs = 110_000L)
            tracker.recordNoControlFrame(frozenGrid, nowMs = 115_000L)
            tracker.recordNoControlFrame(frozenGrid, nowMs = 120_000L)
            assertFalse(tracker.shouldRestartNow(nowMs = 200_000L))
        }

        @Test
        fun `never restarts a normal first-time race with a long intro or moving live race`() {
            val stillGrid = IntArray(16) { 30 }

            // Negative control 1: long intro before Skip ever appears (skipPresses == 0), even if still.
            val intro = Racing.SkipLockedRaceStallTracker()
            intro.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            intro.onSkipLockedDetected(nowMs = 1_000L)
            intro.onPhotoVisible()
            intro.recordNoControlFrame(stillGrid, nowMs = 10_000L)
            intro.recordNoControlFrame(stillGrid, nowMs = 15_000L)
            intro.recordNoControlFrame(stillGrid, nowMs = 20_000L)
            assertFalse(intro.shouldRestartNow(nowMs = 120_000L), "long intro before Skip must never trigger stall restart")

            // Negative control 2: moving live race after 1 Skip (with or without Photo).
            val live = Racing.SkipLockedRaceStallTracker()
            live.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            live.onSkipLockedDetected(nowMs = 1_000L)
            live.onSkipPressed(nowMs = 3_000L)
            live.onPhotoVisible()
            live.recordNoControlFrame(IntArray(16) { 20 }, nowMs = 10_000L)
            live.recordNoControlFrame(IntArray(16) { 80 }, nowMs = 20_000L)
            live.recordNoControlFrame(IntArray(16) { 140 }, nowMs = 35_000L)
            live.recordNoControlFrame(IntArray(16) { 200 }, nowMs = 50_000L)
            assertFalse(live.shouldRestartNow(nowMs = 55_000L), "moving live race must never trigger stall restart")

            // Negative control 3: unlocked race (skipLocked == false, single Skip).
            val unlocked = Racing.SkipLockedRaceStallTracker()
            unlocked.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            unlocked.onSkipPressed(nowMs = 2_000L)
            unlocked.onPhotoVisible()
            unlocked.recordNoControlFrame(stillGrid, nowMs = 10_000L)
            unlocked.recordNoControlFrame(stillGrid, nowMs = 15_000L)
            unlocked.recordNoControlFrame(stillGrid, nowMs = 20_000L)
            assertFalse(unlocked.shouldRestartNow(nowMs = 60_000L), "unlocked race must never trigger skip-locked stall restart")

            // Negative control 4: own-UI hold pauses both the stall clock and stillness window.
            val held = Racing.SkipLockedRaceStallTracker()
            held.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            held.onSkipLockedDetected(nowMs = 1_000L)
            held.onSkipPressed(nowMs = 5_000L)
            held.onPhotoVisible()
            held.recordNoControlFrame(stillGrid, nowMs = 10_000L)
            held.recordNoControlFrame(stillGrid, nowMs = 15_000L)
            held.recordNoControlFrame(stillGrid, nowMs = 20_000L)
            held.onOwnUiHold(25_000L)
            assertFalse(held.shouldRestartNow(nowMs = 40_000L), "time held for own UI must not count toward stall window")
            assertTrue(held.shouldRestartNow(nowMs = 60_000L))
        }

        @Test
        fun `runRaceWithRetries wires the stall tracker to closing reopenGame attempt 2`() {
            val loop = methodBody("fun runRaceWithRetries(", "private fun tapRaceDayButton(")
            assertTrue(loop.contains("stallTracker.onSkipLockedDetected("))
            assertTrue(loop.contains("stallTracker.onSkipPressed("))
            assertTrue(loop.contains("stallTracker.isEligibleForStallProbe()"))
            assertTrue(loop.contains("stallTracker.shouldRestartNow("))
            assertTrue(loop.contains("game.reopenGame(attempt = 2)"))
            assertTrue(loop.contains("isLetterboxedRaceScene("))
            assertTrue(loop.contains("raceFallbackTapPoint(isLetterboxed = true"))
            // Per-turn stall-restart budget is wired to companion StallRestartTurnBudget with persistence,
            // cleared on newly launched / completed careers, turn advances, and race results (ButtonNext).
            assertTrue(loop.contains("stallRestartTurnBudget.hasRestartedThisTurn("))
            assertTrue(loop.contains("persistedRaw = persistedStallRaw"))
            assertTrue(loop.contains("val stallRecord = stallRestartTurnBudget.recordRestart(currentQueueRun, game.scenario, restartTurnObserved, nowMs)"))
            assertTrue(loop.contains("StartModule.setQueueStateValue(game.myContext, STALL_RESTART_STATE_KEY, encodeStallRestartRecord(stallRecord))"))
            val nextBranch = loop.substringAfter("ButtonNext.check(game.imageUtils, sourceBitmap = bitmap) -> {").substringBefore("return true")
            assertTrue(
                nextBranch.contains("clearStallRestartBudgetAfterCompletedRace(game.myContext, currentQueueRun, game.scenario, currentTurnObserved)"),
                "ButtonNext must clear the stall-restart budget once a race reaches its results screen",
            )

            val campaignSrc = sourceFile("bot/Campaign.kt").readText().replace("\r\n", "\n")
            val campaignInit = campaignSrc.substringAfter("init {").substringBefore("/**")
            assertTrue(campaignInit.contains("if (game.careerLaunched)"), "Campaign.init must reset stall budget only on freshly launched careers")
            assertTrue(campaignInit.contains("Racing.resetStallRestartBudget(game.myContext)"))
            assertTrue(campaignSrc.contains("Racing.exactObservedTurnForStallBudget(date.dayObserved, date.lastUpdateDayExact, date.day)"))
            assertTrue(campaignSrc.contains("Racing.clearStallRestartBudgetIfTurnAdvanced(game.myContext, exactTurn)"))
            assertTrue(racing.contains("clearStallRestartBudgetAfterCompletedRace(game.myContext, currentQueueRun, game.scenario, currentTurnObserved)"))

            // Inexact turn reads (such as Grandmasters default day 73 on unreadable remaining turns) count as null.
            assertEquals(74, Racing.exactObservedTurnForStallBudget(dayObserved = true, lastUpdateDayExact = true, day = 74))
            assertNull(Racing.exactObservedTurnForStallBudget(dayObserved = true, lastUpdateDayExact = false, day = 73))
            assertNull(Racing.exactObservedTurnForStallBudget(dayObserved = false, lastUpdateDayExact = true, day = 73))

            // Companion budget enforces once per race attempt across Racing rebuilds, same-run retries,
            // and process death, while clearing on race results, turn advances, or a newly launched career.
            val t0 = 1_000_000L
            val budget = Racing.Companion.StallRestartTurnBudget()
            assertFalse(budget.hasRestartedThisTurn(queueRun = 2, scenario = "Grandmasters", turnObserved = 48, nowMs = t0))
            val rec = budget.recordRestart(queueRun = 2, scenario = "Grandmasters", turnObserved = 48, nowMs = t0)
            assertTrue(budget.hasRestartedThisTurn(queueRun = 2, scenario = "Grandmasters", turnObserved = 48, nowMs = t0 + 1_000L), "same run and turn stays capped")
            assertFalse(budget.hasRestartedThisTurn(queueRun = 2, scenario = "Grandmasters", turnObserved = 72, nowMs = t0 + 1_000L), "later turn gets its own budget")
            assertFalse(budget.hasRestartedThisTurn(queueRun = 3, scenario = "Grandmasters", turnObserved = 48, nowMs = t0 + 1_000L), "later queue run gets its own budget")
            assertFalse(budget.hasRestartedThisTurn(queueRun = 2, scenario = "Grand Concert", turnObserved = 48, nowMs = t0 + 1_000L), "different scenario gets its own budget")

            // Process death: fresh budget instance restores the persisted marker and caps the resumed race
            // even when date.dayObserved is false (turnObserved == null on direct race-screen resume).
            val encoded = Racing.encodeStallRestartRecord(rec)
            val afterProcessDeath = Racing.Companion.StallRestartTurnBudget()
            assertTrue(
                afterProcessDeath.hasRestartedThisTurn(queueRun = 2, scenario = "Grandmasters", turnObserved = 48, persistedRaw = encoded, nowMs = t0 + 30_000L),
                "persisted stall restart must cap same run and turn after process death",
            )
            assertTrue(
                afterProcessDeath.hasRestartedThisTurn(queueRun = 2, scenario = "Grandmasters", turnObserved = null, persistedRaw = encoded, nowMs = t0 + 30_000L),
                "persisted stall restart must also cap direct race-screen resume before date banner OCR",
            )
            // Inexact main-screen read (mapped to null) must NOT prematurely clear an exact turn-48 cap.
            assertEquals(
                Racing.Companion.StallRestartTurnBudget.TurnAdvanceAction.UNCHANGED,
                afterProcessDeath.reconcileMainScreenTurn(null, persistedRaw = encoded, nowMs = t0 + 32_000L).first,
            )
            assertTrue(afterProcessDeath.hasRestartedThisTurn(queueRun = 2, scenario = "Grandmasters", turnObserved = 48, persistedRaw = encoded, nowMs = t0 + 33_000L))
            // Expired persisted record (>24h) must not block a fresh session.
            val expiredBudget = Racing.Companion.StallRestartTurnBudget()
            assertFalse(
                expiredBudget.hasRestartedThisTurn(
                    queueRun = 2,
                    scenario = "Grandmasters",
                    turnObserved = 48,
                    persistedRaw = encoded,
                    nowMs = t0 + Racing.STALL_RESTART_MAX_AGE_MS + 1L,
                ),
            )

            // Advancing to a later main-screen turn clears the earlier turn's persisted marker.
            assertFalse(afterProcessDeath.clearIfTurnAdvanced(48, persistedRaw = encoded, nowMs = t0 + 35_000L))
            assertTrue(afterProcessDeath.clearIfTurnAdvanced(49, persistedRaw = encoded, nowMs = t0 + 35_000L))
            assertFalse(afterProcessDeath.hasRestartedThisTurn(queueRun = 2, scenario = "Grandmasters", turnObserved = 48, nowMs = t0 + 36_000L))

            // Null-turn stall record (recorded before any exact date read) binds to the first observed
            // exact main-screen turn so the same race stays capped and the next turn clears it.
            val nullTurnBudget = Racing.Companion.StallRestartTurnBudget()
            val nullTurnRec = nullTurnBudget.recordRestart(queueRun = 1, scenario = "Grandmasters", turnObserved = null, nowMs = t0)
            val nullTurnEncoded = Racing.encodeStallRestartRecord(nullTurnRec)
            val resumedNullTurn = Racing.Companion.StallRestartTurnBudget()
            assertTrue(resumedNullTurn.hasRestartedThisTurn(queueRun = 1, scenario = "Grandmasters", turnObserved = null, persistedRaw = nullTurnEncoded, nowMs = t0 + 20_000L))
            // Inexact turn (null) leaves it unbound.
            assertEquals(
                Racing.Companion.StallRestartTurnBudget.TurnAdvanceAction.UNCHANGED,
                resumedNullTurn.reconcileMainScreenTurn(null, persistedRaw = nullTurnEncoded, nowMs = t0 + 22_000L).first,
            )
            // First exact main-screen turn (74) binds it rather than leaving turn == null stuck forever.
            val (bindAction, boundRecord) = resumedNullTurn.reconcileMainScreenTurn(74, persistedRaw = nullTurnEncoded, nowMs = t0 + 25_000L)
            assertEquals(Racing.Companion.StallRestartTurnBudget.TurnAdvanceAction.BOUND, bindAction)
            assertEquals(74, boundRecord?.turn)
            // Same turn 74 stays capped; advancing to turn 75 clears it cleanly.
            assertTrue(resumedNullTurn.hasRestartedThisTurn(queueRun = 1, scenario = "Grandmasters", turnObserved = 74, nowMs = t0 + 26_000L))
            assertTrue(resumedNullTurn.clearIfTurnAdvanced(75, nowMs = t0 + 30_000L))
            assertFalse(resumedNullTurn.hasRestartedThisTurn(queueRun = 1, scenario = "Grandmasters", turnObserved = 75, nowMs = t0 + 31_000L))

            // Restart landing straight on a race screen (turnObserved == null): stays capped for that
            // race, then advances once the race finishes cleanly so a subsequent race before any main
            // screen is not blocked.
            val directRaceResume = Racing.Companion.StallRestartTurnBudget()
            assertTrue(directRaceResume.hasRestartedThisTurn(queueRun = 2, scenario = "Grandmasters", turnObserved = null, persistedRaw = encoded, nowMs = t0 + 30_000L))
            assertTrue(directRaceResume.clearIfRaceCompleted(queueRun = 2, scenario = "Grandmasters", turnObserved = null, persistedRaw = encoded, nowMs = t0 + 60_000L))
            assertFalse(
                directRaceResume.hasRestartedThisTurn(queueRun = 2, scenario = "Grandmasters", turnObserved = null, nowMs = t0 + 61_000L),
                "completing the resumed race must clear the prior stall-restart cap even before a main screen is seen",
            )

            // Next single run (queueRun = null) or next queue run 1 in the same process gets a fresh budget after reset().
            val singleRunBudget = Racing.Companion.StallRestartTurnBudget()
            singleRunBudget.recordRestart(queueRun = null, scenario = "Grandmasters", turnObserved = 78, nowMs = t0)
            assertTrue(singleRunBudget.hasRestartedThisTurn(queueRun = null, scenario = "Grandmasters", turnObserved = 78, nowMs = t0 + 1_000L))
            singleRunBudget.reset()
            assertFalse(
                singleRunBudget.hasRestartedThisTurn(queueRun = null, scenario = "Grandmasters", turnObserved = 78, nowMs = t0 + 2_000L),
                "next launched single run must not inherit the previous career's turn-78 stall-restart cap",
            )
        }

        @Test
        fun `210s budget expiry polls fresh static venue frames, guards finished races, and pins restart persistence`() {
            val base = IntArray(576) { 100 }
            val shimmerA = base.copyOf().also { it[400] = 160; it[401] = 165 } // 2 cells shimmering around y ~ 1333
            val shimmerB = base.copyOf().also { it[400] = 100; it[401] = 155 }
            val playingA = base.copyOf().also { for (i in 0 until 40) it[i * 10] = 200 }
            val playingB = base.copyOf().also { for (i in 0 until 40) it[i * 10 + 1] = 210 }

            assertFalse(framesStill(base, shimmerA), "strict 30s stillness rejects 2-cell shimmer")
            assertTrue(framesMostlyStatic(base, shimmerA, Racing.VENUE_CAMERA_MAX_CHANGED_CELLS))
            assertFalse(framesMostlyStatic(base, playingA, Racing.VENUE_CAMERA_MAX_CHANGED_CELLS))

            // 1. Static venue camera (1-2 shimmering cells) stays off the 30s strict restart,
            //    extends the poll deadline by VENUE_EXPIRY_POLL_WINDOW_MS, and triggers after 210s.
            val venueTracker = Racing.SkipLockedRaceStallTracker()
            venueTracker.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            venueTracker.onSkipLockedDetected(nowMs = 1_000L)
            venueTracker.onSkipPressed(nowMs = 2_000L)
            assertEquals(210_000L + Racing.VENUE_EXPIRY_POLL_WINDOW_MS, venueTracker.raceBudgetDeadlineMs(210_000L))
            venueTracker.recordNoControlFrame(base, nowMs = 195_000L)
            venueTracker.recordNoControlFrame(shimmerA, nowMs = 200_000L)
            venueTracker.recordNoControlFrame(shimmerB, nowMs = 205_000L)
            venueTracker.recordNoControlFrame(shimmerA, nowMs = 211_000L)
            assertFalse(venueTracker.shouldRestartNow(211_000L), "shimmering venue camera must stay off the 30s strict restart")
            assertTrue(venueTracker.shouldRestartOnBudgetExpiry(211_000L), "static venue camera after 210s must go straight to restart")

            // 2. Once the restart budget is spent for this race, budget expiry must NOT restart again or extend the deadline.
            venueTracker.markRestartTriggered()
            assertFalse(venueTracker.shouldRestartOnBudgetExpiry(212_000L), "spent restart budget must not allow a second restart")
            assertEquals(210_000L, venueTracker.raceBudgetDeadlineMs(210_000L), "ineligible tracker must keep the 210s hard deadline")

            // 3. A fresh moving frame at expiry resets the cached venue-static streak immediately so a race that
            //    resumed moving right before expiry is never restarted on stale stillness.
            val resumedMoving = Racing.SkipLockedRaceStallTracker()
            resumedMoving.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            resumedMoving.onSkipLockedDetected(nowMs = 1_000L)
            resumedMoving.onSkipPressed(nowMs = 2_000L)
            resumedMoving.recordNoControlFrame(base, nowMs = 195_000L)
            resumedMoving.recordNoControlFrame(shimmerA, nowMs = 200_000L)
            resumedMoving.recordNoControlFrame(shimmerB, nowMs = 205_000L)
            assertTrue(resumedMoving.shouldRestartOnBudgetExpiry(209_000L))
            resumedMoving.recordNoControlFrame(playingA, nowMs = 211_000L)
            assertFalse(resumedMoving.shouldRestartOnBudgetExpiry(211_000L), "fresh moving frame at expiry must cancel venue-camera restart")

            // 4. A race that is still playing / animating across the frame must NEVER restart on budget expiry.
            val playingTracker = Racing.SkipLockedRaceStallTracker()
            playingTracker.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            playingTracker.onSkipLockedDetected(nowMs = 1_000L)
            playingTracker.onSkipPressed(nowMs = 2_000L)
            playingTracker.recordNoControlFrame(base, nowMs = 195_000L)
            playingTracker.recordNoControlFrame(playingA, nowMs = 200_000L)
            playingTracker.recordNoControlFrame(playingB, nowMs = 205_000L)
            playingTracker.recordNoControlFrame(base, nowMs = 211_000L)
            assertFalse(playingTracker.shouldRestartOnBudgetExpiry(211_000L), "actively playing race must never trigger venue-camera budget restart")

            // 5. Recent race control (within 30s) must block budget-expiry restart even when frames are static for >= 8s.
            val recentControl = Racing.SkipLockedRaceStallTracker()
            recentControl.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            recentControl.onSkipLockedDetected(nowMs = 1_000L)
            recentControl.onSkipPressed(nowMs = 2_000L)
            recentControl.onControlActivity(nowMs = 200_000L)
            recentControl.recordNoControlFrame(base, nowMs = 201_000L)
            recentControl.recordNoControlFrame(shimmerA, nowMs = 206_000L)
            recentControl.recordNoControlFrame(shimmerB, nowMs = 211_000L)
            assertTrue(recentControl.isVenueCameraStatic(211_000L))
            assertFalse(recentControl.shouldRestartOnBudgetExpiry(211_000L), "control at 200s must keep budget-expiry restart blocked until 30s idle")
            assertTrue(recentControl.shouldRestartOnBudgetExpiry(230_000L), "once 30s pass with static frames after the control, restart becomes eligible")

            // 6. Race control activity must reset the venue-static streak so an earlier static run cannot fire on a single post-control frame.
            val resetByControl = Racing.SkipLockedRaceStallTracker()
            resetByControl.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            resetByControl.onSkipLockedDetected(nowMs = 1_000L)
            resetByControl.onSkipPressed(nowMs = 2_000L)
            resetByControl.recordNoControlFrame(base, nowMs = 150_000L)
            resetByControl.recordNoControlFrame(shimmerA, nowMs = 155_000L)
            resetByControl.recordNoControlFrame(shimmerB, nowMs = 160_000L)
            assertTrue(resetByControl.isVenueCameraStatic(160_000L))
            resetByControl.onControlActivity(nowMs = 170_000L)
            resetByControl.recordNoControlFrame(base, nowMs = 205_000L)
            assertFalse(resetByControl.shouldRestartOnBudgetExpiry(211_000L), "single frame after control reset must not fire")
            resetByControl.recordNoControlFrame(shimmerA, nowMs = 210_000L)
            assertFalse(resetByControl.shouldRestartOnBudgetExpiry(211_000L), "two frames after control reset must not fire")
            resetByControl.recordNoControlFrame(shimmerB, nowMs = 214_000L)
            assertTrue(resetByControl.shouldRestartOnBudgetExpiry(214_000L), "fresh 3-capture 8s static run after control fires cleanly")

            // 7. Non-frame-rule race-finished / finale-ending signals make the 210s venue-camera branch ineligible
            //    without weakening the strict 30s pixel-still cutscene detector.
            val secondSkip = Racing.SkipLockedRaceStallTracker()
            secondSkip.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            secondSkip.onSkipLockedDetected(nowMs = 1_000L)
            secondSkip.onSkipPressed(nowMs = 2_000L)
            secondSkip.onSkipPressed(nowMs = 120_000L)
            secondSkip.recordNoControlFrame(base, nowMs = 195_000L)
            secondSkip.recordNoControlFrame(base, nowMs = 200_000L)
            secondSkip.recordNoControlFrame(base, nowMs = 211_000L)
            assertFalse(secondSkip.isEligibleForVenueExpiryRestart(), "post-race second Skip must disable venue-camera expiry restart")
            assertFalse(secondSkip.shouldRestartOnBudgetExpiry(211_000L))
            assertEquals(210_000L, secondSkip.raceBudgetDeadlineMs(210_000L))
            assertTrue(secondSkip.shouldRestartNow(211_000L), "strict 30s pixel-still detector still covers frozen post-Skip cutscenes")

            val postRaceEnding = Racing.SkipLockedRaceStallTracker()
            postRaceEnding.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            postRaceEnding.onSkipLockedDetected(nowMs = 1_000L)
            postRaceEnding.onSkipPressed(nowMs = 2_000L)
            postRaceEnding.onPostRaceSignal()
            postRaceEnding.recordNoControlFrame(base, nowMs = 195_000L)
            postRaceEnding.recordNoControlFrame(shimmerA, nowMs = 200_000L)
            postRaceEnding.recordNoControlFrame(shimmerB, nowMs = 211_000L)
            assertFalse(postRaceEnding.isEligibleForVenueExpiryRestart(), "post-race / finale-ending signal must disable venue-camera expiry restart")
            assertFalse(postRaceEnding.shouldRestartOnBudgetExpiry(211_000L))
            assertEquals(210_000L, postRaceEnding.raceBudgetDeadlineMs(210_000L))

            // Recognized post-race results UI (ButtonNextRaceEnd, LabelFirstPlace, Trackblazer Rival popup,
            // or TROPHY WON! dialog) must block BOTH the 210s expiry restart AND the strict 30s stall restart,
            // even after 2+ Skips and 30s+ of identical frames.
            val resultsTracker = Racing.SkipLockedRaceStallTracker()
            resultsTracker.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            resultsTracker.onSkipLockedDetected(nowMs = 1_000L)
            resultsTracker.onSkipPressed(nowMs = 2_000L)
            resultsTracker.onSkipPressed(nowMs = 4_000L)
            resultsTracker.onResultsScreenSeen()
            resultsTracker.recordNoControlFrame(base, nowMs = 15_000L)
            resultsTracker.recordNoControlFrame(base, nowMs = 25_000L)
            resultsTracker.recordNoControlFrame(base, nowMs = 40_000L)
            assertTrue(resultsTracker.isSceneStill(40_000L))
            assertFalse(resultsTracker.shouldRestartNow(40_000L), "strict 30s restart must never fire after recognized results UI")
            assertFalse(resultsTracker.shouldRestartOnBudgetExpiry(215_000L), "budget-expiry restart must never fire after recognized results UI")

            // Once the loop has entered the 210s..270s poll extension, a late post-race signal (laurel,
            // ButtonNextRaceEnd, letterbox, or 2nd Skip at 215s) disables the venue restart immediately
            // while keeping the already-granted 270s deadline so the next iteration still reads ButtonNext.
            val lateFinishTracker = Racing.SkipLockedRaceStallTracker()
            lateFinishTracker.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            lateFinishTracker.onSkipLockedDetected(nowMs = 1_000L)
            lateFinishTracker.onSkipPressed(nowMs = 2_000L)
            assertEquals(270_000L, lateFinishTracker.raceBudgetDeadlineMs(210_000L, elapsedMs = 215_000L))
            lateFinishTracker.onResultsScreenSeen()
            assertFalse(lateFinishTracker.isEligibleForVenueExpiryRestart())
            assertEquals(
                270_000L,
                lateFinishTracker.raceBudgetDeadlineMs(210_000L, elapsedMs = 216_500L),
                "deadline must not snap back to 210s after entering the poll extension",
            )
            assertEquals(420_000L, lateFinishTracker.raceBudgetDeadlineMs(420_000L, elapsedMs = 216_500L), "higher retry budget still scales up")
            lateFinishTracker.onRaceStart(nowMs = 300_000L, restartAlreadyUsedForRace = false)
            assertEquals(210_000L, lateFinishTracker.raceBudgetDeadlineMs(210_000L, elapsedMs = 5_000L), "new race resets latched poll deadline")

            // Near-budget boundary pass: an iteration starting at 209.5s that sees TROPHY WON!, 2nd Skip,
            // or LabelFirstPlace at 211s must NOT snap the next iteration's deadline back to 210s before ButtonNext.
            val boundaryTracker = Racing.SkipLockedRaceStallTracker()
            boundaryTracker.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            boundaryTracker.onSkipLockedDetected(nowMs = 1_000L)
            boundaryTracker.onSkipPressed(nowMs = 2_000L)
            assertEquals(270_000L, boundaryTracker.raceBudgetDeadlineMs(210_000L, elapsedMs = 209_500L))
            boundaryTracker.onSkipPressed(nowMs = 210_800L)
            boundaryTracker.onResultsScreenSeen()
            assertFalse(boundaryTracker.isEligibleForVenueExpiryRestart())
            assertEquals(
                270_000L,
                boundaryTracker.raceBudgetDeadlineMs(210_000L, elapsedMs = 211_500L),
                "crossing 210s inside a pass that sees results or 2nd Skip must keep the latched deadline",
            )

            // Even on a race that already used 2 Skips (never eligible for venue poll), recognized results UI
            // near 210s grants a bounded 30s finish grace so ButtonNext is not cut off at 210.5s.
            val resultsGraceTracker = Racing.SkipLockedRaceStallTracker()
            resultsGraceTracker.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            resultsGraceTracker.onSkipPressed(nowMs = 2_000L)
            resultsGraceTracker.onSkipPressed(nowMs = 4_000L)
            resultsGraceTracker.onResultsScreenSeen()
            assertEquals(
                240_000L,
                resultsGraceTracker.raceBudgetDeadlineMs(210_000L, elapsedMs = 210_500L),
                "recognized results UI near budget must keep a bounded 30s grace window for ButtonNext",
            )

            // Accepted Try Again replay resets skipPresses, postRaceSignalSeen, resultsScreenSeen, and
            // grantedPollDeadlineMs while keeping restartTriggered intact (once-per-turn cap).
            val replayTracker = Racing.SkipLockedRaceStallTracker()
            replayTracker.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            replayTracker.onSkipLockedDetected(nowMs = 1_000L)
            replayTracker.onSkipPressed(nowMs = 2_000L)
            replayTracker.onSkipPressed(nowMs = 60_000L)
            replayTracker.onResultsScreenSeen()
            replayTracker.raceBudgetDeadlineMs(210_000L, elapsedMs = 209_500L)
            replayTracker.onRetryReplay(nowMs = 90_000L)
            assertEquals(0, replayTracker.skipPresses, "replay must reset skipPresses so intro is not treated as post-Skip")
            assertFalse(replayTracker.isEligibleForStallProbe(), "replay intro must stay ineligible before its own Skip")
            assertFalse(replayTracker.postRaceSignalSeen)
            assertFalse(replayTracker.resultsScreenSeen)
            assertEquals(210_000L, replayTracker.raceBudgetDeadlineMs(210_000L, elapsedMs = 95_000L))
            replayTracker.onSkipPressed(nowMs = 95_000L)
            assertTrue(replayTracker.isEligibleForVenueExpiryRestart(), "replay must re-arm venue recovery after its own intro Skip")
            replayTracker.markRestartTriggered()
            replayTracker.onRetryReplay(nowMs = 130_000L)
            assertTrue(replayTracker.restartTriggered, "replay must keep the once-per-turn stall-restart cap intact")

            val unlockedRace = Racing.SkipLockedRaceStallTracker()
            unlockedRace.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            unlockedRace.onSkipPressed(nowMs = 2_000L)
            unlockedRace.onSkipPressed(nowMs = 4_000L)
            unlockedRace.recordNoControlFrame(base, nowMs = 195_000L)
            unlockedRace.recordNoControlFrame(shimmerA, nowMs = 200_000L)
            unlockedRace.recordNoControlFrame(shimmerB, nowMs = 211_000L)
            assertFalse(unlockedRace.shouldRestartOnBudgetExpiry(211_000L), "unlocked View Results race must never use venue-camera expiry restart")

            // 8. Real 60-frame Grandmasters Turn 78 venue-camera hang burst: fixed-reference polling across the
            //    bounded 60s post-expiry window hits 100% of expiry points with 60s remaining (vs ~30% single-check),
            //    and never trips the strict 30s pixel-still rule.
            val burstJson =
                JSONObject(
                    requireNotNull(javaClass.getResourceAsStream("/fixtures/racestall/gm_venue_hang_grids.json")) {
                        "missing gm_venue_hang_grids.json"
                    }.bufferedReader().readText(),
                )
            val stepMs = burstJson.getLong("stepMs")
            val frameArr = burstJson.getJSONArray("frames")
            val realHangGrids =
                List(frameArr.length()) { idx ->
                    val entry = frameArr.getJSONObject(idx)
                    assertEquals("f%02d".format(idx + 1), entry.getString("name"), "hang fixture frames must use plain frame numbers")
                    val g = entry.getJSONArray("grid")
                    IntArray(g.length()) { g.getInt(it) }
                }
            assertEquals(60, realHangGrids.size)
            val burstTracker = Racing.SkipLockedRaceStallTracker()
            burstTracker.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            burstTracker.onSkipLockedDetected(nowMs = 1_000L)
            burstTracker.onSkipPressed(nowMs = 2_000L)
            val burstStartMs = 180_000L
            val expiryHits = BooleanArray(realHangGrids.size)
            for (i in realHangGrids.indices) {
                val nowMs = burstStartMs + i * stepMs
                burstTracker.recordNoControlFrame(realHangGrids[i], nowMs)
                assertFalse(burstTracker.shouldRestartNow(nowMs), "drifting clouds on real hang frame ${i + 1} must stay off strict 30s restart")
                expiryHits[i] = burstTracker.shouldRestartOnBudgetExpiry(nowMs)
            }
            val pollFrames = (Racing.VENUE_EXPIRY_POLL_WINDOW_MS / stepMs).toInt()
            var pollStarts = 0
            var pollFired = 0
            for (expiryIdx in realHangGrids.indices) {
                if (expiryIdx + pollFrames >= realHangGrids.size) continue
                pollStarts++
                if ((expiryIdx..expiryIdx + pollFrames).any { expiryHits[it] }) {
                    pollFired++
                }
            }
            assertTrue(pollStarts >= 15, "burst must cover at least 15 full 60s expiry windows")
            assertEquals(pollStarts, pollFired, "60s post-expiry poll must fire on 100% of full-window expiry points on the real hang burst")

            // 9. Wiring in runRaceWithRetries:
            //    - Top-of-loop deadline exits cleanly without restarting on a cached frame.
            //    - Fresh capture, dialogs, race controls, ButtonNext, post-race signals, and recordNoControlFrame
            //      all execute BEFORE shouldRestartOnBudgetExpiry.
            //    - Both the 30s restart branch and the 210s expiry branch persist STALL_RESTART_STATE_KEY and call reopenGame(attempt = 2).
            val loop = methodBody("fun runRaceWithRetries(", "private fun tapRaceDayButton(")
            val topDeadline = loop.substringAfter("val expiryDeadlineMs = stallTracker.raceBudgetDeadlineMs(budgetMs, budgetNowMs - raceStartMs)").substringBefore("if (campaign.tryHandleAllDialogs(")
            assertFalse(topDeadline.contains("shouldRestartOnBudgetExpiry"), "top-of-loop budget check must not restart on cached stillness before dialogs/capture")
            assertFalse(topDeadline.contains("reopenGame("), "top-of-loop budget check must exit cleanly, never restart on stale state")

            val dialogsIdx = loop.indexOf("if (campaign.tryHandleAllDialogs(")
            val preCaptureGuardIdx = loop.indexOf("val otherAppInFrontBeforeCapture = !ownUiInFrontBeforeCapture && game.otherAppInFront()")
            val captureIdx = loop.indexOf("var bitmap: Bitmap = game.imageUtils.getSourceBitmap()")
            val nextIdx = loop.indexOf("ButtonNext.check(game.imageUtils, sourceBitmap = bitmap)")
            val foregroundGuardIdx = loop.indexOf("if (gameInFront && stallTracker.isEligibleForStallProbe() && !stallTracker.restartTriggered) {")
            val recordIdx = loop.indexOf("stallTracker.recordNoControlFrame(game.frozenFrameGridOf(bitmap), nowMs, gameInFront = true)")
            val earlyRestartIdx = loop.indexOf("if (stallTracker.shouldRestartNow(nowMs) &&\n                            gameInFrontForStallRestart(")
            val expiryRestartIdx = loop.indexOf("if (nowMs - raceStartMs > budgetMs &&\n                            stallTracker.shouldRestartOnBudgetExpiry(nowMs) &&\n                            gameInFrontForStallRestart(")
            assertTrue(
                dialogsIdx in 0 until preCaptureGuardIdx &&
                    preCaptureGuardIdx < captureIdx &&
                    captureIdx < nextIdx &&
                    nextIdx < foregroundGuardIdx &&
                    foregroundGuardIdx < recordIdx &&
                    recordIdx < earlyRestartIdx &&
                    earlyRestartIdx < expiryRestartIdx,
                "foreground game check must run before capture and gate recordNoControlFrame and both restarts",
            )
            assertTrue(Racing.gameInFrontForStallRestart(ownUiInFront = false, otherAppInFront = false))
            assertFalse(Racing.gameInFrontForStallRestart(ownUiInFront = true, otherAppInFront = false), "own UI in front must block stall restart")
            assertFalse(Racing.gameInFrontForStallRestart(ownUiInFront = false, otherAppInFront = true), "another foreground app must block stall restart")
            assertTrue(loop.contains("val ownUiInFrontBeforeCapture = OwnUiForeground.resumed"), "foreground check must capture own UI state before screenshot")
            assertTrue(loop.contains("val gameInFront = gameInFrontForStallRestart(ownUiInFront = ownUiInFront, otherAppInFront = otherAppInFront)"))
            assertTrue(
                loop.contains("gameInFrontForStallRestart(ownUiInFront = OwnUiForeground.resumed, otherAppInFront = game.otherAppInFront())"),
                "both stall restart branches must re-check own UI and foreground game package right before reopen",
            )

            // Another app in front must never feed frames into stillness, nor trigger a restart when the player returns.
            val foreignTransitionTracker = Racing.SkipLockedRaceStallTracker()
            foreignTransitionTracker.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            foreignTransitionTracker.onSkipLockedDetected(nowMs = 1_000L)
            foreignTransitionTracker.onSkipPressed(nowMs = 2_000L)
            val foreignStaticFrame = IntArray(32 * 18) { 40 }
            val liveReturnFrame = IntArray(32 * 18) { 120 }
            // Brief game frame, then 45s of static foreign-app frames (never recorded because gameInFront = false).
            foreignTransitionTracker.recordNoControlFrame(liveReturnFrame, nowMs = 5_000L, gameInFront = true)
            for (step in 1..15) {
                val t = 5_000L + step * 3_000L
                foreignTransitionTracker.recordNoControlFrame(foreignStaticFrame, nowMs = t, gameInFront = false)
                foreignTransitionTracker.onOtherAppHold(3_000L)
                assertFalse(foreignTransitionTracker.isSceneStill(t), "foreign-app frames must never build strict stillness")
                assertFalse(foreignTransitionTracker.isVenueCameraStatic(t), "foreign-app frames must never build venue-static streak")
                assertFalse(foreignTransitionTracker.shouldRestartNow(t))
                assertFalse(foreignTransitionTracker.shouldRestartOnBudgetExpiry(t))
            }
            // Player returns to the game: first two frames back must not trigger a restart immediately.
            foreignTransitionTracker.recordNoControlFrame(liveReturnFrame, nowMs = 52_000L, gameInFront = true)
            assertFalse(foreignTransitionTracker.shouldRestartNow(52_000L), "returning from another app must not immediately restart a healthy race")
            assertFalse(foreignTransitionTracker.shouldRestartOnBudgetExpiry(52_000L))

            // Wiring: foreign-app branch re-checks live foreground state (covering own-UI -> foreign-app
            // transitions and switches during photo OCR), skips blind game.tap(...), and calls onOtherAppHold
            // without shifting raceStartMs.
            assertTrue(
                Racing.shouldHoldForOtherAppBeforeFallbackTap(
                    otherAppBeforeTap = false,
                    ownUiInFrontNow = false,
                    otherAppInFrontNow = { true },
                ),
                "switching from own UI or during photo OCR to another app must hold instead of tapping",
            )
            assertFalse(
                Racing.shouldHoldForOtherAppBeforeFallbackTap(
                    otherAppBeforeTap = false,
                    ownUiInFrontNow = true,
                    otherAppInFrontNow = { true },
                ),
                "while own UI is resumed, control passes to holdBlindInputForOwnUi instead of foreign-app hold",
            )
            assertFalse(
                Racing.shouldHoldForOtherAppBeforeFallbackTap(
                    otherAppBeforeTap = false,
                    ownUiInFrontNow = false,
                    otherAppInFrontNow = { false },
                ),
                "when the game is in front, fallback tap is allowed",
            )
            assertTrue(loop.contains("val ownUiInFrontNow = OwnUiForeground.resumed"))
            assertTrue(loop.contains("val otherAppInFront = otherAppInFrontBeforeCapture || (!ownUiInFrontNow && game.otherAppInFront())"))
            assertTrue(loop.contains("shouldHoldForOtherAppBeforeFallbackTap(otherAppInFront, OwnUiForeground.resumed)"))
            val foreignHoldBlock = loop.substringAfter("if (otherAppInFrontForTap) {").substringBefore("} else if (!game.holdBlindInputForOwnUi()) {")
            assertFalse(foreignHoldBlock.contains("game.tap("), "foreign-app branch must never send blind taps into another app")
            assertFalse(foreignHoldBlock.contains("raceStartMs +="), "foreign-app branch must keep 210s race budget ticking if the game crashed to launcher")
            assertTrue(foreignHoldBlock.contains("stallTracker.onOtherAppHold("), "foreign-app branch must clear stillness and shift lastControlMs")

            val earlyBlock = loop.substring(earlyRestartIdx, expiryRestartIdx)
            assertTrue(earlyBlock.contains("stallRestartTurnBudget.recordRestart(currentQueueRun, game.scenario, restartTurnObserved, nowMs)"))
            assertTrue(earlyBlock.contains("StartModule.setQueueStateValue(game.myContext, STALL_RESTART_STATE_KEY, encodeStallRestartRecord(stallRecord))"))
            assertTrue(earlyBlock.contains("game.reopenGame(attempt = 2)"))

            val expiryBlock = loop.substring(expiryRestartIdx, loop.indexOf("val beforeHoldMs = System.currentTimeMillis()", expiryRestartIdx))
            assertTrue(expiryBlock.contains("stallRestartTurnBudget.recordRestart(currentQueueRun, game.scenario, restartTurnObserved, nowMs)"))
            assertTrue(expiryBlock.contains("StartModule.setQueueStateValue(game.myContext, STALL_RESTART_STATE_KEY, encodeStallRestartRecord(stallRecord))"))
            assertTrue(expiryBlock.contains("game.reopenGame(attempt = 2)"))

            assertTrue(loop.contains("if (it.name == \"trophy_won\") stallTracker.onResultsScreenSeen()"), "TROPHY WON! dialog must latch resultsScreenSeen")
            assertTrue(loop.contains("stallTracker.onRetryReplay(dialogNowMs)"), "accepted Try Again replay must reset per-attempt stall latches")
            assertTrue(topDeadline.contains("if (ButtonNext.check(game.imageUtils))"), "budget expiry must check ButtonNext once before returning false")
            assertTrue(loop.contains("ButtonNextRaceEnd.check(game.imageUtils, sourceBitmap = bitmap)"))
            assertTrue(loop.contains("LabelFirstPlace.check(game.imageUtils, sourceBitmap = bitmap)"))
            assertTrue(loop.contains("stallTracker.onResultsScreenSeen()"))
            assertTrue(loop.contains("stallTracker.onPostRaceSignal()"))
            assertTrue(loop.contains("raceStartMs += heldMs"), "own-UI hold must also pause the 210s race budget clock")
        }

        @Test
        fun `real Grandmasters finale ending never triggers budget-expiry or strict stall restart from any starting frame`() {
            val finaleJson =
                JSONObject(
                    requireNotNull(javaClass.getResourceAsStream("/fixtures/racestall/gm_finale_ending_grids.json")) {
                        "missing gm_finale_ending_grids.json"
                    }.bufferedReader().readText(),
                )
            val frameArr = finaleJson.getJSONArray("frames")
            val names = Array(frameArr.length()) { frameArr.getJSONObject(it).getString("name") }
            val offsetsMs = LongArray(frameArr.length()) { frameArr.getJSONObject(it).getLong("offsetMs") }
            val grids =
                List(frameArr.length()) { idx ->
                    val g = frameArr.getJSONObject(idx).getJSONArray("grid")
                    IntArray(g.length()) { g.getInt(it) }
                }
            assertEquals(32, grids.size)
            assertTrue(grids.all { it.size == HOME_GRID_W * HOME_GRID_H })

            // Replay from every frame in the ending sequence as if the 210s budget had just expired
            // with the branch still eligible (no prior post-race signal): both the budget-expiry rule
            // and the strict 30s rule must stay false through the whole ending at real timestamps
            // and even when stretched to a uniform 1.45s step.
            for (startIdx in grids.indices) {
                val realTsTracker = Racing.SkipLockedRaceStallTracker()
                realTsTracker.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
                realTsTracker.onSkipLockedDetected(nowMs = 1_000L)
                realTsTracker.onSkipPressed(nowMs = 2_000L)
                val baseOffset = offsetsMs[startIdx]
                for (i in startIdx until grids.size) {
                    val nowMs = 210_000L + (offsetsMs[i] - baseOffset)
                    realTsTracker.recordNoControlFrame(grids[i], nowMs)
                    assertFalse(
                        realTsTracker.shouldRestartOnBudgetExpiry(nowMs),
                        "budget-expiry restart fired during finale ending (start=${names[startIdx]}, frame=${names[i]})",
                    )
                    assertFalse(
                        realTsTracker.shouldRestartNow(nowMs),
                        "strict stall restart fired during finale ending (start=${names[startIdx]}, frame=${names[i]})",
                    )
                }

                val fixedStepTracker = Racing.SkipLockedRaceStallTracker()
                fixedStepTracker.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
                fixedStepTracker.onSkipLockedDetected(nowMs = 1_000L)
                fixedStepTracker.onSkipPressed(nowMs = 2_000L)
                for (i in startIdx until grids.size) {
                    val nowMs = 210_000L + (i - startIdx) * 1_450L
                    fixedStepTracker.recordNoControlFrame(grids[i], nowMs)
                    assertFalse(
                        fixedStepTracker.shouldRestartOnBudgetExpiry(nowMs),
                        "fixed-step budget-expiry restart fired during finale ending (start=${names[startIdx]}, frame=${names[i]})",
                    )
                    assertFalse(
                        fixedStepTracker.shouldRestartNow(nowMs),
                        "fixed-step strict stall restart fired during finale ending (start=${names[startIdx]}, frame=${names[i]})",
                    )
                }
            }
        }

        @Test
        fun `letterboxed post-race scene taps picture centre and triggers stall restart after a finished Skip sequence while normal results are unaffected`() {
            // Synthetic 1080x1920 letterboxed scene: black bars top/bottom, lit figures in middle.
            val letterboxSampler =
                SparkPixelSampler { _, y ->
                    if (y in 700..1200) 0xFF445566.toInt() else 0xFF000000.toInt()
                }
            assertTrue(Racing.isLetterboxedRaceScene(letterboxSampler, 1080, 1920))
            assertEquals(540.0 to 960.0, Racing.raceFallbackTapPoint(isLetterboxed = true, width = 1080, height = 1920))
            assertEquals(350.0 to 450.0, Racing.raceFallbackTapPoint(isLetterboxed = false, width = 1080, height = 1920))

            // Non-black bottom band (v=40 > 18) with black top band (v=0) and brighter middle (v=120 > 40 + 4)
            // must be rejected by the bottom-bar threshold, not only by middle-vs-bar contrast.
            val dimBottomBandSampler =
                SparkPixelSampler { _, y ->
                    when {
                        y < 700 -> 0xFF000000.toInt()
                        y <= 1200 -> 0xFF787878.toInt()
                        else -> 0xFF282828.toInt()
                    }
                }
            assertFalse(
                Racing.isLetterboxedRaceScene(dimBottomBandSampler, 1080, 1920),
                "a dim non-black bottom band (v=40) must reject letterboxing even when middle is brighter",
            )

            // Dim letterboxed post-race scene matching the real stuck Grandmasters finale frames
            // (pure-black bars at 0, dim figures in the middle picture band with max channel 2..15).
            val dimStuckLetterbox =
                SparkPixelSampler { x, y ->
                    if (y in 750..1150) {
                        val v = 2 + ((x + y) % 14) // 2..15
                        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                    } else {
                        0xFF000000.toInt()
                    }
                }
            assertTrue(Racing.isLetterboxedRaceScene(dimStuckLetterbox, 1080, 1920), "dim 2-15 letterboxed cutscene must match")

            // Pure black fade, uniform near-black fade, near-zero middle noise (v=3 on 0 bars),
            // and uniform dark-grey fade (v=4 on 0 bars, zero middle contrast) must NOT match letterbox.
            val allBlack = SparkPixelSampler { _, _ -> 0xFF000000.toInt() }
            assertFalse(Racing.isLetterboxedRaceScene(allBlack, 1080, 1920), "pure black transition fade must not classify as letterboxed scene")
            val uniformNearBlack = SparkPixelSampler { _, _ -> 0xFF080808.toInt() }
            assertFalse(Racing.isLetterboxedRaceScene(uniformNearBlack, 1080, 1920), "uniform near-black fade must not classify as letterboxed scene")
            val belowBarMarginNoise =
                SparkPixelSampler { x, y ->
                    if (y in 750..1150) {
                        val v = if ((x + y) % 2 == 0) 3 else 0
                        (0xFF shl 24) or (v shl 16) or (v shl 8) or v
                    } else {
                        0xFF000000.toInt()
                    }
                }
            assertFalse(
                Racing.isLetterboxedRaceScene(belowBarMarginNoise, 1080, 1920),
                "middle max channel v=3 over pure-black bars (below +4 margin) must not classify as letterboxed",
            )
            val uniformDarkFade =
                SparkPixelSampler { _, y ->
                    if (y in 750..1150) 0xFF040404.toInt() else 0xFF000000.toInt()
                }
            assertFalse(
                Racing.isLetterboxedRaceScene(uniformDarkFade, 1080, 1920),
                "flat uniform v=4 dark-grey fade with zero middle picture contrast must not classify as letterboxed",
            )

            // Black top bar + lit middle + bright bottom band must NOT match (pins the bottom-bar check).
            val topBlackBottomBright =
                SparkPixelSampler { _, y ->
                    when {
                        y < 600 -> 0xFF000000.toInt()
                        else -> 0xFF667788.toInt()
                    }
                }
            assertFalse(Racing.isLetterboxedRaceScene(topBlackBottomBright, 1080, 1920), "frame without a black bottom bar must not classify as letterboxed")

            // Normal bright results / main / paddock / concert fixtures must NOT match letterbox.
            for (name in listOf("main_turn_predebut", "paddock_wbc_locked", "try_again_gm_dialog")) {
                val stream = requireNotNull(javaClass.getResourceAsStream("/fixtures/grandmasters/$name.png"))
                val png = stream.use { FixturePng.read(it) }
                assertFalse(
                    Racing.isLetterboxedRaceScene(SparkPixelSampler { x, y -> png.getRGB(x, y) }, png.width, png.height),
                    "normal screen fixture $name must not classify as letterboxed",
                )
            }
            for (name in listOf("concert_playback_menu", "concert_playback_menu_open")) {
                val stream = requireNotNull(javaClass.getResourceAsStream("/fixtures/grandconcert/$name.png"))
                val png = stream.use { FixturePng.read(it) }
                assertFalse(
                    Racing.isLetterboxedRaceScene(SparkPixelSampler { x, y -> png.getRGB(x, y) }, png.width, png.height),
                    "black playback fixture $name must not classify as letterboxed",
                )
            }

            // Unknown-screen recovery ladder must guard the letterbox centre tap behind !dialogBannerUp
            // so a dialog banner framed by dark background is never centre-tapped.
            val campaignSrc = sourceFile("bot/Campaign.kt").readText().replace("\r\n", "\n")
            val recoverBody = campaignSrc.substringAfter("private fun recoverFromUnknownScreen(count: Int) {")
            val guardIdx = recoverBody.indexOf("if (!dialogBannerUp) {")
            val probeIdx = recoverBody.indexOf("Racing.isLetterboxedRaceScene(", guardIdx.coerceAtLeast(0))
            val tapIdx = recoverBody.indexOf("Racing.raceFallbackTapPoint(isLetterboxed = true", probeIdx.coerceAtLeast(0))
            assertTrue(guardIdx in 0 until probeIdx && probeIdx < tapIdx, "recoverFromUnknownScreen must guard letterbox centre tap with !dialogBannerUp")

            // Stall restart also fires after a finished Skip sequence (e.g. 5 Skips on a retried finale
            // where paddock was bypassed) when the letterboxed scene stays pixel-still for 30s.
            val finishedSkipTracker = Racing.SkipLockedRaceStallTracker()
            finishedSkipTracker.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            repeat(5) { idx -> finishedSkipTracker.onSkipPressed(nowMs = (idx + 1) * 2_000L) }
            val stillGrid = IntArray(16) { 40 }
            finishedSkipTracker.recordNoControlFrame(stillGrid, nowMs = 15_000L)
            finishedSkipTracker.recordNoControlFrame(stillGrid, nowMs = 20_000L)
            finishedSkipTracker.recordNoControlFrame(stillGrid, nowMs = 25_000L)
            assertFalse(finishedSkipTracker.shouldRestartNow(nowMs = 39_000L), "must wait full 30s after final Skip")
            assertTrue(finishedSkipTracker.shouldRestartNow(nowMs = 40_000L), "must trigger closing restart after 30s on still post-Skip scene")

            // Pin both real stuck Grandmasters turn-78 dark cutscene captures byte-for-byte:
            // both must classify as letterboxed and register as a still scene that triggers the stall restart.
            // Mask the bot's own rotating floating stop button at (596, 4, 56) just as Game.frozenFrameGridOf does at runtime.
            val floatingStopButton = Triple(596, 4, 56)
            val realGrids =
                listOf("gm_turn78_dark_cutscene_stuck", "gm_turn78_dark_cutscene_now").map { name ->
                    val stream = requireNotNull(javaClass.getResourceAsStream("/fixtures/racestall/$name.png")) { "missing $name.png" }
                    val png = stream.use { FixturePng.read(it) }
                    assertTrue(
                        Racing.isLetterboxedRaceScene(SparkPixelSampler { x, y -> png.getRGB(x, y) }, png.width, png.height),
                        "real stuck frame $name must classify as letterboxed",
                    )
                    frozenFrameGrid(png.width, png.height, floatingStopButton, 0) { x, y -> png.getRGB(x, y) }
                }
            assertTrue(framesStill(realGrids[0], realGrids[1]), "both real stuck frames must compare still on the frozen-frame grid")
            val realStuckTracker = Racing.SkipLockedRaceStallTracker()
            realStuckTracker.onRaceStart(nowMs = 0L, restartAlreadyUsedForRace = false)
            realStuckTracker.onSkipLockedDetected(nowMs = 1_000L)
            realStuckTracker.onSkipPressed(nowMs = 5_000L)
            // Mirror runtime: letterboxed frames call onPostRaceSignal() before recording stillness.
            realStuckTracker.onPostRaceSignal()
            realStuckTracker.recordNoControlFrame(realGrids[0], nowMs = 15_000L)
            realStuckTracker.onPostRaceSignal()
            realStuckTracker.recordNoControlFrame(realGrids[1], nowMs = 25_000L)
            realStuckTracker.onPostRaceSignal()
            realStuckTracker.recordNoControlFrame(realGrids[1], nowMs = 35_000L)
            assertTrue(realStuckTracker.isSceneStill(nowMs = 35_000L), "real stuck frame pair must satisfy stillness check")
            assertTrue(realStuckTracker.shouldRestartNow(nowMs = 35_000L), "real stuck dark letterboxed cutscene must still trigger strict 30s stall restart")
            assertFalse(realStuckTracker.shouldRestartOnBudgetExpiry(nowMs = 215_000L), "letterboxed cutscene stays off the 210s venue-camera expiry branch")
        }

        @Test
        fun `repeated mandatory or standalone race failures yield to recovery and skip finalize when race did not complete`() {
            val guard = RaceScreenAbortGuard(maxConsecutiveAborts = 2, maxPostRestartRetries = 1)
            assertFalse(guard.isExhausted())
            // Unrelated prior restart while consecutiveAborts == 0 must not inflate aborts or burn
            // the post-restart retry, including across a 1 -> 0 -> 1 restart-counter reset.
            guard.syncRestartAttempts(1)
            assertEquals(0, guard.consecutiveAborts)
            assertFalse(guard.isExhausted())
            guard.syncRestartAttempts(0)
            assertFalse(guard.recordAbort(), "first abort still allows one retry")
            assertTrue(guard.recordAbort(), "second consecutive abort exhausts guard so Campaign recovery escalates")
            assertTrue(guard.isExhausted())
            // A subsequent game restart grants one bounded post-restart retry even when counter restarted from 0 -> 1.
            guard.syncRestartAttempts(1)
            assertFalse(guard.isExhausted(), "restart while exhausted grants one post-restart retry across 1 -> 0 -> 1")
            assertTrue(guard.recordAbort(), "failing again immediately returns to recovery escalation")
            guard.syncRestartAttempts(0)
            guard.syncRestartAttempts(1)
            assertTrue(guard.isExhausted(), "post-restart allowance is bounded to one per episode even across counter resets")
            guard.reset()
            assertEquals(0, guard.consecutiveAborts)
            assertFalse(guard.isExhausted())

            // Wiring in Campaign.kt: both checkMandatoryRacePrepScreen and checkRacingScreen gate on their
            // abort guards, failed handleRaceEvents and failed handleStandaloneRace record aborts and set
            // detectedKnownScreen = false (preserving gameRestartAttemptsThisEpisode), and performMiscChecks
            // does not reset the guards.
            val campaignSrc = sourceFile("bot/Campaign.kt").readText().replace("\r\n", "\n")
            val prepCheck = campaignSrc.substringAfter("open fun checkMandatoryRacePrepScreen(): Boolean {").substringBefore("open fun checkRacingScreen(): Boolean {")
            assertTrue(prepCheck.contains("mandatoryRacePrepAbortGuard.syncRestartAttempts(gameRestartAttemptsThisEpisode)"))
            assertTrue(prepCheck.contains("if (mandatoryRacePrepAbortGuard.isExhausted())"))
            val racingCheck = campaignSrc.substringAfter("open fun checkRacingScreen(): Boolean {").substringBefore("open fun checkEndScreen(): Boolean {")
            assertTrue(racingCheck.contains("standaloneRaceAbortGuard.syncRestartAttempts(gameRestartAttemptsThisEpisode)"))
            assertTrue(racingCheck.contains("if (standaloneRaceAbortGuard.isExhausted())"))

            val mandatoryBranch = campaignSrc.substringAfter("} else if (checkMandatoryRacePrepScreen()) {").substringBefore("} else if (checkRacingScreen()) {")
            assertTrue(mandatoryBranch.contains("mandatoryRacePrepAbortGuard.recordAbort()"))
            assertTrue(mandatoryBranch.contains("detectedKnownScreen = false"))
            val standaloneBranch = campaignSrc.substringAfter("} else if (checkRacingScreen()) {").substringBefore("} else if (checkEndScreen()) {")
            assertTrue(standaloneBranch.contains("if (!handleStandaloneRace()) {"), "standalone branch must inspect handleStandaloneRace() return value")
            assertTrue(standaloneBranch.contains("standaloneRaceAbortGuard.recordAbort()"))
            assertTrue(standaloneBranch.contains("detectedKnownScreen = false"), "failed standalone race must not reset gameRestartAttemptsThisEpisode")
            val miscBranch = campaignSrc.substringAfter("} else if (performMiscChecks()) {").substringBefore("} else if (game.holdBlindInputForOwnUi()) {")
            assertFalse(miscBranch.contains("resetRaceScreenAbortGuards()"), "misc checks must not reopen exhausted race abort guards")

            // Wiring in Racing.kt: all five non-GM callers skip finalizeRaceResults when runRaceWithRetries returns false.
            val standaloneFn = methodBody("fun handleStandaloneRace(): Boolean {", "private fun handleSelectedRace(): Boolean {")
            val selectedFn = methodBody("private fun handleSelectedRace(): Boolean {", "private fun tapRaceDayButton(")
            val mandatoryFn = mandatoryBody()
            val maidenFn = methodBody("private fun handleMaidenRace(", "private fun handleExtraRace(")
            val extraFn = methodBody("private fun handleExtraRace(", "private fun processSmartRacing(")
            assertTrue(standaloneFn.contains("if (raceCompleted) finalizeRaceResults() else false"))
            assertTrue(selectedFn.contains("if (raceCompleted) finalizeRaceResults(isExtra = true) else false"))
            assertTrue(mandatoryFn.contains("if (completed) finalizeRaceResults() else false"))
            assertTrue(maidenFn.contains("if (raceCompleted) finalizeRaceResults(isExtra = true) else false"))
            assertTrue(extraFn.contains("if (raceCompleted) finalizeRaceResults(isExtra = true) else false"))
        }
    }

    private fun mandatoryBody(): String = methodBody("private fun handleMandatoryRace(): Boolean {", "private fun selectMaidenRace(")

    private fun sourceFile(relative: String): File = File(kotlinRoot(), relative).also { require(it.isFile) { "missing ${it.path}" } }

    private fun kotlinRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".")
        repeat(5) {
            val a = File(dir, "src/main/java/com/steve1316/uma_android_automation")
            if (a.isDirectory) return a
            val b = File(dir, "android/app/src/main/java/com/steve1316/uma_android_automation")
            if (b.isDirectory) return b
            dir = dir?.parentFile
        }
        throw IllegalStateException("could not locate the Kotlin source root from ${System.getProperty("user.dir")}")
    }
}
