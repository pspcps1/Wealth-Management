package com.example.ui.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.finance.InvestmentInsights
import com.example.ui.screens.home.*
import com.example.ui.theme.HighDensityPrimary

@Composable
internal fun InvestmentComparison(
    insights: InvestmentInsights,
    period: String,
    edit: () -> Unit,
    compact: Boolean = false
) {
    if (insights.investments.isEmpty()) return
    var monthly by remember(period, insights.monthly.isEmpty()) { mutableStateOf(insights.monthly.isNotEmpty()) }
    var showAll by remember(period, monthly) { mutableStateOf(false) }
    var details by remember(period, monthly) { mutableStateOf<Long?>(null) }
    var open by remember(period) { mutableStateOf(!compact) }
    val ranking = if (monthly) insights.monthly else insights.sinceCost
    val hidden = CurrencyFormatter.isMasked
    Panel("") {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.testTag("compare_investments"),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Investment performance", fontSize = 16.sp, color = ink, fontWeight = FontWeight.Bold)
                Hint(if (open) period else "Compare returns and check missing details")
            }
            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, "Toggle comparison", tint = HighDensityPrimary)
        }
        if (!open) return@Panel
        Row(Modifier.fillMaxWidth().background(paper, RoundedCornerShape(12.dp)).padding(4.dp)) {
            listOf(true, false).forEach { byMonth ->
                Surface(Modifier.weight(1f).clickable { monthly = byMonth }, shape = RoundedCornerShape(10.dp),
                    color = if (monthly == byMonth) HighDensityPrimary else Color.Transparent) {
                    Box(Modifier.padding(10.dp), contentAlignment = Alignment.Center) {
                        Text(if (byMonth) "Monthly" else "Since cost", fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold, color = if (monthly == byMonth) Color.White else muted)
                    }
                }
            }
        }
        if (ranking.isEmpty()) {
            Hint(if (monthly) "Add or confirm last month’s closing values to see monthly returns."
                else "Add invested amounts and confirm current values to compare gains.")
        } else {
            val gain = ranking.sumOf { it.change }
            Metric(if (monthly) "Gain after cash flows" else "Unrealised gain or loss",
                money(gain, true), if (gain < 0) coral else green)
            val up = ranking.count { it.change > 0 }
            val down = ranking.count { it.change < 0 }
            if (!hidden) {
                Row(Modifier.height(7.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    for ((count, tint) in listOf(up to green, (ranking.size - up - down) to Color(0xFFB4C3D0), down to coral)) {
                        if (count > 0) Box(Modifier.weight(count.toFloat()).fillMaxHeight().background(tint, RoundedCornerShape(4.dp)))
                    }
                }
                Hint("$up up   ·   $down down   ·   ${ranking.size - up - down} unchanged")
            }
            val visible = if (showAll || ranking.size <= 2) ranking else listOf(ranking.first(), ranking.last())
            visible.forEach { row ->
                HorizontalDivider(color = edge)
                val selected = details == row.asset.id
                Column(Modifier.fillMaxWidth().clickable { details = if (selected) null else row.asset.id }) {
                    Hint(when {
                        ranking.size == 1 -> "Return"
                        row == ranking.first() -> "Highest return"
                        row == ranking.last() -> "Lowest return"
                        else -> "Return"
                    })
                    Metric(row.asset.name, if (hidden) "••••" else CurrencyFormatter.formatGrowthPercentage(row.percent),
                        if (row.change < 0) coral else if (row.change > 0) green else muted)
                    if (selected) {
                        Spacer(Modifier.height(6.dp))
                        Metric(if (monthly) "Opening balance" else "Cost", precise(row.basis))
                        if (monthly) {
                            Metric(if (row.estimated) "Estimated net deposits" else "Net deposits", precise(row.netDeposits))
                            Metric("Gross income", precise(row.distributions))
                        }
                        Metric("Closing balance", precise(row.basis + row.netDeposits + row.change - row.distributions))
                        Metric("Gain or loss", precise(row.change))
                    } else Hint("${money(row.change, true)}  ·  Tap for calculation")
                }
            }
            if (ranking.size > 2) TextButton({ showAll = !showAll }, Modifier.fillMaxWidth()) {
                Text(if (showAll) "Show highest and lowest" else "Compare all ${ranking.size} investments")
            }
            Hint("${ranking.size} of ${insights.investments.size} investments compared. " +
                if (monthly) "Return removes net deposits and adds gross payouts, divided by opening value."
                else "Return compares current value with invested cost. It excludes received income and is not annualised.")
        }
        val checks = buildList {
            if (insights.carried > 0) add("Confirm ${insights.carried} carried balances before comparing them.")
            if (insights.incompleteBonds > 0) add("Check rate and payout frequency for ${insights.incompleteBonds} bond holdings. Verify TDS separately.")
            if (insights.missingDates > 0) add("Add purchase dates to ${insights.missingDates} holdings for XIRR.")
        }
        if (checks.isNotEmpty() || ranking.isEmpty()) {
            Column(Modifier.fillMaxWidth().background(paper, RoundedCornerShape(12.dp)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                checks.forEach { Hint(it) }
                OutlinedButton(edit, Modifier.fillMaxWidth()) { Text("Review in Entry") }
            }
        }
    }
}
