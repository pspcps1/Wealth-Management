package com.example.ui.screens.monthlyupdate

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.entity.*
import com.example.data.repository.PortfolioRepository
import com.example.data.repository.recordTrades
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.util.MathExpressionEvaluator

data class AssetItemEntry(
    val asset: AssetEntity,
    val category: CategoryEntity,
    var enteredValue: String = "",
    var enteredInvested: String = "",
    var contributions: String = "0",
    var withdrawals: String = "0",
    val previousValue: Double = 0.0,
    val previousInvested: Double = 0.0,
    val isUpdated: Boolean = false,
    val history: EntryHistory = EntryHistory(),
    val statementXirr: Double? = null,
    val statementAsOf: String? = null,
    val existingNotes: String = ""
) {
    val isCashAsset: Boolean get() = category.groupType in setOf("CASH", "BENEFIT") || category.id == "bank_balance" || category.id == "cash"
    val currentValueDouble: Double get() = MathExpressionEvaluator.evaluate(enteredValue) ?: 0.0
    val investedAmountDouble: Double get() = if (isCashAsset) {
        currentValueDouble
    } else {
        MathExpressionEvaluator.evaluate(enteredInvested) ?: if (asset.initialInvestedAmount > 0) asset.initialInvestedAmount else currentValueDouble
    }
    fun draft(month: String): AssetMonthlyValueEntity? {
        val value = MathExpressionEvaluator.evaluate(enteredValue) ?: return null
        val cost = MathExpressionEvaluator.evaluate(enteredInvested) ?: return null
        return AssetMonthlyValueEntity(asset.id, month, value, cost,
            MathExpressionEvaluator.evaluate(contributions) ?: 0.0,
            MathExpressionEvaluator.evaluate(withdrawals) ?: 0.0, statementXirr = statementXirr, statementAsOf = statementAsOf)
    }
    val gainLossAmount: Double get() = currentValueDouble - investedAmountDouble
    val returnPercentage: Double? get() = if (investedAmountDouble > 0) ((currentValueDouble - investedAmountDouble) / investedAmountDouble) * 100.0 else null
}

data class MonthlyUpdateUiState(
    val isLoading: Boolean = true,
    val snapshots: List<MonthlySnapshotEntity> = emptyList(),
    val selectedSnapshotId: String = "",
    val categories: List<CategoryEntity> = emptyList(),
    val assetEntries: List<AssetItemEntry> = emptyList(),
    val previousSnapshotId: String? = null,
    val isSaving: Boolean = false,
    val saveSuccessMessage: String? = null
)

class MonthlyUpdateViewModel @JvmOverloads constructor(application: Application, private val scopeOwner: String? = null,
    private val db: AppDatabase = AppDatabase.getInstance(application)
) : AndroidViewModel(application) {

    private val repository = PortfolioRepository(db, scopeOwner)

    private val _uiState = MutableStateFlow(MonthlyUpdateUiState())
    val uiState: StateFlow<MonthlyUpdateUiState> = _uiState.asStateFlow()

    init {
        loadData()
    }

    private var ownerId: String? = scopeOwner
    fun scopeTo(owner: String?, month: String) {
        ownerId = owner
        selectSnapshot(month)
    }
    private fun loadData() {
        viewModelScope.launch {
            repository.ensureDefaults()
            combine(
                repository.getAllSnapshots(),
                repository.getAllCategories(),
                repository.getActiveAssets()
            ) { snapshots, categories, assets ->
                Triple(snapshots, categories, assets)
            }.collect { (snapshots, categories, assets) ->
                val cal = Calendar.getInstance()
                val currentYearMonth = String.format(Locale.US, "%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
                val currentSnapId = _uiState.value.selectedSnapshotId.ifEmpty {
                    if (snapshots.any { it.id == currentYearMonth }) {
                        currentYearMonth
                    } else {
                        snapshots.lastOrNull()?.id ?: currentYearMonth
                    }
                }

                _uiState.update {
                    it.copy(
                        snapshots = snapshots,
                        selectedSnapshotId = currentSnapId,
                        categories = categories
                    )
                }

                loadSnapshotValues(currentSnapId, assets, categories, snapshots)
            }
        }
    }

    fun selectSnapshot(snapshotId: String) {
        _uiState.update { it.copy(selectedSnapshotId = snapshotId) }
        viewModelScope.launch {
            val assets = repository.getAllAssetsList().filter { it.status == "ACTIVE" }
            val categories = repository.getAllCategoriesList()
            val snapshots = repository.getAllSnapshotsList()
            loadSnapshotValues(snapshotId, assets, categories, snapshots)
        }
    }

    fun createNewSnapshot(year: Int, month: Int) {
        viewModelScope.launch {
            val snapshotId = String.format(Locale.US, "%04d-%02d", year, month)
            if (repository.getSnapshotById(snapshotId) != null) { selectSnapshot(snapshotId); return@launch }
            repository.saveSnapshot(
                MonthlySnapshotEntity(
                    id = snapshotId,
                    year = year,
                    month = month,
                    notes = ""
                )
            )
            selectSnapshot(snapshotId)
        }
    }

    private suspend fun loadSnapshotValues(
        snapshotId: String,
        assets: List<AssetEntity>,
        categories: List<CategoryEntity>,
        snapshots: List<MonthlySnapshotEntity>,
        preserveEdits: Map<Long, AssetItemEntry>? = null
    ) {
        // Ledger rule: An asset only belongs to a snapshot if its investment/creation month <= snapshotId
        val activeOwner = ownerId
        val allValuesByAsset = repository.getAllAssetValuesList().groupBy { it.assetId }
        val trades = db.portfolioDao().tradeList().groupBy { it.assetId }
        val receipts = db.portfolioDao().receipts().groupBy { it.assetId }
        val eligibleAssets = assets.filter { activeOwner == null || it.ownerId == activeOwner }.filter { asset ->
            val startMonth = if (asset.investmentDate.length >= 7) {
                asset.investmentDate.take(7)
            } else {
                allValuesByAsset[asset.id]?.minOfOrNull { it.snapshotId }
                    ?: SimpleDateFormat("yyyy-MM", Locale.US).format(Date(asset.createdAt))
            }
            snapshotId.isEmpty() || startMonth <= snapshotId
        }

        val currentValues = repository.getValuesBySnapshotList(snapshotId).associateBy { it.assetId }
        
        // Find previous snapshot
        val sortedSnapshots = snapshots.sortedWith(compareBy({ it.year }, { it.month }))
        val currentIndex = sortedSnapshots.indexOfFirst { it.id == snapshotId }
        val prevSnap = if (currentIndex > 0) {
            sortedSnapshots[currentIndex - 1]
        } else {
            sortedSnapshots.lastOrNull { it.id < snapshotId }
        }
        val prevValues = if (prevSnap != null) {
            repository.getValuesBySnapshotList(prevSnap.id).associateBy { it.assetId }
        } else {
            emptyMap()
        }

        val catMap = categories.associateBy { it.id }

        val entries = eligibleAssets.map { asset ->
            val cat = catMap[asset.categoryId] ?: CategoryEntity(
                id = asset.categoryId,
                name = asset.categoryId,
                groupType = "CUSTOM",
                iconName = "category",
                colorHex = "#6366F1"
            )

            // If user has in-progress edits on this screen, preserve them
            val preserved = preserveEdits?.get(asset.id)
            if (preserved != null) {
                return@map preserved.copy(asset = asset, category = cat)
            }

            val currentVal = currentValues[asset.id]
            val histVals = allValuesByAsset[asset.id] ?: emptyList()
            val mostRecentPrior = histVals
                .filter { it.snapshotId < snapshotId }
                .maxByOrNull { it.snapshotId }

            val prevVal = prevValues[asset.id]?.value
                ?: mostRecentPrior?.value
                ?: 0.0

            val prevInvested = prevValues[asset.id]?.investedAmount
                ?: mostRecentPrior?.investedAmount
                ?: asset.initialInvestedAmount

            val (enteredValStr, enteredInvStr, isUpd) = if (currentVal != null) {
                Triple(
                    MathExpressionEvaluator.formatPlain(currentVal.value),
                    MathExpressionEvaluator.formatPlain(if (currentVal.investedAmount > 0) currentVal.investedAmount else currentVal.value),
                    true
                )
            } else if (prevVal > 0) {
                // Carry forward previous known value so user does not get zeroed out
                Triple(
                    MathExpressionEvaluator.formatPlain(prevVal),
                    MathExpressionEvaluator.formatPlain(if (prevInvested > 0) prevInvested else prevVal),
                    false
                )
            } else if (asset.initialInvestedAmount > 0) {
                Triple(
                    MathExpressionEvaluator.formatPlain(asset.initialInvestedAmount),
                    MathExpressionEvaluator.formatPlain(asset.initialInvestedAmount),
                    false
                )
            } else {
                Triple("", "", false)
            }

            AssetItemEntry(
                asset = asset,
                category = cat,
                history = EntryHistory(histVals.filter { it.snapshotId < snapshotId },
                    receipts[asset.id].orEmpty(), trades[asset.id].orEmpty()),
                enteredValue = enteredValStr,
                enteredInvested = enteredInvStr,
                contributions = currentVal?.contributions?.let { if (it > 0) MathExpressionEvaluator.formatPlain(it) else "0" } ?: "0",
                withdrawals = currentVal?.withdrawals?.let { if (it > 0) MathExpressionEvaluator.formatPlain(it) else "0" } ?: "0",
                previousValue = prevVal,
                previousInvested = prevInvested,
                isUpdated = isUpd,
                statementXirr = currentVal?.statementXirr,
                statementAsOf = currentVal?.statementAsOf,
                existingNotes = currentVal?.notes ?: ""
            )
        }

        if (activeOwner != ownerId || snapshotId != _uiState.value.selectedSnapshotId) return
        _uiState.update {
            it.copy(
                isLoading = false,
                assetEntries = entries,
                previousSnapshotId = prevSnap?.id
            )
        }
    }

    suspend fun trades(id: Long, month: String) =
        db.portfolioDao().tradeList().filter { it.assetId == id && it.date.startsWith(month) }

    fun record(row: AssetMonthlyValueEntity, trades: List<InvestmentTrade>, done: (Boolean) -> Unit) {
        val owner = ownerId
        viewModelScope.launch {
            val success = runCatching { PortfolioRepository(db, owner).recordTrades(row, trades) }.isSuccess
            if (success && owner == ownerId && row.snapshotId == uiState.value.selectedSnapshotId) {
                val current = uiState.value
                val drafts = current.assetEntries.associateBy { it.asset.id } - row.assetId
                loadSnapshotValues(row.snapshotId, current.assetEntries.map { it.asset },
                    current.categories, current.snapshots, drafts)
            }
            done(success)
        }
    }

    fun onValueChange(assetId: Long, newValue: String) {
        val cleanValue = MathExpressionEvaluator.sanitizeMathInput(newValue)
        _uiState.update { state ->
            val updatedEntries = state.assetEntries.map { entry ->
                if (entry.asset.id == assetId) {
                    val evaluated = MathExpressionEvaluator.evaluate(cleanValue) ?: 0.0
                    entry.copy(
                        enteredValue = cleanValue,
                        isUpdated = cleanValue.isNotEmpty() && evaluated > 0
                    )
                } else entry
            }
            state.copy(assetEntries = updatedEntries)
        }
    }

    fun onInvestedChange(assetId: Long, newInvested: String) {
        val cleanInvested = MathExpressionEvaluator.sanitizeMathInput(newInvested)
        _uiState.update { state ->
            val updatedEntries = state.assetEntries.map { entry ->
                if (entry.asset.id == assetId) {
                    entry.copy(
                        enteredInvested = cleanInvested
                    )
                } else entry
            }
            state.copy(assetEntries = updatedEntries)
        }
    }

    fun onContributionsChange(assetId: Long, newContributions: String) {
        val cleanContrib = MathExpressionEvaluator.sanitizeMathInput(newContributions)
        _uiState.update { state ->
            val updatedEntries = state.assetEntries.map { entry ->
                if (entry.asset.id == assetId) {
                    entry.copy(
                        contributions = cleanContrib
                    )
                } else entry
            }
            state.copy(assetEntries = updatedEntries)
        }
    }

    fun onWithdrawalsChange(assetId: Long, newWithdrawals: String) {
        val cleanWithdr = MathExpressionEvaluator.sanitizeMathInput(newWithdrawals)
        _uiState.update { state ->
            val updatedEntries = state.assetEntries.map { entry ->
                if (entry.asset.id == assetId) {
                    entry.copy(
                        withdrawals = cleanWithdr
                    )
                } else entry
            }
            state.copy(assetEntries = updatedEntries)
        }
    }

    fun transferAsset(
        fromAssetId: Long?,
        toAssetId: Long?,
        amount: Double,
        closeSource: Boolean,
        notes: String
    ) {
        val snapId = _uiState.value.selectedSnapshotId
        if (snapId.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val message = repository.transferOrReinvestAsset(
                snapshotId = snapId,
                fromAssetId = fromAssetId,
                toAssetId = toAssetId,
                amount = amount,
                closeSourceAsset = closeSource,
                notes = notes
            )
            val assets = repository.getAllAssetsList().filter { it.status == "ACTIVE" }
            val categories = repository.getAllCategoriesList()
            val snapshots = repository.getAllSnapshotsList()
            loadSnapshotValues(snapId, assets, categories, snapshots)
            _uiState.update {
                it.copy(
                    isSaving = false,
                    saveSuccessMessage = message
                )
            }
        }
    }

    fun copyPreviousMonthValues() {
        val prevSnapId = _uiState.value.previousSnapshotId ?: return
        viewModelScope.launch {
            val prevValues = repository.getValuesBySnapshotList(prevSnapId).associateBy { it.assetId }
            _uiState.update { state ->
                val updatedEntries = state.assetEntries.map { entry ->
                    val pVal = prevValues[entry.asset.id]?.value ?: entry.previousValue
                    val pInv = prevValues[entry.asset.id]?.investedAmount ?: entry.previousInvested
                    val newEnteredVal = if (pVal > 0) MathExpressionEvaluator.formatPlain(pVal) else entry.enteredValue
                    val newEnteredInv = if (pInv > 0) MathExpressionEvaluator.formatPlain(pInv) else entry.enteredInvested
                    entry.copy(
                        enteredValue = newEnteredVal,
                        enteredInvested = newEnteredInv,
                        isUpdated = (newEnteredVal.toDoubleOrNull() ?: 0.0) > 0
                    )
                }
                state.copy(assetEntries = updatedEntries)
            }
        }
    }

    fun applyMonthlySipsAndEmis() {
        val snapId = _uiState.value.selectedSnapshotId
        if (snapId.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val resultMessage = repository.applyMonthlySipsAndEmisForSnapshot(snapId)
            val assets = repository.getAllAssetsList().filter { it.status == "ACTIVE" }
            val categories = repository.getAllCategoriesList()
            val snapshots = repository.getAllSnapshotsList()
            loadSnapshotValues(snapId, assets, categories, snapshots)
            _uiState.update {
                it.copy(
                    isSaving = false,
                    saveSuccessMessage = resultMessage
                )
            }
        }
    }

    fun saveSnapshotValues() {
        val state = _uiState.value
        val snapId = state.selectedSnapshotId
        if (snapId.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }

            // Ensure snapshot entity exists while preserving user notes & stripping auto-copied notice
            val existingSnap = repository.getSnapshotById(snapId)
            val cleanedSnapNotes = sanitizeReviewedNotes(existingSnap?.notes ?: "")
            val parts = snapId.split("-")
            val y = parts.getOrNull(0)?.toIntOrNull() ?: 2026
            val m = parts.getOrNull(1)?.toIntOrNull() ?: 8
            repository.saveSnapshot(
                MonthlySnapshotEntity(
                    id = snapId,
                    year = existingSnap?.year ?: y,
                    month = existingSnap?.month ?: m,
                    notes = cleanedSnapNotes,
                    updatedAt = System.currentTimeMillis(),
                    isReviewed = ownerId == null || existingSnap?.isReviewed == true
                )
            )
            if (ownerId == null) repository.markSnapshotReviewed(snapId)

            val existingValsByAsset = repository.getValuesBySnapshotList(snapId).associateBy { it.assetId }
            val valuesToSave = state.assetEntries.mapNotNull { entry ->
                val amount = MathExpressionEvaluator.evaluate(entry.enteredValue)
                val isCash = entry.isCashAsset
                val enteredInv = MathExpressionEvaluator.evaluate(entry.enteredInvested)
                val invested = if (isCash) (amount ?: entry.previousValue) else (enteredInv ?: amount ?: 0.0)
                val preservedNotes = sanitizeReviewedNotes(
                    existingValsByAsset[entry.asset.id]?.notes?.ifBlank { entry.existingNotes } ?: entry.existingNotes
                )
                if (amount != null && amount >= 0) {
                    AssetMonthlyValueEntity(
                        assetId = entry.asset.id,
                        snapshotId = snapId,
                        value = amount,
                        investedAmount = invested,
                        contributions = MathExpressionEvaluator.evaluate(entry.contributions) ?: 0.0,
                        withdrawals = MathExpressionEvaluator.evaluate(entry.withdrawals) ?: 0.0,
                        statementXirr = entry.statementXirr, statementAsOf = entry.statementAsOf, notes = preservedNotes
                    )
                } else if (entry.previousValue > 0) {
                    // Field was left blank: carry forward previous known value so it never becomes zero
                    AssetMonthlyValueEntity(
                        assetId = entry.asset.id,
                        snapshotId = snapId,
                        value = entry.previousValue,
                        investedAmount = if (entry.previousInvested > 0) entry.previousInvested else entry.previousValue,
                        contributions = 0.0,
                        withdrawals = 0.0,
                        statementXirr = entry.statementXirr, statementAsOf = entry.statementAsOf, notes = preservedNotes
                    )
                } else null
            }

            repository.saveAssetValues(valuesToSave)

            val updatedEntries = state.assetEntries.map { entry ->
                val evalVal = MathExpressionEvaluator.evaluate(entry.enteredValue)
                val hasVal = (evalVal ?: entry.previousValue) > 0
                val formattedVal = if (evalVal != null && evalVal > 0) MathExpressionEvaluator.formatEvaluated(evalVal) else entry.enteredValue
                val evalInv = if (entry.isCashAsset) evalVal else MathExpressionEvaluator.evaluate(entry.enteredInvested)
                val formattedInv = if (evalInv != null && evalInv > 0) MathExpressionEvaluator.formatEvaluated(evalInv) else entry.enteredInvested
                entry.copy(
                    enteredValue = formattedVal,
                    enteredInvested = formattedInv,
                    isUpdated = hasVal
                )
            }

            _uiState.update {
                it.copy(
                    isSaving = false,
                    assetEntries = updatedEntries,
                    saveSuccessMessage = "Successfully updated snapshot for ${repository.formatSnapshotLabel(snapId)}"
                )
            }
        }
    }

    fun saveSingleAssetEntry(assetId: Long) {
        val state = _uiState.value
        val snapId = state.selectedSnapshotId
        if (snapId.isEmpty()) return

        val entry = state.assetEntries.firstOrNull { it.asset.id == assetId } ?: return
        val isCash = entry.isCashAsset
        val amount = MathExpressionEvaluator.evaluate(entry.enteredValue) ?: 0.0
        val invested = if (isCash) amount else (MathExpressionEvaluator.evaluate(entry.enteredInvested) ?: amount)
        val contrib = MathExpressionEvaluator.evaluate(entry.contributions) ?: 0.0
        val withdr = MathExpressionEvaluator.evaluate(entry.withdrawals) ?: 0.0

        viewModelScope.launch {
            // Ensure snapshot entity exists while preserving user notes
            val existingSnap = repository.getSnapshotById(snapId)
            val cleanedSnapNotes = sanitizeReviewedNotes(existingSnap?.notes ?: "")
            val parts = snapId.split("-")
            val y = parts.getOrNull(0)?.toIntOrNull() ?: 2026
            val m = parts.getOrNull(1)?.toIntOrNull() ?: 8
            repository.saveSnapshot(
                MonthlySnapshotEntity(
                    id = snapId,
                    year = existingSnap?.year ?: y,
                    month = existingSnap?.month ?: m,
                    notes = cleanedSnapNotes,
                    updatedAt = System.currentTimeMillis(),
                    isReviewed = true
                )
            )
            if (ownerId == null) repository.markSnapshotReviewed(snapId)

            val existingAssetVal = repository.getValuesBySnapshotList(snapId).firstOrNull { it.assetId == entry.asset.id }
            val preservedNotes = sanitizeReviewedNotes(
                existingAssetVal?.notes?.ifBlank { entry.existingNotes } ?: entry.existingNotes
            )
            val valueEntity = AssetMonthlyValueEntity(
                assetId = entry.asset.id,
                snapshotId = snapId,
                value = amount,
                investedAmount = invested,
                contributions = contrib,
                withdrawals = withdr,
                statementXirr = entry.statementXirr, statementAsOf = entry.statementAsOf, notes = preservedNotes
            )
            repository.saveAssetValue(valueEntity)

            // If invested amount changed, also sync asset initialInvestedAmount if needed
            if (invested > 0 && entry.asset.initialInvestedAmount <= 0) {
                repository.updateAsset(entry.asset.copy(initialInvestedAmount = invested))
            }

            _uiState.update { s ->
                val updated = s.assetEntries.map { 
                    if (it.asset.id == assetId) {
                        it.copy(
                            enteredValue = if (amount > 0) MathExpressionEvaluator.formatEvaluated(amount) else it.enteredValue,
                            enteredInvested = if (invested > 0) MathExpressionEvaluator.formatEvaluated(invested) else it.enteredInvested,
                            isUpdated = amount > 0
                        )
                    } else it 
                }
                s.copy(
                    assetEntries = updated,
                    saveSuccessMessage = "Saved ${entry.asset.name} (₹${Math.round(amount)})"
                )
            }
        }
    }

    fun importJsonSnapshot(jsonString: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val result = com.example.util.SnapshotImporter.importSnapshotJson(PortfolioRepository(db), jsonString, scopeOwner)
            val snapshots = repository.getAllSnapshotsList()
            val snapId = if (result.snapshotId.isNotEmpty()) result.snapshotId else _uiState.value.selectedSnapshotId
            _uiState.update {
                it.copy(
                    selectedSnapshotId = snapId,
                    saveSuccessMessage = result.message
                )
            }
            val assets = repository.getAllAssetsList().filter { it.status == "ACTIVE" }
            val categories = repository.getAllCategoriesList()
            loadSnapshotValues(snapId, assets, categories, snapshots)
        }
    }

    fun markSnapshotAsReviewed() {
        val snapId = _uiState.value.selectedSnapshotId
        if (snapId.isEmpty()) return
        viewModelScope.launch {
            if (ownerId == null) repository.markSnapshotReviewed(snapId)
            _uiState.update { it.copy(saveSuccessMessage = "Snapshot $snapId marked as reviewed") }
        }
    }

    fun clearSuccessMessage() {
        _uiState.update { it.copy(saveSuccessMessage = null) }
    }

    fun clearMonthlyEntry(assetId: Long) {
        val snapId = _uiState.value.selectedSnapshotId
        viewModelScope.launch {
            if (snapId.isNotEmpty()) {
                repository.deleteAssetMonthlyValue(assetId, snapId)
            }
            _uiState.update { state ->
                val updatedEntries = state.assetEntries.map { entry ->
                    if (entry.asset.id == assetId) {
                        entry.copy(
                            enteredValue = "",
                            enteredInvested = "",
                            isUpdated = false
                        )
                    } else entry
                }
                state.copy(
                    assetEntries = updatedEntries,
                    saveSuccessMessage = "Entry cleared for this month"
                )
            }
        }
    }

    fun deleteAsset(asset: AssetEntity) {
        viewModelScope.launch {
            val currentEdits = _uiState.value.assetEntries.associateBy { it.asset.id }
            repository.deleteAsset(asset)
            val assets = repository.getAllAssetsList().filter { it.status == "ACTIVE" }
            val categories = repository.getAllCategoriesList()
            val snapshots = repository.getAllSnapshotsList()
            loadSnapshotValues(
                _uiState.value.selectedSnapshotId,
                assets,
                categories,
                snapshots,
                preserveEdits = currentEdits.filterKeys { it != asset.id }
            )
            _uiState.update { it.copy(saveSuccessMessage = "Deleted ${asset.name}") }
        }
    }

    fun deleteSnapshot(snapshotId: String) {
        viewModelScope.launch {
            val snapshot = repository.getSnapshotById(snapshotId)
            if (snapshot != null) {
                repository.deleteSnapshot(snapshot)
            }
            val snapshots = repository.getAllSnapshotsList()
            val nextSnapId = snapshots.lastOrNull()?.id ?: run {
                val cal = Calendar.getInstance()
                String.format("%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
            }
            _uiState.update { it.copy(selectedSnapshotId = nextSnapId) }
            val assets = repository.getAllAssetsList().filter { it.status == "ACTIVE" }
            val categories = repository.getAllCategoriesList()
            loadSnapshotValues(nextSnapId, assets, categories, snapshots)
            _uiState.update { it.copy(saveSuccessMessage = "Deleted month snapshot $snapshotId") }
        }
    }

    fun saveOrUpdateAsset(
        asset: AssetEntity,
        currentValue: Double? = null,
        statementXirr: Double? = null,
        statementAsOf: String? = null
    ) {
        viewModelScope.launch {
            val snapId = _uiState.value.selectedSnapshotId
            val defaultDate = if (snapId.isNotBlank()) "$snapId-01" else SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
            val assetToSave = if (asset.investmentDate.isBlank() && asset.categoryId != "mutual_funds") asset.copy(investmentDate = defaultDate) else asset

            val assetId = if (assetToSave.id != 0L) {
                repository.updateAsset(assetToSave)
                assetToSave.id
            } else {
                repository.saveAsset(assetToSave)
            }

            if (currentValue != null && currentValue >= 0 && snapId.isNotEmpty()) {
                val existingVal = repository.getValuesBySnapshotList(snapId).firstOrNull { it.assetId == assetId }
                // Editing the opening purchase date must not roll back the cost after later SIPs.
                val original = uiState.value.assetEntries.find { it.asset.id == assetId }
                val inv = if (existingVal != null && assetToSave.categoryId == "mutual_funds" &&
                    (existingVal.investedAmount != original?.asset?.initialInvestedAmount ||
                        original?.history?.trades?.isNotEmpty() == true)) {
                    existingVal.investedAmount
                } else assetToSave.initialInvestedAmount.takeIf { it > 0 } ?: currentValue
                repository.saveAssetValue(
                    AssetMonthlyValueEntity(
                        assetId = assetId,
                        snapshotId = snapId,
                        value = currentValue,
                        investedAmount = inv,
                        contributions = existingVal?.contributions ?: 0.0,
                        withdrawals = existingVal?.withdrawals ?: 0.0,
                        statementXirr = statementXirr, statementAsOf = statementAsOf,
                        notes = existingVal?.notes ?: ""
                    )
                )
            }

            val currentEdits = _uiState.value.assetEntries.associateBy { it.asset.id }.filterKeys { it != assetId }
            val assets = repository.getAllAssetsList().filter { it.status == "ACTIVE" }
            val categories = repository.getAllCategoriesList()
            val snapshots = repository.getAllSnapshotsList()
            loadSnapshotValues(snapId, assets, categories, snapshots, preserveEdits = currentEdits)
            _uiState.update { it.copy(saveSuccessMessage = "Saved ${assetToSave.name}") }
        }
    }

    fun addNewAsset(name: String, categoryId: String, initialValue: String, initialInvested: String = "", notes: String) {
        viewModelScope.launch {
            val valAmount = MathExpressionEvaluator.evaluate(initialValue) ?: 0.0
            val invAmount = MathExpressionEvaluator.evaluate(initialInvested) ?: valAmount
            val snapId = _uiState.value.selectedSnapshotId
            val defaultDate = if (snapId.isNotBlank()) "$snapId-01" else SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

            val newAsset = AssetEntity(
                ownerId = ownerId ?: "self",
                categoryId = categoryId,
                name = name,
                notes = notes,
                status = "ACTIVE",
                initialInvestedAmount = invAmount,
                investmentDate = defaultDate
            )
            saveOrUpdateAsset(newAsset, valAmount)
        }
    }

    private fun sanitizeReviewedNotes(rawNotes: String): String {
        return rawNotes
            .replace(Regex("Auto-copied from \\d{4}-\\d{2}"), "")
            .trim()
    }
}
