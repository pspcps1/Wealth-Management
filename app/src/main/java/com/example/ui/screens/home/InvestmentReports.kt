package com.example.ui.screens.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.*
import com.example.domain.finance.*
import com.example.ui.components.CurrencyFormatter.formatGrowthPercentage
import com.example.ui.components.DateFieldWithPicker
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

internal fun LazyListScope.returnsReport(review: ReviewState, family: Household, vm: WealthViewModel) {
    val now = review.current
    item {
        Panel("Investment returns") {
            Metric("Comparable holdings", now.ranked.size.toString())
            Metric("Net capital added", money(now.ranked.sumOf { it.capital.net }, true))
            Metric("Gross income", precise(now.ranked.sumOf { it.gross }))
            Metric("Gain after flows", if (now.ranked.isEmpty()) "—" else money(now.gain, true))
            Hint("Ranked by gain as a percentage of opening value. Gain is the change in value less contributions, plus withdrawals and gross payouts. Cash and unreviewed months are excluded.")
            Hint("If you only import balances, changes in invested cost estimate flows. Enter actual redemptions in Entry for greater accuracy.")
        }
    }
    val rows = now.ranked + now.rows.filter { it.percent == null }
    items(rows, key = { it.asset.id }) { row ->
        var expanded by remember { mutableStateOf(false) }
        val asset = row.asset
        val owner = family.people.find { it.id == asset.ownerId }
        Panel(asset.name) {
            val status = when {
                row.cash -> "Balance only"
                row.stale -> "Review balances"
                row.opening == null || row.opening == 0.0 -> "No opening value"
                else -> formatGrowthPercentage(row.percent)
            }
            Metric("${owner?.name ?: "Me"} · ${money(row.closing)}", status,
                if (row.percent == null) muted else if (row.percent < 0) coral else green)
            if (row.percent != null) Metric("Monthly gain", money(row.gain!!, true))
            if (expanded) {
                Metric("Opening value", row.opening?.let { money(it) } ?: "—")
                Metric("Invested cost", money(row.cost))
                if (!row.stale) {
                    Metric(if (row.capital.estimated) "Estimated flow" else "Net flow", money(row.capital.net, true))
                    Metric("Gross income", precise(row.gross))
                }
                HorizontalDivider()
                Hint("MONTH-END VALUE  /  RETURN")
                review.history.forEach { m ->
                    m.rows.firstOrNull { it.asset.id == asset.id }?.let {
                        Metric(m.month.label(), "${money(it.closing)}  ·  ${it.percent?.let(::formatGrowthPercentage) ?: "—"}")
                    }
                }
                if (family.people.size > 1) {
                    val linked = family.rules.any { it.assetId == asset.id && it.notes.startsWith("Payroll/") && it.endMonth == null }
                    if (linked) Hint("Disable automatic credits before moving this account.")
                    else Choice("Move entire history to", owner?.name ?: "Me", family.people.map { it.name }) {
                        vm.assign(asset, family.people[it])
                    }
                }
            }
            TextButton({ expanded = !expanded }) { Text(if (expanded) "Close details" else "History & ownership", color = green) }
        }
    }
}

internal fun LazyListScope.incomeReport(review: ReviewState, family: Household, vm: WealthViewModel) {
    val now = review.current
    val due = review.schedule.filter { YearMonth.from(it.date) == now.month }
    val receipts = review.ledger.credits.associateBy { it.id }
    val assets = review.ledger.assets
    fun AssetEntity.label() = "$name · ${family.people.find { it.id == ownerId }?.name ?: "Me"}"
    item {
        var adding by remember { mutableStateOf(false) }
        Panel("Passive income received") {
            Metric("Gross", precise(now.gross))
            Metric("TDS withheld", precise(now.tds))
            Metric("Net income", precise(now.net), green)
            Metric("Principal returned", precise(now.principal))
            HorizontalDivider(color = edge)
            Metric("Scheduled net income", precise(due.sumOf { it.net }))
            Hint("Only confirmed credits count as received. Principal is separate. Record changes to your bank and investment balances in Entry.")
            if (assets.isNotEmpty()) Action("Record income") { adding = true }
            else Hint("Add your first investment in Entry to track payouts.")
        }
        if (adding) ReceiptEditor(assets, family, null, now.month, vm) { adding = false }
    }
    items(now.receipts, key = { "received-${it.id}" }) { credit ->
        var edit by remember { mutableStateOf(false) }
        Panel(assets.first { it.id == credit.assetId }.label()) {
            Metric("${credit.kind} · ${credit.receivedDate}", precise(credit.gross - credit.tds), green)
            Hint("Gross ${precise(credit.gross)}   ·   TDS ${precise(credit.tds)}   ·   Principal ${precise(credit.principal)}")
            TextButton({ edit = true }) { Text("Edit receipt") }
        }
        if (edit) ReceiptEditor(assets, family, credit, now.month, vm) { edit = false }
    }
    item {
        Panel("Payout calendar") {
            Hint("Expected over the next 12 months, after estimated TDS. Set coupon terms under Entry. TDS is a tax credit, not your final liability.")
            val forecast = review.schedule.groupBy { YearMonth.from(it.date) }
            if (forecast.isEmpty()) Hint("No payments scheduled.")
            forecast.forEach { (month, payments) ->
                TextButton({ vm.month.value = month }, Modifier.fillMaxWidth()) {
                    Metric(month.label(), precise(payments.sumOf { it.net }), green)
                }
            }
        }
    }
    items(due, key = { "due-${it.id}" }) { p ->
        var edit by remember { mutableStateOf(false) }
        val recorded = receipts[p.id]
        Panel(p.asset.label()) {
            Metric("Due ${p.date}", precise(p.net), green)
            Metric("Gross coupon", precise(p.gross))
            Metric("Estimated TDS", precise(p.tds))
            if (p.principal > 0) Metric("Principal due", precise(p.principal))
            if (recorded != null) Hint("Received ${recorded.receivedDate} · ${precise(recorded.gross - recorded.tds)}")
            else if (p.date <= LocalDate.now()) Action("Confirm bank credit") { edit = true }
        }
        if (edit) ReceiptEditor(assets, family, p.draft(), now.month, vm) { edit = false }
    }
}

@Composable
private fun ReceiptEditor(
    assets: List<AssetEntity>, family: Household, original: IncomeReceipt?, period: YearMonth,
    vm: WealthViewModel, close: () -> Unit
) {
    val id = remember { original?.id ?: UUID.randomUUID().toString() }
    var asset by remember { mutableStateOf(assets.firstOrNull { it.id == original?.assetId } ?: assets.first()) }
    var date by remember { mutableStateOf(original?.receivedDate ?: minOf(period.atEndOfMonth(), LocalDate.now()).toString()) }
    var gross by remember { mutableStateOf(original?.gross?.input().orEmpty()) }
    var tds by remember { mutableStateOf(original?.tds?.input().orEmpty()) }
    var principal by remember { mutableStateOf(original?.principal?.input().orEmpty()) }
    var kind by remember { mutableStateOf(original?.kind ?: "Interest") }
    val kinds = listOf("Interest", "Dividend", "Rent", "Other")
    val saved = vm.review.collectAsState().value?.ledger?.credits?.any { it.id == id } == true
    Sheet("Income receipt", close) {
        if (original == null) {
            Choice("Investment", asset.name, assets.map { a -> "${a.name} · ${family.people.find { it.id == a.ownerId }?.name}" }) { asset = assets[it] }
            Hint("For scheduled interest, confirm the payment from the calendar to avoid counting it twice.")
        } else Text(asset.name, fontWeight = FontWeight.Bold)
        Choice("Income type", kind, kinds) { kind = kinds[it] }
        DateFieldWithPicker(date, { date = it }, "Received on", modifier = Modifier.fillMaxWidth())
        Amount("Gross taxable income (₹)", gross) { gross = it }
        Amount("TDS (₹)", tds) { tds = it }
        Amount("Principal returned (₹)", principal) { principal = it }
        val g = gross.amount()
        val tax = tds.amount()
        val paid = principal.amount()
        val valid = runCatching { LocalDate.parse(date) <= LocalDate.now() }.getOrDefault(false)
        if (!valid) Hint("Use a valid date no later than today.", coral)
        if (g != null && tax != null && tax > g) Hint("TDS cannot exceed gross income.", coral)
        Action("Save receipt", valid && g != null && tax != null && paid != null && tax <= g && g + paid > 0) {
            vm.save(IncomeReceipt(id, asset.id, original?.dueDate.orEmpty(), date, kind, g!!, tax!!, paid!!))
            close()
        }
        if (saved && original != null) {
            var confirm by remember { mutableStateOf(false) }
            TextButton({ if (confirm) { vm.delete(original); close() } else confirm = true }) {
                Text(if (confirm) "Confirm deletion" else "Delete receipt", color = coral)
            }
        }
    }
}
