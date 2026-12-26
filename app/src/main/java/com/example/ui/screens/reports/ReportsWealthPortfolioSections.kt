package com.example.ui.screens.reports

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import com.example.domain.model.*
import com.example.ui.components.CurrencyFormatter
import com.example.ui.theme.*
import com.example.ui.screens.home.Panel
import com.example.ui.screens.home.Metric
import com.example.ui.screens.home.Hint
import com.example.util.FinancialPrivacyManager
import java.util.Locale
import kotlin.math.abs

@Composable
fun EpistemicBadge(type: InsightEpistemicType) {
    val (bg, fg) = when (type) {
        InsightEpistemicType.FACT -> Color(0xFFE0F2FE) to Color(0xFF0369A1)
        InsightEpistemicType.CALCULATION -> Color(0xFFDCFCE7) to Color(0xFF15803D)
        InsightEpistemicType.ESTIMATE -> Color(0xFFFEF3C7) to Color(0xFFB45309)
        InsightEpistemicType.PROJECTION -> Color(0xFFF3E8FF) to Color(0xFF7E22CE)
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg
    ) {
        Text(
            text = type.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 9.sp,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun InsightCardItem(
    insight: FinancialInsightCardModel,
    isPrivacyMasked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = when (insight.tone) {
        InsightTone.POSITIVE -> Color(0xFFBBF7D0)
        InsightTone.WARNING -> Color(0xFFFDE68A)
        InsightTone.CRITICAL -> Color(0xFFFECACA)
        InsightTone.NEUTRAL -> Color(0xFFE2E8F0)
    }
    val accentColor = when (insight.tone) {
        InsightTone.POSITIVE -> Color(0xFF16A34A)
        InsightTone.WARNING -> Color(0xFFD97706)
        InsightTone.CRITICAL -> Color(0xFFDC2626)
        InsightTone.NEUTRAL -> Color(0xFF0284C7)
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Text(
                        text = insight.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = Slate700,
                        fontWeight = FontWeight.Bold
                    )
                }
                EpistemicBadge(insight.epistemicType)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (isPrivacyMasked) "•••••• (Privacy Mode Active)" else insight.headline,
                style = MaterialTheme.typography.bodyMedium,
                color = Slate900,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isPrivacyMasked) "Tap eye icon in top bar to reveal monetary figures" else insight.detail,
                style = MaterialTheme.typography.bodySmall,
                color = Slate600,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Open ${insight.targetCategory.title} →",
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
fun InsightsHubTabContent(
    pack: ComprehensiveAnalyticsPack,
    isPrivacyMasked: Boolean,
    onSelectCategory: (ReportCategoryTab) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val flow = pack.cashFlowReport
        val portfolio = pack.portfolioReport.performance
        fun amount(value: Double) = FinancialPrivacyManager.formatInr(value, isPrivacyMasked)
        Panel("Household · ${pack.activeSnapshotLabel}") {
            Metric("Total assets", amount(pack.netWorthReport.totalAssets))
            Metric("Investment cost", amount(portfolio.investedCapital))
            Metric("Unrealised gain or loss", amount(portfolio.unrealizedGain),
                if (portfolio.unrealizedGain < 0) Color(0xFFB53832) else Color(0xFF047857))
            if (!pack.hasOpeningBalance) Hint("Add an earlier statement to compare changes over time.")
            TextButton({ onSelectCategory(ReportCategoryTab.PORTFOLIO) }, Modifier.fillMaxWidth()) {
                Text("Explore investments")
            }
        }
        Panel("Money received and spent") {
            Metric("Net salary from payslips", flow.salaryRecorded?.let { amount(it) } ?: "No net pay saved")
            Metric("Investment income after TDS", if (flow.receiptCount > 0)
                amount(flow.grossReceipts - flow.withholding) else "No receipts")
            if (flow.receiptCount > 0) {
                Hint("Gross ${amount(flow.grossReceipts)}  ·  TDS ${amount(flow.withholding)}")
                if (flow.principalReturned > 0) Metric("Principal returned separately", amount(flow.principalReturned))
            }
            if (flow.scheduledInterest > 0) {
                Metric("Scheduled interest after TDS", amount(flow.scheduledInterest))
                Hint("Expected payouts are shown separately. Confirm receipts under Review → Income.")
            }
            HorizontalDivider()
            Metric("Investment deposits", amount(flow.actualInvestments))
            Metric("Recorded expenses", amount(flow.recordedExpenses))
            TextButton({ onSelectCategory(ReportCategoryTab.CASH_FLOW) }, Modifier.fillMaxWidth()) {
                Text("Compare scheduled and recorded amounts")
            }
        }

        pack.insights.forEach { insight ->
            InsightCardItem(
                insight = insight,
                isPrivacyMasked = isPrivacyMasked,
                onClick = { onSelectCategory(insight.targetCategory) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun WealthReportSectionContent(
    pack: ComprehensiveAnalyticsPack,
    isPrivacyMasked: Boolean
) {
    val nw = pack.netWorthReport
    val attr = pack.netWorthAttribution

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Hero True Net Worth Card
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
                        text = "TRUE NET WORTH (${pack.activeSnapshotLabel.uppercase(Locale.US)})",
                        style = MaterialTheme.typography.labelSmall,
                        color = Teal400,
                        fontWeight = FontWeight.Bold
                    )
                    EpistemicBadge(InsightEpistemicType.CALCULATION)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = FinancialPrivacyManager.formatInr(nw.trueNetWorth, isPrivacyMasked),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Total Assets", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = FinancialPrivacyManager.formatInrCompact(nw.totalAssets, isPrivacyMasked),
                            style = MaterialTheme.typography.titleSmall,
                            color = Emerald400,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Total Liabilities", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = FinancialPrivacyManager.formatInrCompact(nw.totalLiabilities, isPrivacyMasked),
                            style = MaterialTheme.typography.titleSmall,
                            color = Color(0xFFF87171),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        Text("Period Change", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        val isPos = attr.totalNetWorthChange >= 0
                        Text(
                            text = if (!pack.hasOpeningBalance) "No baseline" else (if (isPos) "+" else "") + FinancialPrivacyManager.formatInrCompact(attr.totalNetWorthChange, isPrivacyMasked),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isPos) Emerald400 else Color(0xFFF87171),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 2. What changed in assets Card (Market vs Contributions vs Debt Reduction)
        if (pack.hasOpeningBalance) Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "What changed in assets",
                            style = MaterialTheme.typography.titleSmall,
                            color = Slate900,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = attr.periodLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate500
                        )
                    }
                    EpistemicBadge(InsightEpistemicType.CALCULATION)
                }
                Spacer(modifier = Modifier.height(12.dp))

                AttributionRowItem(
                    label = "Balance change after deposits",
                    amount = attr.marketMovementContribution,
                    sharePercent = attr.marketContributionSharePercent,
                    color = Color(0xFF2563EB),
                    isPrivacyMasked = isPrivacyMasked
                )
                Spacer(modifier = Modifier.height(10.dp))
                AttributionRowItem(
                    label = "Net deposits and withdrawals",
                    amount = attr.capitalAndSavingsContribution,
                    sharePercent = attr.savingsContributionSharePercent,
                    color = Color(0xFF0D9488),
                    isPrivacyMasked = isPrivacyMasked
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text("Loans and card dues use current balances. Repayments cannot be inferred from an EMI schedule.",
                    style = MaterialTheme.typography.bodySmall, color = Slate500)
            }
        }

        // 3. Net Worth & Liability Trend Chart
        if (pack.netWorthTrend.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, Slate200)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Net Worth, Assets & Liabilities Trend (${pack.timeGranularity.shortLabel})",
                        style = MaterialTheme.typography.titleSmall,
                        color = Slate900,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LegendPill("True Net Worth", Color(0xFF0D9488))
                        LegendPill("Total Assets", Color(0xFF2563EB))
                        LegendPill("Liabilities", Color(0xFFDC2626))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    NetWorthTrendCanvasChart(points = pack.netWorthTrend)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = pack.netWorthTrend.first().label,
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate500
                        )
                        Text(
                            text = pack.netWorthTrend.last().label,
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate500
                        )
                    }
                }
            }
        }

        // 4. Asset vs Liability Breakdown Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Asset vs Liability Breakdown",
                    style = MaterialTheme.typography.titleSmall,
                    color = Slate900,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(12.dp))
                WealthBreakdownRow("Liquid Cash & Bank", nw.liquidAssets, nw.totalAssets, Color(0xFF0EA5E9), isPrivacyMasked)
                WealthBreakdownRow("Near-Cash & Short Term (FD/RD)", nw.nearCashAssets, nw.totalAssets, Color(0xFF14B8A6), isPrivacyMasked)
                WealthBreakdownRow("Investable Market Assets (Equity/Gold)", nw.investableAssets, nw.totalAssets, Color(0xFF2563EB), isPrivacyMasked)
                WealthBreakdownRow("Retirement & Locked-In (EPF/PPF/NPS)", nw.retirementLockedAssets, nw.totalAssets, Color(0xFF8B5CF6), isPrivacyMasked)
                WealthBreakdownRow("Illiquid / Real Estate & Physical", nw.illiquidAssets, nw.totalAssets, Color(0xFFF59E0B), isPrivacyMasked)
                WealthBreakdownRow("Receivables (Money Lent)", nw.receivablesAssets, nw.totalAssets, Color(0xFF64748B), isPrivacyMasked)

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = Slate200)
                Text(
                    text = "Liabilities Composition",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFDC2626),
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                WealthBreakdownRow("Loans Outstanding Principal", nw.loanLiabilities, nw.totalLiabilities.coerceAtLeast(1.0), Color(0xFFEF4444), isPrivacyMasked)
                WealthBreakdownRow("Credit Card Statement Dues", nw.creditCardLiabilities, nw.totalLiabilities.coerceAtLeast(1.0), Color(0xFFF97316), isPrivacyMasked)
            }
        }
    }
}

@Composable
fun PortfolioReportSectionContent(
    pack: ComprehensiveAnalyticsPack,
    isPrivacyMasked: Boolean,
    targetAllocations: List<TargetAllocationBucket> = emptyList(),
    onUpdateTargetAllocations: (List<TargetAllocationBucket>) -> Unit = {},
    onResetTargetAllocations: () -> Unit = {}
) {
    val pfReport = pack.portfolioReport
    val perf = pfReport.performance
    val rebalance = pack.rebalancingReport
    var selectedAllocDim by remember { mutableStateOf(0) } // 0 = Asset Class, 1 = Geography, 2 = Currency
    var showEditTargetsDialog by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Portfolio Performance & Return Metrics Card (XIRR, TWRR, Real Return)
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
                        text = "PORTFOLIO VALUE VS INVESTED CAPITAL",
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
                        Text("Portfolio Value", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = FinancialPrivacyManager.formatInr(perf.currentPortfolioValue, isPrivacyMasked),
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Invested Capital", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = FinancialPrivacyManager.formatInr(perf.investedCapital, isPrivacyMasked),
                            style = MaterialTheme.typography.titleMedium,
                            color = Slate200,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = Color(0xFF1E293B))
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetricMiniColumn(
                        label = "XIRR",
                        value = perf.xirrPercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "N/A",
                        color = Emerald400
                    )
                    MetricMiniColumn(
                        label = "TWRR",
                        value = perf.twrrPercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "N/A",
                        color = Teal400
                    )
                    MetricMiniColumn(
                        label = "Real XIRR",
                        value = perf.realXirrPercent?.let { String.format(Locale.US, "%.2f%%", it) } ?: "N/A",
                        color = Color(0xFFFBBF24)
                    )
                }
            }
        }

        // 2. Gains, Income & Fees Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Gains and scheduled income",
                    style = MaterialTheme.typography.titleSmall,
                    color = Slate900,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SummaryStatBox(
                        title = "Unrealized Gain",
                        value = FinancialPrivacyManager.formatInrCompact(perf.unrealizedGain, isPrivacyMasked),
                        subtitle = perf.absoluteReturnPercent?.let { String.format(Locale.US, "%+.1f%% ROI", it) } ?: "",
                        valueColor = if (perf.unrealizedGain >= 0) Color(0xFF16A34A) else Color(0xFFDC2626),
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatBox(
                        title = "Estimated realised gain",
                        value = FinancialPrivacyManager.formatInrCompact(perf.realizedGain, isPrivacyMasked),
                        subtitle = "Redemptions / Matured",
                        valueColor = Slate900,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SummaryStatBox(
                        title = "Scheduled income",
                        value = FinancialPrivacyManager.formatInrCompact(pfReport.dividendAndInterestIncomeAnnual, isPrivacyMasked) + "/yr",
                        subtitle = "${FinancialPrivacyManager.formatInrCompact(pfReport.dividendAndInterestIncomeMonthly, isPrivacyMasked)} this month",
                        valueColor = Color(0xFF0284C7),
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatBox(
                        title = "Holdings in profit",
                        value = "${pfReport.allHoldingsPerformance.count { it.unrealizedGain > 0 }} of ${pfReport.allHoldingsPerformance.size}",
                        subtitle = "${pfReport.allHoldingsPerformance.count { it.unrealizedGain < 0 }} below cost",
                        valueColor = Slate900,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 2B. Portfolio Risk, Drawdown & Volatility Card (Wealthfolio-inspired, 100% deterministic)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Risk, Max Drawdown & Volatility",
                        style = MaterialTheme.typography.titleSmall,
                        color = Slate900,
                        fontWeight = FontWeight.Bold
                    )
                    EpistemicBadge(InsightEpistemicType.CALCULATION)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryStatBox(
                        title = "Max Drawdown",
                        value = perf.maxDrawdownPercent?.let { String.format(Locale.US, "-%.1f%%", it) } ?: "N/A",
                        subtitle = "Peak-to-trough drop",
                        valueColor = if ((perf.maxDrawdownPercent ?: 0.0) <= 5.0) Color(0xFF16A34A) else Color(0xFFDC2626),
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatBox(
                        title = "Volatility (Ann.)",
                        value = perf.annualizedVolatilityPercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "N/A",
                        subtitle = "TWR monthly σ × √12",
                        valueColor = Color(0xFF0284C7),
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatBox(
                        title = "Sharpe Ratio",
                        value = perf.sharpeRatio?.let { String.format(Locale.US, "%.2f", it) } ?: "N/A",
                        subtitle = "vs 7.0% FD/G-Sec",
                        valueColor = if ((perf.sharpeRatio ?: 0.0) >= 1.0) Color(0xFF16A34A) else Slate800,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 2C. Target Asset Allocation & Tax-Smart SIP Rebalancing Worksheet
        if (rebalance.buckets.isEmpty() && targetAllocations.isNotEmpty()) {
            Panel("Allocation targets") {
                Hint("Set your preferred mix to see how your current holdings compare. No target is assumed.")
                OutlinedButton({ showEditTargetsDialog = true }, Modifier.fillMaxWidth()) { Text("Set my targets") }
            }
        }
        if (rebalance.buckets.isNotEmpty()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, if (rebalance.isRebalanceRecommended) Color(0xFFFDE68A) else Slate200)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Target Allocation & SIP Rebalancing",
                                style = MaterialTheme.typography.titleSmall,
                                color = Slate900,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (rebalance.isRebalanceRecommended) {
                                    "Max drift ${String.format(Locale.US, "%.1f", rebalance.maxAbsoluteDriftPercent)}% — Review future contributions"
                                } else {
                                    "Portfolio weights aligned within ±5% target band"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (rebalance.isRebalanceRecommended) Color(0xFFB45309) else Color(0xFF15803D),
                                fontSize = 10.sp
                            )
                        }
                        if (targetAllocations.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { showEditTargetsDialog = true },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 36.dp)
                                    .testTag("btn_edit_rebalance_targets")
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = "Edit Target Weights", modifier = Modifier.size(14.dp), tint = HighDensityPrimary)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Targets", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = HighDensityPrimary)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    rebalance.buckets.forEach { bucket ->
                        val driftAbs = abs(bucket.driftPercent)
                        val isOverweight = bucket.driftPercent > 2.0
                        val isUnderweight = bucket.driftPercent < -2.0
                        val statusColor = when {
                            isUnderweight -> Color(0xFF2563EB)
                            isOverweight -> Color(0xFFD97706)
                            else -> Color(0xFF16A34A)
                        }
                        Column(modifier = Modifier.padding(vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = bucket.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Slate900,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${String.format(Locale.US, "%.1f", bucket.currentPercent)}% / Target ${String.format(Locale.US, "%.0f", bucket.targetPercent)}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Slate600,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { (bucket.currentPercent / 100.0).toFloat().coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = statusColor,
                                trackColor = Slate100
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val actionLabel = when {
                                    isUnderweight -> "Add ${FinancialPrivacyManager.formatInrCompact(bucket.deltaAmountInr, isPrivacyMasked)} (${String.format(Locale.US, "-%.1f%%", driftAbs)} under)"
                                    isOverweight -> "Overweight +${FinancialPrivacyManager.formatInrCompact(abs(bucket.deltaAmountInr), isPrivacyMasked)} (+${String.format(Locale.US, "%.1f%%", driftAbs)})"
                                    else -> "On Target (${String.format(Locale.US, "%+.1f%%", bucket.driftPercent)} drift)"
                                }
                                Text(
                                    text = actionLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (bucket.suggestedMonthlySipShiftInr >= 100.0) {
                                    Text(
                                        text = "Route ${FinancialPrivacyManager.formatInrCompact(bucket.suggestedMonthlySipShiftInr, isPrivacyMasked)}/mo SIP",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF0D9488),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = Slate100)
                    }
                }
            }
        }

        // 3. Portfolio Value vs Invested Capital Trend Chart
        if (pack.netWorthTrend.size >= 2) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, Slate200)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Portfolio Value vs Invested Capital Over Time",
                        style = MaterialTheme.typography.titleSmall,
                        color = Slate900,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LegendPill("Market Value", Color(0xFF16A34A))
                        LegendPill("Invested Capital", Color(0xFF64748B))
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    PortfolioVsInvestedCanvasChart(points = pack.netWorthTrend)
                }
            }
        }

        // 4. Multi-Dimensional Allocation (Asset Class / Geography / Currency)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Allocation Treemap & Breakdown",
                    style = MaterialTheme.typography.titleSmall,
                    color = Slate900,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Asset Class", "Geography", "Currency").forEachIndexed { idx, label ->
                        FilterChip(
                            selected = selectedAllocDim == idx,
                            onClick = { selectedAllocDim = idx },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                val slices = when (selectedAllocDim) {
                    1 -> pfReport.geographyAllocations
                    2 -> pfReport.currencyAllocations
                    else -> pfReport.assetClassAllocations
                }
                slices.forEach { slice ->
                    WealthBreakdownRow(
                        label = slice.label,
                        amount = slice.amount,
                        total = perf.currentPortfolioValue.coerceAtLeast(1.0),
                        barColor = Color(0xFF0D9488),
                        isPrivacyMasked = isPrivacyMasked
                    )
                }
            }
        }

        // 5. Top Contributors & Detractors + Holding-Period Returns
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Top Contributors & Holding-Period Returns",
                    style = MaterialTheme.typography.titleSmall,
                    color = Slate900,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                pfReport.topContributors.take(5).forEach { h ->
                    HoldingPerformanceRow(h, isPrivacyMasked)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = Slate100)
                }
                if (pfReport.topDetractors.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Top Detractors (Underperformers)",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFDC2626),
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    pfReport.topDetractors.take(3).forEach { h ->
                        HoldingPerformanceRow(h, isPrivacyMasked)
                        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = Slate100)
                    }
                }
            }
        }
    }

    if (showEditTargetsDialog && targetAllocations.isNotEmpty()) {
        EditRebalanceTargetsDialog(
            initialTargets = targetAllocations,
            onDismiss = { showEditTargetsDialog = false },
            onSave = { updated ->
                onUpdateTargetAllocations(updated)
                showEditTargetsDialog = false
            },
            onResetDefaults = {
                onResetTargetAllocations()
                showEditTargetsDialog = false
            }
        )
    }
}

@Composable
private fun EditRebalanceTargetsDialog(
    initialTargets: List<TargetAllocationBucket>,
    onDismiss: () -> Unit,
    onSave: (List<TargetAllocationBucket>) -> Unit,
    onResetDefaults: () -> Unit
) {
    var draftValues by remember(initialTargets) {
        mutableStateOf(initialTargets.map { it.targetPercent.toFloat() })
    }
    val sumPct = draftValues.sum()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = {
            Text(
                text = "Custom Target Allocation",
                fontWeight = FontWeight.Bold,
                color = Slate900
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Set your ideal Indian wealth mix. If weights don't sum to 100%, they auto-normalize proportionally on save.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate600
                )
                initialTargets.forEachIndexed { idx, bucket ->
                    val pct = draftValues.getOrElse(idx) { bucket.targetPercent.toFloat() }
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(bucket.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = Slate800)
                            Text("${pct.toInt()}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = HighDensityPrimary)
                        }
                        Slider(
                            value = pct,
                            onValueChange = { newVal ->
                                draftValues = draftValues.toMutableList().also { it[idx] = kotlin.math.round(newVal) }
                            },
                            valueRange = 0f..100f,
                            steps = 99,
                            colors = SliderDefaults.colors(
                                thumbColor = HighDensityPrimary,
                                activeTrackColor = HighDensityPrimary
                            )
                        )
                    }
                }
                Text(
                    text = "Current Total: ${sumPct.toInt()}% ${if (kotlin.math.abs(sumPct - 100f) > 0.5f) "(will auto-scale to 100%)" else "✓"}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (kotlin.math.abs(sumPct - 100f) <= 0.5f) Color(0xFF16A34A) else Color(0xFFD97706)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val updated = initialTargets.mapIndexed { idx, b ->
                        b.copy(targetPercent = draftValues.getOrElse(idx) { 0f }.toDouble())
                    }
                    onSave(updated)
                },
                colors = ButtonDefaults.buttonColors(containerColor = HighDensityPrimary)
            ) {
                Text("Save Targets")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onResetDefaults) {
                    Text("Clear targets", color = Slate600)
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = Slate600)
                }
            }
        }
    )
}

@Composable
private fun AttributionRowItem(
    label: String,
    amount: Double,
    sharePercent: Double,
    color: Color,
    isPrivacyMasked: Boolean
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall, color = Slate700, fontWeight = FontWeight.Medium)
            Text(
                text = "${FinancialPrivacyManager.formatInrCompact(amount, isPrivacyMasked)} (${String.format(Locale.US, "%.0f%%", sharePercent)})",
                style = MaterialTheme.typography.bodySmall,
                color = Slate900,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { (kotlin.math.abs(sharePercent).toFloat() / 100f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = color,
            trackColor = Slate100
        )
    }
}

@Composable
fun WealthBreakdownRow(
    label: String,
    amount: Double,
    total: Double,
    barColor: Color,
    isPrivacyMasked: Boolean
) {
    val pct = if (total > 0) ((amount / total) * 100.0).coerceIn(0.0, 100.0) else 0.0
    Column(modifier = Modifier.padding(vertical = 5.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.bodySmall, color = Slate700)
            Text(
                text = "${FinancialPrivacyManager.formatInrCompact(amount, isPrivacyMasked)} (${String.format(Locale.US, "%.1f%%", pct)})",
                style = MaterialTheme.typography.bodySmall,
                color = Slate900,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { (pct / 100.0).toFloat() },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = barColor,
            trackColor = Slate100
        )
    }
}

@Composable
private fun HoldingPerformanceRow(
    item: HoldingPerformanceItem,
    isPrivacyMasked: Boolean
) {
    val isPos = item.unrealizedGain >= 0
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.asset.name,
                style = MaterialTheme.typography.bodyMedium,
                color = Slate900,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (item.asset.investmentDate.isBlank()) "${item.categoryName} · Purchase date missing"
                    else "${item.categoryName} · ${item.holdingMonths.toInt()} months · ${item.geography}",
                style = MaterialTheme.typography.labelSmall,
                color = Slate500,
                fontSize = 10.sp
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = FinancialPrivacyManager.formatInrCompact(item.currentValue, isPrivacyMasked),
                style = MaterialTheme.typography.bodyMedium,
                color = Slate900,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${if (isPos) "+" else ""}${FinancialPrivacyManager.formatInrCompact(item.unrealizedGain, isPrivacyMasked)} (${String.format(Locale.US, "%+.1f%%", item.roiPercent)})",
                style = MaterialTheme.typography.labelSmall,
                color = if (isPos) Color(0xFF16A34A) else Color(0xFFDC2626),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun LegendPill(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = Slate600, fontSize = 10.sp)
    }
}

@Composable
private fun MetricMiniColumn(label: String, value: String, color: Color) {
    Column {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = Slate400, fontSize = 10.sp)
        Text(text = value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun SummaryStatBox(
    title: String,
    value: String,
    subtitle: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Slate50,
        border = BorderStroke(1.dp, Slate200),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(text = title, style = MaterialTheme.typography.labelSmall, color = Slate500)
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = value, style = MaterialTheme.typography.titleMedium, color = valueColor, fontWeight = FontWeight.ExtraBold)
            if (subtitle.isNotEmpty()) {
                Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = Slate500, fontSize = 10.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun NetWorthTrendCanvasChart(points: List<NetWorthTrendPoint>) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
    ) {
        if (points.isEmpty()) return@Canvas
        val maxVal = points.maxOf { maxOf(it.totalAssets, it.trueNetWorth, it.totalLiabilities) }.coerceAtLeast(1.0)
        val minVal = points.minOf { minOf(0.0, it.trueNetWorth) }
        val span = (maxVal - minVal).coerceAtLeast(1.0)

        fun xFor(idx: Int): Float =
            if (points.size <= 1) size.width / 2f else (idx.toFloat() / (points.size - 1)) * size.width

        fun yFor(v: Double): Float =
            (size.height - ((v - minVal) / span * (size.height - 16f)) - 8f).toFloat()

        // Draw Assets, Net Worth, Liabilities lines
        listOf(
            Triple(points.map { it.totalAssets }, Color(0xFF2563EB), 5f),
            Triple(points.map { it.trueNetWorth }, Color(0xFF0D9488), 7f),
            Triple(points.map { it.totalLiabilities }, Color(0xFFDC2626), 4f)
        ).forEach { (series, color, strokeW) ->
            val path = Path()
            series.forEachIndexed { idx, v ->
                val x = xFor(idx)
                val y = yFor(v)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                drawCircle(color = color, radius = 4.dp.toPx(), center = Offset(x, y))
            }
            drawPath(path = path, color = color, style = Stroke(width = strokeW, cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun PortfolioVsInvestedCanvasChart(points: List<NetWorthTrendPoint>) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
    ) {
        if (points.isEmpty()) return@Canvas
        val maxVal = points.maxOf { maxOf(it.totalAssets, it.investedCapital) }.coerceAtLeast(1.0)
        fun xFor(idx: Int): Float =
            if (points.size <= 1) size.width / 2f else (idx.toFloat() / (points.size - 1)) * size.width
        fun yFor(v: Double): Float =
            (size.height - (v / maxVal * (size.height - 16f)) - 8f).toFloat()

        listOf(
            Pair(points.map { it.investedCapital }, Color(0xFF64748B)),
            Pair(points.map { it.totalAssets }, Color(0xFF16A34A))
        ).forEach { (series, color) ->
            val path = Path()
            series.forEachIndexed { idx, v ->
                val x = xFor(idx)
                val y = yFor(v)
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                drawCircle(color = color, radius = 3.5.dp.toPx(), center = Offset(x, y))
            }
            drawPath(path = path, color = color, style = Stroke(width = 6f, cap = StrokeCap.Round))
        }
    }
}
