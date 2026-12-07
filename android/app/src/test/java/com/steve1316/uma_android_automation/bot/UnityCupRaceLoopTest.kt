package com.steve1316.uma_android_automation.bot

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.io.File

@DisplayName("Unity Cup race event loop termination")
class UnityCupRaceLoopTest {
    private val unityCup by lazy { sourceFile("bot/campaigns/UnityCup.kt").readText().replace("\r\n", "\n") }

    @Test
    fun `timeout check runs before dialog and button branches so a lingering control cannot pin the loop`() {
        val loop = unityCup.substringAfter("while (true) {").substringBefore("\n    }\n")
        val timeoutIdx = loop.indexOf("if (System.currentTimeMillis() - startTime > executionTimeThresholdMs) {")
        val bitmapIdx = loop.indexOf("val sourceBitmap: Bitmap = game.imageUtils.getSourceBitmap()")
        val dialogsIdx = loop.indexOf("handleDialogs() is DialogHandlerResult.Handled")
        val seeAllIdx = loop.indexOf("ButtonUnityCupSeeAllRaceResults.check(")
        assertTrue(timeoutIdx >= 0, "Unity Cup race loop must check executionTimeThresholdMs at the top of while (true)")
        assertTrue(
            timeoutIdx < bitmapIdx && bitmapIdx < dialogsIdx && dialogsIdx < seeAllIdx,
            "timeout check must precede bitmap capture, dialogs, and See All Race Results so lingering controls cannot starve it",
        )
        val timeoutBlock = loop.substring(timeoutIdx, bitmapIdx)
        assertTrue(timeoutBlock.contains("resetOpponentSelection()"), "timeout abort must reset opponent selection state")
        assertTrue(timeoutBlock.contains("return false"), "timeout abort must return false to Campaign.process()")
    }

    @Test
    fun `main race restart or budget failure exits Unity Cup loop immediately and failed clicks yield`() {
        val loop = unityCup.substringAfter("while (true) {").substringBefore("\n    }\n")
        val seeAllBranch = loop.substringAfter("ButtonUnityCupSeeAllRaceResults.check(").substringBefore("IconUnityCupRaceEndLogo.check(")
        val runRaceCheck = seeAllBranch.indexOf("if (!racing.runRaceWithRetries()) {")
        assertTrue(runRaceCheck >= 0, "Unity Cup must check the boolean return of racing.runRaceWithRetries()")
        val failBlock = seeAllBranch.substring(runRaceCheck, seeAllBranch.indexOf("}", runRaceCheck))
        assertTrue(failBlock.contains("resetOpponentSelection()"), "failed main race must reset opponent selection state")
        assertTrue(failBlock.contains("return false"), "failed main race must return false immediately so Campaign can recover")
        assertTrue(
            seeAllBranch.indexOf("startTime = System.currentTimeMillis()", runRaceCheck) > runRaceCheck,
            "a completed main race must refresh startTime so post-race cleanup keeps a full window",
        )
        val waitCount = Regex(Regex.escape("game.wait(0.5, skipWaitingForLoading = true)")).findAll(seeAllBranch).count()
        assertTrue(waitCount == 3, "all three failed Watch/SeeAll/checkDisabled paths must yield cleanly (found $waitCount)")
    }

    private fun sourceFile(relative: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(8) {
            for (candidate in listOf(File(dir, "src/main/java/com/steve1316/uma_android_automation/$relative"), File(dir, "android/app/src/main/java/com/steve1316/uma_android_automation/$relative"))) {
                if (candidate.isFile) return candidate
            }
            dir = dir?.parentFile
        }
        throw AssertionError("missing $relative")
    }
}
