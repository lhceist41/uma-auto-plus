package com.steve1316.uma_android_automation.bot

import com.steve1316.uma_android_automation.types.Trainee
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.io.File

/**
 * A career end re-entered after a process restart or a lost Finish plays the same career's end screen again. Its record was
 * already written, so the second pass must not add another one, while a career this run launched is always recorded.
 */
class CareerEndRecordOnceTest {
    private val now = 1_800_000_000_000L
    private val recorded = CareerEndKey("Tamamo_Cross", "Unity_Cup", 280692, now - 13 * 60 * 1000L)

    private fun matches(
        saved: CareerEndKey? = recorded,
        trainee: String = "Tamamo_Cross",
        scenario: String = "Unity_Cup",
        fans: Int = 280692,
        careerLaunched: Boolean = false,
        completed: Boolean = true,
        nowMs: Long = now,
    ) = careerEndAlreadyRecorded(saved, trainee, scenario, fans, careerLaunched, completed, nowMs)

    @Nested
    inner class Match {
        @Test
        fun `the same career resumed at its end screen is already recorded`() {
            assertTrue(matches())
        }

        @Test
        fun `a career this run launched is always recorded`() {
            assertFalse(matches(careerLaunched = true))
        }

        @Test
        fun `an unreadable final fan count never matches`() {
            assertFalse(matches(fans = -1))
            assertFalse(matches(saved = recorded.copy(fans = -1), fans = -1))
        }

        @Test
        fun `a different fan count is another career`() {
            assertFalse(matches(fans = 280693))
        }

        @Test
        fun `another trainee or scenario is another career`() {
            assertFalse(matches(trainee = "King_Halo"))
            assertFalse(matches(scenario = "URA_Finale"))
        }

        @Test
        fun `a record older than a day no longer matches`() {
            assertTrue(matches(nowMs = recorded.atMs + CAREER_END_KEY_MAX_AGE_MS))
            assertFalse(matches(nowMs = recorded.atMs + CAREER_END_KEY_MAX_AGE_MS + 1))
            assertFalse(matches(nowMs = recorded.atMs - 1), "a record dated in the future proves nothing")
        }

        @Test
        fun `nothing recorded or a stopped run writes`() {
            assertFalse(matches(saved = null))
            assertFalse(matches(completed = false))
        }
    }

    @Nested
    inner class Stored {
        @Test
        fun `the stored key reads back as written`() {
            assertEquals(recorded, parseCareerEndKey(careerEndKeyValue(recorded)))
        }

        @Test
        fun `a missing or damaged value reads as nothing recorded`() {
            assertNull(parseCareerEndKey(null))
            assertNull(parseCareerEndKey(""))
            assertNull(parseCareerEndKey("{not json"))
            assertNull(parseCareerEndKey("""{"trainee":"Tamamo_Cross","scenario":"Unity_Cup"}"""))
        }
    }

    @Nested
    inner class SkillPoints {
        @Test
        fun `skill points never read are reported unknown, not as the starting 120`() {
            val trainee = Trainee()
            assertEquals(-1, reportedSkillPoints(trainee.skillPoints, trainee.skillPointsReads))
            assertEquals(-1, reportedSkillPoints(350, 0))
        }

        @Test
        fun `a read value is reported, zero included`() {
            assertEquals(2, reportedSkillPoints(2, 1))
            assertEquals(0, reportedSkillPoints(0, 3))
        }
    }

    @Nested
    inner class ResumedCareerCounters {
        private val snapshot = CareerProgressSnapshot("Grass_Wonder", "URA_Finale", finaleRaces = 2, finaleWins = 2, atMs = now - 60_000L)

        @Test
        fun `progress snapshot round-trips and rejects malformed rows`() {
            assertEquals(snapshot, parseCareerProgressSnapshot(careerProgressSnapshotValue(snapshot)))
            assertNull(parseCareerProgressSnapshot(null))
            assertNull(parseCareerProgressSnapshot(""))
            assertNull(parseCareerProgressSnapshot("{broken"))
            assertNull(parseCareerProgressSnapshot("""{"trainee":"Grass_Wonder"}"""))
        }

        @Test
        fun `resumed career restores matching finale counters and rejects stale or freshly launched snapshots`() {
            assertEquals(snapshot, restoreCareerProgress(snapshot, "Grass_Wonder", "URA_Finale", careerLaunched = false, nowMs = now))
            assertNull(restoreCareerProgress(snapshot, "Grass_Wonder", "URA_Finale", careerLaunched = true, nowMs = now))
            assertNull(restoreCareerProgress(snapshot, "Nice_Nature", "URA_Finale", careerLaunched = false, nowMs = now))
            assertNull(restoreCareerProgress(snapshot, "Grass_Wonder", "Grand_Concert", careerLaunched = false, nowMs = now))
            assertNull(restoreCareerProgress(snapshot, "unknown", "URA_Finale", careerLaunched = false, nowMs = now))
            assertNull(restoreCareerProgress(snapshot, "Grass_Wonder", "URA_Finale", careerLaunched = false, nowMs = snapshot.atMs + CAREER_END_KEY_MAX_AGE_MS + 1))
            assertNull(restoreCareerProgress(snapshot, "Grass_Wonder", "URA_Finale", careerLaunched = false, nowMs = snapshot.atMs - 1))
            assertNull(restoreCareerProgress(snapshot.copy(finaleRaces = 0, finaleWins = 0), "Grass_Wonder", "URA_Finale", careerLaunched = false, nowMs = now))
            assertNull(restoreCareerProgress(snapshot.copy(finaleWins = 3), "Grass_Wonder", "URA_Finale", careerLaunched = false, nowMs = now))
        }

        @Test
        fun `resumed career reports unknown instead of fake zeros when no finale counts were restored or observed`() {
            assertEquals(null to null, reportedFinaleCounts(0, 0, careerResumed = true, restoredFromPriorProcess = false))
            assertEquals(2 to 2, reportedFinaleCounts(2, 2, careerResumed = true, restoredFromPriorProcess = true))
            assertEquals(1 to 1, reportedFinaleCounts(1, 1, careerResumed = true, restoredFromPriorProcess = false))
            assertEquals(0 to 0, reportedFinaleCounts(0, 0, careerResumed = false, restoredFromPriorProcess = false))
        }
    }

    @Nested
    inner class Wiring {
        private val campaign = source("bot/Campaign.kt")
        private val ledgerLine = campaign.substringAfter("override fun careerEndLedgerLine(result: TaskResult): String {").substringBefore("\n    }\n")

        @Test
        fun `the check runs before both corpus appends and the ledger line`() {
            val check = ledgerLine.indexOf("if (careerEndAlreadyRecorded(")
            assertTrue(check > 0)
            assertTrue(check < ledgerLine.indexOf("OutcomeCorpus.append(game.myContext, record)"))
            assertTrue(check < ledgerLine.indexOf("scenarioCareerEndRecord(careerEndFp"))
            assertTrue(check < ledgerLine.indexOf("append(\"[CAREER_END] result=\")"))
            assertTrue(ledgerLine.contains("careerEndAlreadyRecorded(recordedKey, resolvedName, scenarioToken, trainee.fans, game.careerLaunched, completed, nowMs)"))
        }

        @Test
        fun `the re-entered pass keeps the hand-off and the sequence`() {
            val check = ledgerLine.indexOf("if (careerEndAlreadyRecorded(")
            for (kept in listOf("StartModule.lastCareerEndStats =", "StartModule.lastCareerEndResult =", "StartModule.lastCareerEndSeq++")) {
                val at = ledgerLine.indexOf(kept)
                assertTrue(at in 0 until check, "$kept must still run on a re-entered pass")
            }
        }

        @Test
        fun `the already recorded line carries the re-read values`() {
            val skipped = ledgerLine.substringAfter("if (careerEndAlreadyRecorded(").substringBefore("\n        }\n")
            assertTrue(skipped.contains("return \"[CAREER_END] Already recorded for this career"))
            for (field in listOf("fans=\${trainee.fans}", "spd=\${st.speed}", "sta=\${st.stamina}", "pwr=\${st.power}", "grt=\${st.guts}", "wit=\${st.wit}", "skillPts=\$skillPts")) {
                assertTrue(skipped.contains(field), "missing $field")
            }
            assertFalse(skipped.contains("result="), "the skipped line must not read as a second outcome line")
        }

        @Test
        fun `only a completed career with a readable fan count is stored, after its record`() {
            val store = ledgerLine.indexOf("StartModule.setQueueStateValue(game.myContext, CAREER_END_KEY_SETTING,")
            assertTrue(store > ledgerLine.indexOf("OutcomeCorpus.append(game.myContext, record)"))
            assertTrue(ledgerLine.contains("if (completed && trainee.fans > 0) StartModule.setQueueStateValue("))
        }

        @Test
        fun `restarting on an already-credited career-end screen does not double-credit run i+1`() {
            // Restart after finalize refusal or kill on PHASE_LAUNCHING: careerEndAlreadyRecorded returns true on the
            // re-entered screen, and isDuplicateCareerEndCredit identifies it ONLY when the prior career was already
            // credited (PHASE_LAUNCHING resume into run i+1 or a finished prior run in the same session).
            val saved = CareerEndKey("King Halo", "Grandmasters", fans = 120_000, atMs = 10_000L)
            assertTrue(
                careerEndAlreadyRecorded(saved, "King Halo", "Grandmasters", fans = 120_000, careerLaunched = false, completed = true, nowMs = 70_000L),
            )

            // PHASE_LAUNCHING resume into run i+1: prior career was already credited -> duplicate check fires.
            // Even when a game restart in PHASE_LAUNCHING causes cold-start Continue Career / Resume to set
            // resumeReEntersCareer = true, the duplicate check must read savedResumeReEntersCareer (captured
            // from saved.phase == PHASE_CAREER BEFORE cold start) so run i+1 never double-credits run i.
            val savedPhaseLaunching = com.steve1316.uma_android_automation.StartModule.PHASE_LAUNCHING
            var liveResumeReEntersCareer = savedPhaseLaunching == com.steve1316.uma_android_automation.StartModule.PHASE_CAREER
            val savedResumeReEntersCareer = liveResumeReEntersCareer
            // Simulate cold-start tapping Continue Career -> navResult.careerResumed = true.
            liveResumeReEntersCareer = true
            assertTrue(liveResumeReEntersCareer, "cold-start Resume marks a career physically in the slot")
            assertFalse(savedResumeReEntersCareer, "saved phase before cold start stays PHASE_LAUNCHING")
            val phaseLaunchingCredited =
                com.steve1316.uma_android_automation.StartModule.priorCareerCreditedBeforeRun(
                    runIndex = 2,
                    startFromRun = 2,
                    resumedQueue = true,
                    resumeReEntersCareer = savedResumeReEntersCareer,
                    previousRunLeftCareer = false,
                )
            assertTrue(phaseLaunchingCredited, "PHASE_LAUNCHING resume into run i+1 already credited run i even after cold-start Resume")
            assertTrue(
                com.steve1316.uma_android_automation.StartModule.isDuplicateCareerEndCredit(
                    resultCode = com.steve1316.uma_android_automation.bot.TaskResultCode.TASK_RESULT_COMPLETE,
                    careerEndSeqBeforeRun = 4L,
                    careerEndSeqAfterRun = 5L,
                    alreadyRecorded = true,
                    priorCareerAlreadyCredited = phaseLaunchingCredited,
                ),
                "re-entered COMPLETE career already recorded and credited to prior run must be flagged as duplicate credit",
            )

            // CAREER_NOT_FINISHED halt (or kill before PHASE_LAUNCHING save / last-run finalize kill) saves PHASE_CAREER:
            // resumeReEntersCareer = true -> priorCareerCreditedBeforeRun is false -> run i credits X once and launches nothing.
            val phaseCareerCredited =
                com.steve1316.uma_android_automation.StartModule.priorCareerCreditedBeforeRun(
                    runIndex = 2,
                    startFromRun = 2,
                    resumedQueue = true,
                    resumeReEntersCareer = true,
                    previousRunLeftCareer = false,
                )
            assertFalse(phaseCareerCredited, "PHASE_CAREER re-entry (CAREER_NOT_FINISHED or unsaved credit) must not be treated as already credited")
            assertFalse(
                com.steve1316.uma_android_automation.StartModule.isDuplicateCareerEndCredit(
                    resultCode = com.steve1316.uma_android_automation.bot.TaskResultCode.TASK_RESULT_COMPLETE,
                    careerEndSeqBeforeRun = 4L,
                    careerEndSeqAfterRun = 5L,
                    alreadyRecorded = true,
                    priorCareerAlreadyCredited = phaseCareerCredited,
                ),
                "CAREER_NOT_FINISHED resume must credit X to run i once instead of replaying an extra career",
            )

            // Same-session run after an unfinished prior run (errored/skipped) was not credited either.
            assertFalse(
                com.steve1316.uma_android_automation.StartModule.priorCareerCreditedBeforeRun(
                    runIndex = 2,
                    startFromRun = 1,
                    resumedQueue = false,
                    resumeReEntersCareer = false,
                    previousRunLeftCareer = true,
                ),
            )
            // Same-session run after a completed prior run was credited.
            assertTrue(
                com.steve1316.uma_android_automation.StartModule.priorCareerCreditedBeforeRun(
                    runIndex = 2,
                    startFromRun = 1,
                    resumedQueue = false,
                    resumeReEntersCareer = false,
                    previousRunLeftCareer = false,
                ),
            )

            assertFalse(
                com.steve1316.uma_android_automation.StartModule.isDuplicateCareerEndCredit(
                    resultCode = com.steve1316.uma_android_automation.bot.TaskResultCode.TASK_RESULT_COMPLETE,
                    careerEndSeqBeforeRun = 4L,
                    careerEndSeqAfterRun = 5L,
                    alreadyRecorded = false,
                    priorCareerAlreadyCredited = true,
                ),
                "freshly completed career must be credited normally",
            )
            assertFalse(
                com.steve1316.uma_android_automation.StartModule.isDuplicateCareerEndCredit(
                    resultCode = com.steve1316.uma_android_automation.bot.TaskResultCode.TASK_RESULT_COMPLETE,
                    careerEndSeqBeforeRun = 5L,
                    careerEndSeqAfterRun = 5L,
                    alreadyRecorded = true,
                    priorCareerAlreadyCredited = true,
                ),
                "stale alreadyRecorded from an earlier run (no seq bump) must not block a fresh run",
            )
            assertFalse(
                com.steve1316.uma_android_automation.StartModule.isDuplicateCareerEndCredit(
                    resultCode = com.steve1316.uma_android_automation.bot.TaskResultCode.TASK_RESULT_UNHANDLED_EXCEPTION,
                    careerEndSeqBeforeRun = 4L,
                    careerEndSeqAfterRun = 5L,
                    alreadyRecorded = true,
                    priorCareerAlreadyCredited = true,
                ),
                "non-COMPLETE result is not a duplicate COMPLETE credit",
            )

            // Stop or Skip in the duplicate window discards the duplicate COMPLETE result (no double-credit, no stale stash).
            val stopInDupWindow = com.steve1316.uma_android_automation.StartModule.duplicateCareerEndInterruptResult(stopRequested = true, skipRequested = false)
            assertEquals(TaskResultCode.TASK_RESULT_MANUALLY_STOPPED, stopInDupWindow?.code)
            val skipInDupWindow = com.steve1316.uma_android_automation.StartModule.duplicateCareerEndInterruptResult(stopRequested = false, skipRequested = true)
            assertEquals(TaskResultCode.TASK_RESULT_SKIPPED_BY_QUEUE, skipInDupWindow?.code)
            assertNull(com.steve1316.uma_android_automation.StartModule.duplicateCareerEndInterruptResult(stopRequested = false, skipRequested = false))

            // Wiring: Campaign sets StartModule.lastCareerEndAlreadyRecorded on the dedupe branch,
            // and StartModule resolves duplicates BEFORE decideRunRetry (so replacement careers get retry + rotation slot)
            // and BEFORE recordRun / completedRuns++.
            assertTrue(ledgerLine.contains("StartModule.lastCareerEndAlreadyRecorded = false"))
            assertTrue(ledgerLine.contains("StartModule.lastCareerEndAlreadyRecorded = true"))
            val startSrc = source("StartModule.kt")
            val savedCaptureIdx = startSrc.indexOf("val savedResumeReEntersCareer = resumeReEntersCareer")
            val coldStartMutateIdx = startSrc.indexOf("if (navResult.careerResumed) resumeReEntersCareer = true")
            assertTrue(
                savedCaptureIdx in 0 until coldStartMutateIdx,
                "savedResumeReEntersCareer must be captured from saved.phase BEFORE cold start can set resumeReEntersCareer = true",
            )
            val creditedCall =
                startSrc.substringAfter("val priorCareerAlreadyCredited =").substringBefore("val rotationCursorBeforeRun")
            assertTrue(
                creditedCall.contains("savedResumeReEntersCareer") && !creditedCall.contains("resumeReEntersCareer,"),
                "priorCareerCreditedBeforeRun must read savedResumeReEntersCareer, never the cold-start-mutated resumeReEntersCareer",
            )
            assertTrue(
                startSrc.contains(
                    "isDuplicateCareerEndCredit(initialResult.code, careerEndSeqBeforeRun, lastCareerEndSeq, lastCareerEndAlreadyRecorded, priorCareerAlreadyCredited)",
                ),
            )
            val loopSrc = startSrc.substringAfter("for (i in startFromRun..totalRuns) {").substringBefore("ledger.completedRuns = completedRuns")
            val dupIdx = loopSrc.indexOf("val dupResolution =")
            val retryIdx = loopSrc.indexOf("decideRunRetry(")
            val recordIdx = loopSrc.indexOf("val runCareerEndSeq = recordRun(ledger, i, runStartedAt, careerEndSeqBeforeRun, effectiveResult.code, retried)")
            assertTrue(dupIdx in 0 until retryIdx && retryIdx < recordIdx, "duplicate guard must run before decideRunRetry and recordRun")

            val resolverBody = startSrc.substringAfter("private fun resolveDuplicateCareerEndCredit(").substringBefore("\n    private fun rotationTraineeFor(")
            assertTrue(resolverBody.contains("duplicateCareerEndInterruptResult(stopRequested, skipRequested)"), "Stop/Skip in duplicate window must be handled inside resolver")
            assertTrue(resolverBody.contains("applyRotationForRun(rotation, runIndex, reuseLastLaunchSetup)"), "rotation slot must be reapplied before launching replacement career")
            assertTrue(resolverBody.contains("reapplyLiveRotationSlot(runIndex)"), "live rotation slot must be reapplied before replacement runSingleGame")
            assertTrue(resolverBody.contains("attachCareerEndSparks(ledger, runIndex - 1, seqAfterInitialDuplicate)"), "sparks must attach after duplicate finalize navigation")
            assertTrue(resolverBody.contains("val leftCareer = navigationLeftCareer(careerExpected = true, navResult)"), "failed duplicate finalize must report in-flight truth via navigationLeftCareer")
            assertTrue(resolverBody.contains("reasonScreen = \"CAREER_COMPLETE_DIALOG\""), "second-duplicate error must report reasonScreen")

            // Advancing the baseline past the duplicate stash prevents careerEndForRun from attributing
            // the prior credited career's COMPLETED snapshot to run i if finalization or relaunch errors.
            val priorDuplicateStash =
                com.steve1316.uma_android_automation.CareerEndStash(
                    seq = 5L,
                    trainee = "King Halo",
                    scenario = "Grandmasters",
                    outcome = "COMPLETED",
                    turn = 78,
                )
            // Failed duplicate finalize that left the game on a setup screen (leftCareer = false):
            // clears runCareerInFlight so navigationFailedBeforeCareer halts cleanly with empty slot.
            val (emptySlotBaseline, emptySlotInFlight) =
                com.steve1316.uma_android_automation.StartModule.duplicateCareerEndBaselineAndInFlight(
                    duplicateDetected = true,
                    seqBeforeRun = 4L,
                    seqAfterDuplicate = 5L,
                    initialCareerInFlight = true,
                    relaunchCareerInFlight = false,
                )
            assertNull(
                com.steve1316.uma_android_automation.careerEndForRun(emptySlotBaseline, priorDuplicateStash),
                "prior duplicate stash must not attach to run i when finalization fails",
            )
            assertFalse(emptySlotInFlight)
            assertTrue(
                com.steve1316.uma_android_automation.StartModule.navigationFailedBeforeCareer(
                    TaskResult.Error(TaskResultCode.TASK_RESULT_QUEUE_NAVIGATION_FAILED, "failed on setup screen", careerStarted = false),
                    emptySlotInFlight,
                ),
            )

            // Failed duplicate finalize that left the career STILL in the slot (leftCareer = true):
            // keeps runCareerInFlight = true and careerStarted = true so the halt report never claims an empty slot.
            val stuckNavResult =
                com.steve1316.uma_android_automation.NavigationResult(
                    success = false,
                    lastDetectedState = "CAREER_COMPLETE_DIALOG",
                    failureReason = "stuck on Complete Career",
                )
            val stuckLeftCareer = com.steve1316.uma_android_automation.navigationLeftCareer(careerExpected = true, stuckNavResult)
            assertTrue(stuckLeftCareer)
            val (stuckBaseline, stuckInFlight) =
                com.steve1316.uma_android_automation.StartModule.duplicateCareerEndBaselineAndInFlight(
                    duplicateDetected = true,
                    seqBeforeRun = 4L,
                    seqAfterDuplicate = 5L,
                    initialCareerInFlight = false,
                    relaunchCareerInFlight = stuckLeftCareer,
                )
            assertNull(com.steve1316.uma_android_automation.careerEndForRun(stuckBaseline, priorDuplicateStash))
            assertTrue(stuckInFlight, "failed duplicate finalize with career still in slot must keep careerInFlight = true")
            assertFalse(
                com.steve1316.uma_android_automation.StartModule.navigationFailedBeforeCareer(
                    TaskResult.Error(TaskResultCode.TASK_RESULT_QUEUE_NAVIGATION_FAILED, "stuck on Complete Career", careerStarted = stuckLeftCareer),
                    stuckInFlight,
                ),
                "failed duplicate finalize with career in slot must not misreport LAUNCH_FAILED_BEFORE_RUN",
            )

            // When finalization succeeds and launches a fresh career, runCareerInFlight reflects the new career
            // while still excluding the prior duplicate stash (seq 5) from recordRun until a fresh seq (6) arrives.
            val (relaunchedBaseline, relaunchedInFlight) =
                com.steve1316.uma_android_automation.StartModule.duplicateCareerEndBaselineAndInFlight(
                    duplicateDetected = true,
                    seqBeforeRun = 4L,
                    seqAfterDuplicate = 5L,
                    initialCareerInFlight = false,
                    relaunchCareerInFlight = true,
                )
            assertTrue(relaunchedInFlight, "successful fresh launch after duplicate finalization sets runCareerInFlight = true")
            assertNull(com.steve1316.uma_android_automation.careerEndForRun(relaunchedBaseline, priorDuplicateStash))
            val freshStash = priorDuplicateStash.copy(seq = 6L, trainee = "Daiwa Scarlet")
            assertEquals(freshStash, com.steve1316.uma_android_automation.careerEndForRun(relaunchedBaseline, freshStash))
            assertFalse(
                com.steve1316.uma_android_automation.StartModule.stopEndedRunLaunch(
                    TaskResult.Error(TaskResultCode.TASK_RESULT_QUEUE_NAVIGATION_FAILED, "stopped", careerStarted = false),
                    relaunchedInFlight,
                ),
            )
        }

        @Test
        fun `the record and the line report skill points only when they were read`() {
            assertTrue(ledgerLine.contains("val skillPts = reportedSkillPoints(trainee.skillPoints, trainee.skillPointsReads)"))
            assertTrue(ledgerLine.contains("put(\"skillPts\", skillPts)"))
            assertTrue(ledgerLine.contains("append(\" skillPts=\").append(skillPts)"))
            assertFalse(ledgerLine.contains("trainee.skillPoints)"), "no path may print the raw starting value")
        }

        @Test
        fun `resumed career persists finale counters, marks resumed rows, and never emits fake zeros`() {
            val initBlock = campaign.substringAfter("init {").substringBefore("\n    }\n")
            assertTrue(initBlock.contains("if (game.careerLaunched)"), "init must clear progress snapshot only on freshly launched careers")
            assertTrue(initBlock.contains("CAREER_PROGRESS_SETTING"))
            val noteMethod = campaign.substringAfter("fun noteFinaleRaceResult(won: Boolean) {").substringBefore("\n    }\n")
            assertTrue(noteMethod.contains("ensurePriorCareerProgressLoaded("))
            assertTrue(noteMethod.contains("CAREER_PROGRESS_SETTING"))
            assertTrue(ledgerLine.contains("ensurePriorCareerProgressLoaded(resolvedName, scenarioToken, nowMs)"))
            assertTrue(ledgerLine.contains("val careerResumed = !game.careerLaunched"))
            assertTrue(ledgerLine.contains("reportedFinaleCounts(totalFinaleRaces, totalFinaleWins, careerResumed, careerProgressRestored)"))
            assertTrue(ledgerLine.contains("if (careerResumed) put(\"resumed\", true)"))
            assertTrue(ledgerLine.contains("put(\"finaleRaces\", reportedFinaleRaces ?: JSONObject.NULL)"))
            assertTrue(ledgerLine.contains("put(\"finaleWins\", reportedFinaleWins ?: JSONObject.NULL)"))
            assertTrue(ledgerLine.contains("if (careerResumed) append(\" resumed=true\")"))
            assertTrue(ledgerLine.contains("append(\" finaleRaces=\").append(reportedFinaleRaces?.toString() ?: \"unknown\")"))
            assertTrue(ledgerLine.contains("append(\" finaleWins=\").append(reportedFinaleWins?.toString() ?: \"unknown\")"))
            assertTrue(ledgerLine.contains("if (completed) runCatching { StartModule.setQueueStateValue(game.myContext, CAREER_PROGRESS_SETTING, \"\") }"))
        }

        private fun source(relative: String): String = File(kotlinRoot(), relative).readText().replace("\r\n", "\n")

        private fun kotlinRoot(): File {
            var dir: File? = File(System.getProperty("user.dir") ?: ".")
            repeat(5) {
                val a = File(dir, "src/main/java/com/steve1316/uma_android_automation")
                if (a.isDirectory) return a
                val b = File(dir, "android/app/src/main/java/com/steve1316/uma_android_automation")
                if (b.isDirectory) return b
                dir = dir?.parentFile
            }
            error("Kotlin source root not found")
        }
    }
}
