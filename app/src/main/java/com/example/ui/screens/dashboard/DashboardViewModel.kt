package com.example.ui.screens.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.entity.*
import com.example.data.repository.CashbackRefundRepository
import com.example.data.repository.CashbackRefundSummary
import com.example.data.repository.FireSettingsRepository
import com.example.data.repository.InsuranceRepository
import com.example.data.repository.LoanRepository
import com.example.data.repository.PortfolioRepository
import com.example.data.repository.UserProfile
import com.example.data.repository.UserProfileRepository
import com.example.domain.model.*
import com.example.domain.finance.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.ensureActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DashboardUiState(
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val planning: Planning? = null,
    val isHousehold: Boolean = true,
    val userProfile: UserProfile = UserProfile(),
    val fireSettings: FireSettings = FireSettings(),
    val fireForecast: FireForecastResult? = null,
    val snapshots: List<MonthlySnapshotEntity> = emptyList(),
    val selectedSnapshotId: String? = null,
    val portfolioViews: List<PortfolioViewEntity> = emptyList(),
    val selectedView: PortfolioViewEntity? = null,
    val selectedTimeRange: TimeRangeOption = TimeRangeOption.MOM,
    val portfolioSummary: PortfolioSummary? = null,
    val categoryGrowths: List<CategoryGrowthItem> = emptyList(),
    val allocations: List<AllocationSlice> = emptyList(),
    val monthReceipts: List<IncomeReceipt> = emptyList(),
    val investments: InvestmentInsights = InvestmentInsights(emptyList()),
    val historicalPoints: List<HistoricalDataPoint> = emptyList(),
    val expenseSummary: ExpenseSummary? = null,
    val categories: List<CategoryEntity> = emptyList(),
    val assets: List<AssetEntity> = emptyList(),
    val currentValues: List<AssetMonthlyValueEntity> = emptyList(),
    val recurringFlows: List<RecurringCashFlowEntity> = emptyList(),
    val recurringSummary: RecurringCashFlowSummary = RecurringCashFlowSummary(),
    val loanSummary: LoanPortfolioSummary = LoanPortfolioSummary(),
    val insuranceSummary: InsuranceShieldSummary = InsuranceShieldSummary(),
    val cashbackSummary: CashbackRefundSummary = CashbackRefundSummary(),
    val thisMonthCashbackRefund: Double = 0.0,
    val expenseBreakdowns: List<ExpenseCategoryBreakdown> = emptyList(),
    val selectedExpenseRange: ExpenseComparisonRange = ExpenseComparisonRange.ONE_MONTH
)

class DashboardViewModel @JvmOverloads constructor(application: Application, private val scopeOwner: String? = null,
    private val db: AppDatabase = AppDatabase.getInstance(application)
) : AndroidViewModel(application) {

    private val repository = PortfolioRepository(db, scopeOwner)
    internal val recapOwner get() = scopeOwner ?: "household"

    internal fun recap(period: java.time.YearMonth) = combine(
        repository.getAllAssets(), db.portfolioDao().getAllValues(), repository.getAllCategories(),
        db.portfolioDao().observeReceipts(), repository.getAllRecurringCashFlows()
    ) { assets, values, categories, receipts, rules ->
        buildRecap(period, scopeOwner, ReviewLedger(assets, values, categories, receipts), categories, rules)
    }.flowOn(kotlinx.coroutines.Dispatchers.Default)

    private val profileRepository = UserProfileRepository(application)
    private val fireSettingsRepository = FireSettingsRepository(application)
    private val loanRepository = LoanRepository(db.loanDao(), scopeOwner)
    private val insuranceRepository = InsuranceRepository(db.insuranceDao(), scopeOwner)
    private val cashbackRepository = CashbackRefundRepository(db.cashbackRefundDao(), scopeOwner)

    private val _uiState = MutableStateFlow(DashboardUiState(isHousehold = scopeOwner == null))
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private var loadingJob: kotlinx.coroutines.Job? = null
    private val errors = kotlinx.coroutines.CoroutineExceptionHandler { _, _ ->
        _uiState.update { it.copy(isLoading = false, loadFailed = true) }
    }

    private var refreshJob: kotlinx.coroutines.Job? = null

    init {
        loadInitialData()
        observeUserProfile()
        observeFireSettings()
        observeLoans()
        observeInsurance()
        observeCashbackRefunds()
    }

    private fun observeCashbackRefunds() {
        val currentMonthPrefix = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
        viewModelScope.launch {
            combine(
                cashbackRepository.summary,
                cashbackRepository.allItems
            ) { summary, items ->
                val thisMonthTotal = items.filter { item ->
                    val d = item.receivedDate?.ifBlank { item.expectedDate } ?: item.expectedDate
                    d.startsWith(currentMonthPrefix)
                }.sumOf { it.amount }
                summary to thisMonthTotal
            }.collect { (summary, thisMonthTotal) ->
                _uiState.update {
                    it.copy(
                        cashbackSummary = summary,
                        thisMonthCashbackRefund = thisMonthTotal
                    )
                }
            }
        }
    }

    private fun observeLoans() {
        viewModelScope.launch {
            loanRepository.loanSummary.collect { summary ->
                _uiState.update { it.copy(loanSummary = summary) }
            }
        }
    }

    private fun observeInsurance() {
        viewModelScope.launch {
            insuranceRepository.insuranceShieldSummary.collect { summary ->
                _uiState.update { it.copy(insuranceSummary = summary) }
            }
        }
    }

    private fun observeFireSettings() {
        viewModelScope.launch {
            fireSettingsRepository.fireSettings.collect { settings ->
                _uiState.update { it.copy(fireSettings = settings) }
                if (_uiState.value.selectedView != null) refreshDashboardCalculations()
            }
        }
    }

    fun updateFireSettings(settings: FireSettings) {
        viewModelScope.launch { fireSettingsRepository.updateFireSettings(settings) }
    }

    private fun observeUserProfile() {
        viewModelScope.launch {
            profileRepository.userProfile.collect { profile ->
                _uiState.update { it.copy(userProfile = profile) }
            }
        }
    }

    fun updateUserProfile(name: String, email: String, tagline: String, targetNetWorth: Double, colorIndex: Int, dateOfBirth: String = "") {
        viewModelScope.launch {
            profileRepository.updateProfile(name, email, tagline, targetNetWorth, colorIndex, dateOfBirth)
        }
    }

    fun saveProfileImage(uri: android.net.Uri) {
        viewModelScope.launch {
            profileRepository.saveProfileImageFromUri(uri)
        }
    }

    fun removeProfileImage() {
        viewModelScope.launch {
            profileRepository.removeProfileImage()
        }
    }

    fun loadInitialData() {
        loadingJob?.cancel()
        _uiState.update { it.copy(isLoading = true, loadFailed = false) }
        loadingJob = viewModelScope.launch(errors) {
            repository.ensureDefaults()
            combine(
                repository.getAllSnapshots(),
                repository.getAllPortfolioViews(),
                repository.getAllCategories(),
                repository.getAllAssets(),
                repository.getAllRecurringCashFlows()
            ) { snapshots, views, categories, assets, flows ->
                DashboardDataBundle(snapshots, views, categories, assets, flows)
            }.combine(db.portfolioDao().getAllValues()) { bundle, _ -> bundle }
                .combine(db.portfolioDao().observeReceipts()) { bundle, _ -> bundle }
                .combine(db.expenseDao().getAllExpenses()) { bundle, _ -> bundle }
                .combine(db.portfolioDao().slips()) { bundle, _ -> bundle }
                .combine(db.loanDao().getAllLoans()) { bundle, _ -> bundle }
                .combine(db.creditCardDao().getAllCards()) { bundle, _ -> bundle }
                .collect { bundle ->
                val snapshots = bundle.snapshots
                val views = bundle.views
                val categories = bundle.categories
                val assets = bundle.assets
                val flows = bundle.flows

                val currentMonthId = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
                val currentSelectedSnap = _uiState.value.selectedSnapshotId
                val activeSnapId = when {
                    currentSelectedSnap != null && snapshots.any { it.id == currentSelectedSnap } -> currentSelectedSnap
                    snapshots.any { it.id == currentMonthId } -> currentMonthId
                    else -> snapshots.lastOrNull()?.id
                }

                val currentView = _uiState.value.selectedView
                val activeView = if (currentView != null && views.any { it.id == currentView.id }) {
                    views.first { it.id == currentView.id }
                } else {
                    views.firstOrNull { it.id == "view_complete" } ?: views.firstOrNull()
                }

                _uiState.update {
                    it.copy(
                        snapshots = snapshots,
                        selectedSnapshotId = activeSnapId,
                        portfolioViews = views,
                        selectedView = activeView,
                        categories = categories,
                        assets = assets,
                        recurringFlows = flows
                    )
                }

                refreshDashboardCalculations()
            }
        }
    }

    private data class DashboardDataBundle(
        val snapshots: List<MonthlySnapshotEntity>,
        val views: List<PortfolioViewEntity>,
        val categories: List<CategoryEntity>,
        val assets: List<AssetEntity>,
        val flows: List<RecurringCashFlowEntity>
    )

    fun selectSnapshot(snapshotId: String) {
        _uiState.update { it.copy(selectedSnapshotId = snapshotId) }
        refreshDashboardCalculations()
    }

    fun selectPortfolioView(view: PortfolioViewEntity) {
        _uiState.update { it.copy(selectedView = view) }
        refreshDashboardCalculations()
    }

    fun createCustomPortfolioView(name: String, categoryIds: List<String>) {
        if (name.isBlank() || categoryIds.isEmpty()) return
        viewModelScope.launch {
            val viewId = "view_custom_${System.currentTimeMillis()}"
            val newView = PortfolioViewEntity(
                id = viewId,
                name = name.trim(),
                isDefault = false,
                includedCategoryIds = categoryIds.joinToString(",")
            )
            repository.savePortfolioView(newView)
            _uiState.update { it.copy(selectedView = newView) }
            refreshDashboardCalculations()
        }
    }

    fun updateCustomPortfolioView(viewId: String, name: String, categoryIds: List<String>) {
        if (name.isBlank() || categoryIds.isEmpty()) return
        viewModelScope.launch {
            val updatedView = PortfolioViewEntity(
                id = viewId,
                name = name.trim(),
                isDefault = false,
                includedCategoryIds = categoryIds.joinToString(",")
            )
            repository.savePortfolioView(updatedView)
            if (_uiState.value.selectedView?.id == viewId) {
                _uiState.update { it.copy(selectedView = updatedView) }
            }
            refreshDashboardCalculations()
        }
    }

    fun deleteCustomPortfolioView(view: PortfolioViewEntity) {
        viewModelScope.launch {
            repository.deletePortfolioView(view)
            if (_uiState.value.selectedView?.id == view.id) {
                val fallbackView = _uiState.value.portfolioViews.firstOrNull { it.id != view.id && it.id == "view_complete" }
                    ?: _uiState.value.portfolioViews.firstOrNull { it.id != view.id }
                _uiState.update { it.copy(selectedView = fallbackView) }
            }
            refreshDashboardCalculations()
        }
    }

    fun selectTimeRange(range: TimeRangeOption) {
        _uiState.update { it.copy(selectedTimeRange = range) }
        refreshDashboardCalculations()
    }

    fun createNewSnapshot(year: Int, month: Int) {
        viewModelScope.launch {
            val snapshotId = String.format("%04d-%02d", year, month)
            val existing = repository.getSnapshotById(snapshotId)
            if (existing == null) {
                repository.saveSnapshot(
                    MonthlySnapshotEntity(
                        id = snapshotId,
                        year = year,
                        month = month,
                        notes = ""
                    )
                )
            }
            selectSnapshot(snapshotId)
        }
    }

    fun restoreDefaultCategories() {
        viewModelScope.launch {
            repository.restoreDefaultCategories()
            refreshDashboardCalculations()
        }
    }

    fun saveMoneyLentEntry(
        existingAsset: AssetEntity?,
        borrowerName: String,
        principalGiven: Double,
        currentReceivable: Double,
        interestRate: Double,
        tenureMonths: Int,
        givenDate: String,
        expectedReturnDate: String,
        notes: String,
        status: String = "ACTIVE"
    ) {
        if (borrowerName.isBlank()) return
        viewModelScope.launch {
            repository.ensureDefaults()
            val snapId = _uiState.value.selectedSnapshotId ?: run {
                val nowCal = java.util.Calendar.getInstance()
                val y = nowCal.get(java.util.Calendar.YEAR)
                val m = nowCal.get(java.util.Calendar.MONTH) + 1
                val newId = String.format(Locale.US, "%04d-%02d", y, m)
                if (repository.getSnapshotById(newId) == null) {
                    repository.saveSnapshot(MonthlySnapshotEntity(id = newId, year = y, month = m))
                }
                newId
            }

            val assetToSave = if (existingAsset != null) {
                existingAsset.copy(
                    name = borrowerName.trim(),
                    categoryId = "money_lent",
                    notes = notes.trim(),
                    status = status,
                    initialInvestedAmount = principalGiven,
                    investmentDate = givenDate.trim(),
                    interestRate = interestRate,
                    tenureMonths = tenureMonths,
                    maturityDate = expectedReturnDate.trim()
                )
            } else {
                AssetEntity(
                    ownerId = scopeOwner ?: "self",
                    name = borrowerName.trim(),
                    categoryId = "money_lent",
                    notes = notes.trim(),
                    status = status,
                    initialInvestedAmount = principalGiven,
                    investmentDate = givenDate.trim(),
                    interestRate = interestRate,
                    tenureMonths = tenureMonths,
                    maturityDate = expectedReturnDate.trim()
                )
            }

            val savedId = if (assetToSave.id == 0L) {
                repository.saveAsset(assetToSave)
            } else {
                repository.updateAsset(assetToSave)
                assetToSave.id
            }

            repository.saveAssetValue(
                AssetMonthlyValueEntity(
                    snapshotId = snapId,
                    assetId = savedId,
                    value = if (status == "CLOSED") 0.0 else currentReceivable,
                    investedAmount = principalGiven
                )
            )
            refreshDashboardCalculations()
        }
    }

    fun toggleMoneyLentStatus(asset: AssetEntity, currentReceivable: Double) {
        viewModelScope.launch {
            val newStatus = if (asset.status == "CLOSED") "ACTIVE" else "CLOSED"
            val updated = asset.copy(status = newStatus)
            repository.updateAsset(updated)
            val snapId = _uiState.value.selectedSnapshotId
            if (snapId != null) {
                val newVal = if (newStatus == "CLOSED") 0.0 else (if (currentReceivable > 0.0) currentReceivable else asset.initialInvestedAmount)
                repository.saveAssetValue(
                    AssetMonthlyValueEntity(
                        snapshotId = snapId,
                        assetId = asset.id,
                        value = newVal,
                        investedAmount = asset.initialInvestedAmount
                    )
                )
            }
            refreshDashboardCalculations()
        }
    }

    fun deleteMoneyLentEntry(asset: AssetEntity) {
        viewModelScope.launch {
            repository.deleteAsset(asset)
            refreshDashboardCalculations()
        }
    }

    fun recordPartialMoneyLentPayment(
        asset: AssetEntity,
        principalReturnedNow: Double,
        interestReceivedNow: Double,
        paymentDate: String
    ) {
        if (principalReturnedNow <= 0.0 && interestReceivedNow <= 0.0) return
        viewModelScope.launch {
            val snapId = _uiState.value.selectedSnapshotId ?: run {
                val nowCal = java.util.Calendar.getInstance()
                val y = nowCal.get(java.util.Calendar.YEAR)
                val m = nowCal.get(java.util.Calendar.MONTH) + 1
                String.format(Locale.US, "%04d-%02d", y, m)
            }
            val existingVal = repository.getValuesBySnapshotList(snapId).firstOrNull { it.assetId == asset.id }
            val currentPrincipal = existingVal?.investedAmount?.takeIf { it > 0.0 } ?: asset.initialInvestedAmount
            val newPrincipal = (currentPrincipal - principalReturnedNow).coerceAtLeast(0.0)
            val newStatus = if (newPrincipal <= 0.0) "CLOSED" else "ACTIVE"

            val tenureMonths = if (asset.tenureMonths > 0) asset.tenureMonths else 12
            val newExpectedInterest = if (asset.interestRate > 0.0 && newPrincipal > 0.0) {
                newPrincipal * (asset.interestRate / 100.0) * (tenureMonths / 12.0)
            } else 0.0
            val newReceivableValue = if (newStatus == "CLOSED") 0.0 else (newPrincipal + newExpectedInterest)

            val prevWithdrawals = existingVal?.withdrawals ?: 0.0
            val totalInterestCollected = prevWithdrawals + interestReceivedNow

            val partsLog = mutableListOf<String>()
            if (principalReturnedNow > 0.0) partsLog.add("₹${Math.round(principalReturnedNow)} Principal")
            if (interestReceivedNow > 0.0) partsLog.add("₹${Math.round(interestReceivedNow)} Interest")
            val auditLine = "[Paid $paymentDate: ${partsLog.joinToString(" + ")}]"
            val updatedNotes = if (asset.notes.isBlank()) auditLine else "${asset.notes} • $auditLine"

            val updatedAsset = asset.copy(
                initialInvestedAmount = if (newPrincipal > 0.0) newPrincipal else asset.initialInvestedAmount,
                status = newStatus,
                notes = updatedNotes
            )
            repository.updateAsset(updatedAsset)

            repository.saveAssetValue(
                AssetMonthlyValueEntity(
                    snapshotId = snapId,
                    assetId = asset.id,
                    value = newReceivableValue,
                    investedAmount = newPrincipal,
                    contributions = existingVal?.contributions ?: 0.0,
                    withdrawals = totalInterestCollected,
                    notes = auditLine
                )
            )
            refreshDashboardCalculations()
        }
    }

    fun setExpenseRange(range: ExpenseComparisonRange) {
        _uiState.update { it.copy(selectedExpenseRange = range) }
        val snapId = _uiState.value.selectedSnapshotId ?: return
        viewModelScope.launch {
            val expenseSum = repository.calculateExpenseSummary(snapId, range)
            val expenseBreakdowns = repository.getExpenseCategoryBreakdown(snapId, range)
            _uiState.update {
                it.copy(
                    expenseSummary = expenseSum,
                    expenseBreakdowns = expenseBreakdowns
                )
            }
        }
    }


    fun refreshDashboardCalculations() {
        refreshJob?.cancel()
        val state = _uiState.value
        val snapId = state.selectedSnapshotId
        val view = state.selectedView

        if (snapId == null || view == null) {
            _uiState.update {
                it.copy(
                    isLoading = state.snapshots.isEmpty() || view == null,
                    portfolioSummary = null,
                    categoryGrowths = emptyList(),
                    allocations = emptyList(),
                    historicalPoints = emptyList(),
                    expenseSummary = null,
                    recurringSummary = RecurringCashFlowSummary(),
                    currentValues = emptyList()
                )
            }
            return
        }

        refreshJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default + errors) {
            _uiState.update { it.copy(isLoading = it.portfolioSummary == null) }

            val summary = repository.calculatePortfolioSummary(snapId, view, state.selectedTimeRange)
            val categories = repository.calculateCategoryGrowth(snapId, view, state.selectedTimeRange)
            val allocations = repository.calculateAssetAllocation(snapId, view)
            val historical = repository.getHistoricalPoints(view).filter { it.snapshotId <= snapId }
            val expenseSum = repository.calculateExpenseSummary(snapId, state.selectedExpenseRange)
            val expenseBreakdowns = repository.getExpenseCategoryBreakdown(snapId, state.selectedExpenseRange)
            val recurringSum = repository.calculateRecurringSummary(snapId)
            val values = repository.getValuesBySnapshotList(snapId)

            val period = java.time.YearMonth.parse(snapId)
            val receipts = db.portfolioDao().receipts()
            val included = state.categories.filter { repository.isCategoryIncludedInView(it, view) }.map { it.id }.toSet()
            val investmentIds = state.assets.filter { it.categoryId in included }.map { it.id }.toSet()
            val review = ReviewLedger(state.assets, repository.getAllAssetValuesList(), state.categories, receipts).month(period)

            val closing = valuationHistory(state.assets, repository.getAllAssetValuesList(), listOf(snapId))[snapId].orEmpty()
            val balance = com.example.domain.engine.UnifiedFinancialEngine.calculateNetWorthReport(
                state.categories, state.assets, closing,
                loans = db.loanDao().getAllLoansList().filter { scopeOwner == null || it.ownerId == scopeOwner },
                creditCards = db.creditCardDao().getAllCardsList().filter { scopeOwner == null || it.ownerId == scopeOwner })
            val plan = planning(period, state.assets, state.categories, closing, state.recurringFlows,
                db.portfolioDao().slips().first().filter { scopeOwner == null || it.ownerId == scopeOwner },
                repository.getExpensesBySnapshotList(snapId).sumOf { it.amount },
                balance.trueNetWorth, balance.totalLiabilities, state.fireSettings)
            val forecast = plan.fire()
            ensureActive()

            _uiState.update {
                it.copy(
                    isLoading = false,
                    portfolioSummary = summary,
                    investments = review.investments(investmentIds),
                    monthReceipts = review.receipts,
                    planning = plan, loadFailed = false,
                    fireForecast = forecast,
                    categoryGrowths = categories,
                    allocations = allocations,
                    historicalPoints = historical,
                    expenseSummary = expenseSum,
                    expenseBreakdowns = expenseBreakdowns,
                    recurringSummary = recurringSum,
                    currentValues = values
                )
            }
        }
    }
}
