package com.example.domain.finance

import com.example.data.local.entity.*
import java.time.YearMonth

data class CategoryPerformance(
    val name: String, val cost: Double, val value: Double, val monthly: Double?,
    val annual: Double?, val deposits: Double, val withdrawals: Double, val income: Double,
    val gain: Double?, val holdings: List<CategoryPerformance> = emptyList()
)

/** Link only consecutive, reviewed monthly returns. A carried price is not a flat return. */
fun categoryPerformance(period: YearMonth, categories: List<CategoryEntity>, assets: List<AssetEntity>,
                        history: Map<String, List<AssetMonthlyValueEntity>>, receipts: List<IncomeReceipt>): List<CategoryPerformance> {
    val byMonth = history.mapValues { (_, rows) -> rows.associateBy { it.assetId } }
    val payments = receipts.groupBy { it.receivedDate.take(7) }
    val latest = byMonth[period.toString()].orEmpty()
    fun stats(name: String, ids: Set<Long>): CategoryPerformance {
        val closing = latest.filterKeys { it in ids }.values
        var deposits = 0.0
        var withdrawals = 0.0
        var income = 0.0
        var gain: Double? = null
        val returns = (0L..11L).map { back ->
            val month = period.minusMonths(back)
            val before = byMonth[month.minusMonths(1).toString()] ?: return@map null
            val now = byMonth[month.toString()] ?: return@map null
            val paid = payments[month.toString()].orEmpty().filter { it.assetId in ids }
            val start = before.filterKeys { it in ids }.values
            val end = now.filterKeys { it in ids }.values
            if ((start + end).any { it.notes.startsWith("Auto-copied from ") } ||
                start.any { it.value > 0 && it.assetId !in now }) return@map null
            val flows = end.map { row ->
                row.capital(before[row.assetId], paid.filter { it.assetId == row.assetId }.sumOf { it.principal })
            }
            val opening = start.sumOf { it.value }
            val profit = end.sumOf { it.value } - opening - flows.sumOf { it.net } + paid.sumOf { it.gross }
            if (back == 0L) {
                deposits = flows.sumOf { it.added }
                withdrawals = flows.sumOf { it.removed }
                income = paid.sumOf { it.gross }
                if (opening > 0) gain = profit
            }
            if (opening > 0) profit / opening else null
        }
        val annual = if (returns.any { it == null }) null else
            (returns.filterNotNull().fold(1.0) { total, r -> total * (1 + r) } - 1) * 100
        return CategoryPerformance(name, closing.sumOf { it.investedAmount }, closing.sumOf { it.value },
            returns.first()?.times(100), annual, deposits, withdrawals, income, gain)
    }
    return categories.filter { it.countsForReturns() || it.id == "real_estate" }.mapNotNull { c ->
        val members = assets.filter { it.categoryId == c.id && it.id in latest }
        if (members.isEmpty()) return@mapNotNull null
        stats(c.name, members.map { it.id }.toSet()).copy(
            holdings = members.map { stats(it.name, setOf(it.id)) }.sortedByDescending { it.value })
    }.sortedByDescending { it.value }
}
