package com.steve1316.uma_android_automation.types

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("SkillListEntry simulated purchase rollback")
class SkillListEntryRollbackTest {
    private fun skillData(
        id: Int,
        name: String,
        iconId: Int,
        cost: Int,
        upgrade: Int? = null,
        downgrade: Int? = null,
    ) = SkillData(
        id = id,
        name = name,
        description = "",
        iconId = iconId,
        cost = cost,
        evalPt = 200,
        condition = "",
        precondition = "",
        bIsInheritedUnique = false,
        communityTier = 1,
        upgrade = upgrade,
        downgrade = downgrade,
    )

    @Test
    fun `selling a simulated white skill keeps an unhinted gold upgrade virtual`() {
        val white = SkillListEntry(skillData(1, "Corner Recovery ○", iconId = 20021, cost = 170, upgrade = 2), bIsVirtual = false)
        val gold = SkillListEntry(skillData(2, "Swinging Maestro", iconId = 20022, cost = 170, downgrade = 1), bIsVirtual = true, prev = white)
        white.updateScreenPrice(170)
        gold.updateScreenPrice(340)

        white.buy()
        assertTrue(white.bIsObtained)
        assertTrue(gold.bIsVirtual)
        assertEquals(170, gold.screenPrice)

        white.sell()
        assertFalse(white.bIsObtained)
        assertFalse(white.bIsVirtual)
        assertTrue(gold.bIsVirtual, "unhinted gold upgrade must remain virtual after rollback")
        assertFalse(gold.bIsAvailable)
        assertEquals(340, gold.screenPrice)

        // Real buy pass then buys the white skill; the unhinted gold must still stay virtual.
        white.markObtained()
        assertTrue(gold.bIsVirtual)
        assertFalse(gold.bIsAvailable)
    }

    @Test
    fun `selling a simulated white skill preserves a physically visible gold upgrade`() {
        val white = SkillListEntry(skillData(1, "Corner Recovery ○", iconId = 20021, cost = 170, upgrade = 2), bIsVirtual = false)
        val gold = SkillListEntry(skillData(2, "Swinging Maestro", iconId = 20022, cost = 170, downgrade = 1), bIsVirtual = false, prev = white)
        white.updateScreenPrice(170)
        gold.updateScreenPrice(340)

        white.buy()
        assertEquals(170, gold.screenPrice)
        assertFalse(gold.bIsVirtual)

        white.sell()
        assertFalse(gold.bIsVirtual)
        assertTrue(gold.bIsAvailable)
        assertEquals(340, gold.screenPrice)
    }

    @Test
    fun `rolling back simulated in-place ○ and ◎ restores ○ visible and ◎ virtual in every sell order`() {
        for (sellDoubleFirst in listOf(false, true)) {
            val single = SkillListEntry(skillData(10, "Medium Straightaways ○", iconId = 20011, cost = 100, upgrade = 11), bIsVirtual = false)
            val double = SkillListEntry(skillData(11, "Medium Straightaways ◎", iconId = 20011, cost = 110, downgrade = 10), bIsVirtual = true, prev = single)
            single.updateScreenPrice(80) // 20% discount -> double syncs to 88

            single.buy()
            assertFalse(double.bIsVirtual)
            double.buy()
            assertTrue(single.bIsVirtual)
            assertTrue(single.bIsObtained)
            assertTrue(double.bIsObtained)

            if (sellDoubleFirst) {
                double.sell()
                single.sell()
            } else {
                single.sell()
                double.sell()
            }

            assertFalse(single.bIsObtained, "sellDoubleFirst=$sellDoubleFirst")
            assertFalse(single.bIsVirtual, "sellDoubleFirst=$sellDoubleFirst")
            assertTrue(single.bIsAvailable, "sellDoubleFirst=$sellDoubleFirst")
            assertFalse(double.bIsObtained, "sellDoubleFirst=$sellDoubleFirst")
            assertTrue(double.bIsVirtual, "sellDoubleFirst=$sellDoubleFirst")
            assertFalse(double.bIsAvailable, "sellDoubleFirst=$sellDoubleFirst")
            assertEquals(88, double.screenPrice, "sellDoubleFirst=$sellDoubleFirst")
        }
    }

    @Test
    fun `rolling back a 3-tier negative-to-double in-place chain never fabricates the absent negative skill`() {
        val orders =
            listOf(
                listOf(0, 1, 2),
                listOf(0, 2, 1),
                listOf(1, 0, 2),
                listOf(1, 2, 0),
                listOf(2, 0, 1),
                listOf(2, 1, 0),
            )
        for (order in orders) {
            val neg = SkillListEntry(skillData(20, "Right-Handed ×", iconId = 10014, cost = 90, upgrade = 21), bIsVirtual = true)
            val single = SkillListEntry(skillData(21, "Right-Handed ○", iconId = 10011, cost = 90, upgrade = 22, downgrade = 20), bIsVirtual = false, prev = neg)
            val double = SkillListEntry(skillData(22, "Right-Handed ◎", iconId = 10011, cost = 110, downgrade = 21), bIsVirtual = true, prev = single)
            single.updateScreenPrice(90)

            single.buy()
            double.buy()

            val nodes = listOf(neg, single, double)
            for (idx in order) {
                nodes[idx].sell()
            }

            assertFalse(neg.bIsObtained, "order=$order")
            assertTrue(neg.bIsVirtual, "absent negative skill must stay virtual for order=$order")
            assertFalse(single.bIsObtained, "order=$order")
            assertFalse(single.bIsVirtual, "on-screen ○ must be visible again for order=$order")
            assertFalse(double.bIsObtained, "order=$order")
            assertTrue(double.bIsVirtual, "unrevealed ◎ must return to virtual for order=$order")
        }
    }

    @Test
    fun `rolling back ◎ when ○ was already owned before planning keeps ○ virtual and ◎ visible`() {
        val single = SkillListEntry(skillData(10, "Medium Straightaways ○", iconId = 20011, cost = 100, upgrade = 11), bIsObtained = true, bIsVirtual = true)
        val double = SkillListEntry(skillData(11, "Medium Straightaways ◎", iconId = 20011, cost = 110, downgrade = 10), bIsObtained = false, bIsVirtual = false, prev = single)
        double.updateScreenPrice(110)

        double.buy()
        assertTrue(double.bIsObtained)

        // preserve skips single; only double is sold.
        double.sell()
        assertTrue(single.bIsObtained)
        assertTrue(single.bIsVirtual)
        assertFalse(double.bIsObtained)
        assertFalse(double.bIsVirtual)
        assertTrue(double.bIsAvailable)
    }

    @Test
    fun `rolling back a 3-tier negative-to-double chain with ○ preserved never wipes ○`() {
        for (sellNegFirst in listOf(true, false)) {
            val neg = SkillListEntry(skillData(20, "Right-Handed ×", iconId = 10014, cost = 90, upgrade = 21), bIsObtained = false, bIsVirtual = true)
            val single = SkillListEntry(skillData(21, "Right-Handed ○", iconId = 10011, cost = 90, upgrade = 22, downgrade = 20), bIsObtained = true, bIsVirtual = true, prev = neg)
            val double = SkillListEntry(skillData(22, "Right-Handed ◎", iconId = 10011, cost = 110, downgrade = 21), bIsObtained = false, bIsVirtual = false, prev = single)
            double.updateScreenPrice(110)

            double.buy()
            assertTrue(neg.bIsObtained)

            val preserve = setOf("Right-Handed ○")
            if (sellNegFirst) {
                neg.sell(preserve)
                double.sell(preserve)
            } else {
                double.sell(preserve)
                neg.sell(preserve)
            }

            assertFalse(neg.bIsObtained, "sellNegFirst=$sellNegFirst")
            assertTrue(neg.bIsVirtual, "sellNegFirst=$sellNegFirst")
            assertTrue(single.bIsObtained, "preserved ○ must stay obtained for sellNegFirst=$sellNegFirst")
            assertTrue(single.bIsVirtual, "sellNegFirst=$sellNegFirst")
            assertFalse(double.bIsObtained, "sellNegFirst=$sellNegFirst")
            assertFalse(double.bIsVirtual, "sellNegFirst=$sellNegFirst")
            assertTrue(double.bIsAvailable, "sellNegFirst=$sellNegFirst")
        }
    }

    @Test
    fun `rolling back an inverted gold-to-single-to-double chain keeps a verified-bought ○ obtained and ◎ visible`() {
        val gold = SkillListEntry(skillData(30, "Blast Forward", iconId = 20012, cost = 180, upgrade = 31), bIsObtained = false, bIsVirtual = true)
        val single = SkillListEntry(skillData(31, "Long Straightaways ○", iconId = 20011, cost = 100, upgrade = 32, downgrade = 30), bIsObtained = false, bIsVirtual = false, prev = gold)
        val double = SkillListEntry(skillData(32, "Long Straightaways ◎", iconId = 20011, cost = 110, downgrade = 31), bIsObtained = false, bIsVirtual = true, prev = single)
        single.updateScreenPrice(100)

        // Round 1 verified buy of ○ marks gold obtained via prev propagation and reveals ◎.
        single.markObtained()
        assertTrue(gold.bIsObtained)
        assertTrue(single.bIsObtained)
        assertFalse(double.bIsVirtual)

        // Round 2 reset preserves ○ (verified buy) while selling unpreserved gold and simulated ◎.
        double.buy()
        val preserve = setOf("Long Straightaways ○")
        gold.sell(preserve)
        double.sell(preserve)

        assertFalse(gold.bIsObtained)
        assertTrue(gold.bIsVirtual)
        assertTrue(single.bIsObtained)
        assertFalse(double.bIsObtained)
        assertFalse(double.bIsVirtual)
        assertTrue(double.bIsAvailable)
    }

    @Test
    fun `rolling back a 3-tier chain starting from a visible negative skill restores × visible and higher tiers virtual`() {
        val orders =
            listOf(
                listOf(0, 1, 2),
                listOf(0, 2, 1),
                listOf(1, 0, 2),
                listOf(1, 2, 0),
                listOf(2, 0, 1),
                listOf(2, 1, 0),
            )
        for (order in orders) {
            val neg = SkillListEntry(skillData(20, "Right-Handed ×", iconId = 10014, cost = 90, upgrade = 21), bIsVirtual = false)
            val single = SkillListEntry(skillData(21, "Right-Handed ○", iconId = 10011, cost = 90, upgrade = 22, downgrade = 20), bIsVirtual = true, prev = neg)
            val double = SkillListEntry(skillData(22, "Right-Handed ◎", iconId = 10011, cost = 110, downgrade = 21), bIsVirtual = true, prev = single)
            neg.updateScreenPrice(90)

            neg.buy()
            single.buy()
            double.buy()

            val nodes = listOf(neg, single, double)
            for (idx in order) {
                nodes[idx].sell()
            }

            assertFalse(neg.bIsObtained, "order=$order")
            assertFalse(neg.bIsVirtual, "on-screen × must be visible again for order=$order")
            assertTrue(neg.bIsAvailable, "order=$order")
            assertFalse(single.bIsObtained, "order=$order")
            assertTrue(single.bIsVirtual, "order=$order")
            assertFalse(double.bIsObtained, "order=$order")
            assertTrue(double.bIsVirtual, "order=$order")
        }
    }
}
