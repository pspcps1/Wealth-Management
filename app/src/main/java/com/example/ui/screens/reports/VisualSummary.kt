package com.example.ui.screens.reports

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.*
import com.example.ui.screens.home.Hint
import com.example.ui.screens.home.Metric
import com.example.ui.screens.home.Panel
import com.example.util.FinancialPrivacyManager
import kotlin.math.abs

private val ocean = Color(0xFF087F75)
private val loss = Color(0xFFBD4149)
private val slate = Color(0xFF536C91)
private val track = Color(0xFFEEF2F7)
private fun tint(hex: String) = Color(android.graphics.Color.parseColor(hex))

@Composable
internal fun VisualSummary(pack: ComprehensiveAnalyticsPack, masked: Boolean, open: (ReportCategoryTab) -> Unit) {
    val charts = remember(pack) { ReportVisuals(pack) }
    val flow = pack.cashFlowReport
    val performance = pack.portfolioReport.performance
    fun money(value: Double) = FinancialPrivacyManager.formatInr(value, masked)
    Panel("${pack.investmentCategory ?: "Investments"} · ${pack.activeSnapshotLabel}") {
        Text(money(performance.currentPortfolioValue), color = ocean, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        if (pack.carriedCount > 0) Hint("${pack.carriedCount} balances carried forward · confirm in Entry")
        if (!masked && charts.allocation.isNotEmpty()) AllocationRing(charts.allocation)
        if (pack.investmentCategory == null) Metric("Total assets", money(pack.netWorthReport.totalAssets))
        else {
            Metric("XIRR", if (masked) "•••" else performance.xirrPercent?.let { "%.2f%% p.a.".format(it) } ?: "Needs dated flows")
            Metric("1 month", if (masked) "•••" else pack.performanceByCategory.firstOrNull()?.monthly?.let { "%.2f%%".format(it) } ?: "—")
        }
        if (pack.netWorthReport.totalLiabilities > 0) {
            Metric("Liabilities", money(pack.netWorthReport.totalLiabilities))
            Metric("Net worth", money(pack.netWorthReport.trueNetWorth))
        }
        if (masked) Hint("Show amounts to see the charts.")
    }
    Panel("Value vs cost") {
        val history = charts.history
        var month by remember(history) { mutableIntStateOf(history.lastIndex) }
        val point = history.getOrNull(month)
        if (point != null && !masked) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Key("Value", ocean)
                Key("Cost", slate)
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(2.dp)) {
                history.forEachIndexed { index, item ->
                    Column(
                        Modifier.widthIn(min = 48.dp).background(if (index == month) track else Color.Transparent,
                            RoundedCornerShape(8.dp)).selectable(index == month) { month = index }
                            .testTag("report_month_${item.snapshotId}").padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Canvas(Modifier.size(30.dp, 85.dp)) {
                            listOf(item.portfolioValue, item.investedValue).forEachIndexed { n, value ->
                                val height = size.height * value.fractionOf(charts.peak)
                                drawRect(if (n == 0) ocean else slate, Offset(n * size.width * .54f, size.height - height),
                                    Size(size.width * .46f, height))
                            }
                        }
                        Text(item.shortMonth(), fontSize = 11.sp, color = slate, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (history.size > 1) Hint("Select a month to see the amounts. Only saved statements are shown.")
        }
        if (history.size < 2) Hint("Add an earlier statement to compare months.")
        val value = point?.portfolioValue ?: performance.currentPortfolioValue
        val cost = point?.investedValue ?: performance.investedCapital
        Metric("Value · ${point?.label ?: pack.activeSnapshotLabel}", money(value))
        Metric("Cost", money(cost))
        Metric("Unrealised gain or loss", money(value - cost), if (value < cost) loss else ocean)
        TextButton({ open(ReportCategoryTab.PORTFOLIO) }, Modifier.fillMaxWidth()) { Text("Explore investments") }
    }
    if (charts.drivers.isNotEmpty() && !masked) Panel("Largest gains and losses") {
        Hint("Since cost · ${pack.activeSnapshotLabel}")
        charts.drivers.forEach {
            val gain = it.unrealizedGain
            val color = if (gain > 0) ocean else loss
            Column {
                Metric(it.asset.name, money(gain), color)
                Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                    val middle = size.width / 2
                    val width = middle * abs(gain).fractionOf(charts.maxImpact)
                    drawRect(track, Offset(0f, size.height * .25f), Size(size.width, size.height * .5f))
                    drawRect(color, Offset(if (gain < 0) middle - width else middle, size.height * .25f),
                        Size(width, size.height * .5f))
                    drawLine(slate, Offset(middle, 0f), Offset(middle, size.height), 1.dp.toPx())
                }
            }
        }
    }
    Panel("Cash flow · ${pack.activeSnapshotLabel}") {
        charts.cash.forEach { item ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Metric(item.label, item.amount?.let { money(it) } ?: item.missing)
                if (!masked && item.amount != null) {
                    Box(Modifier.fillMaxWidth().height(8.dp).background(track, CircleShape)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(item.amount.fractionOf(charts.maxCash))
                            .background(tint(item.color), CircleShape))
                    }
                }
            }
        }
        if (flow.receiptCount > 0) {
            HorizontalDivider()
            Metric("Gross investment income", money(flow.grossReceipts))
            if (!masked && flow.grossReceipts > 0) {
                Box(Modifier.fillMaxWidth().height(12.dp).background(loss, CircleShape)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((flow.grossReceipts - flow.withholding)
                        .fractionOf(flow.grossReceipts)).background(ocean, CircleShape))
                }
            }
            Metric("TDS withheld", money(flow.withholding), loss)
            if (flow.principalReturned > 0) Metric("Principal returned separately", money(flow.principalReturned))
        }
        if (flow.scheduledInterest > 0) {
            HorizontalDivider()
            Metric("Scheduled after TDS", money(flow.scheduledInterest))
            Hint("Only confirmed receipts count as income. Record them in Review → Income.")
        }
        TextButton({ open(ReportCategoryTab.CASH_FLOW) }, Modifier.fillMaxWidth()) { Text("Compare plan and actuals") }
    }
}

@Composable
private fun Key(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Spacer(Modifier.size(10.dp).background(color, CircleShape))
        Hint(label)
    }
}

@Composable
private fun AllocationRing(slices: List<AllocationDimensionSlice>) {
    var selected by remember(slices) { mutableIntStateOf(0) }
    val active = slices[selected]
    val ring: @Composable () -> Unit = {
        Box(Modifier.size(118.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(96.dp)) {
                var start = -90f
                slices.forEachIndexed { index, slice ->
                    val sweep = (slice.percentage * 3.6).toFloat()
                    drawArc(tint(slice.colorHex), start, sweep, false,
                        style = Stroke(if (selected == index) 19.dp.toPx() else 12.dp.toPx()))
                    start += sweep
                }
            }
            Text(active.shareLabel(), color = tint(active.colorHex), fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
    val legend: @Composable () -> Unit = {
        Column {
            slices.forEachIndexed { index, item ->
                Box(Modifier.fillMaxWidth().background(if (index == selected) track else Color.Transparent,
                    RoundedCornerShape(8.dp)).selectable(index == selected) { selected = index }
                    .testTag("allocation_$index").heightIn(min = 40.dp).padding(6.dp),
                    contentAlignment = Alignment.CenterStart) {
                    Key(item.label, tint(item.colorHex))
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 270.dp && LocalDensity.current.fontScale <= 1.2f) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ring()
                Box(Modifier.weight(1f)) { legend() }
            }
        } else Column(horizontalAlignment = Alignment.CenterHorizontally) { ring(); legend() }
    }
    Metric(active.label, FinancialPrivacyManager.formatInr(active.amount, false), tint(active.colorHex))
}
