package com.example.ui.screens.reports

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.entity.*
import com.example.data.repository.CashbackRefundRepository
import com.example.data.repository.FireSettingsRepository
import com.example.data.repository.InsuranceRepository
import com.example.data.repository.LoanRepository
import com.example.data.repository.PortfolioRepository
import com.example.data.repository.RebalanceTargetsRepository
import com.example.domain.engine.ReportingAnalyticsEngine
import com.example.domain.model.*
import com.example.domain.finance.countsForReturns
import com.example.domain.finance.investmentTypes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ReportsUiState(
    val isLoading: Boolean = true,
    val snapshots: List<MonthlySnapshotEntity> = emptyList(),
    val portfolioViews: List<PortfolioViewEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val assets: List<AssetEntity> = emptyList(),
    val firstInvestment: Map<String, String> = emptyMap(),
    val filterId: String? = null,
    val selectedView: PortfolioViewEntity? = null,
    val activeCategory: ReportCategoryTab = ReportCategoryTab.INSIGHTS,
    val timeGranularity: ReportTimeGranularity = ReportTimeGranularity.MONTHLY,
    val periodAId: String = "",
    val periodBId: String = "",
    val comparison: TwoPeriodComparison? = null,
    val dsrThresholdPercent: Double = 30.0,
    val targetRunwayMonths: Double = 6.0,
    val includeNearCashInRunway: Boolean = true,
    val includeDebtInRunwayBurn: Boolean = true,
    val customSelectedCategoryIds: Set<String> = emptySet(),
    val customSelectedAssetIds: Set<Long> = emptySet(),
    val targetAllocations: List<TargetAllocationBucket> = ReportingAnalyticsEngine.defaultTargetAllocations(),
    val analyticsPack: ComprehensiveAnalyticsPack? = null
) {
    val investmentOptions = categories.filter { category ->
        firstInvestment[category.id]?.let { it <= periodBId } == true &&
            (category.countsForReturns() || category.id == "real_estate")
    }.sortedBy { it.name.lowercase() }
    val activeFilter get() = investmentOptions.find { it.id == filterId }
        ?.takeUnless { activeCategory.profileOnly() }
}

// These reports require the entire profile. Allocating all debt to one investment
// would distort debt ratios, insurance needs, emergency coverage and FIRE.
internal fun ReportCategoryTab.profileOnly() = this in setOf(ReportCategoryTab.DEBT,
    ReportCategoryTab.PROTECTION, ReportCategoryTab.LIQUIDITY, ReportCategoryTab.GOALS_FIRE)

class ReportsViewModel @JvmOverloads constructor(application: Application, private val scopeOwner: String? = null,
    private val db: AppDatabase = AppDatabase.getInstance(application)
) : AndroidViewModel(application) {

    private val repository = PortfolioRepository(db, scopeOwner)
    private val fireSettingsRepository = FireSettingsRepository(application)
    private val loanRepository = LoanRepository(db.loanDao(), scopeOwner)
    private val insuranceRepository = InsuranceRepository(db.insuranceDao(), scopeOwner)
    private val cashbackRepository = CashbackRefundRepository(db.cashbackRefundDao(), scopeOwner)
    private val rebalanceTargetsRepository = RebalanceTargetsRepository(application)

    private val _uiState = MutableStateFlow(
        ReportsUiState(targetAllocations = rebalanceTargetsRepository.targets.value)
    )
    val uiState: StateFlow<ReportsUiState> = _uiState.asStateFlow()

    private var calculationJob: Job? = null
    private var lastCacheSignature: Int = 0

    init {
        observeLedgerAndRefresh()
    }

    private fun observeLedgerAndRefresh() {
        viewModelScope.launch {
            repository.ensureDefaults()
            combine(
                repository.getAllSnapshots(),
                repository.getAllPortfolioViews(),
                repository.getAllCategories(),
                repository.getAllAssets(),
                repository.getAllRecurringCashFlows()
            ) { snapshots, views, categories, assets, flows ->
                Quint(snapshots, views, categories, assets, flows)
            }.combine(
                combine(
                    db.portfolioDao().getAllValues(),
                    db.expenseDao().getAllExpenses(),
                    loanRepository.allLoans,
                    db.creditCardDao().getAllCards(),
                    insuranceRepository.allPolicies
                ) { values, expenses, loans, cards, policies ->
                    Quint(values, expenses, loans, cards, policies)
                }
            ) { left, right ->
                Pair(left, right)
            }.combine(
                combine(
                    cashbackRepository.allItems,
                    fireSettingsRepository.fireSettings
                ) { cashbackItems, fireSettings ->
                    Pair(cashbackItems, fireSettings)
                }
            ) { mainPair, extraPair ->
                Triple(mainPair.first, mainPair.second, extraPair)
            }.combine(db.portfolioDao().observeReceipts()) { data, _ -> data }
                .combine(rebalanceTargetsRepository.targets) { data, _ -> data }
                .combine(db.portfolioDao().trades()) { data, _ -> data }
                .combine(db.portfolioDao().slips()) { data, _ -> data }.collect { (core, ledger, extras) ->
                val snapshots = core.a
                val views = core.b
                val categories = core.c
                val assets = core.d
                // Only funded holdings belonging to this profile. A future SIP alone is not a position.
                val firstInvestment = fundedCategories(assets, ledger.a)

                val sorted = snapshots.sortedWith(compareBy({ it.year }, { it.month }))
                val currentState = _uiState.value

                val currentMonthId = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
                val pB = if (currentState.periodBId.isNotEmpty() && sorted.any { it.id == currentState.periodBId }) {
                    currentState.periodBId
                } else if (sorted.any { it.id == currentMonthId }) {
                    currentMonthId
                } else {
                    sorted.lastOrNull()?.id ?: ""
                }

                val pA = if (currentState.periodAId.isNotEmpty() && sorted.any { it.id == currentState.periodAId }) {
                    currentState.periodAId
                } else {
                    val pBIndex = sorted.indexOfFirst { it.id == pB }
                    if (pBIndex > 0) {
                        sorted[pBIndex - 1].id
                    } else if (sorted.size >= 2) {
                        sorted[sorted.size - 2].id
                    } else {
                        sorted.firstOrNull()?.id ?: ""
                    }
                }

                val activeView = currentState.selectedView?.let { sel ->
                    views.find { it.id == sel.id }
                } ?: views.firstOrNull { it.id == "view_complete" } ?: views.firstOrNull()

                _uiState.update {
                    it.copy(
                        snapshots = sorted,
                        portfolioViews = views,
                        categories = categories,
                        assets = assets,
                        selectedView = activeView,
                        firstInvestment = firstInvestment,
                        filterId = it.filterId?.takeIf { id -> firstInvestment[id]?.let { start -> start <= pB } == true },
                        targetAllocations = rebalanceTargetsRepository.targets.value,
                        periodAId = pA,
                        periodBId = pB
                    )
                }

                recomputeAnalyticsPack(force = true)
            }
        }
    }

    fun selectCategoryTab(tab: ReportCategoryTab) {
        val old = uiState.value.activeFilter
        _uiState.update { it.copy(activeCategory = tab) }
        if (old != uiState.value.activeFilter) recomputeAnalyticsPack()
    }

    fun filterInvestments(id: String?) {
        _uiState.update {
            it.copy(filterId = id, activeCategory = if (id != null && it.activeCategory.profileOnly())
                ReportCategoryTab.INSIGHTS else it.activeCategory,
                customSelectedCategoryIds = emptySet(), customSelectedAssetIds = emptySet())
        }
        recomputeAnalyticsPack()
    }

    fun selectTimeGranularity(granularity: ReportTimeGranularity) {
        val state = _uiState.value
        val sorted = state.snapshots
        val targetSnap = sorted.find { it.id == state.periodBId } ?: sorted.lastOrNull()
        val targetIdx = sorted.indexOfFirst { it.id == targetSnap?.id }

        val updatedPeriodA = when (granularity) {
            ReportTimeGranularity.MONTHLY -> {
                if (targetIdx > 0) sorted[targetIdx - 1].id else state.periodAId
            }
            ReportTimeGranularity.QUARTERLY -> {
                val idx = (targetIdx - 3).coerceAtLeast(0)
                sorted.getOrNull(idx)?.id ?: state.periodAId
            }
            ReportTimeGranularity.FINANCIAL_YEAR -> {
                if (targetSnap != null) {
                    val fyStartYear = if (targetSnap.month >= 4) targetSnap.year else targetSnap.year - 1
                    val fySnap = sorted.firstOrNull {
                        it.year > fyStartYear || (it.year == fyStartYear && it.month >= 4)
                    } ?: sorted.firstOrNull()
                    fySnap?.id ?: state.periodAId
                } else state.periodAId
            }
            ReportTimeGranularity.CALENDAR_YEAR -> {
                if (targetSnap != null) {
                    val cySnap = sorted.firstOrNull { it.year == targetSnap.year } ?: sorted.firstOrNull()
                    cySnap?.id ?: state.periodAId
                } else state.periodAId
            }
            ReportTimeGranularity.CUSTOM -> state.periodAId
        }

        _uiState.update {
            it.copy(
                timeGranularity = granularity,
                periodAId = updatedPeriodA
            )
        }
        recomputeAnalyticsPack(force = true)
    }

    fun setPeriodA(id: String) {
        _uiState.update {
            it.copy(
                periodAId = id,
                timeGranularity = ReportTimeGranularity.CUSTOM
            )
        }
        recomputeAnalyticsPack(force = true)
    }

    fun setPeriodB(id: String) {
        _uiState.update { it.copy(periodBId = id, filterId = it.filterId?.takeIf { key -> it.firstInvestment[key]?.let { start -> start <= id } == true }) }
        selectTimeGranularity(_uiState.value.timeGranularity)
    }

    fun selectPortfolioView(view: PortfolioViewEntity) {
        _uiState.update { it.copy(selectedView = view) }
        recomputeAnalyticsPack(force = true)
    }

    fun updateDsrThreshold(threshold: Double) {
        _uiState.update { it.copy(dsrThresholdPercent = threshold.coerceIn(10.0, 70.0)) }
        recomputeAnalyticsPack(force = true)
    }

    fun updateTargetRunwayMonths(months: Double) {
        _uiState.update { it.copy(targetRunwayMonths = months.coerceIn(3.0, 24.0)) }
        recomputeAnalyticsPack(force = true)
    }

    fun toggleNearCashInRunway(include: Boolean) {
        _uiState.update { it.copy(includeNearCashInRunway = include) }
        recomputeAnalyticsPack(force = true)
    }

    fun toggleDebtInRunwayBurn(include: Boolean) {
        _uiState.update { it.copy(includeDebtInRunwayBurn = include) }
        recomputeAnalyticsPack(force = true)
    }

    fun toggleCustomCategoryFilter(categoryId: String) {
        _uiState.update { state ->
            val next = state.customSelectedCategoryIds.toMutableSet()
            if (next.contains(categoryId)) next.remove(categoryId) else next.add(categoryId)
            state.copy(customSelectedCategoryIds = next)
        }
        recomputeAnalyticsPack(force = true)
    }

    fun toggleCustomAssetFilter(assetId: Long) {
        _uiState.update { state ->
            val next = state.customSelectedAssetIds.toMutableSet()
            if (next.contains(assetId)) next.remove(assetId) else next.add(assetId)
            state.copy(customSelectedAssetIds = next)
        }
        recomputeAnalyticsPack(force = true)
    }

    fun clearCustomFilters() {
        _uiState.update {
            it.copy(
                customSelectedCategoryIds = emptySet(),
                customSelectedAssetIds = emptySet()
            )
        }
        recomputeAnalyticsPack(force = true)
    }

    fun updateTargetAllocations(updated: List<TargetAllocationBucket>) {
        rebalanceTargetsRepository.updateTargets(updated)
        _uiState.update { it.copy(targetAllocations = rebalanceTargetsRepository.targets.value) }
        recomputeAnalyticsPack(force = true)
    }

    fun resetDefaultTargetAllocations() {
        rebalanceTargetsRepository.resetDefaults()
        _uiState.update { it.copy(targetAllocations = rebalanceTargetsRepository.targets.value) }
        recomputeAnalyticsPack(force = true)
    }

    private fun recomputeAnalyticsPack(force: Boolean = false) {
        calculationJob?.cancel()
        calculationJob = viewModelScope.launch {
            val state = _uiState.value
            val pA = state.periodAId
            val pB = state.periodBId
            val filter = state.activeFilter
            val view = filter?.let { PortfolioViewEntity("report_filter", it.name, includedCategoryIds = it.id) }
                ?: state.selectedView

            if (pB.isEmpty() || state.snapshots.isEmpty()) {
                _uiState.update { it.copy(isLoading = false) }
                return@launch
            }

            _uiState.update { it.copy(isLoading = true,
                analyticsPack = it.analyticsPack?.takeIf { pack -> pack.investmentCategory == filter?.name }) }

            val result = withContext(Dispatchers.Default) {
                val allSnapshots = repository.getAllSnapshotsList()
                val allCategories = filter?.let { listOf(it) } ?: repository.getAllCategoriesList()
                val allAssets = repository.getAllAssetsList().filter { filter == null || it.categoryId == filter.id }
                val ids = allAssets.mapTo(hashSetOf()) { it.id }
                val allValues = repository.getAllAssetValuesList().filter { it.assetId in ids }
                val allRecurring = repository.getAllRecurringCashFlowsList().filter { rule ->
                    filter == null || (rule.type in investmentTypes + setOf("INTEREST_PAYOUT", "PRINCIPAL_PAYOUT") &&
                        (rule.assetId?.let { it in ids } ?: (rule.categoryId == filter.id)))
                }
                val allLoans = db.loanDao().getAllLoansList().filter { scopeOwner == null || it.ownerId == scopeOwner }
                val allCards = db.creditCardDao().getAllCardsList().filter { scopeOwner == null || it.ownerId == scopeOwner }
                val allInsurance = db.insuranceDao().getAllPoliciesList().filter { scopeOwner == null || it.ownerId == scopeOwner }
                val allCashback = db.cashbackRefundDao().getAllItemsList().filter { scopeOwner == null || it.ownerId == scopeOwner }
                val expenseBreakdowns = repository.getExpenseCategoryBreakdown(
                    snapshotId = pB,
                    range = ExpenseComparisonRange.ONE_MONTH
                )
                val totalMonthlyExpense = repository.getExpensesBySnapshotList(pB).sumOf { it.amount }

                val cashbackForPeriod = allCashback.filter { item ->
                    val d = item.receivedDate?.ifBlank { item.expectedDate } ?: item.expectedDate
                    d.startsWith(pB)
                }
                val cashbackEarned = cashbackForPeriod
                    .filter { it.type.equals("CASHBACK", ignoreCase = true) || it.type.equals("REWARD", ignoreCase = true) }
                    .sumOf { it.amount }
                val refundsReceived = cashbackForPeriod
                    .filter { !it.type.equals("CASHBACK", ignoreCase = true) && !it.type.equals("REWARD", ignoreCase = true) }
                    .sumOf { it.amount }

                val comparison = if (pA.isNotEmpty() && pB.isNotEmpty() && view != null) {
                    repository.compareTwoPeriods(pA, pB, view)
                } else null

                val fireSettings = fireSettingsRepository.fireSettings.value
                val valuesBySnap = allValues.groupBy { it.snapshotId }

                val pack = ReportingAnalyticsEngine.buildComprehensivePack(
                    focusedCategory = filter,
                    trades = db.portfolioDao().tradeList().filter { it.assetId in ids },
                    receipts = db.portfolioDao().receipts().filter { r -> r.assetId in ids },
                    salarySlips = if (filter != null) emptyList() else db.portfolioDao().slips().first().filter { scopeOwner == null || it.ownerId == scopeOwner },
                    snapshots = allSnapshots,
                    allValuesBySnapshot = valuesBySnap,
                    categories = allCategories,
                    assets = allAssets,
                    recurringFlows = allRecurring,
                    loans = if (filter == null) allLoans else emptyList(),
                    creditCards = if (filter == null) allCards else emptyList(),
                    insurancePolicies = if (filter == null) allInsurance else emptyList(),
                    expenseBreakdowns = if (filter == null) expenseBreakdowns else emptyList(),
                    totalMonthlyExpense = if (filter == null) totalMonthlyExpense else 0.0,
                    monthCashbackEarned = if (filter == null) cashbackEarned else 0.0,
                    monthRefundsReceived = if (filter == null) refundsReceived else 0.0,
                    fireSettings = fireSettings,
                    timeGranularity = state.timeGranularity,
                    periodAId = pA,
                    periodBId = pB,
                    comparison = comparison,
                    dsrThresholdPercent = state.dsrThresholdPercent,
                    targetRunwayMonths = state.targetRunwayMonths,
                    includeNearCashInRunway = state.includeNearCashInRunway,
                    includeDebtInRunwayBurn = state.includeDebtInRunwayBurn,
                    customSelectedCategoryIds = state.customSelectedCategoryIds,
                    customSelectedAssetIds = state.customSelectedAssetIds,
                    targetAllocations = rebalanceTargetsRepository.targets.value
                )
                Pair(comparison, pack)
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    comparison = result.first,
                    analyticsPack = result.second
                )
            }
        }
    }

    private data class Quint<A, B, C, D, E>(
        val a: A,
        val b: B,
        val c: C,
        val d: D,
        val e: E
    )
}

internal fun fundedCategories(assets: List<AssetEntity>, values: List<AssetMonthlyValueEntity>): Map<String, String> {
    val category = assets.associate { it.id to it.categoryId }
    val first = mutableMapOf<String, String>()
    for (row in values) {
        val id = category[row.assetId] ?: continue
        if (row.value > 0 || row.investedAmount > 0 || row.contributions > 0) {
            first[id] = minOf(first[id] ?: row.snapshotId, row.snapshotId)
        }
    }
    return first
}
