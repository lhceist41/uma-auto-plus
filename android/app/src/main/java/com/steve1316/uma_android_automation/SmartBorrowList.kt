package com.steve1316.uma_android_automation

/**
 * Ordered borrow priorities for the queue's friend-slot fill: the highest entry found anywhere
 * in the Borrow Card list wins. Entries are the full "[Outfit] Character" names exactly as the
 * picker rows render them; matching runs through [borrowRowMatchesPreference], so case,
 * brackets, line breaks, and decorations are ignored. An entry that never appears in a player's
 * pool simply never matches, which makes extending this list free.
 *
 * Ordering is the community meta for a general-purpose borrow: the speed staple first, then the
 * stamina/wit/friend staples, then solid alternatives, with the Group cards last (they mainly
 * matter to dating-schedule users, who can pin one via runQueue.preferredBorrowName - a
 * non-empty value is treated as priority zero ahead of this list).
 */
internal object SmartBorrowList {
    val priority = listOf(
        "[Fire at My Heels] Kitasan Black",
        "[Sentimental Flare ♪] Maruzensky",
        "[Piece of Mind] Super Creek",
        "[Wave of Gratitude] Fine Motion",
        "[Tracen Reception] Tazuna Hayakawa",
        "[Beyond This Shining Moment] Silence Suzuka",
        "[Touching Sleeves Is Good Luck! ♪] Matikanefukukitaru",
        "[The Ghost Finds Halloween Magic] Mihono Bourbon",
        "[Passing the Dream On] Team Sirius",
        "[Esteemed and Adored] Heirs to the Throne",
    )
}

/**
 * The highest-priority entry present among [rowTexts]: returns (entry index, row index) with the
 * lowest entry index winning, or null when nothing matches. Pure so it is unit-testable.
 */
internal fun smartBorrowBestMatch(rowTexts: List<String>, priority: List<String> = SmartBorrowList.priority): Pair<Int, Int>? {
    for ((entryIdx, entry) in priority.withIndex()) {
        val rowIdx = rowTexts.indexOfFirst { borrowRowMatchesPreference(it, entry) }
        if (rowIdx >= 0) return entryIdx to rowIdx
    }
    return null
}

/**
 * Resolves the priority-zero preferred borrow name for a launch. When trainee rotation is active and
 * the slot carries a non-blank override (`general.appliedRotationPreferredBorrowName`), that override
 * takes precedence; otherwise `runQueue.preferredBorrowName` applies. Non-rotation runs ignore any
 * leftover rotation override.
 */
internal fun resolvePreferredBorrowName(
    rotationActive: Boolean,
    rotationBorrowName: String,
    queueBorrowName: String,
): String? {
    if (rotationActive) {
        rotationBorrowName.trim().takeIf { it.isNotEmpty() }?.let { return it }
    }
    return queueBorrowName.trim().takeIf { it.isNotEmpty() }
}

/**
 * The character part of a borrow entry or row text: whatever follows the outfit's closing
 * bracket, falling back to the last line for bracketless OCR reads. The game's duplicate rule
 * is per CHARACTER, not per card, so exclusions must strip the outfit.
 */
internal fun borrowEntryCharacter(entry: String): String {
    val afterBracket = entry.substringAfterLast(']', "").trim()
    if (afterBracket.isNotEmpty()) return afterBracket
    return entry.trim().lines().last().trim()
}

/**
 * [priorities] minus every entry whose character is in [excludedCharacters] (any outfit of an
 * excluded character goes - the deck clash is character-wide). Exclusion names match through
 * [borrowRowMatchesPreference], so OCR-derived names work too.
 */
internal fun filterBorrowPriorities(priorities: List<String>, excludedCharacters: Collection<String>): List<String> =
    priorities.filter { entry -> excludedCharacters.none { borrowRowMatchesPreference(entry, it) } }

/**
 * Whether a borrow candidate's character is the ACTIVE TRAINEE herself. The game refuses such a
 * deck outright ("Includes a character identical to the Trainee.", Start Career disabled), so a
 * candidate that trips this must never be selected - a live queue burned a whole run on it.
 *
 * [traineeTarget] accepts every identity form the launch paths carry: a bare character
 * ("Super Creek"), an outfit-prefixed banner ("[Saintly Jade Cleric] Grass Wonder"), or an
 * OCR-noisy variant; the outfit/title part is stripped and the comparison runs on normalized
 * character text, so outfits, brackets, spacing, and punctuation never matter. Distinct
 * characters sharing a leading word ("Gold Ship" vs "Gold City") do not cross-match because the
 * FULL character name must appear in the row.
 */
internal fun borrowCandidateConflictsWithTrainee(rowText: String, traineeTarget: String): Boolean {
    val traineeCharacter = borrowEntryCharacter(traineeTarget)
    return traineeCharacter.isNotEmpty() && borrowRowMatchesPreference(rowText, traineeCharacter)
}

/**
 * Whether OCR text reads as the game's trainee-conflict formation message
 * ("Includes a character identical to the Trainee."). Normalized-substring over the stable core
 * of the sentence with the i/l glyph fold the game font forces on OCR (the same confusion
 * TraineeNameMatcher folds), so casing, punctuation, line breaks, and I/l swaps are tolerated.
 */
internal fun isTraineeConflictMessage(text: String): Boolean {
    val norm = text.lowercase().filter { it.isLetterOrDigit() }.replace('l', 'i')
    return norm.contains("identicaitothetrainee") || norm.contains("characteridenticaitothe")
}
