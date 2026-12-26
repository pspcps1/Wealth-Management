package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.DatabaseInitializer
import com.example.data.local.entity.*
import com.example.data.repository.*
import com.example.util.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LedgerIntegrationTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: PortfolioRepository
    private val jan = YearMonth.of(2026, 1)

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = PortfolioRepository(db)
        runBlocking { DatabaseInitializer.populateInitialData(db) }
    }
    @After fun close() = db.close()

    @Test fun multiMonthPayrollIsAppliedExactlyOnceAndCanBeStopped() = runBlocking {
        repo.ensureSnapshotsUpToCurrentMonth(jan)
        assertTrue(repo.getAllRecurringCashFlowsList().isEmpty())
        repo.configureCredits(Investor(), listOf(CreditRule(CreditKind.PF, 2000.50, null),
            CreditRule(CreditKind.SALARY, 85000.0, null), CreditRule(CreditKind.MEAL, 1500.0, null)), jan)
        assertTrue(repo.getValuesBySnapshotList("2026-01").isEmpty())
        repeat(2) { repo.ensureSnapshotsUpToCurrentMonth(jan.plusMonths(3)) }
        assertEquals(88500.50, repo.getValuesBySnapshotList("2026-02").sumOf { it.value }, .01)
        assertEquals(3 * 88500.50, repo.getValuesBySnapshotList("2026-04").sumOf { it.value }, .01)
        repo.applyMonthlySipsAndEmisForSnapshot("2026-04")
        assertEquals(3 * 88500.50, repo.getValuesBySnapshotList("2026-04").sumOf { it.value }, .01)
        repo.configureCredits(Investor(), listOf(CreditRule(CreditKind.MEAL, 0.0, null)), jan.plusMonths(3))
        repo.ensureSnapshotsUpToCurrentMonth(jan.plusMonths(4))
        assertEquals(87000.50, repo.getValuesBySnapshotList("2026-05").sumOf { it.contributions }, .01)
    }

    @Test fun statementUpdatesOnlyTheChosenPersonAndPreservesFlows() = runBlocking {
        db.portfolioDao().saveInvestor(Investor("wife","Second"))
        val file = InvestmentStatementParser.parseText("Symbol,ISIN,Invested,Market Value\nAlpha,INE123,100,118")
        repo.importStatement(file, "2026-01", "self", false)
        val v = repo.getValuesBySnapshotList("2026-01").single()
        repo.saveAssetValue(v.copy(withdrawals = 10.0, notes = "[AUTO_SIP:12:2026-01]"))
        val revised = file.copy(holdings = listOf(file.holdings.first().copy(currentValue = 119.5)))
        repo.importStatement(revised, "2026-01", "wife", true)
        assertEquals(2, repo.getAllAssetsList().size)
        val another = file.holdings.single().copy(name = "Beta", identifier = "INE456")
        val result = repo.importStatement(revised.copy(holdings = revised.holdings + another), "2026-01", "self", false)
        assertEquals(0, result.updatedCount)
        assertEquals(118.0, repo.getValuesBySnapshotList("2026-01").single { it.assetId == v.assetId }.value, .001)
        repo.importStatement(revised, "2026-01", "self", true)
        val updated = repo.getValuesBySnapshotList("2026-01").single { it.assetId == v.assetId }
        assertEquals(119.5, updated.value, .001)
        assertEquals(10.0, updated.withdrawals, .001)
        assertTrue(updated.notes.contains("AUTO_SIP"))
    }

    @Test fun importedSummaryMatchesActiveRowsEvenWhenHeaderIsStale() = runBlocking {
        val json = """{"snapshotId":"2026-03","totalPortfolioValue":9999,
            "holdings":[
              {"categoryId":"bank_balance","name":"Bank","currentValue":100},
              {"categoryId":"bonds","name":"Bond","investedAmount":200,"currentValue":220},
              {"categoryId":"money_lent","name":"Settled","investedAmount":500,"currentValue":0,"status":"CLOSED"}],
            "recurringSips":[{"name":"Paused","type":"SALARY","monthlyAmount":100,"isActive":false}]}"""
        assertEquals(320.0, SnapshotImporter.parsePreview(json)!!.totalValue, .01)
        repeat(2) { assertTrue(SnapshotImporter.importSnapshotJson(repo, json).success) }
        val assets = repo.getAllAssetsList()
        assertEquals(3, assets.size)
        assertEquals(1, repo.getAllRecurringCashFlowsList().size)
        val view = PortfolioViewEntity("all", "All", true, "*")
        val summary = repo.calculatePortfolioSummary("2026-03", view, com.example.domain.model.TimeRangeOption.MOM)
        val ledger = com.example.domain.finance.ReviewLedger(assets, repo.getValuesBySnapshotList("2026-03"),
            repo.getAllCategoriesList(), emptyList())
        val review = ledger.month(YearMonth.of(2026, 3))
        assertEquals(320.0, summary.totalValue, .01)
        assertEquals(300.0, summary.totalInvested, .01)
        assertEquals(summary.totalValue, review.assets, .01)
        assertEquals(2, review.rows.size)
        assertEquals(0.0, repo.calculateRecurringSummary("2026-03").totalActiveSalary, .01)
    }

    @Test fun invalidSnapshotIsAtomic() = runBlocking {
        val json = """{"snapshotId":"2026-03","holdings":[
            {"categoryId":"bonds","name":"Alpha","currentValue":1},
            {"categoryId":"bonds","name":"Alpha","currentValue":2}]}"""
        assertFalse(SnapshotImporter.importSnapshotJson(repo, json).success)
        assertTrue(repo.getAllAssetsList().isEmpty())
        assertNull(repo.getSnapshotById("2026-03"))
        assertNull(SnapshotImporter.parsePreview("""{"holdings":[]}"""))
    }

    @Test fun roundTripIncludesFamilyAndTaxData() = runBlocking {
        val dao = db.portfolioDao()
        val person = Investor("mother", "Mother")
        dao.saveInvestor(person)
        val slip = SalarySlip(person.id,"2026-05",50000.0,100.0,1000.0,150.0,47750.0,1000.0)
        val plan = TaxPlan(person.id, 2026, age = 61, otherIncome = 4000.0)
        dao.saveSlip(slip)
        dao.savePlan(plan)
        repo.ensureSnapshotsUpToCurrentMonth(jan)
        val id = repo.saveAsset(AssetEntity(name = "Bond", categoryId = "bonds", ownerId = person.id, tdsPercent = 10.0))
        val credit = IncomeReceipt("r1",id,"","2026-05-01","Interest",500.0,50.0,0.0)
        dao.saveReceipt(credit)
        val json = CloudBackupManager.createFullBackupJson(repo)
        DatabaseInitializer.clearAllUserData(db)
        val result = CloudBackupManager.restoreFullBackupJson(repo, json)
        assertTrue(result.message, result.success)
        assertTrue(dao.investors().first().contains(person))
        assertEquals(slip, dao.slips().first().single())
        assertEquals(plan, dao.plans().first().single())
        assertEquals(credit, dao.receipts().single())
        assertEquals(person.id, dao.getAllAssetsList().single().ownerId)
        assertEquals(10.0, dao.getAllAssetsList().single().tdsPercent,.001)
    }

    @Test fun comparisonsUseTheWholeIntervalAndDoNotAddPlannedSips() = runBlocking {
        val view = PortfolioViewEntity("all", "All", true, "*")
        val id = repo.saveAsset(AssetEntity(categoryId = "mutual_funds", name = "Fund"))
        repo.saveRecurringCashFlow(RecurringCashFlowEntity(name = "Plan", type = "SIP", assetId = id,
            monthlyAmount = 500.0, startMonth = "2026-01"))
        listOf("2026-01", "2026-02", "2026-03").forEachIndexed { index, month ->
            repo.saveSnapshot(MonthlySnapshotEntity(month, 2026, index + 1))
        }
        repo.saveAssetValue(AssetMonthlyValueEntity(id, "2026-01", 1000.0, 1000.0))
        repo.saveAssetValue(AssetMonthlyValueEntity(id, "2026-02", 1600.0, 1500.0, contributions = 500.0))
        repo.saveAssetValue(AssetMonthlyValueEntity(id, "2026-03", 1530.0, 1400.0, withdrawals = 100.0))
        val result = repo.compareTwoPeriods("2026-01", "2026-03", view)
        assertEquals(400.0, result.totalNetCapitalInflows, .001)
        assertEquals(130.0, result.organicDiff, .001)
        assertEquals(130.0, result.assetComparisons.single().organicDiff, .001)
        assertEquals(130.0, result.categoryComparisons.single().organicDiff, .001)
        assertEquals(-130.0, repo.compareTwoPeriods("2026-03", "2026-01", view).organicDiff, .001)
    }

    @Test fun migratedPayslipsKeepRecordedFigures() {
        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL("ALTER TABLE salary_slips RENAME TO placeholder")
        sqlite.execSQL("""CREATE TABLE salary_slips (ownerId TEXT NOT NULL, month TEXT NOT NULL,
            gross REAL NOT NULL, tds REAL NOT NULL, employeePf REAL NOT NULL, PRIMARY KEY(ownerId, month))""")
        sqlite.execSQL("INSERT INTO salary_slips VALUES ('self','2026-09',100000,4000,5000)")
        AppDatabase.MIGRATION_9_10.migrate(sqlite)
        sqlite.query("SELECT * FROM salary_slips").use {
            assertTrue(it.moveToFirst())
            assertEquals(4000.0, it.getDouble(it.getColumnIndexOrThrow("tds")), .01)
            for (column in listOf("takeHome", "meal", "professionalTax"))
                assertTrue(it.isNull(it.getColumnIndexOrThrow(column)))
        }
    }

    @Test fun noPlanIsReportedAsPaymentAndNoTargetsAreAssumed() {
        val month = "2026-04"
        val asset = AssetEntity(id = 1, name = "Fund", categoryId = "mutual_funds")
        val values = listOf(AssetMonthlyValueEntity(1, month, 1240.0, 1000.0))
        val plan = RecurringCashFlowEntity(name = "Fund plan", type = "SIP", startMonth = month, monthlyAmount = 500.0)
        val pack = com.example.domain.engine.ReportingAnalyticsEngine.buildComprehensivePack(
            snapshots = listOf(MonthlySnapshotEntity(month, 2026, 4)), allValuesBySnapshot = mapOf(month to values),
            categories = listOf(CategoryEntity("mutual_funds", "Funds", "INVESTMENT", "bank", "#000000")),
            assets = listOf(asset), recurringFlows = listOf(plan), loans = emptyList(), creditCards = emptyList(),
            insurancePolicies = emptyList(), expenseBreakdowns = emptyList(), totalMonthlyExpense = 0.0,
            monthCashbackEarned = 0.0, monthRefundsReceived = 0.0, fireSettings = com.example.domain.model.FireSettings(),
            timeGranularity = com.example.domain.model.ReportTimeGranularity.MONTHLY, periodAId = month, periodBId = month,
            comparison = null, dsrThresholdPercent = 40.0, targetRunwayMonths = 6.0, includeNearCashInRunway = true,
            includeDebtInRunwayBurn = true, customSelectedCategoryIds = emptySet(), customSelectedAssetIds = emptySet(),
            receipts = listOf(IncomeReceipt("r", 1, "", "2026-04-15", "Dividend", 50.0, 5.0, 100.0)),
            salarySlips = listOf(SalarySlip("self", month, 50000.0, 1000.0, 500.0, takeHome = 48500.0)))
        assertFalse(pack.hasOpeningBalance)
        assertTrue(pack.rebalancingReport.buckets.isEmpty())
        assertEquals(500.0, pack.cashFlowReport.plannedInvestments, .01)
        assertEquals(0.0, pack.cashFlowReport.actualInvestments, .01)
        assertEquals(48545.0, pack.cashFlowReport.actualInflows, .01)
        assertEquals(100.0, pack.cashFlowReport.principalReturned, .01)
        assertEquals(0.0, pack.netWorthAttribution.totalNetWorthChange, .01)
    }
}
