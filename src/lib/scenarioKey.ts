/**
 * Scenario key normalization.
 *
 * The Grand Concert scenario ("Brighter Together Our Grand Concert", community name "Grand
 * Live") reaches us under several spellings: the community name, the punctuated title variants
 * pre-launch research predicted, the unpunctuated form the Global client actually renders, and
 * the client's own internal name ("Our Grand Concert", which is also the name of its
 * inheritance spark). All of them must resolve to one key before the string is persisted,
 * hashed into the launch identity, matched against presets, or compared on the Kotlin side --
 * otherwise a career could be persisted under one spelling and launched under another, which is
 * precisely the class of drift the Start persistence barrier exists to prevent.
 *
 * The Kotlin mirror of this lives in `bot/GrandConcertScenario.kt`; the two alias lists and the
 * fold are kept identical and are pinned by tests on both sides.
 */

/** The canonical Grand Concert key: short and human-readable, like the existing scenario keys. */
export const GRAND_CONCERT_KEY = "Grand Concert"

/** The canonical Grandmasters key, matched by Kotlin and scenario data. */
export const GRANDMASTERS_KEY = "Grandmasters"

/** The title as the Global client renders it (two lines, no colon, no exclamation mark).
 * Display only -- never a persistence key. */
export const GRAND_CONCERT_DISPLAY_TITLE = "Brighter Together Our Grand Concert"

/** The Grandmasters title as rendered on the Scenario Select card. Display only. */
export const GRANDMASTERS_DISPLAY_TITLE = "Grandmasters: Legacies Immortal"

/** Every spelling that must resolve to {@link GRAND_CONCERT_KEY}. */
export const GRAND_CONCERT_ALIASES = [
    "Grand Concert",
    "Grand Live",
    "Our Grand Concert",
    "Brighter Together Our Grand Concert",
    "Brighter Together! Our Grand Concert",
    "Brighter Together: Our Grand Concert",
]

/** Every spelling that must resolve to {@link GRANDMASTERS_KEY}. */
export const GRANDMASTERS_ALIASES = [
    "Grandmasters",
    "Grand Masters",
    "Grandmasters Legacies Immortal",
    "Grandmasters: Legacies Immortal",
    "Grandmasters - Legacies Immortal",
    "Grand Masters Legacies Immortal",
    "Grand Masters: Legacies Immortal",
    "Grand Masters - Legacies Immortal",
    "Legacies Immortal",
]

/** Casing, punctuation, and whitespace are all OCR- and localisation-fragile, so the fold keeps
 * only letters and digits. */
const fold = (text: string): string => text.toLowerCase().replace(/[^a-z0-9]/g, "")

const FOLDED_ALIASES = new Set(GRAND_CONCERT_ALIASES.map(fold))
const FOLDED_GRANDMASTERS_ALIASES = new Set(GRANDMASTERS_ALIASES.map(fold))

/**
 * Resolves any accepted Grand Concert or Grandmasters spelling to its canonical key, and leaves
 * every other scenario string untouched (including the empty string, so "unset" stays distinguishable).
 */
export const normalizeScenarioKey = (raw: string | null | undefined): string => {
    const trimmed = (raw ?? "").trim()
    if (trimmed === "") return trimmed
    const key = fold(trimmed)
    if (FOLDED_ALIASES.has(key)) return GRAND_CONCERT_KEY
    if (FOLDED_GRANDMASTERS_ALIASES.has(key)) return GRANDMASTERS_KEY
    return trimmed
}

/** True when the string names the Grand Concert scenario under any accepted spelling. */
export const isGrandConcert = (raw: string | null | undefined): boolean => normalizeScenarioKey(raw) === GRAND_CONCERT_KEY

/** True when the string names the Grandmasters scenario under any accepted spelling. */
export const isGrandmasters = (raw: string | null | undefined): boolean => normalizeScenarioKey(raw) === GRANDMASTERS_KEY

/**
 * Every capability is on for every scenario, Grand Concert included. A concert
 * screen the bot cannot drive stops the run and the queue with the career preserved.
 */
export interface ScenarioCapabilities {
    /** Multi-run queues require unattended completion. */
    runQueue: boolean
    /** Trainee rotation is a queue feature and inherits the same requirement. */
    rotation: boolean
    /** Automatic TP restore exists to keep a queue fed; pointless without a queue. */
    tpRestore: boolean
    /** Single supervised runs are allowed. */
    singleRun: boolean
}

export const scenarioCapabilities = (_raw: string | null | undefined): ScenarioCapabilities => ({
    runQueue: true,
    rotation: true,
    tpRestore: true,
    singleRun: true,
})

/** Player-facing note shown on Home while Grand Concert is selected. */
export const GRAND_CONCERT_WARNING =
    "Grand Concert plays unattended: training, races, events, skills, the Lesson shop, all five concerts, the " +
    "career-end sequence, and the spark selection. Run queues, trainee rotation, and automatic TP restore all work " +
    "here as they do in the other scenarios. If the Lesson shop reaches a screen it does not recognize, it backs " +
    "out safely and tries again later. If a concert screen still is not recognized after a few retries, it stops " +
    "the run with the career preserved, and the rest of the queue stops with it. Handle that screen in the game, " +
    "then press Start in UMA Auto+ and tap the overlay button to finish the career."
