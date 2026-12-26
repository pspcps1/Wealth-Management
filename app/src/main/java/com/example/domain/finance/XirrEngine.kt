package com.example.domain.finance

import com.example.data.local.entity.AssetEntity
import com.example.data.local.entity.AssetMonthlyValueEntity
import com.example.data.local.entity.MonthlySnapshotEntity
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.YearMonth
import com.example.data.local.entity.IncomeReceipt
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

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
        receipts: List<IncomeReceipt> = emptyList()
    ): AssetXirrSummary {
        val sortedSnapshots = snapshots.filter { asOfSnapshotId == null || it.id <= asOfSnapshotId }.sortedWith(compareBy({ it.year }, { it.month }))
        val valuesBySnapshot = historicalValues.associateBy { it.snapshotId }

        val currentEvalDate = (asOfSnapshotId ?: sortedSnapshots.lastOrNull()?.id)?.let {
            minOf(YearMonth.parse(it).atEndOfMonth(), LocalDate.now()).toString()
        } ?: LocalDate.now().toString()

        // The statement date is a valuation date, not a purchase date.
        if (asset.investmentDate.isBlank()) {
            val cost = historicalValues.filter { it.snapshotId <= currentEvalDate.take(7) }
                .maxByOrNull { it.snapshotId }?.investedAmount ?: asset.initialInvestedAmount
            return AssetXirrSummary(null, false, totalInvested = cost, currentValue = currentValue,
                absoluteGain = currentValue - cost, message = "Add the purchase date to calculate XIRR.")
        }
        // Determine effective start date
        val firstSnapshotWithValue = sortedSnapshots.firstOrNull { snap ->
            val v = valuesBySnapshot[snap.id]
            v != null && (v.value > 0 || v.investedAmount > 0)
        }

        val effectiveStartDate = when {
            asset.investmentDate.isNotBlank() -> asset.investmentDate
            firstSnapshotWithValue != null -> "${firstSnapshotWithValue.id}-01"
            else -> SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(asset.createdAt))
        }

        val firstRecordedVal = firstSnapshotWithValue?.let { valuesBySnapshot[it.id] }
        val initialInvested = when {
            asset.initialInvestedAmount > 0 -> asset.initialInvestedAmount
            firstRecordedVal != null && firstRecordedVal.investedAmount > 0 -> firstRecordedVal.investedAmount
            firstRecordedVal != null && firstRecordedVal.value > 0 -> firstRecordedVal.value
            else -> 0.0
        }

        val cashFlows = mutableListOf<CashFlowItem>()

        // 1. Initial Outflow
        if (initialInvested > 0) {
            cashFlows.add(CashFlowItem(date = effectiveStartDate, amount = -initialInvested))
        }

        // 2. Subsequent monthly flows
        var previousInvested = initialInvested
        val income = receipts.filter { it.assetId == asset.id && it.receivedDate in effectiveStartDate..currentEvalDate }
        sortedSnapshots.forEach { snap ->
            val v = valuesBySnapshot[snap.id] ?: return@forEach
            if (snap.id < effectiveStartDate.take(7)) return@forEach
            val date = maxOf(effectiveStartDate, minOf("${snap.id}-05", currentEvalDate))
            val paid = income.filter { it.receivedDate.startsWith(snap.id) }.sumOf { it.principal }
            val alreadyInOpening = snap.id == effectiveStartDate.take(7) &&
                v.investedAmount == initialInvested && v.contributions == initialInvested
            if (v.contributions > 0 && !alreadyInOpening) cashFlows += CashFlowItem(date, -v.contributions)
            if (v.withdrawals > paid) cashFlows += CashFlowItem(date, v.withdrawals - paid)
            if (v.contributions == 0.0 && v.withdrawals == 0.0 && paid == 0.0 && v.investedAmount > 0) {
                val delta = v.investedAmount - previousInvested
                if (kotlin.math.abs(delta) >= .005) cashFlows += CashFlowItem(date, -delta)
            }
            if (v.investedAmount > 0) previousInvested = v.investedAmount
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
