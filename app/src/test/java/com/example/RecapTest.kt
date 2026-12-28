package com.example

import com.example.data.local.entity.*
import com.example.domain.finance.ReviewLedger
import com.example.ui.screens.dashboard.buildRecap
import com.example.ui.screens.dashboard.RecapArt
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class RecapTest {
    private val period = YearMonth.of(2026, 12)
    private val assets = listOf(AssetEntity(1, "mutual_funds", "Fund"))
    private fun story(rows: List<AssetMonthlyValueEntity>) = buildRecap(period, "self",
        ReviewLedger(assets, rows, emptyList(), emptyList()), emptyList(), listOf(
            RecurringCashFlowEntity(name = "Due", startMonth = "2027-01", monthlyAmount = 500.0),
            RecurringCashFlowEntity(name = "Expired", startMonth = "2026-01", endMonth = "2026-12", monthlyAmount = 200.0),
            RecurringCashFlowEntity(name = "Another", ownerId = "other", startMonth = "2026-10", monthlyAmount = 900.0)
        ))

    @Test fun noRecapForMissingOrCarriedOnlyMonth() {
        assertNull(story(emptyList()))
        assertNull(story(listOf(AssetMonthlyValueEntity(1, "2026-11", 150.0))))
        assertNull(story(listOf(AssetMonthlyValueEntity(1, "2026-12", 150.0, notes = "Auto-copied from 2026-11"))))
    }

    @Test fun previousDecemberUsesConfirmedFlowsAndJanuaryPlansForOneOwner() {
        val close = AssetMonthlyValueEntity(1, "2026-12", 150.0, 135.0, contributions = 40.0)
        val first = story(listOf(close))!!.pages
        assertEquals("No comparison", first[RecapArt.FLOW.ordinal].figure)
        assertEquals("+₹15", first[RecapArt.COST.ordinal].figure)
        val full = story(listOf(close, AssetMonthlyValueEntity(1, "2026-11", 100.0, 95.0),
            AssetMonthlyValueEntity(1, "2027-01", 250.0, 245.0)))!!.pages
        assertEquals(RecapArt.entries.toList(), full.map { it.art })
        assertEquals("₹150", full.first().figure)
        assertEquals("+₹50", full[RecapArt.TREND.ordinal].figure)
        assertEquals("+₹10", full[RecapArt.FLOW.ordinal].figure)
        assertEquals("No receipts", full[RecapArt.INCOME.ordinal].figure)
        assertEquals("₹500", full.last().figure)
        assertTrue(full.last().caption.contains("January 2027"))
    }
}
