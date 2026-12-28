package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.DatabaseInitializer
import com.example.data.local.entity.*
import com.example.domain.engine.UnifiedFinancialEngine
import com.example.domain.finance.IncomeSchedule
import com.example.domain.finance.YieldTerms
import com.example.domain.finance.frequencyMonths
import com.example.domain.finance.countsForReturns
import com.example.domain.finance.valuationHistory
import com.example.domain.finance.Capital
import com.example.domain.finance.capital
import com.example.domain.finance.amountDue
import com.example.domain.finance.recurringIncome
import kotlinx.coroutines.flow.first
import java.time.YearMonth
import com.example.domain.model.*
import kotlinx.coroutines.flow.Flow
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine

class PortfolioRepository(internal val db: AppDatabase, private val ownerId: String? = null) {

    internal val portfolioDao = db.portfolioDao()
    internal suspend fun <T> transaction(block: suspend () -> T) = db.withTransaction(block)
    private val expenseDao = db.expenseDao()
    private val loanDao = db.loanDao()

    // Ensure defaults exist
    suspend fun ensureDefaults() {
        DatabaseInitializer.ensureDefaultCategoriesExist(db)
        ensureSnapshotsUpToCurrentMonth()
    }

    suspend fun markSnapshotReviewed(snapshotId: String) {
        portfolioDao.markSnapshotReviewed(snapshotId)
    }

    /**
     * Guarantees that monthly snapshots exist sequentially up to the current calendar month.
     * If the app was not opened or updated for 2-3 months, missing snapshots are automatically
     * created by carrying forward the previous month's asset values.
     * Auto-copied snapshots are marked with isReviewed = false until the user reviews & saves.
     */
    suspend fun ensureSnapshotsUpToCurrentMonth(today: YearMonth = YearMonth.now()): List<String> = transaction {
        val snapshots = portfolioDao.getAllSnapshotsList().filter { it.id <= today.toString() }
        val created = mutableListOf<String>()
        var period = snapshots.lastOrNull()?.let { runCatching { YearMonth.parse(it.id) }.getOrNull() } ?: today
        var prior = snapshots.dropLast(1).lastOrNull()?.id
        while (period <= today) {
            val id = period.toString()
            if (portfolioDao.getSnapshotById(id) == null) {
                val notes = prior?.let { "Auto-copied from $it" } ?: ""
                portfolioDao.insertSnapshot(MonthlySnapshotEntity(id, period.year, period.monthValue,
                    notes = notes, isReviewed = prior == null))
                if (prior != null) {
                    portfolioDao.insertAssetValues(portfolioDao.getValuesBySnapshotList(prior).map {
                        it.copy(snapshotId = id, statementAsOf = null, statementXirr = null, contributions = 0.0, withdrawals = 0.0, notes = notes)
                    })
                }
                created += id
            }
            postCredits(id, prior)
            prior = id
            period = period.plusMonths(1)
        }
        created
    }

    suspend fun restoreDefaultCategories() {
        DatabaseInitializer.restoreAllDefaultCategories(db)
    }

    // Categories
    fun getAllCategories(): Flow<List<CategoryEntity>> = portfolioDao.getAllCategories()
    suspend fun getAllCategoriesList(): List<CategoryEntity> {
        val list = portfolioDao.getAllCategoriesList()
        if (list.isEmpty()) {
            DatabaseInitializer.ensureDefaultCategoriesExist(db)
            return portfolioDao.getAllCategoriesList()
        }
        return list
    }
    suspend fun saveCategory(category: CategoryEntity) = portfolioDao.insertCategory(category)
    suspend fun deleteCategory(category: CategoryEntity) = portfolioDao.deleteCategory(category)

    // Assets (with automatic Recurring Cash Flow synchronization for RDs & Payout Bonds/FDs)
    fun getAllAssets(): Flow<List<AssetEntity>> = portfolioDao.getAllAssets().map { rows ->
        rows.filter { ownerId == null || it.ownerId == ownerId }
    }
    fun getActiveAssets(): Flow<List<AssetEntity>> = portfolioDao.getActiveAssets().map { rows -> rows.filter { ownerId == null || it.ownerId == ownerId } }
    fun getAssetsByCategory(categoryId: String): Flow<List<AssetEntity>> = portfolioDao.getAssetsByCategory(categoryId).map { rows -> rows.filter { ownerId == null || it.ownerId == ownerId } }
    suspend fun getAllAssetsList(): List<AssetEntity> = portfolioDao.getAllAssetsList().filter { ownerId == null || it.ownerId == ownerId }

    suspend fun saveAsset(asset: AssetEntity): Long {
        val savedId = portfolioDao.insertAsset(asset)
        val savedAsset = if (asset.id == 0L) asset.copy(id = savedId) else asset
        syncAssetRecurringFlows(savedAsset)
        return savedId
    }

    suspend fun updateAsset(asset: AssetEntity) {
        portfolioDao.updateAsset(asset)
        syncAssetRecurringFlows(asset)
    }

    suspend fun deleteAsset(asset: AssetEntity) {
        val linkedFlows = portfolioDao.getAllRecurringCashFlowsList().filter { it.assetId == asset.id }
        for (flow in linkedFlows) {
            portfolioDao.deleteRecurringCashFlow(flow)
        }
        portfolioDao.clearAssetTrades(asset.id)
        portfolioDao.deleteReceipts(asset.id)
        portfolioDao.deleteValuesByAsset(asset.id)
        portfolioDao.deleteAsset(asset)
    }

    /**
     * Automatically synchronizes RD installments and Bond/FD periodic interest/principal payouts
     * with RecurringCashFlowEntity so the user never has to enter them twice.
     */
    private suspend fun syncAssetRecurringFlows(asset: AssetEntity) {
        if (asset.id == 0L) return
        val existingFlows = portfolioDao.getAllRecurringCashFlowsList().filter { it.assetId == asset.id }

        if (asset.status != "ACTIVE") {
            for (f in existingFlows) {
                if (f.isActive) portfolioDao.updateRecurringCashFlow(f.copy(isActive = false))
            }
            return
        }

        val startMonth = if (asset.investmentDate.length >= 7) asset.investmentDate.take(7) else YearMonth.now().toString()
        val endMonth = if (asset.maturityDate.length >= 7) asset.maturityDate.take(7) else null
        val dayOfMonth = asset.investmentDate.split("-").getOrNull(2)?.toIntOrNull()?.coerceIn(1, 28) ?: 5

        // 1. Recurring Deposit (RD) auto-sync
        val kind = YieldTerms.forCategory(asset.categoryId)
        if (kind != YieldTerms.RD) {
            existingFlows.filter { it.type == "RD" && it.notes.startsWith("Auto-synced") }
                .forEach { portfolioDao.deleteRecurringCashFlow(it) }
        } else {
            val instAmt = if (asset.installmentAmount > 0.0) asset.installmentAmount else asset.initialInvestedAmount
            if (instAmt > 0.0) {
                val monthlyNorm = when (asset.installmentFrequency.uppercase(Locale.US)) {
                    "QUARTERLY" -> instAmt / 3.0
                    "HALF_YEARLY" -> instAmt / 6.0
                    "ANNUALLY" -> instAmt / 12.0
                    else -> instAmt
                }
                val existingRd = existingFlows.firstOrNull { it.type == "RD" }
                val rdFlow = RecurringCashFlowEntity(
                    ownerId = asset.ownerId,
                    id = existingRd?.id ?: 0L,
                    name = "${asset.name} (RD)",
                    type = "RD",
                    categoryId = asset.categoryId,
                    assetId = asset.id,
                    monthlyAmount = monthlyNorm,
                    startMonth = YearMonth.parse(startMonth).plusMonths(frequencyMonths(asset.installmentFrequency).coerceAtLeast(1).toLong()).toString(),
                    endMonth = endMonth?.let { YearMonth.parse(it).minusMonths(1).toString() },
                    dayOfMonth = dayOfMonth,
                    isActive = true,
                    notes = "Auto-synced from RD asset",
                    frequency = asset.installmentFrequency,
                    installmentAmount = instAmt,
                    interestRate = asset.interestRate
                )
                if (existingRd != null) {
                    portfolioDao.updateRecurringCashFlow(rdFlow)
                } else {
                    portfolioDao.insertRecurringCashFlow(rdFlow)
                }
            }
        }

        // 2. Non-Cumulative FD / Bond Interest Payout auto-sync
        val hasPeriodicInterestPayout = kind in setOf(YieldTerms.FD, YieldTerms.BOND, YieldTerms.GOLD) &&
            asset.interestRate > 0.0 &&
            asset.payoutFrequency != "NONE" &&
            asset.payoutFrequency != "AT_MATURITY" &&
            (asset.payoutType == "INTEREST_ONLY" || asset.payoutType == "INTEREST_AND_PRINCIPAL")

        if (!hasPeriodicInterestPayout) {
            existingFlows.filter { it.type == "INTEREST_PAYOUT" && it.notes.startsWith("Auto-synced") }
                .forEach { portfolioDao.deleteRecurringCashFlow(it) }
        }
        if (hasPeriodicInterestPayout && asset.initialInvestedAmount > 0.0) {
            val monthlyInterest = ((asset.faceValue.takeIf { it > 0 } ?: asset.initialInvestedAmount) * (asset.interestRate / 100.0)) / 12.0
            val periodInstallment = when (asset.payoutFrequency.uppercase(Locale.US)) {
                "QUARTERLY" -> monthlyInterest * 3.0
                "HALF_YEARLY" -> monthlyInterest * 6.0
                "ANNUALLY" -> monthlyInterest * 12.0
                else -> monthlyInterest
            }
            val existingInt = existingFlows.firstOrNull { it.type == "INTEREST_PAYOUT" }
            val intFlow = RecurringCashFlowEntity(
                ownerId = asset.ownerId,
                id = existingInt?.id ?: 0L,
                name = "${asset.name} Interest Payout",
                type = "INTEREST_PAYOUT",
                categoryId = asset.categoryId,
                assetId = asset.id,
                monthlyAmount = monthlyInterest,
                startMonth = asset.firstCouponDate.takeIf { it.isNotBlank() }?.take(7)
                    ?: YearMonth.parse(startMonth).plusMonths(frequencyMonths(asset.payoutFrequency).toLong()).toString(),
                endMonth = endMonth,
                dayOfMonth = dayOfMonth,
                isActive = true,
                notes = "Auto-synced ${asset.interestRate}% p.a. payout",
                frequency = asset.payoutFrequency,
                installmentAmount = periodInstallment,
                interestRate = asset.interestRate
            )
            if (existingInt != null) {
                portfolioDao.updateRecurringCashFlow(intFlow)
            } else {
                portfolioDao.insertRecurringCashFlow(intFlow)
            }
        }
    }

    /**
     * 1-Click Monthly Automation:
     * Applies active SIPs & RDs to their linked/matching assets in [snapshotId],
     * and reduces active Loan balances by the principal component of their monthly EMI.
     */
    suspend fun applyMonthlySipsAndEmisForSnapshot(snapshotId: String): String = transaction {
        if (snapshotId.isBlank()) return@transaction "Please select a valid month snapshot first."

        val allAssets = getAllAssetsList().filter { it.status == "ACTIVE" }
        val allFlows = getAllRecurringCashFlowsList().filter {
            it.isActive && !it.notes.startsWith("Payroll/") && isFlowActiveInMonth(it, snapshotId) &&
            it.type in setOf("SIP", "RD", "RECURRING_INVESTMENT", "PPF_EPF_CONTRIBUTION")
        }
        val currentVals = portfolioDao.getValuesBySnapshotList(snapshotId).associateBy { it.assetId }.toMutableMap()
        val allSnapshots = portfolioDao.getAllSnapshotsList().sortedWith(compareBy({ it.year }, { it.month }))
        val currIdx = allSnapshots.indexOfFirst { it.id == snapshotId }
        val prevSnap = if (currIdx > 0) allSnapshots[currIdx - 1] else allSnapshots.lastOrNull { it.id < snapshotId }
        val prevVals = if (prevSnap != null) portfolioDao.getValuesBySnapshotList(prevSnap.id).associateBy { it.assetId } else emptyMap()

        var appliedSipCount = 0
        var totalSipAppliedAmount = 0.0

        for (flow in allFlows) {
            val due = flow.amountDue(snapshotId)
            if (due <= 0.0) continue
            val targetAsset = if (flow.assetId != null) allAssets.singleOrNull { it.id == flow.assetId }
                else allAssets.singleOrNull {
                    it.ownerId == flow.ownerId && it.categoryId == flow.categoryId && flow.name.contains(it.name, ignoreCase = true)
                }
            if (targetAsset == null) continue

            val existing = currentVals[targetAsset.id]
            val marker = "[AUTO_SIP:${flow.id}:$snapshotId]"
            if (existing != null && existing.notes.contains(marker)) {
                continue // Already applied this flow for this snapshot
            }

            val baseVal = existing?.value ?: prevVals[targetAsset.id]?.value ?: targetAsset.initialInvestedAmount
            val baseInv = existing?.investedAmount?.takeIf { it > 0.0 }
                ?: prevVals[targetAsset.id]?.investedAmount?.takeIf { it > 0.0 }
                ?: targetAsset.initialInvestedAmount.takeIf { it > 0.0 }
                ?: baseVal
            val baseContrib = existing?.contributions ?: 0.0

            val updatedVal = AssetMonthlyValueEntity(
                assetId = targetAsset.id,
                snapshotId = snapshotId,
                value = baseVal + due,
                investedAmount = baseInv + due,
                contributions = baseContrib + due,
                withdrawals = existing?.withdrawals ?: 0.0,
                statementXirr = existing?.statementXirr, statementAsOf = existing?.statementAsOf,
                notes = "${existing?.notes ?: ""} $marker".trim()
            )
            portfolioDao.insertAssetValue(updatedVal)
            currentVals[targetAsset.id] = updatedVal
            appliedSipCount++
            totalSipAppliedAmount += due
        }

        // Apply Loan EMIs (principal reduction) for active loans
        val activeLoans = loanDao.getAllLoansList().filter { (ownerId == null || it.ownerId == ownerId) && it.isActive && it.currentOutstanding > 0.0 && it.monthlyEmi > 0.0 }
        var appliedLoanCount = 0
        var totalLoanPrincipalReduced = 0.0

        for (loan in activeLoans) {
            val loanMarker = "[AUTO_EMI:$snapshotId]"
            if (loan.notes.contains(loanMarker)) continue

            val split = UnifiedFinancialEngine.splitLoanMonthlyEmi(loan)
            if (split.principalComponent > 0.0) {
                val newOutstanding = (loan.currentOutstanding - split.principalComponent).coerceAtLeast(0.0)
                val newRemMonths = (loan.remainingTenureMonths - 1).coerceAtLeast(0)
                loanDao.updateLoan(
                    loan.copy(
                        currentOutstanding = newOutstanding,
                        remainingTenureMonths = newRemMonths,
                        isActive = newOutstanding > 0.0,
                        notes = "${loan.notes} $loanMarker".trim()
                    )
                )
                appliedLoanCount++
                totalLoanPrincipalReduced += split.principalComponent
            }
        }

        when {
            appliedSipCount == 0 && appliedLoanCount == 0 ->
                "All active SIPs/RDs and Loan EMIs are already applied for $snapshotId."
            else ->
                "Applied $appliedSipCount SIP/RD inflows (+₹${Math.round(totalSipAppliedAmount)}) & $appliedLoanCount Loan EMIs (-₹${Math.round(totalLoanPrincipalReduced)} debt principal)!"
        }
    }

    suspend fun deleteAssetMonthlyValue(assetId: Long, snapshotId: String) {
        portfolioDao.removeTrades(assetId, snapshotId)
        portfolioDao.deleteAssetMonthlyValue(assetId, snapshotId)
    }

    // Snapshots
    fun getAllSnapshots(): Flow<List<MonthlySnapshotEntity>> = portfolioDao.getAllSnapshots()
    suspend fun getAllSnapshotsList(): List<MonthlySnapshotEntity> = portfolioDao.getAllSnapshotsList()
    suspend fun getSnapshotById(id: String): MonthlySnapshotEntity? = portfolioDao.getSnapshotById(id)
    suspend fun saveSnapshot(snapshot: MonthlySnapshotEntity) = portfolioDao.insertSnapshot(snapshot)
    suspend fun deleteSnapshot(snapshot: MonthlySnapshotEntity) {
        portfolioDao.clearMonthTrades(snapshot.id)
        portfolioDao.deleteSnapshot(snapshot)
        portfolioDao.deleteValuesBySnapshot(snapshot.id)
        expenseDao.deleteExpensesBySnapshot(snapshot.id)
    }

    // Asset Values
    fun getValuesBySnapshot(snapshotId: String): Flow<List<AssetMonthlyValueEntity>> = portfolioDao.getValuesBySnapshot(snapshotId)
    suspend fun getValuesBySnapshotList(snapshotId: String): List<AssetMonthlyValueEntity> = visibleValues(portfolioDao.getValuesBySnapshotList(snapshotId))
    suspend fun saveAssetValues(values: List<AssetMonthlyValueEntity>) = portfolioDao.insertAssetValues(values)
    suspend fun saveAssetValue(value: AssetMonthlyValueEntity) = portfolioDao.insertAssetValue(value)

    // Batch operations for Backup & Sync
    suspend fun insertSnapshots(snapshots: List<MonthlySnapshotEntity>) = portfolioDao.insertSnapshots(snapshots)
    suspend fun insertCategories(categories: List<CategoryEntity>) = portfolioDao.insertCategories(categories)
    suspend fun insertAssets(assets: List<AssetEntity>) = portfolioDao.insertAssets(assets)
    suspend fun insertRecurringCashFlows(flows: List<RecurringCashFlowEntity>) = portfolioDao.insertRecurringCashFlows(flows)
    suspend fun insertExpenseCategories(cats: List<ExpenseCategoryEntity>) = expenseDao.insertExpenseCategories(cats)
    suspend fun insertExpenses(expenses: List<ExpenseEntity>) = expenseDao.insertExpenses(expenses)
    suspend fun getAllAssetValuesList(): List<AssetMonthlyValueEntity> = visibleValues(portfolioDao.getAllValuesList())

    private suspend fun visibleValues(rows: List<AssetMonthlyValueEntity>): List<AssetMonthlyValueEntity> {
        if (ownerId == null) return rows
        val ids = getAllAssetsList().map { it.id }.toSet()
        return rows.filter { it.assetId in ids }
    }

    suspend fun getAllExpensesList(): List<ExpenseEntity> = expenseDao.getAllExpensesList().filter { ownerId == null || it.ownerId == ownerId }

    // Views
    fun getAllPortfolioViews(): Flow<List<PortfolioViewEntity>> = portfolioDao.getAllPortfolioViews()
    suspend fun getAllPortfolioViewsList(): List<PortfolioViewEntity> = portfolioDao.getAllPortfolioViewsList()
    suspend fun savePortfolioView(view: PortfolioViewEntity) = portfolioDao.insertPortfolioView(view)
    suspend fun insertPortfolioViews(views: List<PortfolioViewEntity>) = portfolioDao.insertPortfolioViews(views)
    suspend fun deletePortfolioView(view: PortfolioViewEntity) = portfolioDao.deletePortfolioView(view)

    // Recurring Cash Flows / SIPs / Salary / Meal Coupons
    fun getAllRecurringCashFlows(): Flow<List<RecurringCashFlowEntity>> = portfolioDao.getAllRecurringCashFlows()
        .combine(getAllAssets()) { flows, assets -> visibleFlows(flows, assets) }

    private fun visibleFlows(flows: List<RecurringCashFlowEntity>, assets: List<AssetEntity>): List<RecurringCashFlowEntity> {
        if (ownerId == null) return flows
        val ids = assets.map { it.id }.toSet()
        return flows.filter { if (it.assetId != null) it.assetId in ids else it.ownerId == ownerId }
    }
    suspend fun getAllRecurringCashFlowsList(): List<RecurringCashFlowEntity> = visibleFlows(portfolioDao.getAllRecurringCashFlowsList(), getAllAssetsList())
    suspend fun saveRecurringCashFlow(flow: RecurringCashFlowEntity): Long {
        val old = if (flow.id == 0L) null else getAllRecurringCashFlowsList().single { it.id == flow.id }
        val owner = flow.assetId?.let { id -> getAllAssetsList().single { it.id == id }.ownerId }
            ?: old?.ownerId ?: ownerId ?: flow.ownerId
        return portfolioDao.insertRecurringCashFlow(flow.copy(ownerId = owner))
    }
    suspend fun updateRecurringCashFlow(flow: RecurringCashFlowEntity) = portfolioDao.updateRecurringCashFlow(flow)
    suspend fun deleteRecurringCashFlow(flow: RecurringCashFlowEntity) = portfolioDao.deleteRecurringCashFlow(flow)
    suspend fun getRecurringFlowsByAsset(assetId: Long) = portfolioDao.getRecurringFlowsByAsset(assetId)
    suspend fun getRecurringFlowsByCategory(categoryId: String) = portfolioDao.getRecurringFlowsByCategory(categoryId)

    // Check if recurring cash flow is active in a specific month "YYYY-MM"
    fun isFlowActiveInMonth(flow: RecurringCashFlowEntity, monthId: String): Boolean {
        if (!flow.isActive) return false
        if (flow.startMonth > monthId) return false
        if (flow.endMonth != null && flow.endMonth < monthId) return false
        return true
    }

    private suspend fun slips() = portfolioDao.slips().first().filter { ownerId == null || it.ownerId == ownerId }

    // Calculate recurring cash flow summary for a given month or overall
    suspend fun calculateRecurringSummary(monthId: String? = null): RecurringCashFlowSummary {
        val allFlows = getAllRecurringCashFlowsList()
        val activeFlows = if (monthId != null) {
            allFlows.filter { isFlowActiveInMonth(it, monthId) }.map { it.copy(monthlyAmount = it.amountDue(monthId)) }
        } else {
            allFlows.filter { it.isActive }
        }

        val totalSip = activeFlows.filter { it.type == "SIP" || it.type == "RECURRING_INVESTMENT" || it.type == "PPF_EPF_CONTRIBUTION" }
            .sumOf { it.monthlyAmount }
        val totalRd = activeFlows.filter { it.type == "RD" }.sumOf { it.monthlyAmount }
        val period = monthId?.let { YearMonth.parse(it) }
        val scheduled = if (period == null) emptyList() else getAllAssetsList()
            .filter { it.status == "ACTIVE" }.flatMap { IncomeSchedule.payouts(it, period) }
        val manual = activeFlows.filterNot { period != null && it.notes.startsWith("Auto-synced") }
        val totalInterestPayout = scheduled.sumOf { it.net } + manual.filter { it.type == "INTEREST_PAYOUT" }
            .sumOf { it.monthlyAmount }
        val totalPrincipalPayout = scheduled.sumOf { it.principal } + manual.filter { it.type == "PRINCIPAL_PAYOUT" }
            .sumOf { it.monthlyAmount }
        val totalSalary = if (monthId != null) recurringIncome(monthId, allFlows, slips(), false) else activeFlows.filter { it.type == "SALARY" }.sumOf { it.monthlyAmount }
        val totalMealCoupon = activeFlows.filter { it.type == "MEAL_COUPON" }.sumOf { it.monthlyAmount }
        val totalOther = activeFlows.filter { it.type == "OTHER" }.sumOf { it.monthlyAmount }

        return RecurringCashFlowSummary(
            totalActiveSipAmount = totalSip,
            totalActiveRdAmount = totalRd,
            totalActiveInterestPayout = totalInterestPayout,
            totalActivePrincipalPayout = totalPrincipalPayout,
            totalActiveSalary = totalSalary,
            totalActiveMealCoupon = totalMealCoupon,
            totalActiveOtherInflows = totalOther,
            items = allFlows
        )
    }

    // Expenses
    fun getAllExpenseCategories(): Flow<List<ExpenseCategoryEntity>> = expenseDao.getAllExpenseCategories()
    suspend fun getAllExpenseCategoriesList(): List<ExpenseCategoryEntity> = expenseDao.getAllExpenseCategoriesList()
    suspend fun saveExpenseCategory(cat: ExpenseCategoryEntity) = expenseDao.insertExpenseCategory(cat)
    suspend fun deleteExpenseCategory(cat: ExpenseCategoryEntity) = expenseDao.deleteExpenseCategory(cat)

    fun getAllExpenses(): Flow<List<ExpenseEntity>> = expenseDao.getAllExpenses().map { rows -> rows.filter { ownerId == null || it.ownerId == ownerId } }
    fun getExpensesBySnapshot(snapshotId: String): Flow<List<ExpenseEntity>> = expenseDao.getExpensesBySnapshot(snapshotId).map { rows -> rows.filter { ownerId == null || it.ownerId == ownerId } }
    suspend fun getExpensesBySnapshotList(snapshotId: String): List<ExpenseEntity> = expenseDao.getExpensesBySnapshotList(snapshotId).filter { ownerId == null || it.ownerId == ownerId }
    suspend fun saveExpense(expense: ExpenseEntity): Long {
        val owner = if (expense.id == 0L) ownerId ?: expense.ownerId
            else getAllExpensesList().single { it.id == expense.id }.ownerId
        return expenseDao.insertExpense(expense.copy(ownerId = owner))
    }
    suspend fun updateExpense(expense: ExpenseEntity) = expenseDao.updateExpense(expense)
    suspend fun deleteExpense(expense: ExpenseEntity) = expenseDao.deleteExpense(expense)

    // Recurring Fixed Expenses (Rent, Wifi, Maintenance, Subscriptions)
    suspend fun getActiveRecurringExpenses(snapshotId: String? = null): List<RecurringCashFlowEntity> {
        val allFlows = getAllRecurringCashFlowsList()
        return allFlows.filter { flow ->
            flow.isActive && 
            (flow.type == "FIXED_EXPENSE" || flow.type == "RECURRING_EXPENSE") &&
            (snapshotId == null || isFlowActiveInMonth(flow, snapshotId))
        }
    }

    suspend fun autoPopulateRecurringExpensesForSnapshot(snapshotId: String): Int {
        val recurringExpenses = getActiveRecurringExpenses(snapshotId)
        val existingExpenses = getExpensesBySnapshotList(snapshotId)
        val existingTitles = existingExpenses.map { it.ownerId to it.title.trim().lowercase() }.toMutableSet()

        var addedCount = 0
        for (flow in recurringExpenses) {
            if (flow.amountDue(snapshotId) > 0 && existingTitles.add(flow.ownerId to flow.name.trim().lowercase())) {
                saveExpense(
                    ExpenseEntity(
                        ownerId = flow.ownerId,
                        snapshotId = snapshotId,
                        expenseCategoryId = flow.categoryId.ifEmpty { "utilities" },
                        amount = flow.amountDue(snapshotId),
                        title = flow.name,
                        dateMillis = System.currentTimeMillis(),
                        notes = "Auto-added recurring fixed expense"
                    )
                )
                addedCount++
            }
        }
        return addedCount
    }

    // Helper to format snapshot ID e.g. "2026-08" to "Aug 2026"
    fun formatSnapshotLabel(snapshotId: String): String {
        val parts = snapshotId.split("-")
        if (parts.size != 2) return snapshotId
        val year = parts[0]
        val monthNum = parts[1].toIntOrNull() ?: return snapshotId
        val monthName = DateFormatSymbols().shortMonths.getOrNull(monthNum - 1) ?: parts[1]
        return "$monthName $year"
    }

    // Helper to find previous snapshot given an offset
    fun findComparisonSnapshot(
        allSnapshots: List<MonthlySnapshotEntity>,
        currentSnapshotId: String,
        timeRange: TimeRangeOption
    ): MonthlySnapshotEntity? {
        if (allSnapshots.isEmpty()) return null
        if (timeRange == TimeRangeOption.ALL_TIME) {
            return allSnapshots.filter { it.id < currentSnapshotId }.minByOrNull { it.id }
        }
        val period = runCatching { YearMonth.parse(currentSnapshotId) }.getOrNull() ?: return null
        val target = period.minusMonths(timeRange.monthsBack.toLong()).toString()
        return allSnapshots.firstOrNull { it.id == target }
    }

    // Accumulate each recorded flow once, even across multiple months. Never add a
    // planned SIP to a balance which already includes that SIP.
    private suspend fun capitalByAsset(start: String?, end: String): Map<Long, Capital> {
        if (start == null || start == end) return emptyMap()
        if (start > end) return capitalByAsset(end, start).mapValues { (_, flow) -> Capital(flow.removed, flow.added) }
        return getAllAssetValuesList().filter { it.snapshotId <= end }.groupBy { it.assetId }.mapValues { (_, history) ->
            val sorted = history.sortedBy { it.snapshotId }
            var prior: AssetMonthlyValueEntity? = null
            var added = 0.0
            var removed = 0.0
            for (value in sorted) {
                if (value.snapshotId > start) {
                    val flow = value.capital(prior)
                    added += flow.added
                    removed += flow.removed
                }
                prior = value
            }
            Capital(added, removed)
        }
    }

    private fun List<AssetMonthlyValueEntity>.recognized(assets: List<AssetEntity>): Map<Long, AssetMonthlyValueEntity> {
        val byId = assets.associateBy { it.id }
        return mapNotNull { row ->
            val asset = byId[row.assetId] ?: return@mapNotNull null
            // A settled loan can retain its original cost on the closing statement.
            // Keep positive historical balances before closure.
            if (asset.status != "ACTIVE" && row.value == 0.0) return@mapNotNull null
            if (asset.categoryId == "money_lent") row.copy(value = row.investedAmount) else row
        }.associateBy { it.assetId }
    }

    suspend fun valuations(assets: List<AssetEntity>, snapshots: List<MonthlySnapshotEntity>, extra: String? = null) =
        valuationHistory(assets, getAllAssetValuesList(), snapshots.map { it.id } + listOfNotNull(extra))

    // Helper to check if a category is included in a Portfolio View
    fun isCategoryIncludedInView(category: CategoryEntity, view: PortfolioViewEntity): Boolean {
        if (view.includedCategoryIds == "*") return true
        val includedIds = view.includedCategoryIds.split(",").map { it.trim() }.toSet()
        if (includedIds.contains(category.id)) return true

        if (view.id == "view_inv_epf") {
            if (category.groupType == "INVESTMENT" || category.id == "epf") return true
        } else if (view.id == "view_inv_only") {
            if (category.groupType == "INVESTMENT" && category.id != "epf" && category.id != "nps" && category.id != "child_plan") return true
        }
        return false
    }

    // Calculate Portfolio Summary for a Snapshot & View & TimeRange
    suspend fun calculatePortfolioSummary(
        snapshotId: String,
        view: PortfolioViewEntity,
        timeRange: TimeRangeOption
    ): PortfolioSummary {
        val allSnapshots = portfolioDao.getAllSnapshotsList()
        val allCategories = portfolioDao.getAllCategoriesList()
        val allAssets = getAllAssetsList()
        val allSips = getAllRecurringCashFlowsList()
        val balances = valuations(allAssets, allSnapshots, snapshotId)
        val currentValues = balances[snapshotId].orEmpty().recognized(allAssets)

        val includedCategories = allCategories.filter { isCategoryIncludedInView(it, view) }.map { it.id }.toSet()
        val includedAssets = allAssets.filter { includedCategories.contains(it.categoryId) }.map { it.id }.toSet()

        val totalCurrent = currentValues.filterKeys { includedAssets.contains(it) }.values.sumOf { it.value }
        val totalInvested = currentValues.filterKeys { includedAssets.contains(it) }.values.sumOf { 
            if (it.investedAmount > 0) it.investedAmount else it.value 
        }

        val compSnapshot = findComparisonSnapshot(allSnapshots, snapshotId, timeRange)
        val compValues = if (compSnapshot != null) {
            balances[compSnapshot.id].orEmpty().recognized(allAssets)
        } else {
            emptyMap()
        }
        val totalPrevious = compValues.filterKeys { includedAssets.contains(it) }.values.sumOf { it.value }
        val totalSipInflows = allSips.filter { it.categoryId in includedCategories &&
            it.type in setOf("SIP", "RD", "RECURRING_INVESTMENT", "PPF_EPF_CONTRIBUTION")
        }.sumOf { it.amountDue(snapshotId) }
        val flows = capitalByAsset(compSnapshot?.id, snapshotId).filterKeys { it in includedAssets }.values
        val growth = GrowthMetric(currentValue = totalCurrent, previousValue = totalPrevious,
            contributions = flows.sumOf { it.added }, withdrawals = flows.sumOf { it.removed })
        val netCapitalInflows = growth.netCapitalInflows
        val organicDiff = if (compSnapshot != null) growth.organicDiff else 0.0
        val organicGrowthPct = growth.organicGrowthPercentage

        // Investment Return Metric:
        // Must ONLY be calculated on true investment & retirement assets (Stocks, MFs, EPF, Gold, Bonds, etc.)
        // Cash/Bank Balance and salary deposits are NOT investment holdings!
        val investmentCatIds = allCategories.filter {
            it.countsForReturns() && includedCategories.contains(it.id)
        }.map { it.id }.toSet()
        val investmentAssetIds = allAssets.filter { it.categoryId != "money_lent" && investmentCatIds.contains(it.categoryId) }.map { it.id }.toSet()

        val totalInvestmentCurrent = currentValues.filterKeys { investmentAssetIds.contains(it) }.values.sumOf { it.value }
        val totalInvestmentCost = currentValues.filterKeys { investmentAssetIds.contains(it) }.values.sumOf {
            if (it.investedAmount > 0) it.investedAmount else it.value
        }

        val investmentReturn = InvestmentReturnMetric(totalInvestmentCost, totalInvestmentCurrent)

        // Calculate Net Monthly Savings (Salary/Inflow - Expenses for this month)
        val activeSalary = recurringIncome(snapshotId, allSips, slips())
        val monthExpenses = getExpensesBySnapshotList(snapshotId).sumOf { it.amount }
        val netMonthlySavings = activeSalary - monthExpenses

        val compLabel = compSnapshot?.let { formatSnapshotLabel(it.id) }

        return PortfolioSummary(
            selectedSnapshotId = snapshotId,
            view = view,
            totalValue = totalCurrent,
            previousValue = totalPrevious,
            growth = growth,
            timeRange = timeRange,
            totalInvested = totalInvested,
            investmentReturn = investmentReturn,
            carriedCount = currentValues.values.count { it.assetId in includedAssets && it.notes.startsWith("Auto-copied from ") },
            activeMonthlySips = totalSipInflows,
            comparisonSnapshotId = compSnapshot?.id,
            comparisonSnapshotLabel = compLabel,
            marketOrganicGain = organicDiff,
            marketOrganicPercentage = organicGrowthPct,
            netMonthlySavings = netMonthlySavings,
            newCapitalInvested = netCapitalInflows
        )
    }

    // Category-wise Breakdown and Growth calculation
    suspend fun calculateCategoryGrowth(
        snapshotId: String,
        view: PortfolioViewEntity,
        timeRange: TimeRangeOption
    ): List<CategoryGrowthItem> {
        val allSnapshots = portfolioDao.getAllSnapshotsList()
        val allCategories = portfolioDao.getAllCategoriesList()
        val allAssets = getAllAssetsList()
        val allSips = getAllRecurringCashFlowsList()
        val balances = valuations(allAssets, allSnapshots, snapshotId)
        val currentValues = balances[snapshotId].orEmpty().recognized(allAssets)

        val compSnapshot = findComparisonSnapshot(allSnapshots, snapshotId, timeRange)
        val compValues = if (compSnapshot != null) {
            balances[compSnapshot.id].orEmpty().recognized(allAssets)
        } else {
            emptyMap()
        }
        val compLabel = compSnapshot?.let { formatSnapshotLabel(it.id) } ?: timeRange.label

        val includedCategories = allCategories.filter { isCategoryIncludedInView(it, view) }
        val assetsByCategory = allAssets.groupBy { it.categoryId }
        val flows = capitalByAsset(compSnapshot?.id, snapshotId)

        return includedCategories.map { category ->
            val assetsInCat = assetsByCategory[category.id] ?: emptyList()
            val assetIdsInCat = assetsInCat.map { it.id }.toSet()

            val currentVal = currentValues.filterKeys { assetIdsInCat.contains(it) }.values.sumOf { it.value }
            val investedVal = currentValues.filterKeys { assetIdsInCat.contains(it) }.values.sumOf { 
                if (it.investedAmount > 0) it.investedAmount else it.value 
            }
            val prevVal = compValues.filterKeys { assetIdsInCat.contains(it) }.values.sumOf { it.value }
            val categoryFlows = flows.filterKeys { it in assetIdsInCat }.values

            CategoryGrowthItem(
                category = category,
                currentValue = currentVal,
                previousValue = prevVal,
                assetCount = assetsInCat.count { it.status == "ACTIVE" },
                investedAmount = investedVal,
                gainLossAmount = currentVal - investedVal,
                returnPercentage = if (investedVal > 0) ((currentVal - investedVal) / investedVal) * 100.0 else null,
                contributions = categoryFlows.sumOf { it.added },
                withdrawals = categoryFlows.sumOf { it.removed },
                comparisonLabel = compLabel
            )
        }.filter { it.currentValue > 0 || it.previousValue > 0 || it.assetCount > 0 }
    }

    // Asset Allocation calculation
    suspend fun calculateAssetAllocation(
        snapshotId: String,
        view: PortfolioViewEntity
    ): List<AllocationSlice> {
        val categoriesGrowth = calculateCategoryGrowth(snapshotId, view, TimeRangeOption.MOM)
        val total = categoriesGrowth.sumOf { it.currentValue }
        if (total <= 0.0) return emptyList()

        return categoriesGrowth
            .filter { it.currentValue > 0 }
            .map {
                AllocationSlice(
                    id = it.category.id,
                    name = it.category.name,
                    amount = it.currentValue,
                    percentage = (it.currentValue / total) * 100.0,
                    colorHex = it.category.colorHex,
                    groupType = it.category.groupType
                )
            }
            .sortedByDescending { it.amount }
    }

    // Historical Points (Jan -> Feb -> Mar ...) for charts
    suspend fun getHistoricalPoints(view: PortfolioViewEntity): List<HistoricalDataPoint> {
        val allSnapshots = portfolioDao.getAllSnapshotsList().sortedWith(compareBy({ it.year }, { it.month }))
        val allCategories = portfolioDao.getAllCategoriesList()
        val allAssets = getAllAssetsList()
        val allValues = valuations(allAssets, allSnapshots)
        val allExpenses = getAllExpensesList().groupBy { it.snapshotId }
        val allSips = getAllRecurringCashFlowsList()

        val includedCategories = allCategories.filter { isCategoryIncludedInView(it, view) }.map { it.id }.toSet()
        val includedAssets = allAssets.filter { includedCategories.contains(it.categoryId) }.map { it.id }.toSet()

        return allSnapshots.map { snapshot ->
            val valuesInSnapshot = allValues[snapshot.id].orEmpty().recognized(allAssets).values
            val totalPortfolio = valuesInSnapshot
                .filter { includedAssets.contains(it.assetId) }
                .sumOf { it.value }

            val totalInvested = valuesInSnapshot
                .filter { includedAssets.contains(it.assetId) }
                .sumOf { if (it.investedAmount > 0) it.investedAmount else it.value }

            val expensesInSnapshot = allExpenses[snapshot.id] ?: emptyList()
            val totalExpense = expensesInSnapshot.sumOf { it.amount }

            val sipsInMonth = valuesInSnapshot.filter { it.assetId in includedAssets }.sumOf { it.contributions - it.withdrawals }

            val monthName = DateFormatSymbols().shortMonths.getOrNull(snapshot.month - 1) ?: "${snapshot.month}"
            val shortYear = snapshot.year.toString().takeLast(2)

            HistoricalDataPoint(
                snapshotId = snapshot.id,
                year = snapshot.year,
                month = snapshot.month,
                label = "$monthName '$shortYear",
                portfolioValue = totalPortfolio,
                investedValue = totalInvested,
                expenseValue = totalExpense,
                sipInflows = sipsInMonth
            )
        }
    }

    // Expense Summary and Analytics with Multi-Range (1M, 3M, 6M, 12M) Comparison
    suspend fun calculateExpenseSummary(
        snapshotId: String,
        range: ExpenseComparisonRange = ExpenseComparisonRange.ONE_MONTH
    ): ExpenseSummary {
        val allSnapshots = portfolioDao.getAllSnapshotsList().sortedWith(compareBy({ it.year }, { it.month }))
        val allExpenses = getAllExpensesList()
        val allExpenseCategories = expenseDao.getAllExpenseCategoriesList().associateBy { it.id }
        val allFlows = getAllRecurringCashFlowsList()
        val allValues = getValuesBySnapshotList(snapshotId)

        val totalPortfolioNetWorth = allValues.sumOf { it.value }

        val monthlyInflows = recurringIncome(snapshotId, allFlows, slips())

        val currentMonthExpenses = allExpenses.filter { it.snapshotId == snapshotId }
        val currentTotal = currentMonthExpenses.sumOf { it.amount }

        val currentIndex = allSnapshots.indexOfFirst { it.id == snapshotId }
        val priorSnapshots = if (currentIndex > 0) allSnapshots.subList(0, currentIndex) else emptyList()
        val prevSnapshot = priorSnapshots.lastOrNull()
        val prevTotal = if (prevSnapshot != null) {
            allExpenses.filter { it.snapshotId == prevSnapshot.id }.sumOf { it.amount }
        } else {
            0.0
        }

        val last3 = priorSnapshots.takeLast(3).map { snap -> allExpenses.filter { it.snapshotId == snap.id }.sumOf { it.amount } }
        val last6 = priorSnapshots.takeLast(6).map { snap -> allExpenses.filter { it.snapshotId == snap.id }.sumOf { it.amount } }
        val last12 = priorSnapshots.takeLast(12).map { snap -> allExpenses.filter { it.snapshotId == snap.id }.sumOf { it.amount } }

        val avg3 = if (last3.isNotEmpty()) last3.average() else 0.0
        val avg6 = if (last6.isNotEmpty()) last6.average() else 0.0
        val avg12 = if (last12.isNotEmpty()) last12.average() else 0.0

        val (benchmarkExpense, benchmarkLabel) = when (range) {
            ExpenseComparisonRange.ONE_MONTH -> Pair(prevTotal, "vs Prev Month")
            ExpenseComparisonRange.THREE_MONTHS -> Pair(if (avg3 > 0) avg3 else prevTotal, "vs 3M Avg")
            ExpenseComparisonRange.SIX_MONTHS -> Pair(if (avg6 > 0) avg6 else prevTotal, "vs 6M Avg")
            ExpenseComparisonRange.TWELVE_MONTHS -> Pair(if (avg12 > 0) avg12 else prevTotal, "vs 12M Avg")
        }

        val byCat = currentMonthExpenses.groupBy { it.expenseCategoryId }
        val catTotals = byCat.mapValues { it.value.sumOf { exp -> exp.amount } }
        val highest = catTotals.maxByOrNull { it.value }
        val lowest = catTotals.minByOrNull { it.value }

        val savings = if (monthlyInflows > 0) monthlyInflows - currentTotal else 0.0
        val savingsRate = if (monthlyInflows > 0) (savings / monthlyInflows) * 100.0 else null
        val runway = if (currentTotal > 0 && totalPortfolioNetWorth > 0) totalPortfolioNetWorth / currentTotal else null

        return ExpenseSummary(
            selectedSnapshotId = snapshotId,
            totalExpense = currentTotal,
            previousTotalExpense = prevTotal,
            growth = GrowthMetric(currentTotal, prevTotal),
            threeMonthAvg = avg3,
            sixMonthAvg = avg6,
            twelveMonthAvg = avg12,
            highestCategoryName = highest?.key?.let { allExpenseCategories[it]?.name ?: it },
            highestCategoryAmount = highest?.value ?: 0.0,
            lowestCategoryName = lowest?.key?.let { allExpenseCategories[it]?.name ?: it },
            lowestCategoryAmount = lowest?.value ?: 0.0,
            monthlyInflows = monthlyInflows,
            savingsAmount = savings,
            savingsRatePercentage = savingsRate,
            runwayMonths = runway,
            comparisonRange = range,
            benchmarkExpense = benchmarkExpense,
            benchmarkLabel = benchmarkLabel,
            benchmarkGrowth = GrowthMetric(currentTotal, benchmarkExpense)
        )
    }

    // Expense Category Breakdown with dynamic timeframe comparison (1M, 3M, 6M, 12M)
    suspend fun getExpenseCategoryBreakdown(
        snapshotId: String,
        range: ExpenseComparisonRange = ExpenseComparisonRange.ONE_MONTH
    ): List<ExpenseCategoryBreakdown> {
        val categories = expenseDao.getAllExpenseCategoriesList()
        val allExpenses = getAllExpensesList()
        val allSnapshots = portfolioDao.getAllSnapshotsList().sortedWith(compareBy({ it.year }, { it.month }))

        val currentIndex = allSnapshots.indexOfFirst { it.id == snapshotId }
        val priorSnapshots = if (currentIndex > 0) allSnapshots.subList(0, currentIndex) else emptyList()
        val prevSnapshotId = priorSnapshots.lastOrNull()?.id

        val currentExpenses = allExpenses.filter { it.snapshotId == snapshotId }
        val total = currentExpenses.sumOf { it.amount }
        val groupedCurrent = currentExpenses.groupBy { it.expenseCategoryId }

        val comparisonLabel = when (range) {
            ExpenseComparisonRange.ONE_MONTH -> "Prev Month"
            ExpenseComparisonRange.THREE_MONTHS -> "3M Avg"
            ExpenseComparisonRange.SIX_MONTHS -> "6M Avg"
            ExpenseComparisonRange.TWELVE_MONTHS -> "12M Avg"
        }

        return categories.mapNotNull { cat ->
            val catExpenses = groupedCurrent[cat.id] ?: emptyList()
            val sum = catExpenses.sumOf { it.amount }

            val compAmount = when (range) {
                ExpenseComparisonRange.ONE_MONTH -> {
                    if (prevSnapshotId != null) {
                        allExpenses.filter { it.snapshotId == prevSnapshotId && it.expenseCategoryId == cat.id }.sumOf { it.amount }
                    } else 0.0
                }
                ExpenseComparisonRange.THREE_MONTHS -> {
                    val snaps = priorSnapshots.takeLast(3)
                    if (snaps.isNotEmpty()) {
                        snaps.map { snap -> allExpenses.filter { it.snapshotId == snap.id && it.expenseCategoryId == cat.id }.sumOf { it.amount } }.average()
                    } else 0.0
                }
                ExpenseComparisonRange.SIX_MONTHS -> {
                    val snaps = priorSnapshots.takeLast(6)
                    if (snaps.isNotEmpty()) {
                        snaps.map { snap -> allExpenses.filter { it.snapshotId == snap.id && it.expenseCategoryId == cat.id }.sumOf { it.amount } }.average()
                    } else 0.0
                }
                ExpenseComparisonRange.TWELVE_MONTHS -> {
                    val snaps = priorSnapshots.takeLast(12)
                    if (snaps.isNotEmpty()) {
                        snaps.map { snap -> allExpenses.filter { it.snapshotId == snap.id && it.expenseCategoryId == cat.id }.sumOf { it.amount } }.average()
                    } else 0.0
                }
            }

            if (sum > 0 || compAmount > 0 || catExpenses.isNotEmpty()) {
                ExpenseCategoryBreakdown(
                    category = cat,
                    totalAmount = sum,
                    comparisonAmount = compAmount,
                    comparisonLabel = comparisonLabel,
                    percentage = if (total > 0) (sum / total) * 100.0 else 0.0,
                    itemCount = catExpenses.size
                )
            } else null
        }.sortedByDescending { it.totalAmount }
    }

    // Two Period Comparison Report with SIP & Inflows Subtraction
    suspend fun compareTwoPeriods(
        periodAId: String,
        periodBId: String,
        view: PortfolioViewEntity
    ): TwoPeriodComparison {
        val allCategories = portfolioDao.getAllCategoriesList()
        val allAssets = getAllAssetsList()
        val balances = valuationHistory(allAssets, getAllAssetValuesList(), listOf(periodAId, periodBId))
        val valuesA = balances[periodAId].orEmpty().recognized(allAssets)
        val valuesB = balances[periodBId].orEmpty().recognized(allAssets)

        val includedCategories = allCategories.filter { isCategoryIncludedInView(it, view) }
        val includedCategoryIds = includedCategories.map { it.id }.toSet()
        val includedAssets = allAssets.filter { includedCategoryIds.contains(it.categoryId) }
        val includedAssetIds = includedAssets.map { it.id }.toSet()

        val totalA = valuesA.filterKeys { includedAssetIds.contains(it) }.values.sumOf { it.value }
        val totalB = valuesB.filterKeys { includedAssetIds.contains(it) }.values.sumOf { it.value }

        // Recorded contributions already include applied SIPs. A recurring rule alone is not a deposit.
        val flows = capitalByAsset(periodAId, periodBId).filterKeys { it in includedAssetIds }
        val assetsByCat = includedAssets.groupBy { it.categoryId }

        val catComparisons = includedCategories.map { cat ->
            val catAssets = assetsByCat[cat.id] ?: emptyList()
            val catAssetIds = catAssets.map { it.id }.toSet()
            val valA = valuesA.filterKeys { catAssetIds.contains(it) }.values.sumOf { it.value }
            val valB = valuesB.filterKeys { catAssetIds.contains(it) }.values.sumOf { it.value }
            val categoryFlows = catAssetIds.mapNotNull { flows[it] }

            CategoryComparisonItem(
                category = cat,
                valueA = valA,
                valueB = valB,
                contributions = categoryFlows.sumOf { it.added },
                withdrawals = categoryFlows.sumOf { it.removed }
            )
        }.filter { it.valueA > 0 || it.valueB > 0 }

        // Asset comparisons
        val catMap = allCategories.associateBy { it.id }

        val assetComparisons = includedAssets.map { asset ->
            val valA = valuesA[asset.id]?.value ?: 0.0
            val valB = valuesB[asset.id]?.value ?: 0.0
            AssetComparisonItem(
                asset = asset,
                categoryName = catMap[asset.categoryId]?.name ?: asset.categoryId,
                valueA = valA,
                valueB = valB,
                contributions = flows[asset.id]?.added ?: 0.0,
                withdrawals = flows[asset.id]?.removed ?: 0.0
            )
        }.filter { it.valueA > 0 || it.valueB > 0 }

        // Expense comparison
        val expA = getExpensesBySnapshotList(periodAId).sumOf { it.amount }
        val expB = getExpensesBySnapshotList(periodBId).sumOf { it.amount }

        return TwoPeriodComparison(
            periodAId = periodAId,
            periodBId = periodBId,
            periodALabel = formatSnapshotLabel(periodAId),
            periodBLabel = formatSnapshotLabel(periodBId),
            totalA = totalA,
            totalB = totalB,
            totalContributions = flows.values.sumOf { it.added },
            totalWithdrawals = flows.values.sumOf { it.removed },
            categoryComparisons = catComparisons.sortedByDescending { it.valueB },
            assetComparisons = assetComparisons.sortedByDescending { it.valueB },
            expenseA = expA,
            expenseB = expB
        )
    }

    // Comprehensive Transfer / Reinvestment / Redemption Engine
    suspend fun transferOrReinvestAsset(
        snapshotId: String,
        fromAssetId: Long?,
        toAssetId: Long?,
        amount: Double,
        isExternalWithdrawal: Boolean = false,
        isExternalDeposit: Boolean = false,
        closeSourceAsset: Boolean = false,
        notes: String = ""
    ): String = transaction {
        if (!amount.isFinite() || amount <= 0.0) return@transaction "Please enter a valid amount greater than 0"
        if (snapshotId.isEmpty()) return@transaction "Please select a valid month snapshot"
        if (fromAssetId == null && toAssetId == null) return@transaction "Source or Destination asset must be specified"

        val period = runCatching { YearMonth.parse(snapshotId) }.getOrNull() ?: return@transaction "Invalid month"
        val currentValues = getValuesBySnapshotList(snapshotId).associateBy { it.assetId }
        val allAssets = getAllAssetsList().associateBy { it.id }
        if (fromAssetId == toAssetId || listOfNotNull(fromAssetId, toAssetId).any { it !in allAssets })
            return@transaction "Choose two different valid accounts."
        if (fromAssetId != null) {
            val available = currentValues[fromAssetId]?.value ?: getAllAssetValuesList()
                .filter { it.assetId == fromAssetId && it.snapshotId < snapshotId }.maxByOrNull { it.snapshotId }?.value
                ?: allAssets.getValue(fromAssetId).initialInvestedAmount
            if (amount > available || closeSourceAsset && kotlin.math.abs(amount - available) > .005)
                return@transaction "Check the source balance. Closing requires transferring its full value."
        }
        if (getSnapshotById(snapshotId) == null)
            saveSnapshot(MonthlySnapshotEntity(snapshotId, period.year, period.monthValue))

        // 1. Process Source Asset (Redemption / Outflow / Liquidation)
        if (fromAssetId != null && fromAssetId > 0) {
            val sourceAsset = allAssets[fromAssetId]
            val existingSourceVal = currentValues[fromAssetId]
            val prevSourceValues = findComparisonSnapshot(getAllSnapshotsList(), snapshotId, TimeRangeOption.MOM)?.let { prev ->
                getValuesBySnapshotList(prev.id).associateBy { it.assetId }
            }
            val baseVal = existingSourceVal?.value ?: prevSourceValues?.get(fromAssetId)?.value ?: sourceAsset?.initialInvestedAmount ?: 0.0
            val baseInvested = existingSourceVal?.investedAmount ?: prevSourceValues?.get(fromAssetId)?.investedAmount ?: sourceAsset?.initialInvestedAmount ?: baseVal

            val newWithdrawals = (existingSourceVal?.withdrawals ?: 0.0) + amount
            val newSourceVal = if (closeSourceAsset) 0.0 else maxOf(0.0, baseVal - amount)
            val newInvested = if (closeSourceAsset || baseVal <= 0) 0.0 else baseInvested * (newSourceVal / baseVal)

            saveAssetValue(
                AssetMonthlyValueEntity(
                    assetId = fromAssetId,
                    snapshotId = snapshotId,
                    value = newSourceVal,
                    investedAmount = newInvested,
                    contributions = existingSourceVal?.contributions ?: 0.0,
                    withdrawals = newWithdrawals,
                    notes = listOfNotNull(existingSourceVal?.notes, notes).joinToString(" ").trim()
                )
            )

            if (closeSourceAsset && sourceAsset != null) {
                updateAsset(sourceAsset.copy(status = "CLOSED"))
            }
        }

        // 2. Process Destination Asset (Reinvestment / Contribution / Inflow)
        if (toAssetId != null && toAssetId > 0) {
            val destAsset = allAssets[toAssetId]
            val existingDestVal = currentValues[toAssetId]
            val prevDestValues = findComparisonSnapshot(getAllSnapshotsList(), snapshotId, TimeRangeOption.MOM)?.let { prev ->
                getValuesBySnapshotList(prev.id).associateBy { it.assetId }
            }
            val baseVal = existingDestVal?.value ?: prevDestValues?.get(toAssetId)?.value ?: destAsset?.initialInvestedAmount ?: 0.0
            val baseInvested = existingDestVal?.investedAmount ?: prevDestValues?.get(toAssetId)?.investedAmount ?: destAsset?.initialInvestedAmount ?: baseVal

            val newContributions = (existingDestVal?.contributions ?: 0.0) + amount
            val newDestVal = baseVal + amount
            val newInvested = baseInvested + amount

            saveAssetValue(
                AssetMonthlyValueEntity(
                    assetId = toAssetId,
                    snapshotId = snapshotId,
                    value = newDestVal,
                    investedAmount = newInvested,
                    contributions = newContributions,
                    withdrawals = existingDestVal?.withdrawals ?: 0.0,
                    notes = listOfNotNull(existingDestVal?.notes, notes).joinToString(" ").trim()
                )
            )

            if (destAsset != null && destAsset.status == "CLOSED") {
                updateAsset(destAsset.copy(status = "ACTIVE"))
            }
        }

        val fromName = fromAssetId?.let { allAssets[it]?.name } ?: "External / Bank"
        val toName = toAssetId?.let { allAssets[it]?.name } ?: "External / Cash"
        return@transaction "Recorded ₹${Math.round(amount)} transfer: $fromName ➔ $toName (Organic returns preserved)"
    }

    // Monthly Update helper: Copy previous month values to a target month
    suspend fun copyPreviousMonthValues(targetSnapshotId: String): Int {
        val allSnapshots = portfolioDao.getAllSnapshotsList().sortedWith(compareBy({ it.year }, { it.month }))
        val currentIndex = allSnapshots.indexOfFirst { it.id == targetSnapshotId }
        val prevSnapshotId = if (currentIndex > 0) {
            allSnapshots[currentIndex - 1].id
        } else {
            allSnapshots.lastOrNull { it.id < targetSnapshotId }?.id
        } ?: return 0

        val prevValues = getValuesBySnapshotList(prevSnapshotId)
        val activeAssets = getAllAssetsList().filter { it.status == "ACTIVE" }.map { it.id }.toSet()

        val newValues = prevValues
            .filter { activeAssets.contains(it.assetId) }
            .map {
                AssetMonthlyValueEntity(
                    assetId = it.assetId,
                    snapshotId = targetSnapshotId,
                    value = it.value,
                    investedAmount = it.investedAmount,
                    contributions = 0.0,
                    withdrawals = 0.0,
                    notes = "Copied from ${formatSnapshotLabel(prevSnapshotId)}"
                )
            }
        portfolioDao.insertAssetValues(newValues)
        return newValues.size
    }

    // Backup & Restore helpers for Loans and Insurances
    suspend fun getAllLoansList(): List<LoanEntity> = db.loanDao().getAllLoansList()
    suspend fun insertLoans(loans: List<LoanEntity>) = db.loanDao().insertLoans(loans)
    suspend fun getAllInsurancePoliciesList(): List<InsuranceEntity> = db.insuranceDao().getAllPoliciesList()
    suspend fun insertInsurancePolicies(policies: List<InsuranceEntity>) = db.insuranceDao().insertPolicies(policies)

    // Backup & Restore helpers for Credit Cards and Cashback/Refunds
    suspend fun getAllCreditCardsList(): List<CreditCardEntity> = db.creditCardDao().getAllCardsList()
    suspend fun insertCreditCards(cards: List<CreditCardEntity>) = db.creditCardDao().insertCards(cards)
    suspend fun getAllCreditCardStatementsList(): List<CreditCardStatementEntity> = db.creditCardDao().getAllStatementsList()
    suspend fun insertCreditCardStatements(stmts: List<CreditCardStatementEntity>) = db.creditCardDao().insertStatements(stmts)
    suspend fun getAllCashbackRefundsList(): List<CashbackRefundEntity> = db.cashbackRefundDao().getAllItemsList()
    suspend fun insertCashbackRefunds(items: List<CashbackRefundEntity>) = db.cashbackRefundDao().insertItems(items)
}
