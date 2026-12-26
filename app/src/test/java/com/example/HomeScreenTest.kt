package com.example

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.*
import com.example.data.repository.PortfolioRepository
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
            db.portfolioDao().saveReceipt(IncomeReceipt("$b:$last-01", b, "$last-01", "$last-01", "Interest", 1500.0, 150.0, 0.0))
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
        ui.onNodeWithText("₹1,350", substring = true).assertExists()
        ui.runOnIdle {
            val screen = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(screen))
            java.io.File("build/reports/dashboard.png").apply { parentFile?.mkdirs() }.outputStream().use {
                screen.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
            }
        }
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
}
