package com.example

import com.example.data.local.entity.AssetEntity
import com.example.data.local.entity.AssetMonthlyValueEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ExpenseCategoryEntity
import com.example.data.local.entity.PortfolioViewEntity
import com.example.domain.engine.ReportingAnalyticsEngine
import com.example.domain.engine.UnifiedFinancialEngine
import com.example.domain.model.AssetClassification
import com.example.domain.model.GrowthMetric
import com.example.domain.model.HistoricalDataPoint
import com.example.ui.components.CurrencyFormatter
import com.example.util.ExpenseAutoCategorizer
import com.example.util.FinancialPrivacyManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PortfolioCalculationsTest {

    @Before
    fun setUp() {
        // By default for standard calculations tests, reveal numbers
        FinancialPrivacyManager.setAmountsVisible(true)
    }

    @Test
    fun testCurrencyFormattingInr() {
        assertEquals("₹0", CurrencyFormatter.formatInr(0.0))
        assertEquals("₹5,00,000", CurrencyFormatter.formatInr(500000.0))
        assertEquals("₹1,25,50,000", CurrencyFormatter.formatInr(12550000.0))
    }

    @Test
    fun testCurrencyFormattingCompact() {
        assertEquals("₹50 K", CurrencyFormatter.formatInrCompact(50000.0))
        assertEquals("₹5 L", CurrencyFormatter.formatInrCompact(500000.0))
        assertEquals("₹1.25 Cr", CurrencyFormatter.formatInrCompact(12500000.0))
    }

    @Test
    fun testPrivacyMaskingAndToggling() {
        // When privacy mode is active (amounts hidden by default)
        FinancialPrivacyManager.setAmountsVisible(false)
        assertEquals(CurrencyFormatter.MASKED_FULL, CurrencyFormatter.formatInr(500000.0))
        assertEquals(CurrencyFormatter.MASKED_COMPACT, CurrencyFormatter.formatInrCompact(500000.0))
        // Ignore privacy flag (e.g. for exports or local overrides)
        assertEquals("₹5,00,000", CurrencyFormatter.formatInr(500000.0, ignorePrivacy = true))
        assertEquals("₹5 L", CurrencyFormatter.formatInrCompact(500000.0, ignorePrivacy = true))

        // When toggled to revealed
        FinancialPrivacyManager.setAmountsVisible(true)
        assertEquals("₹5,00,000", CurrencyFormatter.formatInr(500000.0))
        assertEquals("₹5 L", CurrencyFormatter.formatInrCompact(500000.0))
    }

    @Test
    fun testGrowthCalculations() {
        val metric = GrowthMetric(
            currentValue = 550000.0,
            previousValue = 500000.0
        )
        assertTrue(metric.isPositive)
        assertEquals(50000.0, metric.diffAmount, 0.01)
        assertEquals(10.0, metric.growthPercentage ?: 0.0, 0.01)
        assertEquals("+₹50,000", CurrencyFormatter.formatInr(metric.diffAmount, showSign = true))
        assertEquals("+10.00%", CurrencyFormatter.formatGrowthPercentage(metric.growthPercentage))
    }

    @Test
    fun testCustomCategoryFilterInclusion() {
        val customView = PortfolioViewEntity(
            id = "custom_bank_bonds_fd",
            name = "Bank + Bonds + FD",
            isDefault = false,
            includedCategoryIds = "bank_balance,bonds,fixed_deposits"
        )

        val bankCat = CategoryEntity(id = "bank_balance", name = "Bank Balance", colorHex = "#10B981", iconName = "account_balance", groupType = "CASH", orderIndex = 1)
        val bondsCat = CategoryEntity(id = "bonds", name = "Bonds & SGB", colorHex = "#6366F1", iconName = "receipt_long", groupType = "INVESTMENT", orderIndex = 2)
        val fdCat = CategoryEntity(id = "fixed_deposits", name = "Fixed Deposits", colorHex = "#0EA5E9", iconName = "lock", groupType = "CASH", orderIndex = 3)
        val equityCat = CategoryEntity(id = "indian_stocks", name = "Indian Stocks", colorHex = "#3B82F6", iconName = "trending_up", groupType = "INVESTMENT", orderIndex = 4)
        val epfCat = CategoryEntity(id = "epf", name = "EPF", colorHex = "#F59E0B", iconName = "assured_workload", groupType = "RETIREMENT", orderIndex = 5)

        val includedIds = customView.includedCategoryIds.split(",").map { it.trim() }.toSet()

        assertTrue(includedIds.contains(bankCat.id))
        assertTrue(includedIds.contains(bondsCat.id))
        assertTrue(includedIds.contains(fdCat.id))
        assertFalse(includedIds.contains(equityCat.id))
        assertFalse(includedIds.contains(epfCat.id))
    }

    @Test
    fun testIndianCategoryClassificationFix() {
        val fdCat = CategoryEntity("fixed_deposits", "Fixed Deposits (FD)", "INVESTMENT", "lock", "#EC4899", true, 25, "")
        val rdCat = CategoryEntity("recurring_deposits", "Recurring Deposits (RD)", "INVESTMENT", "repeat", "#DB2777", true, 26, "")
        val currentAccCat = CategoryEntity("current_account", "Current Account", "CASH", "account_balance_wallet", "#1D4ED8", true, 13, "")
        val childPlanCat = CategoryEntity("child_plan", "Child Plan / Sukanya", "RETIREMENT", "child_care", "#F43F5E", true, 43, "")
        val digitalPropCat = CategoryEntity("digital_property", "Digital Property", "INVESTMENT", "language", "#6366F1", true, 30, "")

        assertEquals(AssetClassification.FIXED_INCOME, UnifiedFinancialEngine.classifyCategory(fdCat))
        assertEquals(AssetClassification.FIXED_INCOME, UnifiedFinancialEngine.classifyCategory(rdCat))
        assertEquals(AssetClassification.LIQUID_CASH, UnifiedFinancialEngine.classifyCategory(currentAccCat))
        assertEquals(AssetClassification.RETIREMENT_LONG_TERM, UnifiedFinancialEngine.classifyCategory(childPlanCat))
        assertEquals(AssetClassification.MARKET_INVESTMENT, UnifiedFinancialEngine.classifyCategory(digitalPropCat))
    }

    @Test
    fun testPortfolioRiskMetricsCalculation() {
        // Months: 100 -> 120 (+20%), 120 -> 96 (-20% drawdown from peak), 96 -> 115 (+19.79%)
        val points = listOf(
            HistoricalDataPoint("2026-01", 2026, 1, "Jan '26", portfolioValue = 100000.0, investedValue = 100000.0),
            HistoricalDataPoint("2026-02", 2026, 2, "Feb '26", portfolioValue = 120000.0, investedValue = 100000.0),
            HistoricalDataPoint("2026-03", 2026, 3, "Mar '26", portfolioValue = 96000.0, investedValue = 100000.0),
            HistoricalDataPoint("2026-04", 2026, 4, "Apr '26", portfolioValue = 115000.0, investedValue = 100000.0)
        )

        val risk = UnifiedFinancialEngine.calculatePortfolioRiskMetrics(points, annualizedReturnPercent = 18.0)
        assertNotNull(risk.maxDrawdownPercent)
        assertEquals(20.0, risk.maxDrawdownPercent!!, 0.05)
        assertNotNull(risk.annualizedVolatilityPercent)
        assertTrue(risk.annualizedVolatilityPercent!! > 10.0)
        assertNotNull(risk.sharpeRatio)
    }

    @Test
    fun testTargetAllocationRebalancingAndSipRedirect() {
        val cats = listOf(
            CategoryEntity("mutual_funds", "Mutual Funds", "INVESTMENT", "pie_chart", "#8B5CF6", true, 1, ""),
            CategoryEntity("fixed_deposits", "Fixed Deposits", "INVESTMENT", "lock", "#EC4899", true, 2, ""),
            CategoryEntity("epf", "EPF", "RETIREMENT", "shield", "#14B8A6", true, 3, ""),
            CategoryEntity("digital_gold", "Digital Gold", "INVESTMENT", "diamond", "#F59E0B", true, 4, ""),
            CategoryEntity("bank_balance", "Bank", "CASH", "account_balance", "#3B82F6", true, 5, "")
        )
        val assets = listOf(
            AssetEntity(id = 1, categoryId = "mutual_funds", name = "Nifty 50", initialInvestedAmount = 700000.0),
            AssetEntity(id = 2, categoryId = "fixed_deposits", name = "HDFC FD", initialInvestedAmount = 100000.0),
            AssetEntity(id = 3, categoryId = "epf", name = "EPF", initialInvestedAmount = 100000.0),
            AssetEntity(id = 4, categoryId = "digital_gold", name = "SGB", initialInvestedAmount = 50000.0),
            AssetEntity(id = 5, categoryId = "bank_balance", name = "HDFC Bank", initialInvestedAmount = 50000.0)
        )
        val values = listOf(
            AssetMonthlyValueEntity(assetId = 1, snapshotId = "2026-08", value = 700000.0),
            AssetMonthlyValueEntity(assetId = 2, snapshotId = "2026-08", value = 100000.0),
            AssetMonthlyValueEntity(assetId = 3, snapshotId = "2026-08", value = 100000.0),
            AssetMonthlyValueEntity(assetId = 4, snapshotId = "2026-08", value = 50000.0),
            AssetMonthlyValueEntity(assetId = 5, snapshotId = "2026-08", value = 50000.0)
        )
        val report = ReportingAnalyticsEngine.buildRebalancingReport(
            categories = cats,
            assets = assets,
            currentValues = values,
            targetAllocations = ReportingAnalyticsEngine.defaultTargetAllocations()
                .zip(listOf(45.0, 20.0, 15.0, 10.0, 10.0)) { bucket, weight -> bucket.copy(targetPercent = weight) },
            monthlySipBudget = 25000.0
        )

        assertEquals(1000000.0, report.totalRebalanceableValue, 0.1)
        assertTrue(report.isRebalanceRecommended) // Equity is 70% vs 45% target (+25% drift)
        val equityBucket = report.buckets.first { it.bucketId == "EQUITY" }
        assertEquals(25.0, equityBucket.driftPercent, 0.05)
        assertEquals(0.0, equityBucket.suggestedMonthlySipShiftInr, 0.01) // Overweight receives ₹0 new SIP

        val totalSuggestedSip = report.buckets.sumOf { it.suggestedMonthlySipShiftInr }
        assertEquals(25000.0, totalSuggestedSip, 0.5)
    }

    @Test
    fun testIndianUpiMerchantAutoCategorizer() {
        val cats = listOf(
            ExpenseCategoryEntity("groceries", "Groceries", "shopping_cart", "#16A34A", true, 1),
            ExpenseCategoryEntity("food", "Food & Dining", "restaurant", "#F97316", true, 2),
            ExpenseCategoryEntity("utilities", "Utilities & Bills", "bolt", "#EAB308", true, 3),
            ExpenseCategoryEntity("travel", "Travel & Holidays", "flight", "#06B6D4", true, 4),
            ExpenseCategoryEntity("medical", "Medical & Healthcare", "local_hospital", "#EF4444", true, 5),
            ExpenseCategoryEntity("shopping", "Shopping", "shopping_bag", "#EC4899", true, 6)
        )
        assertEquals("food", ExpenseAutoCategorizer.suggestCategoryId("Swiggy Dinner Biryani", cats))
        assertEquals("groceries", ExpenseAutoCategorizer.suggestCategoryId("Swiggy Instamart Order", cats))
        assertEquals("groceries", ExpenseAutoCategorizer.suggestCategoryId("Blinkit Groceries", cats))
        assertEquals("utilities", ExpenseAutoCategorizer.suggestCategoryId("BESCOM Electricity Bill", cats))
        assertEquals("travel", ExpenseAutoCategorizer.suggestCategoryId("IRCTC Train Ticket", cats))
        assertEquals("medical", ExpenseAutoCategorizer.suggestCategoryId("Apollo Pharmacy Medicines", cats))
        assertEquals("shopping", ExpenseAutoCategorizer.suggestCategoryId("Amazon Electronics Order", cats))
    }
}

