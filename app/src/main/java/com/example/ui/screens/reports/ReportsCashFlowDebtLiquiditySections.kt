package com.example.ui.screens.reports

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.*
import com.example.ui.theme.*
import com.example.util.FinancialPrivacyManager
import java.util.Locale

@Composable
fun CashFlowReportSectionContent(
    pack: ComprehensiveAnalyticsPack,
    isPrivacyMasked: Boolean
) {
    val cfReport = pack.cashFlowReport
    val wf = cfReport.waterfall
    val totalInflow = (wf.netSalaryAndIncome + wf.cashbackAndRefundsReceived).coerceAtLeast(1.0)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Hero Monthly Cash-Flow Waterfall Summary
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "MONTHLY CASH-FLOW WATERFALL",
                        style = MaterialTheme.typography.labelSmall,
                        color = Teal400,
                        fontWeight = FontWeight.Bold
                    )
                    EpistemicBadge(InsightEpistemicType.CALCULATION)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Total Inflows (Income + Cashback)", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = FinancialPrivacyManager.formatInr(wf.netSalaryAndIncome + wf.cashbackAndRefundsReceived, isPrivacyMasked),
                            style = MaterialTheme.typography.titleLarge,
                            color = Emerald400,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Remaining Free Cash", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        val isSurplus = wf.remainingUnallocatedCash >= 0
                        Text(
                            text = FinancialPrivacyManager.formatInr(wf.remainingUnallocatedCash, isPrivacyMasked),
                            style = MaterialTheme.typography.titleLarge,
                            color = if (isSurplus) Teal400 else Color(0xFFF87171),
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Savings & Investment Rate: ${wf.savingsRatePercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "N/A"} • Internal Transfers (Excluded from Burn): ${FinancialPrivacyManager.formatInrCompact(cfReport.internalTransfersVolume, isPrivacyMasked)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate300,
                    fontSize = 11.sp
                )
            }
        }

        // 2. Waterfall Step-by-Step Breakdown
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Cash-Flow Waterfall Breakdown",
                    style = MaterialTheme.typography.titleSmall,
                    color = Slate900,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))

                WealthBreakdownRow("1. Salary & Passive Income", wf.netSalaryAndIncome, totalInflow, Color(0xFF16A34A), isPrivacyMasked)
                WealthBreakdownRow("2. Cashback & Refunds Received", wf.cashbackAndRefundsReceived, totalInflow, Color(0xFF10B981), isPrivacyMasked)
                WealthBreakdownRow("3. Living / Essential Expenses (Needs)", wf.essentialLivingExpenses, totalInflow, Color(0xFFEA580C), isPrivacyMasked)
                WealthBreakdownRow("4. Discretionary Expenses (Wants)", wf.discretionaryLivingExpenses, totalInflow, Color(0xFFF59E0B), isPrivacyMasked)
                WealthBreakdownRow("5. Insurance Premiums (Normalized)", wf.insurancePremiumsMonthly, totalInflow, Color(0xFF0284C7), isPrivacyMasked)
                WealthBreakdownRow("6. Debt Interest (Expense Cost)", wf.debtInterestComponent, totalInflow, Color(0xFFDC2626), isPrivacyMasked)
                WealthBreakdownRow("7. Debt Principal (Liability Reduction)", wf.debtPrincipalComponent, totalInflow, Color(0xFF7C3AED), isPrivacyMasked)
                WealthBreakdownRow("8. Investment Contributions (SIP / RD)", wf.investmentContributions, totalInflow, Color(0xFF0D9488), isPrivacyMasked)
                WealthBreakdownRow("9. Internal Transfers (Neutral)", cfReport.internalTransfersVolume, totalInflow, Color(0xFF64748B), isPrivacyMasked)
            }
        }

        // 3. Planned vs Actual (from Recurring Rules)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Planned vs Actual (from Recurring Rules)",
                    style = MaterialTheme.typography.titleSmall,
                    color = Slate900,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                cfReport.plannedVsActualItems.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = item.label, style = MaterialTheme.typography.bodySmall, color = Slate800, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "Planned: ${FinancialPrivacyManager.formatInrCompact(item.plannedMonthly, isPrivacyMasked)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Slate500
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Actual: ${FinancialPrivacyManager.formatInrCompact(item.actualMonthly, isPrivacyMasked)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate900,
                                fontWeight = FontWeight.Bold
                            )
                            val varStr = (if (item.variance >= 0) "+" else "") + FinancialPrivacyManager.formatInrCompact(item.variance, isPrivacyMasked)
                            Text(
                                text = "Variance: $varStr",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (item.variance == 0.0) Slate500 else if (item.isInflow == (item.variance > 0)) Color(0xFF16A34A) else Color(0xFFD97706)
                            )
                        }
                    }
                    HorizontalDivider(color = Slate100)
                }
            }
        }

        // 4. Category-Wise Expense Breakdown
        if (cfReport.categoryExpenses.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, Slate200)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Category-Wise Expense Breakdown (${pack.activeSnapshotLabel})",
                        style = MaterialTheme.typography.titleSmall,
                        color = Slate900,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    val totalExp = cfReport.categoryExpenses.sumOf { it.totalAmount }.coerceAtLeast(1.0)
                    cfReport.categoryExpenses.forEach { catExp ->
                        WealthBreakdownRow(
                            label = "${catExp.category.icon} ${catExp.category.name}",
                            amount = catExp.totalAmount,
                            total = totalExp,
                            barColor = Color(0xFFEA580C),
                            isPrivacyMasked = isPrivacyMasked
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DebtReportSectionContent(
    pack: ComprehensiveAnalyticsPack,
    dsrThresholdPercent: Double,
    onUpdateDsrThreshold: (Double) -> Unit,
    isPrivacyMasked: Boolean
) {
    val debt = pack.debtReport
    val m = debt.metrics

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Hero Debt & DSR Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "TOTAL OUTSTANDING DEBT & RATIOS",
                        style = MaterialTheme.typography.labelSmall,
                        color = Teal400,
                        fontWeight = FontWeight.Bold
                    )
                    EpistemicBadge(InsightEpistemicType.CALCULATION)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = FinancialPrivacyManager.formatInr(m.totalDebt, isPrivacyMasked),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Debt / Assets", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = m.debtToAssetRatioPercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "0.0%",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column {
                        Text("Debt / Net Worth", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = m.debtToNetWorthRatioPercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "0.0%",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Debt Service Ratio", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        val dsrVal = m.debtServiceRatioPercent ?: 0.0
                        val isHealthy = dsrVal <= dsrThresholdPercent
                        Text(
                            text = String.format(Locale.US, "%.1f%%", dsrVal),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isHealthy) Emerald400 else Color(0xFFF87171),
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }

        // 2. Configurable DSR Threshold & Interest Burden vs Principal Reduction
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Configurable DSR Threshold & Monthly EMI Split",
                    style = MaterialTheme.typography.titleSmall,
                    color = Slate900,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(25.0, 28.0, 30.0, 35.0, 40.0).forEach { thresh ->
                        FilterChip(
                            selected = dsrThresholdPercent == thresh,
                            onClick = { onUpdateDsrThreshold(thresh) },
                            label = { Text("${thresh.toInt()}% Max", fontSize = 11.sp) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SummaryStatBox(
                        title = "Monthly Interest Burden",
                        value = FinancialPrivacyManager.formatInrCompact(m.monthlyInterestCost, isPrivacyMasked),
                        subtitle = "Pure cost of borrowing",
                        valueColor = Color(0xFFDC2626),
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatBox(
                        title = "Monthly Principal Paid",
                        value = FinancialPrivacyManager.formatInrCompact(m.monthlyPrincipalReduction, isPrivacyMasked),
                        subtitle = "Builds net worth",
                        valueColor = Color(0xFF16A34A),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Cumulative Loan Principal Paydown Progress (${String.format(Locale.US, "%.1f%%", debt.overallPrincipalReductionPercent)})",
                    style = MaterialTheme.typography.labelMedium,
                    color = Slate700,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { (debt.overallPrincipalReductionPercent / 100.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = Color(0xFF0D9488),
                    trackColor = Slate100
                )
            }
        }

        // 3. Highest-Cost Loans Ranking & EMI Schedule
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Highest-Cost Loans Ranking & Remaining Tenure",
                    style = MaterialTheme.typography.titleSmall,
                    color = Slate900,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (debt.rankedByInterestRate.isEmpty()) {
                    Text(
                        text = "Zero active loans! You are completely debt-free on term loans.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF16A34A),
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    debt.rankedByInterestRate.forEachIndexed { idx, item ->
                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "#${idx + 1} ${item.loan.loanName} (${item.loan.interestRate}% p.a.)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Slate900,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = FinancialPrivacyManager.formatInrCompact(item.loan.currentOutstanding, isPrivacyMasked),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFFDC2626),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "EMI: ${FinancialPrivacyManager.formatInrCompact(item.loan.monthlyEmi, isPrivacyMasked)} (Interest: ${FinancialPrivacyManager.formatInrCompact(item.monthlyInterestCost, isPrivacyMasked)} | Principal: ${FinancialPrivacyManager.formatInrCompact(item.monthlyPrincipalReduction, isPrivacyMasked)}) • ${item.remainingMonths}m left",
                                style = MaterialTheme.typography.labelSmall,
                                color = Slate600,
                                fontSize = 10.sp
                            )
                        }
                        HorizontalDivider(color = Slate100)
                    }
                }
            }
        }
    }
}

@Composable
fun LiquidityReportSectionContent(
    pack: ComprehensiveAnalyticsPack,
    targetRunwayMonths: Double,
    includeNearCash: Boolean,
    includeDebtBurn: Boolean,
    onUpdateTargetRunway: (Double) -> Unit,
    onToggleNearCash: (Boolean) -> Unit,
    onToggleDebtBurn: (Boolean) -> Unit,
    isPrivacyMasked: Boolean
) {
    val liq = pack.liquidityReport
    val em = liq.emergencyReport

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Hero Emergency Fund Runway Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "EMERGENCY FUND RUNWAY & RESILIENCE",
                        style = MaterialTheme.typography.labelSmall,
                        color = Teal400,
                        fontWeight = FontWeight.Bold
                    )
                    EpistemicBadge(InsightEpistemicType.CALCULATION)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = "${String.format(Locale.US, "%.1f", liq.effectiveRunwayMonths)} Months",
                        style = MaterialTheme.typography.headlineMedium,
                        color = if (liq.effectiveRunwayMonths >= targetRunwayMonths) Emerald400 else Color(0xFFFBBF24),
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Target: ${targetRunwayMonths.toInt()} Months",
                        style = MaterialTheme.typography.titleSmall,
                        color = Slate300,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("Eligible Liquid Assets", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = FinancialPrivacyManager.formatInrCompact(em.eligibleLiquidAssets, isPrivacyMasked),
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Monthly Essential Burn", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        val burn = if (includeDebtBurn) em.totalMonthlyEmergencyBurn else em.monthlyEssentialExpenses
                        Text(
                            text = FinancialPrivacyManager.formatInrCompact(burn, isPrivacyMasked) + "/mo",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color(0xFFF87171),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 2. Interactive Runway Configuration Controls
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Runway Assumptions & Stress-Test Controls",
                    style = MaterialTheme.typography.titleSmall,
                    color = Slate900,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(3.0, 6.0, 9.0, 12.0).forEach { m ->
                        FilterChip(
                            selected = targetRunwayMonths == m,
                            onClick = { onUpdateTargetRunway(m) },
                            label = { Text("${m.toInt()}M Target", fontSize = 11.sp) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Include Required Debt Payments (EMIs)", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Slate800)
                        Text("Adds ${FinancialPrivacyManager.formatInrCompact(em.monthlyRequiredDebtService, isPrivacyMasked)}/mo to essential burn", style = MaterialTheme.typography.labelSmall, color = Slate500)
                    }
                    Switch(checked = includeDebtBurn, onCheckedChange = onToggleDebtBurn)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Include Near-Cash (FDs / RDs / Liquid Debt)", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Slate800)
                        Text("Includes breakable deposits in emergency buffer", style = MaterialTheme.typography.labelSmall, color = Slate500)
                    }
                    Switch(checked = includeNearCash, onCheckedChange = onToggleNearCash)
                }
            }
        }

        // 3. Runway Trend Over Time Chart
        if (liq.runwayTrend.size >= 2) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, Slate200)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Emergency Runway Trend (Months of Coverage)",
                        style = MaterialTheme.typography.titleSmall,
                        color = Slate900,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    RunwayTrendCanvasChart(points = liq.runwayTrend, targetMonths = targetRunwayMonths)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(liq.runwayTrend.first().label, style = MaterialTheme.typography.labelSmall, color = Slate500)
                        Text(liq.runwayTrend.last().label, style = MaterialTheme.typography.labelSmall, color = Slate500)
                    }
                }
            }
        }
    }
}

@Composable
private fun RunwayTrendCanvasChart(points: List<RunwayTrendPoint>, targetMonths: Double) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(130.dp)
    ) {
        if (points.isEmpty()) return@Canvas
        val maxVal = maxOf(points.maxOf { it.runwayMonths }, targetMonths * 1.2, 6.0)
        fun xFor(idx: Int): Float =
            if (points.size <= 1) size.width / 2f else (idx.toFloat() / (points.size - 1)) * size.width
        fun yFor(v: Double): Float =
            (size.height - (v / maxVal * (size.height - 16f)) - 8f).toFloat()

        val targetY = yFor(targetMonths)
        drawLine(
            color = Color(0xFFF59E0B),
            start = Offset(0f, targetY),
            end = Offset(size.width, targetY),
            strokeWidth = 3f
        )

        val path = Path()
        points.forEachIndexed { idx, pt ->
            val x = xFor(idx)
            val y = yFor(pt.runwayMonths)
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            drawCircle(color = Color(0xFF0D9488), radius = 4.dp.toPx(), center = Offset(x, y))
        }
        drawPath(path = path, color = Color(0xFF0D9488), style = Stroke(width = 6f, cap = StrokeCap.Round))
    }
}
