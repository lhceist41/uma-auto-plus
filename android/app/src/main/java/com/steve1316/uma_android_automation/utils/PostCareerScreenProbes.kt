package com.steve1316.uma_android_automation.utils

import kotlin.math.abs

/**
 * OCR-free structural probes for the benign reward overlays the game injects after a career
 * completes, while a limited-time event is running, on the way back to Home.
 *
 * Measured on the live 2026-08-19 capture (the failure-camera frame the navigator gave up on
 * after a COMPLETE Grand Concert career: five straight UNKNOWNs stopped the queue one step past
 * [CAREER_END]). The frame is mirrored under src/test/resources/fixtures/postcareer with a
 * provenance file, converted from the failure camera's OpenCV BGR byte order to true RGB so its
 * pixels match what the runtime [SparkPixelSampler] reads from a Bitmap. Pinned by a fixture test.
 *
 * Android-free on purpose: the runtime wraps a Bitmap in a [SparkPixelSampler] (the generic ARGB
 * pixel accessor the navigator already builds for its other structural probes), the JUnit fixture
 * wraps a decoded PNG.
 */
object PostCareerScreenProbes {
    // The event-points "REWARDS" summary is a full-screen, button-less, tap-to-advance overlay: no
    // Next/OK/Close/Confirm template and no dialog gradient, so it matches nothing in the
    // navigator's cascade and falls through to UNKNOWN. Its fingerprint is two full-width lime
    // section-header bars - one under "Event Points obtained", one under "Progress" - painted in a
    // uniform (117,201,12) that nothing else in the between-run flow spans the whole width with at
    // these rows. BOTH bars are required, so a lone green accent elsewhere cannot trip it.
    private const val HEADER_GREEN_R = 117
    private const val HEADER_GREEN_G = 201
    private const val HEADER_GREEN_B = 12

    // Bar mid-row centers as a fraction of a 1920-tall capture (header 1 ~0.224, header 2 ~0.533).
    private val HEADER_ROW_FRACTIONS = listOf(0.224, 0.533)

    // Sample columns spanning the bar interior only: the far left carries the white heading text
    // and the far right carries the "//" glyph and the rounded end, both over background.
    private val HEADER_SAMPLE_X_FRACTIONS = listOf(0.20, 0.30, 0.40, 0.50, 0.60, 0.70, 0.80, 0.88)

    // Allow a couple of stray interior samples per bar (an anti-aliased text pixel, a compression
    // ring) without dropping the match; the solid interior reads a clean 8/8 on the live capture.
    private const val MIN_GREEN_HITS_PER_ROW = 7

    /**
     * True when the current frame is the event-period "REWARDS" points summary. Gated on the
     * supported 1080x1920 game surface (the row/column fractions are calibrated to it), then a
     * majority green read on each of the two header bars.
     */
    fun isEventPointsRewardsSummary(sampler: SparkPixelSampler, width: Int, height: Int): Boolean {
        if (width < 1080 || height < 1840) return false
        for (rowFraction in HEADER_ROW_FRACTIONS) {
            val y = (height * rowFraction).toInt()
            var hits = 0
            for (xFraction in HEADER_SAMPLE_X_FRACTIONS) {
                val x = (width * xFraction).toInt()
                if (isHeaderGreen(sampler.argb(x, y))) hits++
            }
            if (hits < MIN_GREEN_HITS_PER_ROW) return false
        }
        return true
    }

    private fun isHeaderGreen(argb: Int): Boolean {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return abs(r - HEADER_GREEN_R) <= 40 &&
            abs(g - HEADER_GREEN_G) <= 30 &&
            abs(b - HEADER_GREEN_B) <= 40
    }

    // Calibrated on the live 1080x1920 "EVOLVED! <skill>" cut-in captures (both with and without
    // the pulsing "TAP" bar visible). Three independent bands must all match so neither a pink
    // skill card nor a yellow banner alone can trip the probe:
    // 1. Angled bright-yellow "EVOLVED!" badge at left-lower-middle (live: ~647 hits).
    // 2. Wide tilted pink skill-name banner spanning across the lower band (live: ~59%).
    // 3. Radiant pink/magenta upper backdrop along the left and right edges, clear of the
    //    centered trainee portrait (live: ~97%).
    private const val MIN_EVOLVED_BADGE_YELLOW_HITS = 150
    private const val MIN_EVOLVED_BANNER_PINK_RATIO = 0.35
    private const val MIN_EVOLVED_BACKDROP_PINK_RATIO = 0.55

    /**
     * True when the current frame is the full-screen "EVOLVED! <skill>" cut-in shown after
     * confirming Skill Evolution. Gated on the supported 1080x1920 surface and requires the
     * yellow "EVOLVED!" badge, tilted pink skill banner, and pink/magenta upper backdrop.
     */
    fun isSkillEvolutionCutIn(sampler: SparkPixelSampler, width: Int, height: Int): Boolean {
        if (width < 1080 || height < 1840) return false

        val badgeX0 = (width * 0.02).toInt()
        val badgeX1 = (width * 0.43).toInt()
        val badgeY0 = (height * 0.635).toInt()
        val badgeY1 = (height * 0.705).toInt()
        var yellowHits = 0
        var y = badgeY0
        while (y < badgeY1) {
            var x = badgeX0
            while (x < badgeX1) {
                if (isCutInBadgeYellow(sampler.argb(x, y))) yellowHits++
                x += 3
            }
            y += 3
        }
        if (yellowHits < MIN_EVOLVED_BADGE_YELLOW_HITS) return false

        val bannerX0 = (width * 0.05).toInt()
        val bannerX1 = (width * 0.95).toInt()
        val bannerY0 = (height * 0.66).toInt()
        val bannerY1 = (height * 0.84).toInt()
        var bannerPink = 0
        var bannerTotal = 0
        y = bannerY0
        while (y < bannerY1) {
            var x = bannerX0
            while (x < bannerX1) {
                bannerTotal++
                if (isCutInBannerPink(sampler.argb(x, y))) bannerPink++
                x += 10
            }
            y += 6
        }
        if (bannerTotal == 0 || bannerPink.toDouble() / bannerTotal.toDouble() < MIN_EVOLVED_BANNER_PINK_RATIO) {
            return false
        }

        val leftX0 = (width * 0.02).toInt()
        val leftX1 = (width * 0.20).toInt()
        val rightX0 = (width * 0.80).toInt()
        val rightX1 = (width * 0.98).toInt()
        val topY0 = (height * 0.05).toInt()
        val topY1 = (height * 0.30).toInt()
        var bgPink = 0
        var bgTotal = 0
        y = topY0
        while (y < topY1) {
            var x = leftX0
            while (x < leftX1) {
                bgTotal++
                if (isCutInBackdropPink(sampler.argb(x, y))) bgPink++
                x += 10
            }
            x = rightX0
            while (x < rightX1) {
                bgTotal++
                if (isCutInBackdropPink(sampler.argb(x, y))) bgPink++
                x += 10
            }
            y += 10
        }
        return bgTotal > 0 && bgPink.toDouble() / bgTotal.toDouble() >= MIN_EVOLVED_BACKDROP_PINK_RATIO
    }

    private fun isCutInBadgeYellow(argb: Int): Boolean {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return r >= 220 && g >= 195 && b <= 110
    }

    private fun isCutInBannerPink(argb: Int): Boolean {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return r >= 230 && g in 120..210 && b in 160..235 && r > g + 40
    }

    private fun isCutInBackdropPink(argb: Int): Boolean {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return r >= 150 && b >= 120 && r > g + 35 && b > g + 25
    }
}
