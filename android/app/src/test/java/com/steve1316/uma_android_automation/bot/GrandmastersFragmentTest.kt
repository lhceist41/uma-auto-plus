package com.steve1316.uma_android_automation.bot

import com.steve1316.uma_android_automation.types.StatName
import com.steve1316.uma_android_automation.utils.FixturePng
import com.steve1316.uma_android_automation.utils.FragmentStat
import com.steve1316.uma_android_automation.utils.GoddessColor
import com.steve1316.uma_android_automation.utils.SparkPixelSampler
import com.steve1316.uma_android_automation.utils.grandmastersAbsorbConfirmPresent
import com.steve1316.uma_android_automation.utils.grandmastersInsightTreeLearnable
import com.steve1316.uma_android_automation.utils.grandmastersInsightTreePresent
import com.steve1316.uma_android_automation.utils.grandmastersWisdomAcquiredDialogPresent
import com.steve1316.uma_android_automation.utils.grandmastersWisdomReadyOnMain
import com.steve1316.uma_android_automation.utils.grandmastersWisdomReadyOnRaceDay
import com.steve1316.uma_android_automation.utils.predictWisdomColor
import com.steve1316.uma_android_automation.utils.readGrandmastersFragmentSlots
import com.steve1316.uma_android_automation.utils.readGrandmastersInsightTreeWisdomColor
import com.steve1316.uma_android_automation.utils.readGrandmastersTrainingFragments
import com.steve1316.uma_android_automation.utils.readGrandmastersWisdomAcquiredColor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

@DisplayName("Grandmasters fragment/Wisdom readers and MVP absorb policy")
class GrandmastersFragmentTest {
    private fun loadFixture(dir: String, name: String): FixturePng {
        val stream =
            requireNotNull(javaClass.getResourceAsStream("/fixtures/$dir/$name.png")) {
                "missing fixture: /fixtures/$dir/$name.png"
            }
        return stream.use { FixturePng.read(it) }
    }

    private fun sampler(png: FixturePng): SparkPixelSampler = SparkPixelSampler { x, y -> png.getRGB(x, y) }

    @Nested
    @DisplayName("tree slots and Divine Wisdom color prediction")
    inner class TreeSlots {
        @Test
        fun `reads empty, partial, and full 8-slot Fragments sidebars accurately`() {
            val empty = loadFixture("grandmasters", "main_turn_predebut")
            val emptySlots = readGrandmastersFragmentSlots(sampler(empty), empty.width, empty.height)
            assertEquals(List(8) { null }, emptySlots)
            assertNull(predictWisdomColor(emptySlots))

            val four = loadFixture("grandmasters", "main_gm_phase_5turns")
            val fourSlots = readGrandmastersFragmentSlots(sampler(four), four.width, four.height)
            assertEquals(
                listOf(GoddessColor.RED, GoddessColor.YELLOW, GoddessColor.YELLOW, GoddessColor.YELLOW, null, null, null, null),
                fourSlots,
            )
            assertNull(predictWisdomColor(fourSlots))

            val full = loadFixture("grandmasters", "main_wisdom_ready_8slots")
            val fullSlots = readGrandmastersFragmentSlots(sampler(full), full.width, full.height)
            assertEquals(
                listOf(
                    GoddessColor.BLUE,
                    GoddessColor.YELLOW,
                    GoddessColor.YELLOW,
                    GoddessColor.RED,
                    GoddessColor.BLUE,
                    GoddessColor.RED,
                    GoddessColor.YELLOW,
                    GoddessColor.RED,
                ),
                fullSlots,
            )
            assertEquals(GoddessColor.BLUE, predictWisdomColor(fullSlots))
        }

        @Test
        fun `predicts Wisdom color from row-2 crystals and plurality across all 8 fragments, breaking ties to left row-2`() {
            // Row-2 crystals: slot 0 = YELLOW, slot 4 = RED; counts: Y=2, R=4, B=2 -> RED wins.
            val redMajority =
                listOf(
                    GoddessColor.YELLOW,
                    GoddessColor.BLUE,
                    GoddessColor.YELLOW,
                    GoddessColor.BLUE,
                    GoddessColor.RED,
                    GoddessColor.RED,
                    GoddessColor.RED,
                    GoddessColor.RED,
                )
            assertEquals(GoddessColor.RED, predictWisdomColor(redMajority))

            // Row-2 crystals: slot 0 = YELLOW, slot 4 = RED; tie Y=3, R=3, B=2 -> left row-2 (YELLOW) wins.
            val tieYellowLeft =
                listOf(
                    GoddessColor.YELLOW,
                    GoddessColor.BLUE,
                    GoddessColor.YELLOW,
                    GoddessColor.RED,
                    GoddessColor.RED,
                    GoddessColor.YELLOW,
                    GoddessColor.BLUE,
                    GoddessColor.RED,
                )
            assertEquals(GoddessColor.YELLOW, predictWisdomColor(tieYellowLeft))
        }
    }

    @Nested
    @DisplayName("training action fragment badges and x2 markers")
    inner class TrainingBadges {
        @Test
        fun `reads goddess colors, stat icons, and non-x2 state on all three goddess colors`() {
            val png = loadFixture("grandmasters", "training_all_three_colors")
            val reads = readGrandmastersTrainingFragments(sampler(png), png.width, png.height, selectedIndex = 2)
            assertEquals(GoddessColor.BLUE, reads[StatName.SPEED]?.color)
            assertEquals(FragmentStat.GUTS, reads[StatName.SPEED]?.stat)
            assertEquals(false, reads[StatName.SPEED]?.isDouble)

            assertEquals(GoddessColor.RED, reads[StatName.STAMINA]?.color)
            assertEquals(FragmentStat.STAMINA, reads[StatName.STAMINA]?.stat)
            assertEquals(false, reads[StatName.STAMINA]?.isDouble)

            assertEquals(GoddessColor.BLUE, reads[StatName.POWER]?.color)
            assertEquals(false, reads[StatName.POWER]?.isDouble)

            assertEquals(GoddessColor.YELLOW, reads[StatName.GUTS]?.color)
            assertEquals(FragmentStat.SPEED, reads[StatName.GUTS]?.stat)
            assertEquals(false, reads[StatName.GUTS]?.isDouble)

            assertEquals(GoddessColor.RED, reads[StatName.WIT]?.color)
            assertEquals(FragmentStat.SPEED, reads[StatName.WIT]?.stat)
            assertEquals(false, reads[StatName.WIT]?.isDouble)
        }

        @Test
        fun `detects x2 markers on both unselected and selected training facilities without false positives on Guts`() {
            val witX2 = loadFixture("grandmasters", "training_wit_x2")
            val r145 = readGrandmastersTrainingFragments(sampler(witX2), witX2.width, witX2.height, selectedIndex = 0)
            assertEquals(false, r145[StatName.STAMINA]?.isDouble)
            assertEquals(false, r145[StatName.POWER]?.isDouble)
            assertEquals(false, r145[StatName.GUTS]?.isDouble)
            assertEquals(true, r145[StatName.WIT]?.isDouble)
            assertEquals(GoddessColor.RED, r145[StatName.WIT]?.color)
            assertEquals(FragmentStat.SKILL_POINTS, r145[StatName.WIT]?.stat)

            val summerX2 = loadFixture("grandmasters", "training_summer_x2")
            val r175 = readGrandmastersTrainingFragments(sampler(summerX2), summerX2.width, summerX2.height, selectedIndex = 0)
            assertEquals(true, r175[StatName.SPEED]?.isDouble)
            assertEquals(GoddessColor.RED, r175[StatName.SPEED]?.color)
            assertEquals(false, r175[StatName.STAMINA]?.isDouble)
            assertEquals(GoddessColor.BLUE, r175[StatName.STAMINA]?.color)
            assertEquals(FragmentStat.WIT, r175[StatName.STAMINA]?.stat)
            assertEquals(false, r175[StatName.GUTS]?.isDouble)
            assertEquals(true, r175[StatName.WIT]?.isDouble)
            assertEquals(GoddessColor.RED, r175[StatName.WIT]?.color)
        }

        @Test
        fun `fails safe with null fragment reads on an unreadable non-training frame`() {
            val blank = SparkPixelSampler { _, _ -> 0xFF000000.toInt() }
            val reads = readGrandmastersTrainingFragments(blank, 1080, 1920)
            assertTrue(reads.values.all { it == null })
        }
    }

    @Nested
    @DisplayName("Wisdom Ready pill, Wisdom Acquired dialog, Insight Tree, and Absorb Confirm")
    inner class WisdomDialogs {
        @Test
        fun `detects Wisdom Ready pink pill on normal main and race-day main without false positives`() {
            val readyMain = loadFixture("grandmasters", "main_wisdom_ready_8slots")
            assertTrue(grandmastersWisdomReadyOnMain(sampler(readyMain), readyMain.width, readyMain.height))
            assertFalse(grandmastersWisdomReadyOnRaceDay(sampler(readyMain), readyMain.width, readyMain.height))

            val readyRace = loadFixture("grandmasters", "main_raceday_wisdom_ready")
            assertTrue(grandmastersWisdomReadyOnRaceDay(sampler(readyRace), readyRace.width, readyRace.height))
            assertFalse(grandmastersWisdomReadyOnMain(sampler(readyRace), readyRace.width, readyRace.height))

            val readyFinale = loadFixture("grandmasters", "main_gm_finale_race_day")
            assertTrue(grandmastersWisdomReadyOnRaceDay(sampler(readyFinale), readyFinale.width, readyFinale.height))

            val notReady = loadFixture("grandmasters", "main_turn_predebut")
            assertFalse(grandmastersWisdomReadyOnMain(sampler(notReady), notReady.width, notReady.height))
            assertFalse(grandmastersWisdomReadyOnRaceDay(sampler(notReady), notReady.width, notReady.height))
        }

        @Test
        fun `detects Wisdom Acquired dialog and reads Blue, Red, and Yellow goddess colors with zero collision on Quit dialog`() {
            val blue = loadFixture("grandmasters", "wisdom_acquired_blue")
            assertTrue(grandmastersWisdomAcquiredDialogPresent(sampler(blue), blue.width, blue.height))
            assertEquals(GoddessColor.BLUE, readGrandmastersWisdomAcquiredColor(sampler(blue), blue.width, blue.height))

            val red = loadFixture("grandmasters", "wisdom_acquired_red")
            assertTrue(grandmastersWisdomAcquiredDialogPresent(sampler(red), red.width, red.height))
            assertEquals(GoddessColor.RED, readGrandmastersWisdomAcquiredColor(sampler(red), red.width, red.height))

            val yellow = loadFixture("grandmasters", "wisdom_acquired_yellow")
            assertTrue(grandmastersWisdomAcquiredDialogPresent(sampler(yellow), yellow.width, yellow.height))
            assertEquals(GoddessColor.YELLOW, readGrandmastersWisdomAcquiredColor(sampler(yellow), yellow.width, yellow.height))

            val quit = loadFixture("postcareer", "quit_game_dialog")
            assertFalse(grandmastersWisdomAcquiredDialogPresent(sampler(quit), quit.width, quit.height))
        }

        @Test
        fun `distinguishes Learnable vs Active Insight Tree and reads all three Wisdom colors plus Absorb Confirm`() {
            val blueTree = loadFixture("grandmasters", "insight_tree_blue_learnable")
            assertTrue(grandmastersInsightTreePresent(sampler(blueTree), blueTree.width, blueTree.height))
            assertTrue(grandmastersInsightTreeLearnable(sampler(blueTree), blueTree.width, blueTree.height))
            assertEquals(GoddessColor.BLUE, readGrandmastersInsightTreeWisdomColor(sampler(blueTree), blueTree.width, blueTree.height))

            val redTree = loadFixture("grandmasters", "insight_tree_red_learnable")
            assertTrue(grandmastersInsightTreeLearnable(sampler(redTree), redTree.width, redTree.height))
            assertEquals(GoddessColor.RED, readGrandmastersInsightTreeWisdomColor(sampler(redTree), redTree.width, redTree.height))

            val yellowTree = loadFixture("grandmasters", "insight_tree_yellow_learnable")
            assertTrue(grandmastersInsightTreeLearnable(sampler(yellowTree), yellowTree.width, yellowTree.height))
            assertEquals(GoddessColor.YELLOW, readGrandmastersInsightTreeWisdomColor(sampler(yellowTree), yellowTree.width, yellowTree.height))

            val activeTree = loadFixture("grandmasters", "insight_tree_blue_active")
            assertTrue(grandmastersInsightTreePresent(sampler(activeTree), activeTree.width, activeTree.height))
            assertFalse(grandmastersInsightTreeLearnable(sampler(activeTree), activeTree.width, activeTree.height))

            val confirm = loadFixture("grandmasters", "absorb_confirm_blue")
            assertTrue(grandmastersAbsorbConfirmPresent(sampler(confirm), confirm.width, confirm.height))
            assertFalse(grandmastersAbsorbConfirmPresent(sampler(blueTree), blueTree.width, blueTree.height))
        }
    }

    @Nested
    @DisplayName("plain MVP absorb policy")
    inner class AbsorbPolicy {
        @Test
        fun `absorbs Blue and Yellow when ready on a training turn, and holds when resting or on race day`() {
            for (color in listOf(GoddessColor.BLUE, GoddessColor.YELLOW)) {
                val absorb =
                    GrandmastersAbsorbPolicy.decide(
                        GrandmastersAbsorbInput(
                            readyColor = color,
                            slotsFilled = 8,
                            day = 15,
                            energyPercent = 70,
                        ),
                    )
                assertEquals(GrandmastersAbsorbDecision.ABSORB, absorb.decision, "$color on training turn")
                assertTrue(absorb.logLine.contains("[GRANDMASTERS]"), absorb.logLine)

                val holdRest =
                    GrandmastersAbsorbPolicy.decide(
                        GrandmastersAbsorbInput(
                            readyColor = color,
                            slotsFilled = 8,
                            day = 15,
                            energyPercent = 20,
                            isRestingOrInfirmaryTurn = true,
                        ),
                    )
                assertEquals(GrandmastersAbsorbDecision.HOLD, holdRest.decision, "$color when resting")

                val holdRace =
                    GrandmastersAbsorbPolicy.decide(
                        GrandmastersAbsorbInput(
                            readyColor = color,
                            slotsFilled = 8,
                            day = 24,
                            energyPercent = 70,
                            isRaceDayMain = true,
                        ),
                    )
                assertEquals(GrandmastersAbsorbDecision.HOLD, holdRace.decision, "$color on race day")
            }
        }

        @Test
        fun `holds Red near GR, WBC, SWBC, and GM finale and absorbs Red on race-day main screen`() {
            for (day in listOf(21, 45, 70, 76)) {
                val hold =
                    GrandmastersAbsorbPolicy.decide(
                        GrandmastersAbsorbInput(
                            readyColor = GoddessColor.RED,
                            slotsFilled = 8,
                            day = day,
                            energyPercent = 65,
                        ),
                    )
                assertEquals(GrandmastersAbsorbDecision.HOLD, hold.decision, "Red hold on turn $day")
            }

            val absorbRace =
                GrandmastersAbsorbPolicy.decide(
                    GrandmastersAbsorbInput(
                        readyColor = GoddessColor.RED,
                        slotsFilled = 8,
                        day = 48,
                        energyPercent = 65,
                        isRaceDayMain = true,
                    ),
                )
            assertEquals(GrandmastersAbsorbDecision.ABSORB, absorbRace.decision)
            assertTrue(absorbRace.logLine.contains("[GRANDMASTERS]"))

            val absorbFinale =
                GrandmastersAbsorbPolicy.decide(
                    GrandmastersAbsorbInput(
                        readyColor = GoddessColor.RED,
                        slotsFilled = 8,
                        day = 78,
                        energyPercent = 80,
                        isRaceDayMain = true,
                        isGmFinaleRaceDay = true,
                    ),
                )
            assertEquals(GrandmastersAbsorbDecision.ABSORB, absorbFinale.decision)

            val absorbOutside =
                GrandmastersAbsorbPolicy.decide(
                    GrandmastersAbsorbInput(
                        readyColor = GoddessColor.RED,
                        slotsFilled = 8,
                        day = 30,
                        energyPercent = 55,
                    ),
                )
            assertEquals(GrandmastersAbsorbDecision.ABSORB, absorbOutside.decision)
        }

        @Test
        fun `holds safely when ready Wisdom color is unreadable`() {
            val verdict =
                GrandmastersAbsorbPolicy.decide(
                    GrandmastersAbsorbInput(
                        readyColor = null,
                        slotsFilled = 8,
                        day = 30,
                        energyPercent = 80,
                    ),
                )
            assertEquals(GrandmastersAbsorbDecision.HOLD, verdict.decision)
            assertTrue(verdict.logLine.contains("[GRANDMASTERS]"))
        }
    }
}
