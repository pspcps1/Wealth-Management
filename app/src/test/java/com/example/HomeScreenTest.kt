package com.example

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.*
import com.example.data.repository.PortfolioRepository
import com.example.domain.finance.*
import com.example.ui.components.InvestmentComparison
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.ui.navigation.MainAppContainer
import com.example.ui.theme.WealthTrackerTheme
import com.example.util.FinancialPrivacyManager
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi", sdk = [36])
class HomeScreenTest {
    @get:Rule val ui = createComposeRule()

    // Robolectric can reuse the process-wide Room singleton across test methods.
    private fun freshPortfolio(app: Application): PortfolioRepository {
        val db = AppDatabase.getInstance(app)
        runBlocking(kotlinx.coroutines.Dispatchers.IO) { db.clearAllTables() }
        return PortfolioRepository(db)
    }

    @Test fun reviewHouseholdAndOpenTaxPlan() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.getInstance(app)
        val repo = freshPortfolio(app)
        val last = YearMonth.now()
        runBlocking {
            repo.ensureDefaults()
            val start = last.minusMonths(5).atDay(1).toString()
            val a = repo.saveAsset(AssetEntity(name = "Index fund", categoryId = "mutual_funds", investmentDate = start))
            val b = repo.saveAsset(AssetEntity(name = "Company bond", categoryId = "bonds", investmentDate = start,
                initialInvestedAmount = 200000.0, interestRate = 9.0, payoutFrequency = "MONTHLY", tdsPercent = 10.0))
            val values = listOf(540000.0, 552000.0, 548000.0, 576000.0, 570000.0, 589750.0)
            values.forEachIndexed { i, amount ->
                val date = last.minusMonths(5L - i)
                repo.saveSnapshot(MonthlySnapshotEntity(date.toString(), date.year, date.monthValue))
                repo.saveAssetValue(AssetMonthlyValueEntity(a, date.toString(), amount, 500000.0))
                repo.saveAssetValue(AssetMonthlyValueEntity(b, date.toString(), 200000.0, 200000.0))
            }
            db.portfolioDao().saveReceipt(IncomeReceipt("$b:$last-01", b, "$last-01", "$last-01", "Interest", 1200.0, 120.0, 0.0))
        }
        FinancialPrivacyManager.setHideByDefault(app, false)
        FinancialPrivacyManager.setAmountsVisible(true)
        lateinit var view: android.view.View
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            WealthTrackerTheme { MainAppContainer() }
        }
        ui.waitUntil(30000) { ui.onAllNodesWithText("₹7,89,750").fetchSemanticsNodes().isNotEmpty() }
        ui.waitUntil(30000) { ui.onAllNodesWithText("Passive income after TDS").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("₹1,080.00").assertExists()
        capture(view, "dashboard")
        ui.onNodeWithTag("nav_item_insurance").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("nav_item_reports").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("switch_profile").performClick()
        ui.onNodeWithText("Me").performClick()
        ui.waitUntil(30000) { ui.onAllNodesWithText("₹7,89,750").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("switch_profile").performClick()
        ui.onNodeWithText("All household investments").performClick()
        ui.waitUntil(30000) { ui.onAllNodesWithText("₹7,89,750").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("open_review").performClick()
        ui.waitUntil(30000) { ui.onAllNodesWithText("Returns").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Returns").performClick()
        ui.onNodeWithText("Investment returns").assertIsDisplayed()
        ui.onNodeWithText("Income").performClick()
        ui.onNodeWithText("Passive income received").assertIsDisplayed()
        ui.onNodeWithText("Tax").performClick()
        ui.onNodeWithText("Me").performClick()
        ui.onNodeWithText("Automatic monthly credits").assertIsDisplayed()
    }

    @Test fun reviewSingleStatementUsesCostAndShowsStatementXirr() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = freshPortfolio(app)
        val month = YearMonth.now()
        val file = """{"snapshotId":"$month","holdings":[
            {"name":"Index fund","categoryId":"mutual_funds","investedAmount":200000,
            "currentValue":225000,"xirrPercent":9.75}]}"""
        runBlocking { check(com.example.util.SnapshotImporter.importSnapshotJson(repo, file).success) }
        FinancialPrivacyManager.setHideByDefault(app, false)
        FinancialPrivacyManager.setAmountsVisible(true)
        lateinit var view: android.view.View
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            WealthTrackerTheme { MainAppContainer() }
        }
        ui.waitUntil(30000) { ui.onAllNodesWithTag("open_review").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("open_review").performClick()
        ui.waitUntil(30000) { ui.onAllNodesWithText("Unrealised gain / loss").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Monthly gain after flows").assertDoesNotExist()
        capture(view, "review-summary")
        ui.onNodeWithText("Returns").performClick()
        ui.onNodeWithText("Statement XIRR").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Monthly gain").assertDoesNotExist()
        capture(view, "review-returns")
    }

    @Test fun dashboardRecapIsTapOnlyAndRespectsPrivacyOutsidePlayer() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = freshPortfolio(app)
        val last = YearMonth.now().minusMonths(1)
        val file = """{"portfolioMonths":[
            {"snapshotId":"${last.minusMonths(1)}","holdings":[
            {"name":"Index","categoryId":"mutual_funds","currentValue":182000,"investedAmount":160000},
            {"name":"Deposit","categoryId":"fixed_deposits","currentValue":50000,"investedAmount":50000}]},
            {"snapshotId":"$last","holdings":[
            {"name":"Index","categoryId":"mutual_funds","currentValue":206500,"investedAmount":180000,"contributions":20000},
            {"name":"Deposit","categoryId":"fixed_deposits","currentValue":50500,"investedAmount":50000},
            {"name":"Bank","categoryId":"bank_balance","currentValue":68000}],
            "recurringSips":[{"type":"SIP","name":"Index SIP","monthlyAmount":20000}]}]}"""
        runBlocking {
            check(com.example.util.SnapshotImporter.importSnapshotJson(repo, file).success)
            val deposit = repo.getAllAssetsList().single { it.name == "Deposit" }
            AppDatabase.getInstance(app).portfolioDao().saveReceipt(
                IncomeReceipt("credit", deposit.id, "$last-15", "$last-15", "Interest", 1000.0, 100.0, 0.0))
        }
        FinancialPrivacyManager.setAmountsVisible(false)
        ui.setContent { WealthTrackerTheme { MainAppContainer() } }
        ui.waitUntil(60000) { ui.onAllNodesWithTag("money_recap").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("recap_card").assertDoesNotExist()
        ui.mainClock.autoAdvance = false
        try {
            fun tap(tag: String) {
                ui.onNodeWithTag(tag).performClick()
                ui.mainClock.advanceTimeBy(1050)
                ui.waitForIdle()
            }
            tap("money_recap")
            tap("recap_pause")
            ui.onNodeWithText("₹3,25,000").assertIsDisplayed()
            val bounds = ui.onNodeWithTag("recap_card").fetchSemanticsNode().boundsInRoot
            org.junit.Assert.assertEquals(9.0/16, (bounds.width / bounds.height).toDouble(), .005)
            ui.mainClock.advanceTimeBy(9000)
            val titles = listOf("Your money recap", "What changed", "Where it sits", "Since you invested",
                "After deposits", "Return leaders", "Passive income", "Up next")
            titles.forEachIndexed { i, title ->
                if (i > 0) tap("recap_next")
                ui.onNodeWithText(title).assertIsDisplayed()
                org.robolectric.shadows.ShadowDialog.getLatestDialog()?.window?.decorView?.let {
                    capture(it, "recap-${i + 1}")
                }
                if (i == 6) ui.onNodeWithText("₹900").assertIsDisplayed()
                if (i == 7) ui.onNodeWithText("Planned for", substring = true).assertIsDisplayed()
            }
            tap("recap_previous")
            ui.onNodeWithText("Passive income").assertIsDisplayed()
            tap("recap_close")
            ui.onNodeWithTag("recap_card").assertDoesNotExist()
            org.junit.Assert.assertTrue(FinancialPrivacyManager.isMasked)
        } finally {
            ui.mainClock.autoAdvance = true
        }
    }

    private fun capture(view: android.view.View, filename: String) = ui.runOnIdle {
            val screen = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(screen))
            java.io.File("build/reports/$filename.png").apply { parentFile?.mkdirs() }.outputStream().use {
                screen.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
            }
        }

    @Test fun compareDepositsWithReturnsOnSmallScreen() {
        val month = YearMonth.of(2026, 6)
        val assets = listOf("Index fund", "Growth fund", "Liquid fund").mapIndexed { i, name ->
            AssetEntity(id = i + 1L, categoryId = "mutual_funds", name = name, investmentDate = "2025-01-01")
        }
        val values = listOf(
            AssetMonthlyValueEntity(1, "2026-05", 100000.0, 95000.0),
            AssetMonthlyValueEntity(1, "2026-06", 113000.0, 105000.0, contributions = 10000.0),
            AssetMonthlyValueEntity(2, "2026-05", 80000.0, 76000.0),
            AssetMonthlyValueEntity(2, "2026-06", 78400.0, 76000.0),
            AssetMonthlyValueEntity(3, "2026-05", 40000.0, 40000.0),
            AssetMonthlyValueEntity(3, "2026-06", 40200.0, 40000.0)
        )
        val data = ReviewLedger(assets, values, emptyList(), emptyList()).month(month).investments()
        FinancialPrivacyManager.setAmountsVisible(true)
        lateinit var view: android.view.View
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            WealthTrackerTheme {
                Column(Modifier.fillMaxSize().background(Color(0xFFF3F6F8))
                    .verticalScroll(rememberScrollState()).padding(16.dp)) {
                    InvestmentComparison(data, "Jun 2026", {})
                }
            }
        }
        ui.onNodeWithText("+3.00%").assertExists()
        ui.onNodeWithText("-2.00%").assertExists()
        ui.onNodeWithText("Highest return").performClick()
        ui.onNodeWithText("₹10,000.00").assertExists()
        capture(view, "performance")
        ui.onNodeWithText("Since cost").performClick()
        ui.onNodeWithText("Unrealised gain or loss").assertExists()
        ui.onNodeWithText("Compare all 3 investments").performScrollTo().performClick()
        ui.onNodeWithText("Liquid fund").assertExists()
    }

    @Test fun exploreChartsAndChangeSelectedMonth() {
        val categories = listOf("mutual_funds" to "Mutual funds", "epf" to "EPF", "bonds" to "Bonds",
            "indian_stocks" to "Stocks", "fd" to "Fixed deposits", "ppf" to "PPF").map { (id, label) ->
            CategoryEntity(id, label, "INVESTMENT", "bank", "#000000")
        }
        val names = listOf("Index fund", "Employee PF", "Corporate bond", "Equity portfolio", "Bank deposit", "Public PF")
        val assets = categories.mapIndexed { i, c ->
            AssetEntity(id = i + 1L, name = names[i], categoryId = c.id, investmentDate = "2025-05-01")
        }
        val snapshots = (1..7).map { MonthlySnapshotEntity("2026-0$it", 2026, it) }
        val costs = listOf(300000.0, 210000.0, 160000.0, 109000.0, 67000.0, 31000.0)
        val returns = listOf(74680.0, 8930.0, -1150.0, -14750.0, 1120.0, 500.0)
        val values = snapshots.associate { month ->
            month.id to assets.mapIndexed { i, asset ->
                val cost = costs[i] * (.4 + .1 * month.month)
                AssetMonthlyValueEntity(asset.id, month.id, cost + returns[i] * month.month / 6,
                    cost, contributions = costs[i] / 10)
            }
        }
        val pack = com.example.domain.engine.ReportingAnalyticsEngine.buildComprehensivePack(
            snapshots = snapshots, allValuesBySnapshot = values, categories = categories,
            assets = assets, recurringFlows = emptyList(), loans = emptyList(), creditCards = emptyList(),
            insurancePolicies = emptyList(), expenseBreakdowns = emptyList(), totalMonthlyExpense = 38570.0,
            monthCashbackEarned = 0.0, monthRefundsReceived = 0.0, fireSettings = com.example.domain.model.FireSettings(),
            timeGranularity = com.example.domain.model.ReportTimeGranularity.MONTHLY,
            periodAId = "2026-05", periodBId = "2026-06",
            comparison = null, dsrThresholdPercent = 40.0, targetRunwayMonths = 6.0, includeNearCashInRunway = true,
            includeDebtInRunwayBurn = true, customSelectedCategoryIds = emptySet(), customSelectedAssetIds = emptySet(),
            receipts = listOf(IncomeReceipt("r", 3, "", "2026-06-15", "Interest", 6500.0, 650.0, 10000.0)),
            salarySlips = listOf(SalarySlip("self", "2026-06", 160000.0, 19000.0, 5500.0, takeHome = 135500.0)))
        val charts = com.example.domain.model.ReportVisuals(pack)
        org.junit.Assert.assertEquals(5, charts.allocation.size)
        org.junit.Assert.assertEquals(100.0, charts.allocation.sumOf { it.percentage }, .001)
        org.junit.Assert.assertEquals(5850.0, charts.cash[1].amount!!, .01)
        org.junit.Assert.assertEquals(pack.portfolioReport.performance.currentPortfolioValue,
            charts.allocation.sumOf { it.amount }, .01)
        org.junit.Assert.assertEquals("2026-06", charts.history.last().snapshotId)
        org.junit.Assert.assertEquals("2026-06", pack.netWorthTrend.last().snapshotId)
        FinancialPrivacyManager.setAmountsVisible(true)
        lateinit var view: android.view.View
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            WealthTrackerTheme {
                Column(Modifier.fillMaxSize().background(Color(0xFFF3F6F8))
                    .verticalScroll(rememberScrollState()).padding(12.dp)) {
                    com.example.ui.screens.reports.InsightsHubTabContent(pack, false) {}
                }
            }
        }
        ui.onNodeWithTag("allocation_0").assertIsSelected()
        capture(view, "report")
        ui.onNodeWithTag("allocation_2").performClick().assertIsSelected()
        ui.onNodeWithTag("report_month_2026-03").performScrollTo().performClick().assertIsSelected()
        ui.onNodeWithText("Value · Mar 2026").assertExists()
        ui.onNodeWithText("₹5,850").assertExists()
        ui.onNodeWithText("TDS withheld").performScrollTo()
        capture(view, "cashflow")
    }

    @Test fun colourPickerUpdatesMaterialAndSurvivesReload() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val accent = com.example.ui.theme.Accent
        lateinit var view: android.view.View
        var observed = Color.Transparent
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            WealthTrackerTheme {
                val primary = androidx.compose.material3.MaterialTheme.colorScheme.primary
                androidx.compose.runtime.SideEffect { observed = primary }
                Column(Modifier.fillMaxSize().background(com.example.ui.theme.HighDensityBg).padding(16.dp)) {
                    com.example.ui.theme.AccentPicker()
                }
            }
        }
        try {
            ui.onNodeWithTag("accent_PLUM").performClick().assertIsSelected()
            ui.runOnIdle {
                accent.load(app)
                org.junit.Assert.assertEquals(com.example.ui.theme.Accent.PLUM.primary, observed)
                org.junit.Assert.assertEquals(com.example.ui.theme.Accent.PLUM, accent.current)
            }
            capture(view, "appearance")
        } finally {
            accent.select(app, "LAGOON")
        }
    }

    @Test fun settingsSampleOpensOnCurrentBalancesAndExitsToOriginalPortfolio() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        com.example.util.AutoBackupManager.setAutoBackupConfigured(app, true)
        com.example.util.AutoBackupManager.setAutoBackupEnabled(app, false)
        FinancialPrivacyManager.setHideByDefault(app, false)
        FinancialPrivacyManager.setAmountsVisible(true)
        val original = freshPortfolio(app)
        val month = YearMonth.now().toString()
        runBlocking {
            original.ensureDefaults()
            val id = original.saveAsset(AssetEntity(name = "Personal", categoryId = "bank_balance"))
            original.saveAssetValue(AssetMonthlyValueEntity(id, month, 12345.0, 12345.0))
        }
        lateinit var view: android.view.View
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            WealthTrackerTheme { MainAppContainer() }
        }
        fun waitFor(text: String) = ui.waitUntil(60000) {
            ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        fun openItem(tag: String) {
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasTestTag(tag))
            ui.onNodeWithTag(tag).performScrollTo().performClick()
        }
        waitFor("₹12,345")
        ui.onNodeWithText("Add Record").assertDoesNotExist()
        ui.onNodeWithTag("nav_item_more").performScrollTo().performClick()
        openItem("btn_more_settings")
        openItem("btn_seed_demo_data")
        waitFor("₹1,05,24,800")
        ui.onNodeWithTag("exit_demo").assertIsDisplayed()
        capture(view, "sample-dashboard")
        ui.onNodeWithTag("nav_item_portfolio").performScrollTo().performClick()
        waitFor("Investment value  ₹40,76,800")
        ui.onNodeWithText("₹1,05,24,800").assertIsDisplayed()
        ui.onNodeWithText("₹31,82,000").assertIsDisplayed()
        capture(view, "sample-holdings")
        ui.onNodeWithTag("nav_item_reports").performScrollTo().performClick()
        waitFor("₹40,76,800")
        ui.onNodeWithText("₹1,05,24,800").assertExists()
        ui.onNodeWithText("Category · Overall").assertIsDisplayed()
        capture(view, "sample-reports")
        ui.onNodeWithText("Categories").performScrollTo().performClick()
        waitFor("Investment categories")
        capture(view, "sample-categories")
        ui.onNodeWithText("Forecast").performScrollTo().performClick()
        waitFor("Investment forecast")
        capture(view, "sample-forecast")
        ui.onNodeWithTag("report_category_filter").performScrollTo().performClick()
        ui.onNodeWithTag("report_filter_mutual_funds").performScrollTo().performClick()
        waitFor("₹10,44,700")
        ui.onNodeWithText("₹40,76,800").assertDoesNotExist()
        ui.onNodeWithText("₹30,000").assertExists()
        capture(view, "mf-forecast")
        ui.onNodeWithText("Year by year").performScrollTo()
        ui.onAllNodesWithText("Continue").onFirst().performScrollTo()
        capture(view, "mf-comparison")
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        ui.onNodeWithTag("report_category_filter").performScrollTo().performClick()
        ui.onNodeWithTag("report_filter_real_estate").performScrollTo().performClick()
        waitFor("₹62,00,000")
        ui.onNodeWithText("₹30,000").assertDoesNotExist()
        ui.onNodeWithTag("report_category_filter").performScrollTo().performClick()
        ui.onNodeWithTag("report_filter_mutual_funds").performScrollTo().performClick()
        waitFor("₹10,44,700")
        ui.onNodeWithText("Summary").performScrollTo().performClick()
        waitFor("XIRR")
        ui.onNodeWithText("₹1,05,24,800").assertDoesNotExist()
        capture(view, "mf-summary")
        ui.onNodeWithTag("report_filter_reset").performScrollTo().performClick()
        waitFor("₹40,76,800")
        ui.onNodeWithTag("nav_item_monthly_update").performScrollTo().performClick()
        ui.waitUntil(30000) { ui.onAllNodesWithTag("btn_add_asset_top").fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Mutual Funds (MF)"))
        ui.onNodeWithText("Mutual Funds (MF)").performScrollTo().performClick()
        ui.onNodeWithTag("entry_trades_3").performScrollTo()
        ui.onNodeWithTag("entry_xirr_3").assert(hasAnyDescendant(hasText("p.a.", substring = true)))
        capture(view, "mf-entry")
        ui.onNodeWithTag("entry_trades_3").performClick()
        waitFor("Transactions · $month")
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithTag("nav_item_tax").performScrollTo().performClick()
        waitFor("Me")
        ui.onNodeWithText("Me").performClick()
        waitFor("Automatic monthly credits")
        capture(view, "sample-tax")
        ui.onNodeWithTag("exit_demo").performClick()
        waitFor("₹12,345")
        ui.onNodeWithTag("exit_demo").assertDoesNotExist()
        runBlocking {
            org.junit.Assert.assertEquals("Personal", original.getAllAssetsList().single().name)
            org.junit.Assert.assertEquals(12345.0, original.getValuesBySnapshotList(month).single().value, .01)
        }
    }

    @Test fun projectionControlsRecalculateActualFundAndFutureSip() {
        val bucket = InvestmentBucket("mutual_funds", "Fund", 100000.0, 80000.0, listOf(
            RecurringCashFlowEntity(name = "Plan", startMonth = "2023-01", monthlyAmount = 1000.0)))
        val plan = Planning(YearMonth.of(2025, 1), listOf(bucket, bucket.copy(id = "epf")), 65000.0,
            25000.0, 200000.0, 0.0, com.example.domain.model.FireSettings())
        FinancialPrivacyManager.setAmountsVisible(true)
        lateinit var view: android.view.View
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            WealthTrackerTheme {
                Column(Modifier.fillMaxSize().background(Color(0xffF3F6F8)).verticalScroll(rememberScrollState()).padding(16.dp)) {
                    com.example.ui.screens.reports.ProjectionPanel(plan, true)
                }
            }
        }
        ui.onAllNodesWithText("₹1,00,000").onFirst().assertExists()
        ui.onNodeWithText("₹1,000").assertExists()
        capture(view, "sample-sip")
        ui.onNodeWithText("2Y").performClick()
        ui.onAllNodes(hasSetTextAction())[1].performTextReplacement("0")
        ui.onAllNodes(hasSetTextAction())[2].performTextReplacement("500")
        ui.onNodeWithText("Stop · holdings only").assertExists()
        ui.onNodeWithText("Continue · with deposits").assertExists()
        ui.onAllNodesWithText("₹36,000").onFirst().assertExists()
        ui.onAllNodesWithText("₹1,36,000").onFirst().assertExists()
        ui.onNodeWithText("10Y").performClick()
        ui.onAllNodesWithText("₹2,80,000").onFirst().assertExists()
    }

    @Test fun suppliedRateShowsEquivalentDateWithoutAPurchaseDate() {
        val fund = AssetEntity(id=1,categoryId="mutual_funds",name="Index",initialInvestedAmount=100000.0)
        val value = AssetMonthlyValueEntity(1,"2025-03",110000.0,100000.0,statementXirr=10.0,statementAsOf="2025-03-31")
        lateinit var view: android.view.View
        ui.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            WealthTrackerTheme {
                Column(Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
                    com.example.ui.screens.monthlyupdate.EntryXirr(fund, value.snapshotId,
                        com.example.ui.screens.monthlyupdate.EntryHistory(), value, statement={}, edit={})
                }
            }
        }
        ui.onNodeWithText("Approx. investment date · 2024-03-31", substring=true).assertIsDisplayed()
        ui.onNodeWithText("Edit statement XIRR (%)").assertIsDisplayed()
        capture(view, "supplied-xirr")
    }
}
