package com.steve1316.uma_android_automation.bot

import com.steve1316.uma_android_automation.StartModule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Cross-session career-end credit tests: when a fresh, non-resumed queue starts while an already
 * credited career from an earlier session is still on its end screen, rebasing the saved key to
 * `creditedRun = 0` before the loop keeps that career credited even if run 1's resolver is killed
 * or stopped after saving `PHASE_CAREER(1)`.
 */
class V412CrossSessionCreditTest {
    private val now = 1_800_000_000_000L
    private val x = CareerEndKey("King_Halo", "URA Finale", fans = 180_000, atMs = now - 5 * 60 * 1000L)

    // Queue A (3 runs) credited X to its run 3; its last-run finalize failed (not CAREER_NOT_FINISHED), so
    // A ended with X still on its end screen and clearQueueState left the careerEndKey row untouched.
    private val xCreditedByQueueARun3 = parseCareerEndKey(careerEndKeyValue(markCareerEndKeyCredited(x, creditedRun = 3)!!))

    @Test
    fun `R1 fresh queue B on X, killed in the resolver after the loop top saved CAREER(1), must still see X as credited`() {
        // Fresh non-resumed queue B rebases any credited key from a prior session to creditedRun = 0 before the loop.
        val keyAtFreshQueueBStart =
            parseCareerEndKey(careerEndKeyValue(rebaseCreditedKeyForFreshSession(xCreditedByQueueARun3, resumedQueue = false)!!))
        assertEquals(0, keyAtFreshQueueBStart?.creditedRun)

        // Start of fresh queue B: duplicate detected (non-resumed).
        val recorded = careerEndAlreadyRecorded(keyAtFreshQueueBStart, "King_Halo", "URA Finale", 180_000, careerLaunched = false, completed = true, nowMs = now)
        assertTrue(recorded)
        assertTrue(careerEndKeyAlreadyCredited(keyAtFreshQueueBStart, currentRun = 1, resumedQueue = false))
        // Loop top saved PHASE_CAREER(1, completed 0); the process dies during the resolver's finalize.
        val plan = StartModule.resumePlanFor(StartModule.PHASE_CAREER, 1, 0)
        assertEquals(1, plan.startFromRun)
        assertEquals(0, plan.priorCompletedRuns)
        val credited = careerEndKeyAlreadyCredited(keyAtFreshQueueBStart, currentRun = plan.startFromRun, resumedQueue = true)
        assertTrue(
            StartModule.isDuplicateCareerEndCredit(TaskResultCode.TASK_RESULT_COMPLETE, 0L, 1L, recorded, credited),
            "resumed queue B credits queue A's X to its run 1: X counted twice, one career fewer played",
        )
    }

    @Test
    fun `R2 bot stop in the resolver keeps CAREER(1) for fresh queue B, so the next Start is the same resumed case`() {
        val keyAtFreshQueueBStart =
            parseCareerEndKey(careerEndKeyValue(rebaseCreditedKeyForFreshSession(xCreditedByQueueARun3, resumedQueue = false)!!))
        val botStop = StartModule.duplicateCareerEndInterruptResult(stopRequested = true, skipRequested = false, botStopReason = "bot reason")!!
        assertEquals(TaskResultCode.TASK_RESULT_MANUALLY_STOPPED, botStop.code)
        assertFalse(StartModule.stopEndedRunLaunch(botStop, careerInFlight = false), "bot stop does not restore PHASE_LAUNCHING")
        assertTrue(StartModule.keepsResumeRecordAfterStop(queueStopRequested = true, botStopReason = "bot reason", lastCareerFinished = false, stopLeftCareer = true))
        val credited = careerEndKeyAlreadyCredited(keyAtFreshQueueBStart, currentRun = 1, resumedQueue = true)
        assertTrue(credited, "same root as R1")
    }

    @Test
    fun `R3 control - same-queue kill between COMPLETE mark and PHASE_LAUNCHING still counts once`() {
        val y = rebaseCreditedKeyForFreshSession(markCareerEndKeyCredited(x, creditedRun = 2), resumedQueue = true)
        assertEquals(2, y?.creditedRun, "resumed queue must preserve its own creditedRun")
        val plan = StartModule.resumePlanFor(StartModule.PHASE_CAREER, 2, 1)
        assertEquals(1, plan.priorCompletedRuns)
        assertFalse(careerEndKeyAlreadyCredited(y, currentRun = 2, resumedQueue = true))
    }

    @Test
    fun `R4 control - player stop in the resolver of run 1 clears the record`() {
        val playerStop = StartModule.duplicateCareerEndInterruptResult(stopRequested = true, skipRequested = false, botStopReason = null)!!
        assertTrue(playerStop is TaskResult.Error)
        assertTrue(StartModule.stopEndedRunLaunch(playerStop, careerInFlight = false))
    }

    @Test
    fun `R5 old 4-field key parses uncredited and a garbage creditedRun fails closed`() {
        val legacy = parseCareerEndKey("""{"trainee":"King_Halo","scenario":"URA Finale","fans":180000,"atMs":$now}""")!!
        assertFalse(legacy.credited)
        val garbage = parseCareerEndKey("""{"trainee":"King_Halo","scenario":"URA Finale","fans":180000,"atMs":$now,"credited":true,"creditedRun":"x"}""")!!
        assertTrue(careerEndKeyAlreadyCredited(garbage, currentRun = 1, resumedQueue = true))
    }

    @Test
    fun `fresh session rebase leaves uncredited or revoked keys uncredited and is wired before the queue loop`() {
        val revoked = clearCareerEndKeyCredit(xCreditedByQueueARun3)
        assertEquals(revoked, rebaseCreditedKeyForFreshSession(revoked, resumedQueue = false))
        assertFalse(careerEndKeyAlreadyCredited(revoked, currentRun = 1, resumedQueue = false))
        assertFalse(careerEndKeyAlreadyCredited(revoked, currentRun = 1, resumedQueue = true))

        val startModule = source("StartModule.kt")
        val rebaseCall =
            "if (enableRunQueue && !resumedQueue) {\n" +
                "                    rebasePersistedCareerEndCreditForFreshSession(context, resumedQueue = false)\n" +
                "                }"
        val rebaseIdx = startModule.indexOf(rebaseCall)
        val loopIdx = startModule.indexOf("for (i in startFromRun..totalRuns)")
        assertTrue(rebaseIdx in 0 until loopIdx, "fresh non-resumed queue must rebase persisted credited key before the queue loop")
    }

    @Test
    fun `legacy 4-field key paired with saved PHASE_LAUNCHING promotes to credited while PHASE_CAREER and revoked keys stay uncredited`() {
        val legacyRaw = """{"trainee":"King_Halo","scenario":"URA Finale","fans":180000,"atMs":$now}"""
        val legacy = parseCareerEndKey(legacyRaw)!!
        assertFalse(legacy.credited)
        assertTrue(legacy.legacyUnversioned)

        // Upgrading over a saved PHASE_LAUNCHING(1) resume record promotes the legacy 4-field key to creditedRun = 1,
        // so resuming at run 2 sees the prior career as already credited and refuses to double-credit it.
        val promoted =
            parseCareerEndKey(
                careerEndKeyValue(
                    migrateLegacyCareerEndKeyForLaunchingResume(
                        saved = legacy,
                        savedPhaseWasLaunching = true,
                        savedCurrentRun = 1,
                    )!!,
                ),
            )!!
        assertTrue(promoted.credited)
        assertEquals(1, promoted.creditedRun)
        assertFalse(promoted.legacyUnversioned)
        assertTrue(
            careerEndKeyAlreadyCredited(promoted, currentRun = 2, resumedQueue = true),
            "promoted legacy key must treat run 1's career as already credited when resuming run 2",
        )

        // Upgrading over a saved PHASE_CAREER(1) record does NOT promote the legacy key.
        val unpromotedCareer = migrateLegacyCareerEndKeyForLaunchingResume(legacy, savedPhaseWasLaunching = false, savedCurrentRun = 1)!!
        assertFalse(unpromotedCareer.credited)

        // A modern key whose credit was explicitly cleared ("credited": false) is NOT legacy and must never be promoted.
        val modernRevoked = parseCareerEndKey(careerEndKeyValue(clearCareerEndKeyCredit(xCreditedByQueueARun3)!!))!!
        assertFalse(modernRevoked.legacyUnversioned)
        assertFalse(modernRevoked.credited)
        val afterMigrate = migrateLegacyCareerEndKeyForLaunchingResume(modernRevoked, savedPhaseWasLaunching = true, savedCurrentRun = 1)!!
        assertFalse(afterMigrate.credited, "explicitly revoked modern key must never be re-promoted")

        val startModule = source("StartModule.kt")
        val migrateIdx = startModule.indexOf("migratePersistedLegacyCareerEndKeyForLaunchingResume(")
        val loopIdx = startModule.indexOf("for (i in startFromRun..totalRuns)")
        assertTrue(migrateIdx in 0 until loopIdx, "legacy PHASE_LAUNCHING upgrade migration must run before the queue loop")
    }

    private fun source(relative: String): String {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(8) {
            val candidate = File(dir, "android/app/src/main/java/com/steve1316/uma_android_automation/$relative")
            if (candidate.isFile) return candidate.readText().replace("\r\n", "\n")
            dir = dir?.parentFile
        }
        throw AssertionError("$relative not found")
    }
}
