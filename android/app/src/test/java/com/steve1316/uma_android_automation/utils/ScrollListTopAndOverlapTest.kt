package com.steve1316.uma_android_automation.utils

import com.steve1316.uma_android_automation.types.BoundingBox
import com.steve1316.uma_android_automation.types.TrackblazerShopList
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

/** Scrollbar geometry is the Trackblazer shop's on 1080x1920: a 690 px track and a 168 px thumb, 1 px below the track top when just opened. */
@DisplayName("ScrollList top proof and frame overlap")
class ScrollListTopAndOverlapTest {
    private val track = BoundingBox(x = 8, y = 8, w = 10, h = 690)

    @Nested
    @DisplayName("listProvenAtTop")
    inner class ListProvenAtTop {
        @Test
        fun `a thumb resting at the track top proves the list is at its top`() {
            assertTrue(listProvenAtTop(track, BoundingBox(x = 8, y = 9, w = 10, h = 168)))
        }

        @Test
        fun `a thumb further down the track does not`() {
            assertFalse(listProvenAtTop(track, BoundingBox(x = 8, y = 131, w = 10, h = 168)))
        }

        @Test
        fun `a track collapsed to the thumb's height proves nothing`() {
            val thumb = BoundingBox(x = 8, y = 300, w = 10, h = 168)
            assertFalse(listProvenAtTop(BoundingBox(x = 8, y = 300, w = 10, h = 170), thumb))
        }

        @Test
        fun `a missing scrollbar or thumb proves nothing`() {
            assertFalse(listProvenAtTop(null, BoundingBox(x = 8, y = 9, w = 10, h = 168)))
            assertFalse(listProvenAtTop(track, null))
        }
    }

    @Nested
    @DisplayName("frameOverlapCount")
    inner class FrameOverlapCount {
        @Test
        fun `a scrolled frame skips only the rows it shares with the previous one`() {
            assertEquals(1, frameOverlapCount(listOf("Reset Whistle", "Grilled Carrots"), listOf("Grilled Carrots", "Stamina Manual")))
            assertEquals(0, frameOverlapCount(listOf("Reset Whistle"), listOf("Stamina Manual")))
        }

        @Test
        fun `an unmoved frame of unreadable shop rows proves the end of the list`() {
            val ys = listOf(38, 243, 448, 653)
            val keys = ys.map { TrackblazerShopList.shopRowKey(null, it) }
            val overlap = frameOverlapCount(keys, ys.map { TrackblazerShopList.shopRowKey(null, it) })
            assertEquals(keys.size, overlap)
            assertTrue(endOfListProven(atTrackBottom = true, foundNewEntries = overlap < keys.size, entriesDetected = true))
        }

        @Test
        fun `index-based fallback keys for the same rows never overlap, so the proof never came`() {
            val lastFrame = (0..3).map { "UNKNOWN_$it" }
            val sameRowsNextFrame = (4..7).map { "UNKNOWN_$it" }
            val overlap = frameOverlapCount(lastFrame, sameRowsNextFrame)
            assertEquals(0, overlap)
            assertFalse(endOfListProven(atTrackBottom = true, foundNewEntries = overlap < sameRowsNextFrame.size, entriesDetected = true))
        }
    }

    @Nested
    @DisplayName("runFrameOverlapRetries")
    inner class FrameOverlapRetries {
        @Test
        fun `retries only overlapping rows accepted by shouldRetryOverlap and ignores new rows`() {
            val entries = listOf("row0", "row1", "row2", "row3")
            val keys = listOf("Professor of Curvature", "Victoria por plancha", "Swinging Maestro", "Corner Adept")
            val inspected = mutableListOf<Pair<String, String>>()
            val retried = mutableListOf<String>()

            val earlyExit =
                runFrameOverlapRetries(
                    entries = entries,
                    keys = keys,
                    skipCount = 2,
                    shouldRetryOverlap = { entry, key ->
                        inspected.add(entry to key)
                        key == "Victoria por plancha"
                    },
                    onEntry = { entry ->
                        retried.add(entry)
                        false
                    },
                )

            assertFalse(earlyExit)
            assertEquals(listOf("row0" to "Professor of Curvature", "row1" to "Victoria por plancha"), inspected)
            assertEquals(listOf("row1"), retried)
        }

        @Test
        fun `returns true and stops immediately when onEntry requests early exit`() {
            val entries = listOf("row0", "row1", "row2")
            val keys = listOf("A", "B", "C")
            val retried = mutableListOf<String>()

            val earlyExit =
                runFrameOverlapRetries(
                    entries = entries,
                    keys = keys,
                    skipCount = 3,
                    shouldRetryOverlap = { _, _ -> true },
                    onEntry = { entry ->
                        retried.add(entry)
                        entry == "row0"
                    },
                )

            assertTrue(earlyExit)
            assertEquals(listOf("row0"), retried)
        }

        @Test
        fun `does nothing when callback is null or skipCount is zero and process wires helper`() {
            val retried = mutableListOf<String>()
            assertFalse(runFrameOverlapRetries(listOf("row0"), listOf("A"), skipCount = 1, shouldRetryOverlap = null) { retried.add(it); false })
            assertFalse(runFrameOverlapRetries(listOf("row0"), listOf("A"), skipCount = 0, shouldRetryOverlap = { _, _ -> true }) { retried.add(it); false })
            assertTrue(retried.isEmpty())

            var dir: java.io.File? = java.io.File(System.getProperty("user.dir") ?: ".").absoluteFile
            val rel = "android/app/src/main/java/com/steve1316/uma_android_automation/utils/ScrollList.kt"
            while (dir != null && !java.io.File(dir, rel).isFile) dir = dir.parentFile
            val src = java.io.File(dir ?: throw AssertionError("$rel not found"), rel).readText().replace("\r\n", "\n")
            val processBody = src.substringAfter("fun process(")
            val helperIdx = processBody.indexOf("runFrameOverlapRetries(")
            val newEntriesIdx = processBody.indexOf("for (i in skipCount until currentFrameEntries.size)")
            assertTrue(helperIdx in 0 until newEntriesIdx)
            val helperCall = processBody.substring(helperIdx, newEntriesIdx)
            assertTrue(helperCall.contains("shouldRetryOverlap = shouldRetryOverlap"))
            assertTrue(helperCall.contains("skipCount = skipCount"))
            assertTrue(helperCall.contains("lastTermination = ScanTermination.TIMED_OUT_PARTIAL"))
            assertTrue(helperCall.contains("if (overlapExitedEarly) return true"))
        }
    }
}
