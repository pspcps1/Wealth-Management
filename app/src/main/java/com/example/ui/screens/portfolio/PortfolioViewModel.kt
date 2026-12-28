package com.example.ui.screens.portfolio

import android.app.Application
import com.example.util.storeDocument
import com.example.domain.finance.countsForReturns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.entity.AssetEntity
import com.example.data.local.entity.AssetMonthlyValueEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.MonthlySnapshotEntity
import com.example.data.repository.PortfolioRepository
import com.example.data.repository.recordTrades
import com.example.data.repository.previewStatement
import com.example.domain.finance.statementClose
import com.example.domain.finance.statementReturnLabel
import com.example.data.local.entity.InvestmentTrade
import com.example.data.repository.importStatement
import com.example.data.repository.planStatement
import com.example.data.local.entity.Investor
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.collectLatest
import com.example.domain.finance.AssetXirrSummary
import com.example.domain.finance.XirrEngine
import com.example.domain.finance.ReviewLedger
import com.example.domain.finance.Performance
import com.example.util.InvestmentImportResult
import com.example.util.ParsedInvestmentStatement
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AssetWithHolding(
    val asset: AssetEntity,
    val category: CategoryEntity,
    val currentValue: Double = 0.0,
    val previousValue: Double = 0.0,
    val investedAmount: Double = 0.0,
    val gainLossAmount: Double = currentValue - investedAmount,
    val returnPercentage: Double? = if (investedAmount > 0) ((currentValue - investedAmount) / investedAmount) * 100.0 else null,
    val growthPercentage: Double? = null,
    val performance: Performance? = null,
    val xirrSummary: AssetXirrSummary? = null,
    val statementReturn: String? = null
)

data class PortfolioUiState(
    val isLoading: Boolean = true,
    val selectedSnapshotId: String = "",
    val snapshots: List<MonthlySnapshotEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val assetsWithHoldings: List<AssetWithHolding> = emptyList(),
    val selectedGroupFilter: String = "ALL", // "ALL", "CASH", "INVESTMENT", "RETIREMENT", "BENEFIT", "CUSTOM"
    val searchQuery: String = "",
    val portfolioXirr: Double? = null,
    val categoryXirrMap: Map<String, Double> = emptyMap(),
    val investmentValue: Double = 0.0,
    val totalInvested: Double = 0.0,
    val totalCurrentValue: Double = 0.0,
    val totalGainLoss: Double = 0.0,
    val totalReturnPercentage: Double? = null
)

class PortfolioViewModel @JvmOverloads constructor(application: Application, private val scopeOwner: String? = null,
    private val db: AppDatabase = AppDatabase.getInstance(application)
) : AndroidViewModel(application) {

    private val repository = PortfolioRepository(db)

    var ownerId: String? = scopeOwner
        private set
    val people = db.portfolioDao().investors().stateIn(viewModelScope, SharingStarted.Eagerly, listOf(Investor()))
    fun scopeTo(owner: String?, month: String) {
        ownerId = owner
        selectSnapshot(month)
    }

    private val _uiState = MutableStateFlow(PortfolioUiState())
    val uiState: StateFlow<PortfolioUiState> = _uiState.asStateFlow()

    init {
        loadData()
    }

    private fun loadData() {
        viewModelScope.launch {
            combine(
                repository.getAllSnapshots(),
                repository.getAllCategories(),
                repository.getAllAssets(),
                db.portfolioDao().getAllValues(),
                db.portfolioDao().observeReceipts()
            ) { snapshots, categories, assets, _, _ ->
                Triple(snapshots, categories, assets)
            }.combine(db.portfolioDao().trades()) { data, _ -> data }.collectLatest { (snapshots, categories, assets) ->
                val activeSnapId = _uiState.value.selectedSnapshotId.ifEmpty {
                    snapshots.lastOrNull()?.id ?: ""
                }

                _uiState.update {
                    it.copy(
                        snapshots = snapshots,
                        selectedSnapshotId = activeSnapId,
                        categories = categories
                    )
                }

                refreshHoldings(activeSnapId, assets, categories, snapshots)
            }
        }
    }

    private suspend fun refreshHoldings(
        snapshotId: String,
        assets: List<AssetEntity>,
        categories: List<CategoryEntity>,
        snapshots: List<MonthlySnapshotEntity>
    ) {
        val sortedSnapshots = snapshots.sortedWith(compareBy({ it.year }, { it.month }))
        val catMap = categories.associateBy { it.id }
        val history = repository.getAllAssetValuesList()
        val allValuesByAsset = history.groupBy { it.assetId }
        val activeSnap = sortedSnapshots.firstOrNull { it.id == snapshotId } ?: sortedSnapshots.lastOrNull()
        val asOfDate = activeSnap?.let {
            minOf(java.time.YearMonth.parse(it.id).atEndOfMonth(), java.time.LocalDate.now()).toString()
        } ?: SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

        val payments = db.portfolioDao().receipts()
        val trades = db.portfolioDao().tradeList()
        val receipts = payments.groupBy { it.assetId }
        val performance = snapshotId.takeIf { it.isNotEmpty() }?.let {
            ReviewLedger(assets, history, categories, payments).month(java.time.YearMonth.parse(it))
                .rows.associateBy { row -> row.asset.id }
        }.orEmpty()
        val holdings = assets.filter { ownerId == null || it.ownerId == ownerId }.mapNotNull { asset ->
            val performanceRow = performance[asset.id] ?: return@mapNotNull null
            val cat = catMap[asset.categoryId] ?: CategoryEntity(
                id = asset.categoryId,
                name = asset.categoryId,
                groupType = "CUSTOM",
                iconName = "category",
                colorHex = "#6366F1"
            )

            val histVals = allValuesByAsset[asset.id].orEmpty()
            val curVal = performanceRow.closing
            val effectiveInvested = performanceRow.cost
            val prevVal = performanceRow.opening ?: 0.0

            val xirrSummary = XirrEngine.calculateAssetXirr(
                asset = asset,
                historicalValues = histVals,
                snapshots = snapshots,
                currentValue = curVal,
                asOfSnapshotId = snapshotId.ifEmpty { null },
                receipts = receipts[asset.id].orEmpty(), trades = trades
            )


            AssetWithHolding(
                asset = asset,
                category = cat,
                currentValue = curVal,
                previousValue = prevVal,
                investedAmount = effectiveInvested,
                gainLossAmount = curVal - effectiveInvested,
                returnPercentage = if (effectiveInvested > 0) ((curVal - effectiveInvested) / effectiveInvested) * 100.0 else null,
                performance = performanceRow,
                growthPercentage = performanceRow?.percent,
                statementReturn = histVals.find { it.snapshotId == snapshotId }?.let { row ->
                    row.statementXirr?.let { statementReturnLabel(row.investedAmount, row.value, it,
                        statementClose(snapshotId, row.statementAsOf)) }
                },
                xirrSummary = xirrSummary.takeIf { cat.countsForReturns() }
            )
        }

        // Category XIRR map
        val categoryXirrMap = mutableMapOf<String, Double>()
        categories.forEach { category ->
            val catHoldings = holdings.filter { it.category.id == category.id && it.asset.status == "ACTIVE" }
            val catSummaries = catHoldings.mapNotNull { it.xirrSummary }
            val catXirr = XirrEngine.calculateAggregatedXirr(catSummaries, asOfDate)
            if (catXirr != null) {
                categoryXirrMap[category.id] = catXirr
            }
        }

        val investments = holdings.filter { it.category.countsForReturns() }
        val portfolioXirr = XirrEngine.calculateAggregatedXirr(investments.mapNotNull { it.xirrSummary }, asOfDate)
        val totalCurrentVal = holdings.sumOf { it.currentValue }
        val investmentValue = investments.sumOf { it.currentValue }
        val totalInvested = investments.sumOf { it.investedAmount }
        val totalGainLoss = investmentValue - totalInvested
        val totalReturnPct = if (totalInvested > 0) (totalGainLoss / totalInvested) * 100.0 else null

        if (snapshotId != _uiState.value.selectedSnapshotId) return
        _uiState.update {
            it.copy(
                isLoading = false,
                assetsWithHoldings = holdings,
                portfolioXirr = portfolioXirr,
                categoryXirrMap = categoryXirrMap,
                totalInvested = totalInvested,
                totalCurrentValue = totalCurrentVal,
                investmentValue = investmentValue,
                totalGainLoss = totalGainLoss,
                totalReturnPercentage = totalReturnPct
            )
        }
    }

    suspend fun trades(id: Long, month: String) =
        db.portfolioDao().tradeList().filter { it.assetId == id && it.date.startsWith(month) }

    fun record(row: AssetMonthlyValueEntity, trades: List<InvestmentTrade>, done: (Boolean) -> Unit) {
        viewModelScope.launch {
            done(runCatching { PortfolioRepository(db, ownerId).recordTrades(row, trades) }.isSuccess)
        }
    }

    fun selectSnapshot(snapshotId: String) {
        _uiState.update { it.copy(selectedSnapshotId = snapshotId, isLoading = true) }
        viewModelScope.launch {
            val assets = repository.getAllAssetsList()
            val categories = repository.getAllCategoriesList()
            val snapshots = repository.getAllSnapshotsList()
            refreshHoldings(snapshotId, assets, categories, snapshots)
        }
    }

    fun setGroupFilter(filter: String) {
        _uiState.update { it.copy(selectedGroupFilter = filter) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun saveAsset(asset: AssetEntity) {
        viewModelScope.launch {
            if (asset.id == 0L) {
                repository.saveAsset(asset.copy(ownerId = scopeOwner ?: asset.ownerId))
            } else {
                repository.updateAsset(asset)
            }
            val assets = repository.getAllAssetsList()
            val categories = repository.getAllCategoriesList()
            val snapshots = repository.getAllSnapshotsList()
            refreshHoldings(_uiState.value.selectedSnapshotId, assets, categories, snapshots)
        }
    }

    fun updateAssetStatus(asset: AssetEntity, newStatus: String) {
        viewModelScope.launch {
            repository.updateAsset(asset.copy(status = newStatus))
            val assets = repository.getAllAssetsList()
            val categories = repository.getAllCategoriesList()
            val snapshots = repository.getAllSnapshotsList()
            refreshHoldings(_uiState.value.selectedSnapshotId, assets, categories, snapshots)
        }
    }

    fun importJsonSnapshot(jsonString: String, applied: (String) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val result = com.example.util.SnapshotImporter.importSnapshotJson(repository, jsonString, scopeOwner)
            android.widget.Toast.makeText(getApplication<Application>(), result.message, android.widget.Toast.LENGTH_LONG).show()
            val assets = repository.getAllAssetsList()
            val categories = repository.getAllCategoriesList()
            val snapshots = repository.getAllSnapshotsList()
            if (result.success) {
                try {
                    val key = "Statement/${scopeOwner ?: "household"}/${result.snapshotId}/${System.currentTimeMillis()}.json"
                    db.storeDocument(key, jsonString.byteInputStream())
                } catch (e: Exception) {
                    android.widget.Toast.makeText(getApplication(), "Figures imported without the source JSON", android.widget.Toast.LENGTH_LONG).show()
                }
                applied(result.snapshotId)
            }
            val activeSnapId = result.snapshotId.ifEmpty { _uiState.value.selectedSnapshotId }
            _uiState.update { it.copy(selectedSnapshotId = activeSnapId) }
            refreshHoldings(activeSnapId, assets, categories, snapshots)
        }
    }

    fun deleteAsset(asset: AssetEntity) {
        viewModelScope.launch {
            repository.deleteAsset(asset)
            val assets = repository.getAllAssetsList()
            val categories = repository.getAllCategoriesList()
            val snapshots = repository.getAllSnapshotsList()
            refreshHoldings(_uiState.value.selectedSnapshotId, assets, categories, snapshots)
        }
    }

    fun transferAsset(
        fromAssetId: Long?,
        toAssetId: Long?,
        amount: Double,
        closeSource: Boolean,
        notes: String
    ) {
        val snapId = _uiState.value.selectedSnapshotId.ifEmpty {
            _uiState.value.snapshots.lastOrNull()?.id ?: return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            repository.transferOrReinvestAsset(
                snapshotId = snapId,
                fromAssetId = fromAssetId,
                toAssetId = toAssetId,
                amount = amount,
                closeSourceAsset = closeSource,
                notes = notes
            )
            val assets = repository.getAllAssetsList()
            val categories = repository.getAllCategoriesList()
            val snapshots = repository.getAllSnapshotsList()
            refreshHoldings(snapId, assets, categories, snapshots)
        }
    }

    suspend fun attachStatement(uri: android.net.Uri, owner: String, month: String) {
        val context = getApplication<Application>()
        val extension = when (context.contentResolver.getType(uri)) {
            "text/csv" -> "csv"
            "text/tab-separated-values" -> "tsv"
            else -> "xlsx"
        }
        try {
            db.storeDocument(context, uri, "Statement/$owner/$month/${System.currentTimeMillis()}.$extension")
        } catch (error: Exception) {
            android.widget.Toast.makeText(context, "Could not retain the source document", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    suspend fun preview(statement: ParsedInvestmentStatement, owner: String, month: String) =
        repository.previewStatement(statement, month, owner)

    suspend fun importInvestmentStatement(
        statement: ParsedInvestmentStatement, month: String, owner: String, update: Boolean
    ): InvestmentImportResult {
        val result = repository.importStatement(statement, month, owner, update)
        selectSnapshot(month)
        return result
    }
}
