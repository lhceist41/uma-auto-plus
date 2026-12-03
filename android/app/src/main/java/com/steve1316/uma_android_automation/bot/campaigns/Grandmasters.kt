package com.steve1316.uma_android_automation.bot.campaigns

import com.steve1316.uma_android_automation.bot.Campaign
import com.steve1316.uma_android_automation.bot.Game

/**
 * Grandmasters scenario ("Grandmasters: Legacies Immortal"): extends the shared [Campaign] loop.
 */
class Grandmasters(game: Game) : Campaign(game) {
    override val capturesFinaleWins: Boolean = false
}
