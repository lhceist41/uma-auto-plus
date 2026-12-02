package com.steve1316.uma_android_automation.bot.campaigns

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.io.File

@DisplayName("MegaphoneSelection per-tier thresholds")
class TrackblazerMegaphoneTest {
    private val allInInventory = mapOf("Empowering Megaphone" to 1, "Motivating Megaphone" to 1, "Coaching Megaphone" to 1)
    private val zeroThresholds = mapOf("Empowering Megaphone" to 0, "Motivating Megaphone" to 0, "Coaching Megaphone" to 0)

    @Test
    fun `zero thresholds pick the best available tier`() {
        assertEquals("Empowering Megaphone", MegaphoneSelection.bestEligibleMegaphone(15, allInInventory, zeroThresholds))
    }

    @Test
    fun `gain below empowering threshold falls through to motivating`() {
        val thresholds = mapOf("Empowering Megaphone" to 30, "Motivating Megaphone" to 10, "Coaching Megaphone" to 0)
        assertEquals("Motivating Megaphone", MegaphoneSelection.bestEligibleMegaphone(15, allInInventory, thresholds))
    }

    @Test
    fun `gain below all thresholds yields no megaphone`() {
        val thresholds = mapOf("Empowering Megaphone" to 30, "Motivating Megaphone" to 25, "Coaching Megaphone" to 20)
        assertNull(MegaphoneSelection.bestEligibleMegaphone(15, allInInventory, thresholds))
    }

    @Test
    fun `only lower tier in inventory is used when eligible`() {
        assertEquals("Coaching Megaphone", MegaphoneSelection.bestEligibleMegaphone(15, mapOf("Coaching Megaphone" to 2), zeroThresholds))
    }

    @Test
    fun `gain at exactly the threshold is eligible`() {
        val thresholds = mapOf("Empowering Megaphone" to 15, "Motivating Megaphone" to 0, "Coaching Megaphone" to 0)
        assertEquals("Empowering Megaphone", MegaphoneSelection.bestEligibleMegaphone(15, allInInventory, thresholds))
    }

    @Test
    fun `durationFor returns per-tier turn counts`() {
        assertEquals(2, MegaphoneSelection.durationFor("Empowering Megaphone"))
        assertEquals(3, MegaphoneSelection.durationFor("Motivating Megaphone"))
        assertEquals(4, MegaphoneSelection.durationFor("Coaching Megaphone"))
        assertEquals(0, MegaphoneSelection.durationFor("Not A Megaphone"))
    }

    @Test
    fun `turns 73 to 75 tick megaphone once per real turn across training and mandatory race`() {
        val tracker = MegaphoneTurnTracker()
        var turns = MegaphoneSelection.durationFor("Motivating Megaphone")
        assertEquals(3, turns)

        // Turn 73: training ticks 3 -> 2; mandatory race on the same turn must not tick again.
        tracker.onNewTurn()
        tracker.beginAction()
        turns = tracker.tick(turns, day = 73, fromMandatoryRace = false)!!
        tracker.endAction()
        assertEquals(2, turns)
        assertNull(tracker.tick(turns, day = 73, fromMandatoryRace = true))
        assertEquals(2, turns)

        // Turn 74: training ticks 2 -> 1; mandatory race on the same turn must not tick again.
        tracker.onNewTurn()
        tracker.beginAction()
        turns = tracker.tick(turns, day = 74, fromMandatoryRace = false)!!
        tracker.endAction()
        assertEquals(1, turns)
        assertNull(tracker.tick(turns, day = 74, fromMandatoryRace = true))
        assertEquals(1, turns)

        // Turn 75: still covered by the first megaphone (1 > 0); training ticks 1 -> 0.
        tracker.onNewTurn()
        tracker.beginAction()
        turns = tracker.tick(turns, day = 75, fromMandatoryRace = false)!!
        tracker.endAction()
        assertEquals(0, turns)
        assertNull(tracker.tick(turns, day = 75, fromMandatoryRace = true))
    }

    @Test
    fun `turns 73 to 75 suppress double tick via executeAction RACE and still tick next turn if date OCR misses`() {
        val tracker = MegaphoneTurnTracker()
        var turns = 3

        // Turn 73 training ticks 3 -> 2.
        tracker.onNewTurn()
        tracker.beginAction()
        turns = tracker.tick(turns, day = 73, fromMandatoryRace = false)!!
        tracker.endAction()
        assertEquals(2, turns)

        // Turn 73 mandatory race entered via executeAction(RACE) -> handleRaceEvents must not tick either site.
        tracker.beginAction()
        assertNull(tracker.tick(turns, day = 73, fromMandatoryRace = true))
        assertNull(tracker.tick(turns, day = 73, fromMandatoryRace = false))
        tracker.endAction()
        assertEquals(2, turns)

        // Turn 74 starts with missed date OCR (day still 73, onNewTurn not called): training still ticks 2 -> 1.
        tracker.beginAction()
        turns = tracker.tick(turns, day = 73, fromMandatoryRace = false)!!
        tracker.endAction()
        assertEquals(1, turns)
        assertNull(tracker.tick(turns, day = 73, fromMandatoryRace = true))
    }

    @Test
    fun `standalone mandatory race on turn 73 without prior training still ticks once`() {
        val tracker = MegaphoneTurnTracker()
        val updated = tracker.tick(currentTurns = 3, day = 73, fromMandatoryRace = true)
        assertEquals(2, updated)
    }

    @Test
    fun `normal turns tick once per turn and nested mandatory race in executeAction ticks once`() {
        val tracker = MegaphoneTurnTracker()
        var turns = 3

        // Normal turn 30 training ticks 3 -> 2.
        tracker.onNewTurn()
        tracker.beginAction()
        turns = tracker.tick(turns, day = 30, fromMandatoryRace = false)!!
        tracker.endAction()
        assertEquals(2, turns)

        // Normal turn 31 standalone mandatory race where updateDate was skipped (day still 30) still ticks 2 -> 1.
        turns = tracker.tick(turns, day = 30, fromMandatoryRace = true)!!
        assertEquals(1, turns)

        // Normal turn 32 executeAction(RACE) calling handleRaceEvents ticks once, not twice.
        tracker.onNewTurn()
        tracker.beginAction()
        turns = tracker.tick(turns, day = 32, fromMandatoryRace = true)!!
        assertNull(tracker.tick(turns, day = 32, fromMandatoryRace = false))
        tracker.endAction()
        assertEquals(0, turns)
    }

    @Test
    fun `trackblazer routes both megaphone decrement sites through MegaphoneTurnTracker`() {
        val candidates =
            listOf(
                File("app/src/main/java/com/steve1316/uma_android_automation/bot/campaigns/Trackblazer.kt"),
                File("src/main/java/com/steve1316/uma_android_automation/bot/campaigns/Trackblazer.kt"),
                File("android/app/src/main/java/com/steve1316/uma_android_automation/bot/campaigns/Trackblazer.kt"),
            )
        val source = candidates.first { it.exists() }.readText().replace("\r\n", "\n")

        assertFalse(
            source.contains("trainee.megaphoneTurnCounter--"),
            "Trackblazer.kt must not decrement megaphoneTurnCounter directly; both sites must go through megaphoneTurnTracker.tick",
        )
        assertTrue(source.contains("megaphoneTurnTracker.tick(trainee.megaphoneTurnCounter, date.day, fromMandatoryRace = true)"))
        assertTrue(source.contains("megaphoneTurnTracker.tick(trainee.megaphoneTurnCounter, date.day, fromMandatoryRace = false)"))
        assertTrue(source.contains("megaphoneTurnTracker.onNewTurn()"))
        assertTrue(source.contains("megaphoneTurnTracker.beginAction()"))
        assertTrue(source.contains("megaphoneTurnTracker.endAction()"))
    }
}
