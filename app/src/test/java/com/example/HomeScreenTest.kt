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

    @Test fun reviewHouseholdAndOpenTaxPlan() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.getInstance(app)
        val repo = PortfolioRepository(db)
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
}
