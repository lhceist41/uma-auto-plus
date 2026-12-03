package com.steve1316.uma_android_automation.bot

import com.steve1316.uma_android_automation.types.StatName

/**
 * Pure, Android-free model for the Grandmasters scenario ("Grandmasters: Legacies Immortal").
 */
object GrandmastersScenario {
    /** Canonical scenario key persisted in settings, matched by presets, and dispatched by [Game]. */
    const val KEY = "Grandmasters"

    /** Every spelling that resolves to [KEY], including spaced and subtitle variants. */
    val ALIASES =
        listOf(
            "Grandmasters",
            "Grand Masters",
            "Grandmasters Legacies Immortal",
            "Grandmasters: Legacies Immortal",
            "Grandmasters - Legacies Immortal",
            "Grand Masters Legacies Immortal",
            "Grand Masters: Legacies Immortal",
            "Grand Masters - Legacies Immortal",
            "Legacies Immortal",
        )

    /**
     * Base stat caps from the scenario attribute cap table (1200 + 300/200/300/100/100).
     * Inherited blue sparks raise individual stat caps above these base floors per career.
     */
    fun baseStatCap(statName: StatName): Int =
        when (statName) {
            StatName.SPEED -> 1500
            StatName.STAMINA -> 1400
            StatName.POWER -> 1500
            StatName.GUTS -> 1300
            StatName.WIT -> 1300
        }

    fun normalizeScenarioKey(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return trimmed
        val folded = fold(trimmed)
        return if (ALIASES.any { fold(it) == folded }) KEY else trimmed
    }

    fun matches(raw: String?): Boolean = normalizeScenarioKey(raw) == KEY

    private fun fold(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }
}
