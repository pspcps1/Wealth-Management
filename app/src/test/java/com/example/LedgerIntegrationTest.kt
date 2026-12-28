package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.DatabaseInitializer
import com.example.data.local.entity.*
import com.example.data.repository.*
import com.example.util.*
import com.example.domain.finance.*
import com.example.ui.theme.Accent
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

    @Test fun householdHistoryAddsMissingMonthsOnceAndProtectsEdits() = runBlocking {
        val owner = "22222222-3333-4444-5555-666666666666"
        fun month(id: String, value: Int, cost: Int) = """{"snapshotId":"$id","holdings":[
            {"assetId":42,"ownerId":"$owner","categoryId":"mutual_funds","name":"Fund",
             "investedAmount":$cost,"currentValue":$value,"xirrPercent":8.5},
            {"assetId":43,"categoryId":"bank_balance","name":"Bank","currentValue":300}]}"""
        val current = month("2026-03", 138, 120).dropLast(1) + ""","recurringSips":[
            {"ownerId":"$owner","name":"Regular","type":"SIP","monthlyAmount":20,"assetId":42},
            {"name":"Salary","type":"SALARY","monthlyAmount":500}]}"""
        val prior = month("2026-02", 110, 100)
        val file = """{"portfolioMonths":[$current,$prior]}"""
        val preview = SnapshotImporter.parsePreview(file)!!
        assertEquals(listOf("2026-02", "2026-03"), preview.months)
        assertEquals(438.0, preview.totalValue, .01)
        assertEquals(2, preview.profileCount)
        assertFalse(SnapshotImporter.importSnapshotJson(repo, file, "self").success)
        assertTrue(repo.getAllAssetsList().isEmpty())
        assertTrue(SnapshotImporter.importSnapshotJson(repo, current).success)
        fun monthReview(ledger: ReviewLedger) = ledger.month(YearMonth.parse("2026-03"))
        suspend fun ledger() = ReviewLedger(repo.getAllAssetsList(), repo.getAllAssetValuesList(),
            repo.getAllCategoriesList(), emptyList())
        val one = monthReview(ledger())
        assertEquals(18.0, one.investments().unrealised, .01)
        assertTrue(one.ranked.isEmpty())
        assertEquals(8.5, one.investments().investments.single().statementXirr!!, .001)
        assertEquals(2, SnapshotImporter.importSnapshotJson(repo, file).holdingsCount)
        val both = monthReview(ledger())
        assertEquals(8.0, both.gain, .01)
        assertEquals(1, both.ranked.size)
        val fund = both.ranked.single().asset
        val rules = repo.getAllRecurringCashFlowsList()
        assertEquals(fund.id, rules.single { it.type == "SIP" }.assetId)
        val plan = reviewCashFlow(both.month, owner, ledger().assets, rules, emptyList())
        assertEquals(20.0, plan.sips, .01)
        assertEquals(0.0, plan.salary, .01)
        assertEquals(500.0, reviewCashFlow(both.month, null, ledger().assets, rules, emptyList()).salary, .01)
        repo.saveAssetValue(AssetMonthlyValueEntity(fund.id, "2026-03", 0.0))
        val repeated = SnapshotImporter.importSnapshotJson(repo, file)
        assertTrue(repeated.success)
        assertEquals(0, repeated.holdingsCount)
        assertEquals(0.0, repo.getValuesBySnapshotList("2026-03").single { it.assetId == fund.id }.value, .01)
        assertEquals(2, repo.getAllRecurringCashFlowsList().size)
        assertEquals(2, db.portfolioDao().investors().first().size)
    }

    @Test fun profileDirectoryReusesLocalIdsAndNamesNewOwnersOnce() = runBlocking {
        val id = "44444444-3333-4444-5555-666666666666"
        db.portfolioDao().saveInvestor(Investor("local", "Second"))
        val json = """{"profiles":[{"id":"self","name":"First"},{"id":"remote","name":"Second"},
            {"id":"$id","name":"Third"}],"portfolioMonths":[
            {"snapshotId":"2026-03","holdings":[
              {"name":"Bank","categoryId":"bank_balance","ownerId":"self","currentValue":1},
              {"name":"Bank","categoryId":"bank_balance","ownerId":"remote","currentValue":2},
              {"name":"Bank","categoryId":"bank_balance","ownerId":"$id","currentValue":3}]}]}"""
        assertEquals(listOf("First", "Second", "Third"), SnapshotImporter.parsePreview(json)!!.profileNames)
        repeat(2) { assertTrue(SnapshotImporter.importSnapshotJson(repo, json).success) }
        assertEquals(mapOf("self" to "First", "local" to "Second", id to "Third"),
            db.portfolioDao().investors().first().associate { it.id to it.name })
        assertEquals(mapOf("self" to 1.0, "local" to 2.0, id to 3.0),
            repo.getAllAssetsList().associate { it.ownerId to it.initialInvestedAmount })
        assertFalse(SnapshotImporter.importSnapshotJson(repo, json.replace("Third", "Second")).success)
    }

    @Test fun conflictingHistoryRollsBackEveryMonthAndNewOwner() = runBlocking {
        val row = """{"categoryId":"bonds","name":"Alpha","currentValue":100}"""
        val owner = "22222222-3333-4444-5555-666666666666"
        val conflict = """{"portfolioMonths":[{"snapshotId":"2026-02","holdings":[$row,$row]},
            {"snapshotId":"2026-03","holdings":[{"ownerId":"$owner","categoryId":"bonds","name":"B","currentValue":1}]}]}"""
        assertFalse(SnapshotImporter.importSnapshotJson(repo, conflict).success)
        assertTrue(repo.getAllAssetsList().isEmpty())
        assertTrue(db.portfolioDao().investors().first().none { it.id == owner })
        assertNull(repo.getSnapshotById("2026-03"))
        assertNull(SnapshotImporter.parsePreview(conflict.replace("2026-03", "2026-02")))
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

    @Test fun migrationRetainsExistingBalancesAndAssignsLinkedFlowsToTheInvestor() = runBlocking {
        val assetId = repo.saveAsset(AssetEntity(name = "Test fund", categoryId = "mutual_funds", ownerId = "other"))
        val sqlite = db.openHelper.writableDatabase
        val tables = listOf("expenses", "loans", "credit_cards", "insurance_policies",
            "cashback_refunds", "recurring_cash_flows")
        for (table in tables) {
            sqlite.execSQL("ALTER TABLE $table RENAME TO old_$table")
            sqlite.execSQL("CREATE TABLE $table (assetId INTEGER, amount REAL NOT NULL)")
            sqlite.execSQL("INSERT INTO $table VALUES (NULL, 125.50)")
        }
        sqlite.execSQL("INSERT INTO recurring_cash_flows VALUES ($assetId, 250.25)")
        AppDatabase.MIGRATION_10_11.migrate(sqlite)
        for (table in tables) {
            sqlite.query("SELECT ownerId, amount FROM $table ORDER BY amount").use {
                assertTrue(it.moveToFirst())
                assertEquals("self", it.getString(0))
                assertEquals(125.50, it.getDouble(1), .001)
                if (table == "recurring_cash_flows") {
                    assertTrue(it.moveToNext())
                    assertEquals("other", it.getString(0))
                    assertEquals(250.25, it.getDouble(1), .001)
                }
            }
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

    @Test fun sameNamesAcrossProfilesStaySeparateAndRepeatImportOnlyUpdatesThatOwner() = runBlocking {
        db.portfolioDao().saveInvestor(Investor("other", "Another investor"))
        val other = PortfolioRepository(db, "other")
        val me = PortfolioRepository(db, "self")
        fun statement(value: Int) = """{"snapshotId":"2026-03","holdings":[
            {"categoryId":"mutual_funds","name":"Alpha","currentValue":$value}],
            "recurringSips":[{"type":"SIP","name":"Plan","monthlyAmount":$value}]}"""
        assertTrue(SnapshotImporter.importSnapshotJson(repo, statement(100)).success)
        for (value in listOf(200, 250, 250)) {
            val result = SnapshotImporter.importSnapshotJson(repo, statement(value), "other")
            assertTrue(result.message, result.success)
        }
        val mismatch = statement(800).replace("\"categoryId\"", "\"ownerId\":\"self\",\"categoryId\"")
        assertFalse(SnapshotImporter.importSnapshotJson(repo, mismatch, "other").success)
        assertEquals(2, repo.getAllAssetsList().size)
        val view = PortfolioViewEntity("all", "All", true, "*")
        for ((source, expected) in listOf(me to 100.0, other to 250.0, repo to 350.0)) {
            assertEquals(expected, source.getValuesBySnapshotList("2026-03").sumOf { it.value }, .01)
            assertEquals(expected, source.getAllRecurringCashFlowsList().sumOf { it.monthlyAmount }, .01)
            val summary = source.calculatePortfolioSummary("2026-03", view, com.example.domain.model.TimeRangeOption.MOM)
            assertEquals(expected, summary.totalValue, .01)
        }
    }

    @Test fun profileEntriesAndOwnersSurviveHouseholdEditsAndBackup() = runBlocking {
        val dao = db.portfolioDao()
        dao.saveInvestor(Investor("other", "Other"))
        val other = PortfolioRepository(db, "other")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val loanRepo = LoanRepository(db.loanDao())
        val cards = CreditCardRepository(db.creditCardDao(), context)
        val cover = InsuranceRepository(db.insuranceDao())
        val rewards = CashbackRefundRepository(db.cashbackRefundDao())
        repo.ensureSnapshotsUpToCurrentMonth(jan)
        other.saveExpense(ExpenseEntity(snapshotId = "2026-01", expenseCategoryId = "utilities", title = "Power", amount = 700.0))
        val edited = repo.getAllExpensesList().single().copy(ownerId = "self", amount = 750.0)
        repo.saveExpense(edited)
        assertEquals(750.0, other.getAllExpensesList().single().amount, .01)
        loanRepo.forOwner("other").saveLoan(LoanEntity(name = "Home", currentOutstanding = 5000.0))
        val loan = loanRepo.allLoans.first().single()
        loanRepo.saveLoan(loan.copy(ownerId = "self", currentOutstanding = 4000.0))
        cards.forOwner("other").saveCard(CreditCardEntity(bankName = "Example", cardName = "Example card"))
        cover.forOwner("other").savePolicy(InsuranceEntity(policyName = "Health"))
        rewards.forOwner("other").saveItem(CashbackRefundEntity(title = "Credit", amount = 200.0))
        other.saveRecurringCashFlow(RecurringCashFlowEntity(name = "Rent", type = "FIXED_EXPENSE",
            monthlyAmount = 2500.0, startMonth = "2026-01"))
        assertTrue(loanRepo.forOwner("self").allLoans.first().isEmpty())
        assertTrue(cards.forOwner("self").allCards.first().isEmpty())
        assertTrue(cover.forOwner("self").allPolicies.first().isEmpty())
        assertTrue(rewards.forOwner("self").allItems.first().isEmpty())
        val json = CloudBackupManager.createFullBackupJson(repo)
        DatabaseInitializer.clearAllUserData(db)
        val result = CloudBackupManager.restoreFullBackupJson(repo, json)
        assertTrue(result.message, result.success)
        assertEquals("other", repo.getAllExpensesList().single().ownerId)
        assertEquals("other", repo.getAllRecurringCashFlowsList().single().ownerId)
        assertEquals("other", loanRepo.allLoans.first().single().ownerId)
        assertEquals("other", cover.allPolicies.first().single().ownerId)
        assertEquals("other", cards.allCards.first().single().ownerId)
        assertEquals("other", rewards.allItems.first().single().ownerId)
    }

    private suspend fun report(month: String): com.example.domain.model.ComprehensiveAnalyticsPack {
        val snapshots = repo.getAllSnapshotsList()
        return com.example.domain.engine.ReportingAnalyticsEngine.buildComprehensivePack(
            snapshots = snapshots, allValuesBySnapshot = repo.getAllAssetValuesList().groupBy { it.snapshotId },
            categories = repo.getAllCategoriesList(), assets = repo.getAllAssetsList(),
            recurringFlows = repo.getAllRecurringCashFlowsList(), loans = db.loanDao().getAllLoansList(),
            creditCards = db.creditCardDao().getAllCardsList(), insurancePolicies = db.insuranceDao().getAllPoliciesList(),
            expenseBreakdowns = emptyList(), totalMonthlyExpense = repo.getExpensesBySnapshotList(month).sumOf { it.amount },
            monthCashbackEarned = 0.0, monthRefundsReceived = 0.0, fireSettings = com.example.domain.model.FireSettings(),
            timeGranularity = com.example.domain.model.ReportTimeGranularity.MONTHLY,
            periodAId = snapshots.first().id, periodBId = month,
            comparison = null, dsrThresholdPercent = 40.0, targetRunwayMonths = 6.0, includeNearCashInRunway = true,
            includeDebtInRunwayBurn = true, customSelectedCategoryIds = emptySet(), customSelectedAssetIds = emptySet(),
            receipts = db.portfolioDao().receipts(), trades = db.portfolioDao().tradeList()
        )
    }

    @Test fun eightSampleMonthsReconcileAcrossYearBoundary() = runBlocking {
        val last = YearMonth.of(2027, 3)
        DatabaseInitializer.seedSampleData(db, last)
        val months = (7L downTo 0L).map { last.minusMonths(it) }
        assertEquals(months.map { it.toString() }, repo.getAllSnapshotsList().map { it.id })
        val view = repo.getAllPortfolioViewsList().single { it.id == "view_complete" }
        val assets = repo.getAllAssetsList()
        val values = repo.getAllAssetValuesList()
        val ledger = com.example.domain.finance.ReviewLedger(assets, values, repo.getAllCategoriesList(),
            db.portfolioDao().receipts())
        val history = repo.getHistoricalPoints(view)
        var previous = 0.0
        months.forEachIndexed { index, month ->
            val key = month.toString()
            val rows = values.filter { it.snapshotId == key }
            assertEquals(22, rows.size)
            val expected = rows.sumOf { it.value }
            val investments = rows.filter { it.assetId !in setOf(1L, 2L, 17L, 18L, 19L) }
            val cost = investments.sumOf { it.investedAmount }
            val value = investments.sumOf { it.value }
            val summary = repo.calculatePortfolioSummary(key, view, com.example.domain.model.TimeRangeOption.MOM)
            val pack = report(key)
            val review = ledger.month(month)
            val performance = pack.portfolioReport.performance
            assertTrue(expected > 0)
            assertEquals(expected, summary.totalValue, .001)
            assertEquals(expected, history.single { it.snapshotId == key }.portfolioValue, .001)
            assertEquals(expected, pack.netWorthReport.totalAssets, .001)
            assertEquals(expected, review.assets, .001)
            assertEquals(value, performance.currentPortfolioValue, .001)
            assertEquals(value, summary.investmentReturn.currentValue, .001)
            assertEquals(cost, performance.investedCapital, .001)
            assertEquals(cost, summary.investmentReturn.totalInvested, .001)
            assertEquals(value - cost, performance.unrealizedGain, .001)
            assertEquals(41000.0, pack.cashFlowReport.actualInvestments, .001)
            assertEquals(41000.0, summary.activeMonthlySips, .001)
            assertEquals(165000.0,pack.plan!!.income,.001)
            assertEquals(if (index == 7) 43500.0 else 41000.0,pack.plan!!.next,.001)
            assertEquals(if (index == 5) 5000.0 else 0.0,performance.realizedGain,.001)
            assertEquals(expected - 248000.0, pack.performanceByCategory.sumOf { it.value }, .01)
            assertEquals(0, summary.carriedCount)
            assertEquals(0, pack.carriedCount)
            val expectedNetInterest = 720.0 + if (index in setOf(1, 4, 7)) 2835.0 else 0.0
            assertEquals(expectedNetInterest, review.net, .01)
            assertEquals(review.net, pack.cashFlowReport.scheduledInterest, .01)
            assertEquals(review.net, pack.cashFlowReport.grossReceipts - pack.cashFlowReport.withholding, .01)
            assertEquals(8, repo.getExpensesBySnapshotList(key).size)
            if (index > 0) {
                val external = if (index == 5) 21000.0 else 41000.0
                assertEquals(external, summary.growth.netCapitalInflows, .001)
                assertEquals(expected - previous - external, summary.growth.organicDiff, .001)
                assertEquals(summary.growth.organicDiff, pack.netWorthAttribution.marketMovementContribution, .001)
            }
            previous = expected
        }
        assertEquals(10524800.0, previous, .001)
        assertTrue(runCatching { DatabaseInitializer.seedSampleData(db, last) }.isFailure)
        assertEquals(values.size, repo.getAllAssetValuesList().size)
    }

    @Test fun missingMonthUsesPriorBalanceButExplicitZeroNeverResurrectsIt() = runBlocking {
        val view = PortfolioViewEntity("all", "All", true, "*")
        val fund = repo.saveAsset(AssetEntity(name = "Fund", categoryId = "mutual_funds"))
        val cash = repo.saveAsset(AssetEntity(name = "Cash", categoryId = "bank_balance"))
        for (m in 1..4) repo.saveSnapshot(MonthlySnapshotEntity("2026-0$m", 2026, m))
        repo.saveAssetValue(AssetMonthlyValueEntity(fund, "2026-01", 1000.0, 950.0, contributions = 200.0))
        repo.saveAssetValue(AssetMonthlyValueEntity(cash, "2026-01", 600.0, 400.0))
        repo.saveAssetValue(AssetMonthlyValueEntity(cash, "2026-03", 800.0, 400.0))
        repo.saveAssetValue(AssetMonthlyValueEntity(fund, "2026-04", 0.0, 0.0))
        val expected = listOf(1600.0, 1600.0, 1800.0, 800.0)
        expected.forEachIndexed { index, total ->
            val key = "2026-0${index + 1}"
            val dashboard = repo.calculatePortfolioSummary(key, view, com.example.domain.model.TimeRangeOption.MOM)
            val pack = report(key)
            assertEquals(total, dashboard.totalValue, .01)
            assertEquals(total, pack.netWorthReport.totalAssets, .01)
            assertEquals(if (index == 3) 0.0 else 50.0, dashboard.investmentReturn.totalGainLoss, .01)
            assertEquals(dashboard.carriedCount, pack.carriedCount)
            if (index > 0) assertEquals(0.0, pack.cashFlowReport.actualInvestments, .01)
        }
        assertEquals(2, report("2026-02").carriedCount)
        assertTrue(repo.getValuesBySnapshotList("2026-02").isEmpty())
        assertEquals(4, repo.getAllAssetValuesList().size)
    }

    @Test fun archiveIncludesAllOwnersHistoryPhotosAndOriginalDocuments() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val user = UserProfileRepository(app)
        val fire = FireSettingsRepository(app)
        val dao = db.portfolioDao()
        DatabaseInitializer.seedSampleData(db, YearMonth.of(2026,3))
        val first = repo.getAllSnapshotsList().first()
        repo.saveSnapshot(first.copy(isReviewed = false))
        val photo = java.io.File.createTempFile("test-avatar", ".png", app.filesDir)
        val bytes = android.util.Base64.decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGBB4Z7kQAAAABJRU5ErkJggg==", 0)
        photo.writeBytes(bytes)
        val source = java.io.File.createTempFile("test-statement", ".pdf", app.filesDir)
        source.writeBytes(ByteArray(240000) { (it % 251).toByte() })
        val key = "Payslip/self/${first.id}"
        db.storeDocument(app, android.net.Uri.fromFile(source), key)
        val profile = UserProfile("Demo", profileImagePath = photo.absolutePath)
        val settings = com.example.domain.model.FireSettings(inflationRate = 4.25)
        Accent.select(app, "PLUM")
        val backup = CloudBackupManager.createFullBackupJson(PortfolioRepository(db, "parent"), profile, settings, app)
        Accent.select(app, "BLUE")
        val months = repo.getAllSnapshotsList().toSet()
        assertEquals(8, months.size)
        val values = repo.getAllAssetValuesList().toSet()
        val trades = dao.tradeList()
        val original = source.readBytes()
        photo.delete()
        source.delete()
        val copy = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            val target = PortfolioRepository(copy)
            val result = CloudBackupManager.restoreFullBackupJson(target, backup, user, fire)
            assertTrue(result.message, result.success)
            assertEquals(3,copy.portfolioDao().investors().first().size)
            assertEquals(Accent.PLUM, Accent.current)
            assertEquals(months, target.getAllSnapshotsList().toSet())
            assertEquals(values, target.getAllAssetValuesList().toSet())
            assertEquals(8, target.getAllCreditCardStatementsList().size)
            assertFalse(target.getAllSnapshotsList().first().isReviewed)
            assertEquals(trades,copy.portfolioDao().tradeList())
            assertEquals(8,copy.portfolioDao().slips().first().size)
            assertEquals(settings,fire.fireSettings.value)
            assertArrayEquals(bytes,java.io.File(user.userProfile.value.profileImagePath!!).readBytes())
            val out = java.io.ByteArrayOutputStream()
            copy.portfolioDao().document(key).forEach { out.write(android.util.Base64.decode(it.content,0)) }
            assertArrayEquals(original,out.toByteArray())
            target.saveAsset(AssetEntity(name="Keep",categoryId="epf"))
            val broken = org.json.JSONObject(backup).put("sha256","invalid").toString()
            assertFalse(CloudBackupManager.restoreFullBackupJson(target,broken,user,fire).success)
            assertTrue(target.getAllAssetsList().any { it.name == "Keep" })
        } finally {
            Accent.select(app, "LAGOON")
            copy.close()
        }
    }

    @Test fun tradeEditsReconcileMonthlyEntriesWithoutRepeatingCapital() = runBlocking {
        val id = repo.saveAsset(AssetEntity(name="Fund",categoryId="mutual_funds",investmentDate="2023-01-01"))
        repo.saveSnapshot(MonthlySnapshotEntity("2024-01",2024,1))
        val row = AssetMonthlyValueEntity(id,"2024-01",1300.0,1200.0,500.0)
        repo.saveAssetValue(row)
        val entries = listOf(InvestmentTrade(assetId=id,date="2024-01-14",amount=500.0),
            InvestmentTrade(assetId=id,date="2024-01-21",amount=-300.0))
        repeat(2) { repo.recordTrades(row,entries) }
        val saved = repo.getValuesBySnapshotList("2024-01").single()
        assertEquals(500.0,saved.contributions,.01)
        assertEquals(300.0,saved.withdrawals,.01)
        assertEquals(2,db.portfolioDao().tradeList().size)
        assertTrue(runCatching { repo.recordTrades(row,listOf(entries.first().copy(date="2024-02-02"))) }.isFailure)
        assertEquals(2,db.portfolioDao().tradeList().size)
    }

    @Test fun upgradeFromElevenKeepsPriorRecords() = runBlocking {
        repo.saveAsset(AssetEntity(name="Existing", categoryId="epf"))
        val sqlite = db.openHelper.writableDatabase
        sqlite.execSQL("DROP TABLE investment_trades")
        sqlite.execSQL("DROP TABLE documents")
        AppDatabase.MIGRATION_11_12.migrate(sqlite)
        assertEquals("Existing",repo.getAllAssetsList().single().name)
        assertTrue(db.portfolioDao().tradeList().isEmpty())
        assertTrue(db.portfolioDao().documents().first().isEmpty())
    }

    @Test fun rateOnlyStatementKeepsAmountsAndRealDatesAcrossBackup() = runBlocking {
        val file = InvestmentStatementParser.parseText("Scheme Name,Folio,Invested,Current Value,XIRR,Return %\nIndex,123,10000,12100,0.5%,21%")
        repo.importStatement(file,"2025-03","self",true)
        val original = repo.getValuesBySnapshotList("2025-03").single()
        assertEquals(.5,original.statementXirr!!,.001)
        assertEquals("",repo.getAllAssetsList().single().investmentDate)
        val asset = repo.getAllAssetsList().single().copy(investmentDate="2022-07-01")
        repo.updateAsset(asset)
        val rates = InvestmentStatementParser.parseText("Holdings as on 2025-03-21\nScheme Name,Folio,XIRR\nIndex,123,10%")
        assertTrue(runCatching { repo.importStatement(rates,"2025-04","self",true) }.isFailure)
        assertTrue(runCatching { repo.importStatement(rates,"2025-03","other",true) }.isFailure)
        repo.importStatement(rates,"2025-03","self",true)
        val expected = original.copy(statementXirr=10.0, statementAsOf="2025-03-21")
        assertEquals(expected,repo.getValuesBySnapshotList("2025-03").single())
        assertEquals(asset,repo.getAllAssetsList().single())
        val archive = CloudBackupManager.createFullBackupJson(repo)
        assertTrue(CloudBackupManager.restoreFullBackupJson(repo,archive).success)
        assertEquals(expected,repo.getValuesBySnapshotList("2025-03").single())
        assertEquals(asset,repo.getAllAssetsList().single())
    }

    @Test fun recurringDepositSkipsOpeningAndMaturityAndDoesNotLeakToStocks() = runBlocking {
        val id = repo.saveAsset(AssetEntity(name="Deposit",categoryId="recurring_deposits",investmentDate="2025-01-15",
            installmentAmount=1000.0, installmentFrequency="QUARTERLY", maturityDate="2026-01-15"))
        val flow = repo.getAllRecurringCashFlowsList().single { it.assetId == id }
        assertEquals("2025-04",flow.startMonth)
        assertEquals("2025-12",flow.endMonth)
        repo.updateAsset(repo.getAllAssetsList().single().copy(categoryId="indian_stocks"))
        assertTrue(repo.getAllRecurringCashFlowsList().none { it.assetId == id })
    }

    @Test fun upgradeFromTwelveKeepsClosingValues() {
        val sql = db.openHelper.writableDatabase
        sql.execSQL("ALTER TABLE asset_monthly_values RENAME TO old_values")
        sql.execSQL("CREATE TABLE asset_monthly_values AS SELECT assetId,snapshotId,value,investedAmount,contributions,withdrawals,notes FROM old_values")
        sql.execSQL("INSERT INTO asset_monthly_values VALUES(1,'2025-03',123,99,5,0,'prior')")
        AppDatabase.MIGRATION_12_13.migrate(sql)
        sql.query("SELECT value, notes, statementXirr, statementAsOf FROM asset_monthly_values").use {
            assertTrue(it.moveToFirst())
            assertEquals(123,it.getInt(0))
            assertEquals("prior",it.getString(1))
            assertTrue(it.isNull(2) && it.isNull(3))
        }
    }

}
