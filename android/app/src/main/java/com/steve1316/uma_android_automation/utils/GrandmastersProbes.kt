package com.steve1316.uma_android_automation.utils

import kotlin.math.abs

/**
 * Pixel probes, verified 1080x1920 geometry, and pure policy helpers for Grandmasters screens.
 * Every probe runs through [SparkPixelSampler] so runtime bitmaps and JUnit PNG fixtures execute
 * the exact same code path.
 */
object GrandmastersGeometry {
    /** Special-race main screen (GR / WBC / SWBC) Race Day button center. */
    const val SPECIAL_RACE_BUTTON_X = 710
    const val SPECIAL_RACE_BUTTON_Y = 1620

    /** Paddock View Results gold padlock bounding box (top-left corner of the locked button). */
    const val PADLOCK_X_MIN = 225
    const val PADLOCK_X_MAX = 270
    const val PADLOCK_Y_MIN = 1690
    const val PADLOCK_Y_MAX = 1740

    /** Option row top Y coordinates on "Those Who Ran Before" (Godolphin, Darley, Byerley). */
    val GODDESS_CHOICE_ROW_TOP_YS = listOf(874, 1072, 1270)
}

val GRANDMASTERS_GODDESS_CHOICE_NAMES = listOf("Godolphin Barb", "Darley Arabian", "Byerley Turk")

private fun gmMeanRgb(sampler: SparkPixelSampler, x: Int, y: Int, width: Int, height: Int): Triple<Int, Int, Int> {
    var rs = 0
    var gs = 0
    var bs = 0
    var count = 0
    for (dy in -1..1) {
        val py = (y + dy).coerceIn(0, height - 1)
        for (dx in -1..1) {
            val px = (x + dx).coerceIn(0, width - 1)
            val argb = sampler.argb(px, py)
            rs += (argb ushr 16) and 0xFF
            gs += (argb ushr 8) and 0xFF
            bs += argb and 0xFF
            count++
        }
    }
    return Triple(rs / count, gs / count, bs / count)
}

private fun gmScaleX(x: Int, width: Int): Int = (x * width / 1080.0).toInt().coerceIn(0, width - 1)

private fun gmScaleY(y: Int, band: ScreenBand, width: Int, height: Int): Int =
    gameY(y.toDouble(), band, width, height).toInt().coerceIn(0, height - 1)

/**
 * Recognizes the standalone Grandmasters special race day main screen (Growth Race, WBC, SWBC),
 * which removes the turn/energy header and shows only Skills (left) and the pink GR/WBC/SWBC
 * Race Day button (right).
 */
fun grandmastersSpecialRaceMainPresent(sampler: SparkPixelSampler, width: Int, height: Int): Boolean {
    if (width < 720 || height < 1280) return false
    val (r1, g1, b1) = gmMeanRgb(sampler, gmScaleX(180, width), gmScaleY(1660, ScreenBand.BOTTOM, width, height), width, height)
    val (r2, g2, b2) = gmMeanRgb(sampler, gmScaleX(420, width), gmScaleY(1660, ScreenBand.BOTTOM, width, height), width, height)
    val skillsCyan = (g1 >= 170 && b1 >= 190 && r1 <= 90) && (g2 >= 170 && b2 >= 190 && r2 <= 100)
    if (!skillsCyan) return false

    val (rr1, rg1, rb1) = gmMeanRgb(sampler, gmScaleX(640, width), gmScaleY(1510, ScreenBand.BOTTOM, width, height), width, height)
    val (rr2, rg2, rb2) = gmMeanRgb(sampler, gmScaleX(840, width), gmScaleY(1510, ScreenBand.BOTTOM, width, height), width, height)
    val ribbonRed = (rr1 >= 200 && rg1 <= 90 && rb1 <= 90) && (rr2 >= 170 && rg2 <= 90 && rb2 <= 90)
    if (!ribbonRed) return false

    val (pr, pg, pb) = gmMeanRgb(sampler, gmScaleX(860, width), gmScaleY(1660, ScreenBand.BOTTOM, width, height), width, height)
    val btnPink = pr >= 220 && pb >= 130 && pr - pg >= 90
    if (!btnPink) return false

    val (fr, fg, fb) = gmMeanRgb(sampler, gmScaleX(965, width), gmScaleY(1215, ScreenBand.BOTTOM, width, height), width, height)
    return fr >= 235 && fg >= 235 && fb >= 235
}

/**
 * True when the paddock View Results button shows the gold padlock and darkened disabled body
 * (WBC, SWBC, and Grandmasters finale paddocks). False on unlocked Growth Race and normal races.
 */
fun grandmastersViewResultsLocked(sampler: SparkPixelSampler, width: Int, height: Int): Boolean {
    if (width < 720 || height < 1280) return false
    val (br, bg, bb) = gmMeanRgb(sampler, gmScaleX(340, width), gmScaleY(1715, ScreenBand.BOTTOM, width, height), width, height)
    val darkGreyBody = br <= 180 && bg <= 180 && bb <= 180 && abs(br - bg) <= 15 && abs(bg - bb) <= 15
    if (!darkGreyBody) return false

    val x0 = gmScaleX(GrandmastersGeometry.PADLOCK_X_MIN, width)
    val x1 = gmScaleX(GrandmastersGeometry.PADLOCK_X_MAX, width)
    val y0 = gmScaleY(GrandmastersGeometry.PADLOCK_Y_MIN, ScreenBand.BOTTOM, width, height)
    val y1 = gmScaleY(GrandmastersGeometry.PADLOCK_Y_MAX, ScreenBand.BOTTOM, width, height)
    var goldCount = 0
    for (y in y0..y1 step 2) {
        for (x in x0..x1 step 2) {
            val argb = sampler.argb(x, y)
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            if (r >= 210 && g >= 160 && b <= 90) goldCount++
        }
    }
    return goldCount >= 6
}

/**
 * True when the screen shows the Grandmasters 3-goddess choice Main Scenario Event
 * ("Those Who Ran Before"): red FINISHED box at top-left, bright green Main Scenario Event
 * banner, and three white option cards.
 */
fun grandmastersThoseWhoRanBeforeScreenPresent(sampler: SparkPixelSampler, width: Int, height: Int): Boolean {
    if (width < 720 || height < 1280) return false
    val (fr, fg, fb) = gmMeanRgb(sampler, gmScaleX(115, width), gmScaleY(225, ScreenBand.TOP, width, height), width, height)
    if (!(fr >= 190 && fg <= 110 && fb <= 110)) return false

    val (g1r, g1g, g1b) = gmMeanRgb(sampler, gmScaleX(600, width), gmScaleY(390, ScreenBand.TOP, width, height), width, height)
    val (g2r, g2g, g2b) = gmMeanRgb(sampler, gmScaleX(700, width), gmScaleY(390, ScreenBand.TOP, width, height), width, height)
    val mseGreen = (g1g >= 180 && g1g - g1b >= 130 && g1r <= 170) && (g2g >= 180 && g2g - g2b >= 130 && g2r <= 170)
    if (!mseGreen) return false

    return GrandmastersGeometry.GODDESS_CHOICE_ROW_TOP_YS.all { topY ->
        val (r, g, b) = gmMeanRgb(sampler, gmScaleX(540, width), gmScaleY(topY + 14, ScreenBand.MIDDLE, width, height), width, height)
        r >= 235 && g >= 235 && b >= 235
    }
}

/**
 * Returns the 0-based indices of rows on "Those Who Ran Before" (0=Godolphin, 1=Darley, 2=Byerley)
 * displaying the Level 4+ goddess charm icon beside the horseshoe.
 */
fun grandmastersThoseWhoRanBeforeCharmedRows(sampler: SparkPixelSampler, width: Int, height: Int): Set<Int> {
    if (width < 720 || height < 1280) return emptySet()
    val charmed = mutableSetOf<Int>()
    val x0 = gmScaleX(135, width)
    val x1 = gmScaleX(220, width)
    GrandmastersGeometry.GODDESS_CHOICE_ROW_TOP_YS.forEachIndexed { idx, topY ->
        val y0 = gmScaleY(topY + 25, ScreenBand.MIDDLE, width, height)
        val y1 = gmScaleY(topY + 115, ScreenBand.MIDDLE, width, height)
        var saturated = 0
        for (y in y0..y1 step 2) {
            for (x in x0..x1 step 2) {
                val argb = sampler.argb(x, y)
                val r = (argb ushr 16) and 0xFF
                val g = (argb ushr 8) and 0xFF
                val b = argb and 0xFF
                val mx = maxOf(r, g, b)
                val mn = minOf(r, g, b)
                if (mx > 40 && (mx - mn) * 255 / mx >= 60) saturated++
            }
        }
        // Charmed row carries a bright oval emblem (~1050+ sampled pixels); uncharmed text-only rows read ~240.
        if (saturated >= 500) charmed.add(idx)
    }
    return charmed
}

/**
 * Chooses the option index (0=Godolphin Blue, 1=Darley Red, 2=Byerley Yellow) on "Those Who Ran Before".
 * Among Level 4+ charmed goddesses, prefers Darley (Wisdom of the Sun) > Byerley (Wisdom of the Earth) >
 * Godolphin (Wisdom of the Sea). When no goddess is Level 4+, defaults to Darley (option 1).
 */
fun selectThoseWhoRanBeforeOption(charmedRows: Set<Int>): Int =
    when {
        1 in charmedRows -> 1
        2 in charmedRows -> 2
        0 in charmedRows -> 0
        else -> 1
    }

/** Action for the auto-opening Try Again dialog on a non-fatal Grandmasters special/finale race loss. */
enum class GrandmastersTryAgainAction {
    USE_FREE_RETRY,
    USE_ALARM_CLOCK,
    CANCEL_AND_CONTINUE,
    DEFER_TO_STANDARD,
}

/**
 * Decides how Grandmasters handles the Try Again dialog while strictly respecting Alarm Clock settings.
 * A loss on GR, WBC, SWBC, or the Grandmasters finale is non-fatal (cancelling continues the career),
 * so declining a retry must cancel cleanly without aborting the career or spending an Alarm Clock.
 */
fun decideGrandmastersTryAgain(
    isNonFatalScenarioRace: Boolean,
    disableRaceRetries: Boolean,
    enableFreeRaceRetry: Boolean,
    freeRetryShown: Boolean,
    alarmClockPolicySkipped: Boolean,
    retriesThisRace: Int,
    raceRetriesRemaining: Int,
    maxRetriesPerRace: Int,
): GrandmastersTryAgainAction {
    if (!isNonFatalScenarioRace) return GrandmastersTryAgainAction.DEFER_TO_STANDARD
    if (disableRaceRetries) {
        return if (enableFreeRaceRetry && freeRetryShown) {
            GrandmastersTryAgainAction.USE_FREE_RETRY
        } else {
            GrandmastersTryAgainAction.CANCEL_AND_CONTINUE
        }
    }
    if (alarmClockPolicySkipped) return GrandmastersTryAgainAction.CANCEL_AND_CONTINUE
    val allowed = retriesThisRace < maxRetriesPerRace && raceRetriesRemaining > 0
    return if (allowed) GrandmastersTryAgainAction.USE_ALARM_CLOCK else GrandmastersTryAgainAction.CANCEL_AND_CONTINUE
}
