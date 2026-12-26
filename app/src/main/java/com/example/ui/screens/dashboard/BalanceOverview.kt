package com.example.ui.screens.dashboard

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.*
import com.example.ui.components.CurrencyFormatter
import com.example.ui.theme.*
import java.time.YearMonth

private val light = Color.White.copy(alpha = .85f)

@Composable
internal fun BalanceOverview(
    state: DashboardUiState, householdDebt: Double,
    changeRange: (TimeRangeOption) -> Unit, editGoal: () -> Unit
) {
    val summary = state.portfolioSummary ?: return
    val period = YearMonth.parse(summary.selectedSnapshotId)
    val full = summary.view.includedCategoryIds == "*"
    val current = full && period == YearMonth.now()
    val net = summary.totalValue - householdDebt
    val hidden = CurrencyFormatter.isMasked
    val growth = summary.growth
    val comparison = summary.comparisonSnapshotLabel
    val points = state.historicalPoints.takeLastWhile { it.portfolioValue > 0 }.takeLast(6)
    val intervals = TimeRangeOption.values().filter { range ->
        range == state.selectedTimeRange || range == TimeRangeOption.MOM ||
            if (range == TimeRangeOption.ALL_TIME) points.size > 1 else
                state.historicalPoints.any { it.snapshotId == period.minusMonths(range.monthsBack.toLong()).toString() && it.portfolioValue > 0 }
    }
    var expanded by rememberSaveable(summary.selectedSnapshotId, state.selectedTimeRange.name) { mutableStateOf(false) }
    fun signed(value: Double) = CurrencyFormatter.formatInr(value, showSign = true)
    val accent = Color(0xFFBAFFEA)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(HeroCardGradient).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (!full) summary.view.name.uppercase() else if (state.isHousehold) "HOUSEHOLD ASSETS" else "TOTAL ASSETS", color = light, letterSpacing = 1.sp,
            fontWeight = FontWeight.Bold, fontSize = 11.sp)
        Text(CurrencyFormatter.formatInr(summary.totalValue), color = Color.White, fontWeight = FontWeight.Bold,
            fontSize = if (LocalDensity.current.fontScale > 1.2f) 24.sp else 30.sp, lineHeight = 34.sp)
        if (summary.carriedCount > 0) Text("${summary.carriedCount} balances carried forward · confirm in Entry",
            color = accent, fontSize = 12.sp)
        if (current && householdDebt > 0) {
            BalanceLine("Loans and cards", CurrencyFormatter.formatInr(householdDebt))
            BalanceLine("Net worth", CurrencyFormatter.formatInr(net))
        }
        if (points.size > 1 && !hidden && points.zipWithNext().all { (a,b) ->
                YearMonth.parse(a.snapshotId).plusMonths(1).toString() == b.snapshotId }) {
            BalanceTrend(points, accent)
        }
        if (intervals.size > 1) Row(Modifier.fillMaxWidth().background(Color.White.copy(.13f), RoundedCornerShape(12.dp)).padding(3.dp)) {
            intervals.forEach { range ->
                val selected = range == state.selectedTimeRange
                Surface(Modifier.weight(1f).clickable { if (!selected) changeRange(range) }
                    .testTag("btn_time_range_${range.name}"), shape = RoundedCornerShape(10.dp),
                    color = if (selected) Color.White else Color.Transparent) {
                    Box(Modifier.heightIn(min = 34.dp), contentAlignment = Alignment.Center) {
                        Text(range.label, color = if (selected) HighDensityPrimary else Color.White,
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (growth.hasPreviousData && comparison != null) {
            val percent = if (hidden) "" else "  (${CurrencyFormatter.formatGrowthPercentage(growth.growthPercentage)})"
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(.12f))
                .clickable { expanded = !expanded }.testTag("explain_change").padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                BalanceLine("Since $comparison", signed(growth.diffAmount) + percent)
                HorizontalDivider(color = Color.White.copy(.22f))
                BalanceLine("Net deposits", signed(growth.netCapitalInflows))
                BalanceLine("Change after deposits", signed(growth.organicDiff))
                if (expanded) {
                    BalanceLine("Opening balance", CurrencyFormatter.formatInr(growth.previousValue))
                    BalanceLine("Added", CurrencyFormatter.formatInr(growth.contributions))
                    BalanceLine("Withdrawn", CurrencyFormatter.formatInr(growth.withdrawals))
                    Text("Net deposits are additions less withdrawals. Changes in recorded cost estimate missing flows. This balance change can include cash spending. See investment performance for returns including payouts.",
                        fontSize = 12.sp, lineHeight = 17.sp, color = Color.White)
                }
                Text(if (expanded) "Hide calculation  ▴" else "How did my balance change?  ▾",
                    fontSize = 12.sp, color = accent, fontWeight = FontWeight.SemiBold)
            }
        } else {
            if (summary.investmentReturn.totalInvested > 0) {
                BalanceLine("Investment cost", CurrencyFormatter.formatInr(summary.investmentReturn.totalInvested))
                BalanceLine("Investment gain or loss", signed(summary.investmentReturn.totalGainLoss))
            }
            Text(if (summary.totalValue == 0.0) "Import a statement or use Entry to start this month."
                else "No opening balance for this period. Compare against cost below.",
                color = light, fontSize = 12.sp, lineHeight = 17.sp)
        }
        val target = state.userProfile.targetNetWorth
        if (current && state.isHousehold && target > 0) {
            Column(Modifier.fillMaxWidth().clickable(onClick = editGoal), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BalanceLine("Net worth goal", CurrencyFormatter.formatInr(target))
                if (!hidden) LinearProgressIndicator(progress = { (net / target).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(), color = accent, trackColor = Color.White.copy(.2f))
            }
        }
    }
}

@Composable
private fun BalanceLine(label: String, amount: String) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 248.dp || LocalDensity.current.fontScale > 1.2f || amount.length > 20) {
            Column {
                Text(label, fontSize = 12.sp, color = light)
                Text(amount, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, Modifier.weight(1f), fontSize = 12.sp, lineHeight = 16.sp, color = light)
            Text(amount, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
    }
}

@Composable
private fun BalanceTrend(points: List<HistoricalDataPoint>, accent: Color) {
    val low = points.minOf { it.portfolioValue }
    val high = points.maxOf { it.portfolioValue }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Canvas(Modifier.fillMaxWidth().height(44.dp).padding(5.dp)) {
            val positions = points.mapIndexed { i, point ->
                val fraction = if (high == low) .5f else ((point.portfolioValue - low) / (high - low)).toFloat()
                Offset(size.width * i / points.lastIndex, size.height * (1f - fraction))
            }
            positions.zipWithNext().forEach { (a,b) -> drawLine(accent, a, b, 2.dp.toPx()) }
            positions.forEach { drawCircle(Color.White, 3.dp.toPx(), it) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(points.first().label, fontSize = 11.sp, color = light)
            Text("Asset value", fontSize = 11.sp, color = light)
            Text(points.last().label, fontSize = 11.sp, color = light)
        }
    }
}
