package com.example.domain.model

import java.util.Locale

/** One set of chart inputs for the screen and the exported report. */
internal class ReportVisuals(pack: ComprehensiveAnalyticsPack) {
    private val palette = listOf("#087F75", "#4563BD", "#D38022", "#9954BA", "#64748B")
    private val holdings = pack.portfolioReport.allHoldingsPerformance
    private val categories = holdings.groupBy { if (pack.investmentCategory == null) it.categoryName else it.asset.name }
        .map { (label, items) -> label to items.sumOf { it.currentValue } }
        .filter { it.second > 0 }.sortedByDescending { it.second }

    val allocation = run {
        val total = categories.sumOf { it.second }
        val groups = if (categories.size <= palette.size) categories else {
            val rest = categories.drop(palette.lastIndex)
            categories.take(palette.lastIndex) + ("Other (${rest.size})" to rest.sumOf { it.second })
        }
        groups.mapIndexed { index, (label, amount) ->
            AllocationDimensionSlice(label, amount, amount / total * 100, palette[index])
        }
    }

    val history = pack.investmentHistory.takeLast(6)
    val peak = history.maxOfOrNull { maxOf(it.portfolioValue, it.investedValue) } ?: 0.0

    // Rank rupee impact separately for gains and losses so one side cannot crowd the other out.
    val drivers = holdings.filter { it.unrealizedGain > 0 }.sortedByDescending { it.unrealizedGain }.take(3) +
        holdings.filter { it.unrealizedGain < 0 }.sortedBy { it.unrealizedGain }.take(3)
    val maxImpact = drivers.maxOfOrNull { kotlin.math.abs(it.unrealizedGain) } ?: 0.0

    data class CashBar(val label: String, val amount: Double?, val color: String, val missing: String = "")
    val cash = with(pack.cashFlowReport) {
        listOf(
            CashBar("Take-home pay", salaryRecorded, "#4563BD", "No net pay saved"),
            CashBar("Income after TDS", (grossReceipts - withholding).takeIf { receiptCount > 0 },
                "#087F75", "No receipts"),
            CashBar("Investment deposits", actualInvestments, "#9954BA"),
            CashBar("Recorded expenses", recordedExpenses, "#D38022")
        ).let { if (pack.investmentCategory == null) it else it.slice(1..2) }
    }
    val maxCash = cash.maxOf { it.amount ?: 0.0 }
}

internal fun AllocationDimensionSlice.shareLabel() = String.format(Locale.US, "%.1f%%", percentage)
internal fun HistoricalDataPoint.shortMonth() = label.substringBefore(' ').take(3) + " ’" + year.toString().takeLast(2)
internal fun Double.fractionOf(peak: Double): Float =
    if (peak > 0) (this / peak).coerceIn(0.0, 1.0).toFloat() else 0f
