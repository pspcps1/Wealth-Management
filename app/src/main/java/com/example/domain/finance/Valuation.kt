package com.example.domain.finance

import com.example.data.local.entity.AssetEntity
import com.example.data.local.entity.AssetMonthlyValueEntity
import com.example.data.local.entity.CategoryEntity
import com.example.domain.engine.UnifiedFinancialEngine
import com.example.domain.model.AssetClassification

fun CategoryEntity.countsForReturns(): Boolean =
    groupType in setOf("INVESTMENT", "RETIREMENT") &&
        UnifiedFinancialEngine.classifyCategory(this) !in setOf(
            AssetClassification.LIQUID_CASH, AssetClassification.RECEIVABLE_PRINCIPAL,
            AssetClassification.ILLIQUID_PROPERTY
        )

fun AssetMonthlyValueEntity.costFor(asset: AssetEntity): Double = when {
    investedAmount > 0 -> investedAmount
    value <= 0 || asset.categoryId == "money_lent" -> 0.0
    asset.initialInvestedAmount > 0 -> asset.initialInvestedAmount
    else -> value
}

/**
 * A missing row can use a prior closing balance. An explicit zero is a recorded balance.
 * Never replay deposits/withdrawals or write these derived rows to the underlying ledger.
 */
fun valuationHistory(
    assets: List<AssetEntity>,
    records: List<AssetMonthlyValueEntity>,
    months: Collection<String>
): Map<String, List<AssetMonthlyValueEntity>> {
    val byId = assets.associateBy { it.id }
    val saved = records.groupBy { it.snapshotId }
    val latest = mutableMapOf<Long, AssetMonthlyValueEntity>()
    return (months + saved.keys).distinct().sorted().associateWith { month ->
        saved[month].orEmpty().forEach { latest[it.assetId] = it }
        latest.values.mapNotNull { original ->
            val asset = byId[original.assetId] ?: return@mapNotNull null
            if (asset.status != "ACTIVE" && (original.value == 0.0 || original.snapshotId != month))
                return@mapNotNull null
            val row = original.copy(investedAmount = original.costFor(asset))
            if (row.snapshotId == month) row else row.copy(
                snapshotId = month, contributions = 0.0, withdrawals = 0.0,
                notes = "Auto-copied from ${row.snapshotId}"
            )
        }
    }
}
