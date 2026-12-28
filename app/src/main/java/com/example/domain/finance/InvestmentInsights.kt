package com.example.domain.finance

import com.example.data.local.entity.AssetEntity

/** The denominator, amount and ranking always refer to the same comparison. */
data class InvestmentChange(
    val asset: AssetEntity,
    val basis: Double,
    val change: Double,
    val netDeposits: Double,
    val distributions: Double,
    val estimated: Boolean
) {
    val percent = 100.0 * change / basis
}

data class InvestmentInsights(val investments: List<Performance>) {
    val monthly = investments.mapNotNull { row ->
        val opening = row.opening ?: return@mapNotNull null
        if (opening <= 0 || row.gain == null || row.stale) return@mapNotNull null
        InvestmentChange(row.asset, opening, row.gain, row.capital.net, row.gross, row.capital.estimated)
    }.sortedByDescending { it.percent }
    val sinceCost = investments.filter { it.cost > 0 && !it.carried }.map {
        InvestmentChange(it.asset, it.cost, (it.closing - it.cost).paise(), 0.0, 0.0, false)
    }.sortedByDescending { it.percent }
    val confirmedValue = investments.filterNot { it.carried }.sumOf { it.closing }
    val totalCost = sinceCost.sumOf { it.basis }
    val unrealised = sinceCost.sumOf { it.change }.paise()
    val returnOnCost = if (totalCost > 0) unrealised / totalCost * 100 else null
    val carried = investments.count { it.carried }
    val missingDates = investments.count { it.asset.investmentDate.isBlank() }
    val incompleteBonds = investments.count {
        it.asset.categoryId == "bonds" && (it.asset.interestRate <= 0 || it.asset.payoutFrequency == "NONE")
    }
}

fun MonthlyReview.investments(ids: Set<Long>? = null) =
    InvestmentInsights(rows.filter { !it.cash && (ids == null || it.asset.id in ids) })
