package com.example.domain.finance

import com.example.data.local.entity.*
import java.time.YearMonth

data class Capital(val added: Double, val removed: Double, val estimated: Boolean = false) {
    val net get() = added - removed
}

// Use recorded flows first. Statement-only cost changes are an approximation of cash flows.
fun AssetMonthlyValueEntity.capital(previous: AssetMonthlyValueEntity?, principal: Double = 0.0): Capital {
    if (contributions > 0 || withdrawals > 0 || principal > 0)
        return Capital(contributions, maxOf(principal, withdrawals))
    val difference = if (previous == null) investedAmount.takeIf { it > 0 } ?: value
        else if (previous.investedAmount > 0 && investedAmount > 0) investedAmount - previous.investedAmount else 0.0
    return Capital(maxOf(0.0, difference), maxOf(0.0, -difference), difference != 0.0)
}

data class Performance(
    val asset: AssetEntity, val closing: Double, val opening: Double?, val capital: Capital,
    val gross: Double, val cost: Double, val stale: Boolean, val cash: Boolean,
    val carried: Boolean = stale,
    val statementXirr: Double? = null
) {
    val gain = if (opening == null || stale || cash) null else (closing - opening - capital.net + gross).paise()
    val percent = if (gain == null || opening == null || opening <= 0.0) null else gain / opening * 100
}

data class MonthlyReview(val month: YearMonth, val rows: List<Performance>, val receipts: List<IncomeReceipt>) {
    val assets = rows.sumOf { it.closing }
    val ranked = rows.filter { it.percent != null }.sortedByDescending { it.percent }
    val gain = ranked.sumOf { it.gain ?: 0.0 }
    val net = receipts.sumOf { it.gross - it.tds }
    val gross = receipts.sumOf { it.gross }
    val tds = receipts.sumOf { it.tds }
    val principal = receipts.sumOf { it.principal }
}

class ReviewLedger(
    val assets: List<AssetEntity>,
    values: List<AssetMonthlyValueEntity>,
    categories: List<CategoryEntity>,
    receipts: List<IncomeReceipt>
) {
    private val history = values.groupBy { it.assetId }.mapValues { (_, rows) -> rows.sortedBy { it.snapshotId } }
    private val groups = categories.associateBy { it.id }
    private val ids = assets.map { it.id }.toSet()
    val lastConfirmedMonth = values.asSequence()
        .filter { it.assetId in ids && !it.notes.startsWith("Auto-copied from ") }
        .maxOfOrNull { it.snapshotId }?.let { YearMonth.parse(it) }
    val credits = receipts.filter { it.assetId in ids }

    fun month(period: YearMonth): MonthlyReview {
        val key = period.toString()
        val received = credits.filter { it.receivedDate.startsWith(key) }
        val byAsset = received.groupBy { it.assetId }
        val rows = assets.mapNotNull { asset ->
            val records = history[asset.id].orEmpty()
            val value = records.lastOrNull { it.snapshotId <= key } ?: return@mapNotNull null
            if (asset.status != "ACTIVE" && (value.value == 0.0 || value.snapshotId != key)) return@mapNotNull null
            val previous = records.lastOrNull { it.snapshotId == period.minusMonths(1).toString() }
            val payouts = byAsset[asset.id].orEmpty()
            val flow = value.capital(previous, payouts.sumOf { it.principal })
            val cash = groups[asset.categoryId]?.countsForReturns() == false || asset.categoryId == "money_lent"
            val carried = value.snapshotId != key || value.notes.startsWith("Auto-copied from ")
            val stale = carried ||
                previous?.notes?.startsWith("Auto-copied from ") == true
            val closing = if (asset.categoryId == "money_lent") value.investedAmount else value.value
            Performance(asset, closing, previous?.value, flow, payouts.sumOf { it.gross }, value.costFor(asset), stale, cash, carried,
                value.statementXirr.takeUnless { carried })
        }
        return MonthlyReview(period, rows, received)
    }
}

/** Planned movements are context for a review, never proof of a deposit, payout or gain. */
data class ReviewCashFlow(
    val salary: Double, val other: Double, val benefits: Double,
    val sips: Double, val otherSavings: Double, val plannedInterest: Double,
    val plannedPrincipal: Double
)

fun reviewCashFlow(
    period: YearMonth, owner: String?, assets: List<AssetEntity>,
    rules: List<RecurringCashFlowEntity>, slips: List<SalarySlip>
): ReviewCashFlow {
    val month = period.toString()
    val active = assets.filter { it.status == "ACTIVE" && (owner == null || it.ownerId == owner) }.map { it.id }.toSet()
    val scoped = rules.filter { rule ->
        rule.assetId?.let { it in active } ?: (owner == null || rule.ownerId == owner)
    }
    val pay = slips.filter { owner == null || it.ownerId == owner }
    val salary = recurringIncome(month, scoped, pay, includeOther = false)
    fun due(type: String) = scoped.filter { it.type == type && !it.notes.startsWith("Auto-synced") }
        .sumOf { it.amountDue(month) }
    return ReviewCashFlow(salary, recurringIncome(month, scoped, pay) - salary, due("MEAL_COUPON"),
        due("SIP"), scoped.filter { it.type in investmentTypes && it.type != "SIP" }.sumOf { it.amountDue(month) },
        due("INTEREST_PAYOUT"), due("PRINCIPAL_PAYOUT"))
}
