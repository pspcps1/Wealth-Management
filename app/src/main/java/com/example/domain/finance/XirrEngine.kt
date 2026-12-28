package com.example.domain.finance

import com.example.data.local.entity.AssetEntity
import com.example.data.local.entity.AssetMonthlyValueEntity
import com.example.data.local.entity.MonthlySnapshotEntity
import java.time.LocalDate
import java.time.YearMonth
import com.example.data.local.entity.IncomeReceipt
import java.time.temporal.ChronoUnit

object XirrEngine {

    /**
     * Builds the complete list of cash flows for an asset and calculates its XIRR summary.
     */
    fun calculateAssetXirr(
        asset: AssetEntity,
        historicalValues: List<AssetMonthlyValueEntity>,
        snapshots: List<MonthlySnapshotEntity>,
        currentValue: Double,
        asOfSnapshotId: String? = null,
        receipts: List<IncomeReceipt> = emptyList(),
        trades: List<com.example.data.local.entity.InvestmentTrade> = emptyList()
    ): AssetXirrSummary {
        val sortedSnapshots = snapshots.filter { asOfSnapshotId == null || it.id <= asOfSnapshotId }.sortedWith(compareBy({ it.year }, { it.month }))


        val currentEvalDate = (asOfSnapshotId ?: sortedSnapshots.lastOrNull()?.id)?.let {
            minOf(YearMonth.parse(it).atEndOfMonth(), LocalDate.now()).toString()
        } ?: LocalDate.now().toString()

        val entries = trades.filter { it.assetId == asset.id && it.date <= currentEvalDate }.sortedBy { it.date }
        val rows = historicalValues.filter { it.snapshotId <= currentEvalDate.take(7) }.sortedBy { it.snapshotId }
        val cost = rows.lastOrNull()?.investedAmount ?: asset.initialInvestedAmount
        val income = receipts.filter { it.assetId == asset.id && it.receivedDate <= currentEvalDate &&
            it.receivedDate >= asset.investmentDate }
        // Cost is the remaining basis. Include received interest/dividends, never returned principal.
        fun incomplete(reason: String) = AssetXirrSummary(null, false, totalInvested = cost,
            currentValue = currentValue, absoluteGain = currentValue - cost + income.sumOf { it.gross }, message = reason)
        val first = rows.firstOrNull()
        val effectiveStartDate = asset.investmentDate.ifBlank { entries.firstOrNull()?.date.orEmpty() }
        if (runCatching { LocalDate.parse(effectiveStartDate) }.isFailure || effectiveStartDate > currentEvalDate)
            return incomplete("Add the purchase date to calculate XIRR.")
        val cashFlows = mutableListOf<CashFlowItem>()
        val opening = asset.initialInvestedAmount.takeIf { it > 0 }
            ?: ((first?.investedAmount ?: 0.0) - (first?.contributions ?: 0.0)).coerceAtLeast(0.0)
        val boughtAtStart = entries.any { it.date == effectiveStartDate && it.amount > 0 } &&
            first?.snapshotId == effectiveStartDate.take(7) && first.investedAmount <= first.contributions
        if (opening > 0 && !boughtAtStart) {
            if (asset.investmentDate.isBlank()) return incomplete("Add the opening purchase date.")
            cashFlows += CashFlowItem(effectiveStartDate, -opening)
        }
        val grouped = entries.groupBy { it.date.take(7) }
        if (grouped.keys.any { key -> rows.none { it.snapshotId == key } })
            return incomplete("Add a closing statement for each month with dated trades.")
        var previous = opening
        for (row in rows) {
            val month = row.snapshotId
            val principal = income.filter { it.receivedDate.startsWith(month) }.sumOf { it.principal }
            val dated = grouped[month].orEmpty()
            if (dated.isNotEmpty()) {
                if (kotlin.math.abs(dated.sumOf { it.amount.coerceAtLeast(0.0) } - row.contributions) > .005 ||
                    kotlin.math.abs(dated.sumOf { (-it.amount).coerceAtLeast(0.0) } - row.withdrawals) > .005)
                    return incomplete("Reconcile dated trades for $month.")
                var paid = principal
                for (trade in dated) {
                    if (trade.date < effectiveStartDate) return incomplete("Check purchase date against trades.")
                    val covered = minOf(paid, (-trade.amount).coerceAtLeast(0.0))
                    paid -= covered
                    if (trade.amount + covered != 0.0) cashFlows += CashFlowItem(trade.date, -trade.amount - covered)
                }
            } else {
                val openingRecorded = month == effectiveStartDate.take(7) && row.contributions == opening && row.investedAmount == opening
                val added = if (openingRecorded) 0.0 else row.contributions
                val removed = (row.withdrawals - principal).coerceAtLeast(0.0)
                if (added != 0.0 || removed != 0.0 || (principal == 0.0 && row.investedAmount > 0 &&
                        kotlin.math.abs(row.investedAmount - previous) > .005))
                    return incomplete("Enter transaction dates for $month to calculate XIRR.")
            }
            previous = row.investedAmount
        }
        income.forEach { cashFlows += CashFlowItem(it.receivedDate, it.gross + it.principal) }
        cashFlows.sortBy { it.date }
        val distributions = cashFlows.filter { it.amount > 0 }.sumOf { it.amount }

        // 3. Terminal Inflow (Current Market Value)
        if (currentValue > 0) {
            cashFlows.add(CashFlowItem(date = currentEvalDate, amount = currentValue))
        }

        // Calculate holding period
        val days = try {
            val start = LocalDate.parse(effectiveStartDate.take(10))
            val end = LocalDate.parse(currentEvalDate.take(10))
            ChronoUnit.DAYS.between(start, end).coerceAtLeast(0)
        } catch (e: Exception) {
            0L
        }

        val totalOutflows = cashFlows.filter { it.amount < 0 }.sumOf { -it.amount }
        val absoluteGain = currentValue + distributions - totalOutflows
        val returnPercentage = if (totalOutflows > 0) (absoluteGain / totalOutflows) * 100.0 else null

        val xirrResult = FinanceCalculators.calculateXirr(cashFlows)

        return AssetXirrSummary(
            xirrPercentage = if (xirrResult.isValid) xirrResult.annualRatePercentage else null,
            isValid = xirrResult.isValid,
            holdingPeriodDays = days,
            holdingPeriodFormatted = FinanceCalculators.formatHoldingPeriod(days),
            totalInvested = totalOutflows,
            currentValue = currentValue,
            absoluteGain = absoluteGain,
            returnPercentage = returnPercentage,
            cashFlows = cashFlows,
            message = xirrResult.message
        )
    }

    /**
     * Calculates combined XIRR for a group of assets (e.g. Category or Entire Portfolio).
     */
    fun calculateAggregatedXirr(
        assetXirrSummaries: List<AssetXirrSummary>,
        asOfDate: String
    ): Double? {
        if (assetXirrSummaries.any { it.cashFlows.isEmpty() }) return null
        val combinedFlows = mutableListOf<CashFlowItem>()
        assetXirrSummaries.forEach { summary ->
            // Take all outflows and intermediate flows (everything except terminal value)
            val nonTerminal = if (summary.currentValue > 0) summary.cashFlows.dropLast(1) else summary.cashFlows
            combinedFlows.addAll(nonTerminal)
        }
        val totalCurrentVal = assetXirrSummaries.sumOf { it.currentValue }
        if (totalCurrentVal > 0) {
            combinedFlows.add(CashFlowItem(date = asOfDate, amount = totalCurrentVal))
        }

        if (combinedFlows.size < 2) return null
        val res = FinanceCalculators.calculateXirr(combinedFlows)
        return if (res.isValid) res.annualRatePercentage else null
    }
}
