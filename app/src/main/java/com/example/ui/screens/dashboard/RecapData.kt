package com.example.ui.screens.dashboard

import com.example.data.local.entity.*
import com.example.domain.finance.*
import com.example.ui.components.CurrencyFormatter
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class RecapArt { COVER, TREND, MIX, COST, FLOW, RANK, INCOME, PLAN }

internal data class RecapPage(
    val art: RecapArt, val heading: String, val figure: String, val caption: String,
    val details: List<Pair<String, String>>, val note: String,
    val series: List<Double> = emptyList()
)

internal data class MoneyRecap(val period: YearMonth, val pages: List<RecapPage>)

internal fun YearMonth.recapLabel() = format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))

// These strings belong only inside the explicitly opened story. Never persist them in preferences.
private fun rupees(amount: Double, signed: Boolean = false) =
    CurrencyFormatter.formatInr(amount, signed, ignorePrivacy = true)
private fun percent(rate: Double) = String.format(Locale.ENGLISH, "%.2f%%", rate)

internal fun buildRecap(
    period: YearMonth, owner: String?, ledger: ReviewLedger, categories: List<CategoryEntity>,
    rules: List<RecurringCashFlowEntity>
): MoneyRecap? {
    val now = ledger.month(period)
    val confirmed = now.rows.filterNot { it.carried }
    if (confirmed.isEmpty()) return null
    val previous = ledger.month(period.minusMonths(1))
    val history = (5L downTo 0L).map { ledger.month(period.minusMonths(it)) }
        .takeLastWhile { it.rows.isNotEmpty() && it.rows.none { row -> row.carried } }
    val names = categories.associate { it.id to it.name }
    val groups = now.rows.groupBy { it.asset.categoryId }.map { (id, rows) ->
        (names[id] ?: id.replace('_', ' ')) to rows.sumOf { it.closing }
    }.filter { it.second > 0 }.sortedByDescending { it.second }
    val change = if (history.size >= 2) now.assets - previous.assets else null
    val investments = now.investments()
    val covered = investments.sinceCost
    val comparisons = investments.monthly
    val estimated = comparisons.any { it.estimated }
    val ranked = comparisons.ifEmpty { covered }
    val net = comparisons.sumOf { it.netDeposits }
    val next = period.plusMonths(1)
    val plan = reviewCashFlow(next, owner, ledger.assets, rules, emptyList())
    val planned = plan.sips + plan.otherSavings
    val pages = buildList {
        add(RecapPage(RecapArt.COVER, "Your money recap", rupees(now.assets), "Total assets",
            listOf("Confirmed balances" to "${confirmed.size} / ${now.rows.size}",
                "Asset categories" to groups.size.toString()),
            if (confirmed.size == now.rows.size) "Includes cash and other assets, before debt."
            else "Includes ${now.rows.size - confirmed.size} carried balances. Check them in Entry."))
        add(RecapPage(RecapArt.TREND, if (change == null) "Your latest close" else "What changed",
            change?.let { rupees(it, true) } ?: rupees(now.assets),
            if (change == null) "Assets this month" else "Change in total assets",
            buildList {
                if (change != null) add(previous.month.recapLabel() to rupees(previous.assets))
                add(period.recapLabel() to rupees(now.assets))
            }, if (change == null) "Two consecutive confirmed months are needed for a comparison."
            else "Includes deposits and withdrawals. The line tracks ${history.size} monthly balances.",
            history.map { it.assets }))
        val top = groups.firstOrNull()
        add(RecapPage(RecapArt.MIX, "Where it sits",
            if (top != null && now.assets > 0) percent(100 * top.second / now.assets) else "No balance",
            top?.first ?: "No positive balances", groups.take(3).map { it.first to rupees(it.second) },
            "Share of total assets. The ring groups categories outside the top three.",
            groups.take(3).map { it.second } + groups.drop(3).sumOf { it.second }))
        add(RecapPage(RecapArt.COST, "Since you invested",
            if (covered.isEmpty()) "No cost data" else rupees(investments.unrealised, true),
            "Unrealised gain or loss", if (covered.isEmpty()) emptyList() else listOf(
                "Remaining cost" to rupees(investments.totalCost),
                "Current value" to rupees(covered.sumOf { it.basis + it.change }),
                "Return on cost" to percent(requireNotNull(investments.returnOnCost))),
            "Confirmed investments with a cost basis. Excludes cash, payouts and carried balances.",
            if (covered.isEmpty()) emptyList() else listOf(investments.totalCost, covered.sumOf { it.basis + it.change })))
        add(RecapPage(RecapArt.FLOW, "After deposits",
            if (comparisons.isEmpty()) "No comparison" else rupees(now.gain, true),
            if (estimated) "Estimated monthly gain or loss" else "Monthly investment gain or loss",
            if (comparisons.isEmpty()) emptyList() else listOf(
                "Net deposits" to rupees(net, true),
                "Gross payouts" to rupees(comparisons.sumOf { it.distributions }),
                "Comparable holdings" to "${comparisons.size} / ${investments.investments.size}"),
            when {
                comparisons.isEmpty() -> "Add the prior month’s closing balances to see performance after cash flows."
                estimated -> "Some cash flows use changes in cost. Check transactions, especially redemptions."
                else -> "Closing value less opening value and net deposits, plus gross payouts."
            }, if (comparisons.isEmpty()) emptyList() else listOf(net, now.gain)))
        val best = ranked.firstOrNull()
        add(RecapPage(RecapArt.RANK, "Return leaders",
            best?.let { percent(it.percent) } ?: "No ranking", best?.asset?.name ?: "No eligible investments",
            buildList {
                best?.let { add("Highest · ${it.asset.name}" to rupees(it.change, true)) }
                if (ranked.size > 1) add("Lowest · ${ranked.last().asset.name}" to percent(ranked.last().percent))
            }, when {
                ranked.isEmpty() -> "Add investment costs to compare holdings."
                comparisons.isEmpty() -> "Ranked by cumulative return since cost. Monthly comparisons need another statement."
                estimated -> "Ranked by monthly percentage change after estimated flows."
                else -> "Ranked by monthly percentage change after flows."
            }, ranked.map { it.percent }))
        add(RecapPage(RecapArt.INCOME, "Passive income",
            if (now.receipts.isEmpty()) "No receipts" else rupees(now.net), "Confirmed income after TDS",
            if (now.receipts.isEmpty()) emptyList() else listOf("Gross income" to rupees(now.gross),
                "TDS withheld" to rupees(now.tds), "Principal returned" to rupees(now.principal)),
            if (now.receipts.isEmpty()) "Confirm credits in Review → Income. A scheduled coupon alone cannot confirm a payment."
            else "Only recorded payouts count. Returned principal and salary are excluded.",
            listOf(now.net.coerceAtLeast(0.0), now.tds)))
        add(RecapPage(RecapArt.PLAN, "Up next",
            if (planned > 0) rupees(planned) else "No schedule", "Planned for ${next.recapLabel()}",
            if (planned > 0) listOf("SIPs" to rupees(plan.sips), "Other savings" to rupees(plan.otherSavings)) else emptyList(),
            if (planned > 0) "Scheduled savings due this month. Check your account before treating them as invested."
            else "Add a recurring SIP or savings rule to see next month’s contribution plan.",
            listOf(plan.sips, plan.otherSavings)))
    }
    return MoneyRecap(period, pages)
}
