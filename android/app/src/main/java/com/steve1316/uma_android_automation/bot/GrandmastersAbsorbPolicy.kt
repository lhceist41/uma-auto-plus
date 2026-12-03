package com.steve1316.uma_android_automation.bot

import com.steve1316.uma_android_automation.utils.GoddessColor

enum class GrandmastersAbsorbDecision {
    ABSORB,
    HOLD,
}

data class GrandmastersAbsorbInput(
    val readyColor: GoddessColor?,
    val slotsFilled: Int,
    val day: Int,
    val energyPercent: Int,
    val isRaceDayMain: Boolean = false,
    val isRestingOrInfirmaryTurn: Boolean = false,
    val isGmFinaleRaceDay: Boolean = false,
)

data class GrandmastersAbsorbVerdict(
    val decision: GrandmastersAbsorbDecision,
    val rule: String,
    val logLine: String,
)

/**
 * Plain MVP absorb policy for Grandmasters Divine Wisdom:
 * - Blue (Godolphin) or Yellow (Byerley): absorb when ready unless resting/infirmary or on race day.
 * - Red (Darley): hold near a scenario race (GR/WBC/SWBC/GM) and absorb on the race-day main screen
 *   before entering the race; absorb immediately outside the hold window.
 * - Unreadable color: hold safely without acting blind.
 */
object GrandmastersAbsorbPolicy {
    /** Turns directly preceding or matching scenario races (GR after 24, WBC after 48, SWBC after 72, GM at 78). */
    private val SCENARIO_RACE_MILESTONES = listOf(24, 48, 72, 78)

    /** Hold Red within this many turns before a scenario race milestone so its +35% race bonus lands on race day. */
    private const val RED_RACE_HOLD_WINDOW = 4

    fun turnsUntilNextSpecialRace(day: Int): Int? {
        if (day <= 0) return null
        val next = SCENARIO_RACE_MILESTONES.firstOrNull { it >= day } ?: return null
        return next - day
    }

    fun decide(input: GrandmastersAbsorbInput): GrandmastersAbsorbVerdict {
        val (decision, rule) =
            when (val color = input.readyColor) {
                null -> GrandmastersAbsorbDecision.HOLD to "unreadable_color"
                GoddessColor.BLUE, GoddessColor.YELLOW ->
                    when {
                        input.isRestingOrInfirmaryTurn -> GrandmastersAbsorbDecision.HOLD to "blue_yellow_hold_rest_or_infirmary"
                        input.isRaceDayMain || input.isGmFinaleRaceDay -> GrandmastersAbsorbDecision.HOLD to "blue_yellow_hold_race_day"
                        else -> GrandmastersAbsorbDecision.ABSORB to "blue_yellow_absorb_ready"
                    }
                GoddessColor.RED -> {
                    val turnsToRace = turnsUntilNextSpecialRace(input.day)
                    when {
                        input.isRaceDayMain || input.isGmFinaleRaceDay -> GrandmastersAbsorbDecision.ABSORB to "red_absorb_on_race_day"
                        turnsToRace == 0 -> GrandmastersAbsorbDecision.ABSORB to "red_absorb_on_scenario_race_turn"
                        turnsToRace != null && turnsToRace in 1..RED_RACE_HOLD_WINDOW ->
                            GrandmastersAbsorbDecision.HOLD to "red_hold_for_scenario_race"
                        else -> GrandmastersAbsorbDecision.ABSORB to "red_absorb_outside_hold_window"
                    }
                }
            }
        val colorLabel = input.readyColor?.let { "${it.name}(${it.displayName})" } ?: "UNKNOWN"
        val logLine =
            "[GRANDMASTERS] [ABSORB] decision=$decision color=$colorLabel slots=${input.slotsFilled}/8 " +
                "day=${input.day} energy=${input.energyPercent}% raceDay=${input.isRaceDayMain} rule=$rule"
        return GrandmastersAbsorbVerdict(decision = decision, rule = rule, logLine = logLine)
    }
}
