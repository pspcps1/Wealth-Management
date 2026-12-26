package com.example.ui.screens.reports

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.AssetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.domain.model.*
import com.example.ui.theme.*
import com.example.util.FinancialPrivacyManager
import java.util.Locale

@Composable
fun GoalsFireReportSectionContent(
    pack: ComprehensiveAnalyticsPack,
    isPrivacyMasked: Boolean
) {
    val gf = pack.goalsAndFireReport
    val ff = gf.fireForecast

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. FIRE Status & Scenario Probabilities Card
        if (ff != null) {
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
                            text = "RETIREMENT PROJECTION",
                            style = MaterialTheme.typography.labelSmall,
                            color = Teal400,
                            fontWeight = FontWeight.Bold
                        )
                        EpistemicBadge(InsightEpistemicType.PROJECTION)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Required FIRE Corpus", style = MaterialTheme.typography.labelSmall, color = Slate400)
                            Text(
                                text = FinancialPrivacyManager.formatInrCompact(ff.targetFireNumberToday, isPrivacyMasked),
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Projected 10Y Corpus", style = MaterialTheme.typography.labelSmall, color = Slate400)
                            Text(
                                text = FinancialPrivacyManager.formatInrCompact(ff.projectedCorpus10Yrs, isPrivacyMasked),
                                style = MaterialTheme.typography.titleLarge,
                                color = Emerald400,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "FIRE Progress: ${String.format(Locale.US, "%.1f%%", ff.fireProgressPercent)} • Funding Gap: ${FinancialPrivacyManager.formatInrCompact(gf.fireFundingGap, isPrivacyMasked)} • Est. Years to FIRE: ${String.format(Locale.US, "%.1f", ff.yearsToFire)} yrs",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate300,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    gf.fireScenarios.forEach { sc ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF1E293B),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sc.scenarioName, style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.Bold)
                                    Text(sc.successProbabilityLabel, style = MaterialTheme.typography.labelSmall, color = Teal400, fontSize = 10.sp)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("FIRE in ${String.format(Locale.US, "%.1f", sc.yearsToFire)}y (${sc.projectedFireYear})", style = MaterialTheme.typography.labelMedium, color = Emerald400, fontWeight = FontWeight.Bold)
                                    Text("10Y: ${FinancialPrivacyManager.formatInrCompact(sc.projectedCorpus10Yrs, isPrivacyMasked)}", style = MaterialTheme.typography.labelSmall, color = Slate300, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Goal Progress Bars (Current vs Target, Funding Gap, Required Monthly SIP, Projected Completion)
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
                        text = "Goal-Based Buckets & Required Contributions",
                        style = MaterialTheme.typography.titleSmall,
                        color = Slate900,
                        fontWeight = FontWeight.Bold
                    )
                    EpistemicBadge(InsightEpistemicType.PROJECTION)
                }
                Spacer(modifier = Modifier.height(12.dp))
                gf.goals.forEach { g ->
                    val b = g.bucket
                    Column(modifier = Modifier.padding(vertical = 7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${b.goal.emoji} ${b.goal.label}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Slate900,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${String.format(Locale.US, "%.1f%%", b.progressPercent)} (${g.projectedCompletionLabel})",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF0D9488),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { (b.progressPercent / 100.0).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = Color(0xFF0D9488),
                            trackColor = Slate100
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Current: ${FinancialPrivacyManager.formatInrCompact(b.currentAllocatedValue, isPrivacyMasked)} / Target: ${FinancialPrivacyManager.formatInrCompact(b.targetAmount, isPrivacyMasked)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Slate600,
                                fontSize = 10.sp
                            )
                            Text(
                                text = if (g.fundingGap > 0) "Req SIP: ${FinancialPrivacyManager.formatInrCompact(g.requiredMonthlyContribution, isPrivacyMasked)}/mo" else "Fully Funded",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (g.fundingGap > 0) Color(0xFFD97706) else Color(0xFF16A34A),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp
                            )
                        }
                    }
                    HorizontalDivider(color = Slate100)
                }
            }
        }
    }
}

@Composable
fun ProtectionReportSectionContent(
    pack: ComprehensiveAnalyticsPack,
    isPrivacyMasked: Boolean
) {
    val prot = pack.protectionReport

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Hero Protection Shield Summary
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
                        text = "INSURANCE PROTECTION & RISK SHIELD",
                        style = MaterialTheme.typography.labelSmall,
                        color = Teal400,
                        fontWeight = FontWeight.Bold
                    )
                    EpistemicBadge(InsightEpistemicType.FACT)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Total Life Cover", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = FinancialPrivacyManager.formatInrCompact(prot.totalLifeCover, isPrivacyMasked),
                            style = MaterialTheme.typography.titleLarge,
                            color = Emerald400,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Column {
                        Text("Total Health Cover", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = FinancialPrivacyManager.formatInrCompact(prot.totalHealthCover, isPrivacyMasked),
                            style = MaterialTheme.typography.titleLarge,
                            color = Teal400,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Annual Premiums", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = FinancialPrivacyManager.formatInrCompact(prot.annualPremiumOutflow, isPrivacyMasked) + "/yr",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = if (prot.recommendedLifeCover <= 0) "Add recurring salary to compare cover with annual pay." else "Life Cover Adequacy (vs 10x Annual Income Rule): ${String.format(Locale.US, "%.0f%%", prot.lifeCoverAdequacyPercent)} • Cash/Surrender Value in Net Worth: ₹0 (Pure risk protection excluded from Net Worth)",
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate300,
                    fontSize = 11.sp
                )
            }
        }

        // 2. Policy Status & Renewal Calendar
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Policy Status & Renewal Calendar (${prot.activePoliciesCount} Active)",
                    style = MaterialTheme.typography.titleSmall,
                    color = Slate900,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (prot.policiesCalendar.isEmpty()) {
                    Text(
                        text = "No insurance policies recorded yet. Add Term Life and Health policies under Insurance.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Slate600
                    )
                } else {
                    prot.policiesCalendar.forEach { item ->
                        val p = item.policy
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${p.policyName} (${p.provider})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Slate900,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${p.policyType} • Cover: ${FinancialPrivacyManager.formatInrCompact(p.sumAssured, isPrivacyMasked)} • Renewal: ${p.renewalDate.ifBlank { "Not Set" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Slate500,
                                    fontSize = 10.sp
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = FinancialPrivacyManager.formatInrCompact(p.premiumAmount, isPrivacyMasked),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Slate900,
                                    fontWeight = FontWeight.Bold
                                )
                                val isUrgent = (item.daysToRenewal ?: 999L) in 0L..30L
                                Text(
                                    text = item.statusBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isUrgent) Color(0xFFD97706) else Color(0xFF16A34A),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                )
                            }
                        }
                        HorizontalDivider(color = Slate100)
                    }
                }
            }
        }
    }
}

@Composable
fun TaxComplianceReportSectionContent(
    pack: ComprehensiveAnalyticsPack,
    isPrivacyMasked: Boolean
) {
    val tax = pack.taxReport

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Versioned Tax Rules & Pre-Tax vs Post-Tax Return Header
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
                        text = "TAX & COMPLIANCE (${tax.taxYearLabel})",
                        style = MaterialTheme.typography.labelSmall,
                        color = Teal400,
                        fontWeight = FontWeight.Bold
                    )
                    EpistemicBadge(InsightEpistemicType.ESTIMATE)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Rule Engine: ${tax.taxRuleVersion}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate300,
                    fontSize = 10.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Pre-Tax Return (XIRR)", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = tax.preTaxReturnXirr?.let { String.format(Locale.US, "%.2f%%", it) } ?: "N/A",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Column {
                        Text("Est. Post-Tax XIRR", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = tax.estimatedPostTaxReturnXirr?.let { String.format(Locale.US, "%.2f%%", it) } ?: "N/A",
                            style = MaterialTheme.typography.titleLarge,
                            color = Emerald400,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Est. Tax Liability", style = MaterialTheme.typography.labelSmall, color = Slate400)
                        Text(
                            text = FinancialPrivacyManager.formatInrCompact(tax.totalEstimatedTaxLiability, isPrivacyMasked),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFFFBBF24),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 2. Section 112A Tax-Free LTCG Harvesting Opportunity
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFF0FDF4)),
            border = BorderStroke(1.dp, Color(0xFFBBF7D0))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Annual ₹1.25 Lakh Equity LTCG Tax-Harvesting Meter",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(0xFF14532D),
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Harvestable Tax-Free Equity Gain Now: ${FinancialPrivacyManager.formatInr(tax.harvestableTaxFreeLtcg, isPrivacyMasked)} • Potential 12.5% Tax Saved: ${FinancialPrivacyManager.formatInr(tax.potentialTaxSavedByHarvesting, isPrivacyMasked)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF166534),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 3. Capital Gains by Holding Period & Asset Class
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Capital Gains by Holding Period & Rule Schedule",
                    style = MaterialTheme.typography.titleSmall,
                    color = Slate900,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                tax.gainBuckets.forEach { b ->
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(b.bucketName, style = MaterialTheme.typography.bodyMedium, color = Slate900, fontWeight = FontWeight.Bold)
                            Text(b.applicableTaxRateLabel, style = MaterialTheme.typography.labelSmall, color = Color(0xFF0284C7), fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = "Holding Rule: ${b.holdingPeriodRule}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Slate500,
                            fontSize = 10.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Unrealized: ${FinancialPrivacyManager.formatInrCompact(b.unrealizedGain, isPrivacyMasked)} | Realized: ${FinancialPrivacyManager.formatInrCompact(b.realizedGain, isPrivacyMasked)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Slate700
                            )
                            Text(
                                text = "Est. Tax: ${FinancialPrivacyManager.formatInrCompact(b.estimatedTaxInr, isPrivacyMasked)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFD97706),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    HorizontalDivider(color = Slate100)
                }
            }
        }
    }
}

@Composable
fun CustomAdhocReportSectionContent(
    pack: ComprehensiveAnalyticsPack,
    categories: List<CategoryEntity>,
    assets: List<AssetEntity>,
    selectedCategoryIds: Set<String>,
    selectedAssetIds: Set<Long>,
    onToggleCategory: (String) -> Unit,
    onToggleAsset: (Long) -> Unit,
    onClearFilters: () -> Unit,
    onExportCsv: () -> Unit,
    onExportPdf: () -> Unit,
    isPrivacyMasked: Boolean
) {
    val custom = pack.customReport

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Export & Sharing Pack Actions Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "EXPORT & SHARING PACK (PDF & CSV)",
                    style = MaterialTheme.typography.labelSmall,
                    color = Teal400,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Generate an executive 2-page PDF Report Pack (Wealth, Portfolio, Cash Flow, Debt, Liquidity, Goals, Protection, Tax) or export raw tables to CSV.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate300,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onExportPdf,
                        colors = ButtonDefaults.buttonColors(containerColor = Teal500),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "Export PDF Pack", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("PDF Report Pack", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onExportCsv,
                        border = BorderStroke(1.dp, Teal400),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Teal400),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = "Export CSV", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export CSV Table", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 2. Multi-Category & Multi-Asset Filter Selector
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
                        text = "Ad-Hoc Multi-Category & Multi-Asset Filter",
                        style = MaterialTheme.typography.titleSmall,
                        color = Slate900,
                        fontWeight = FontWeight.Bold
                    )
                    if (selectedCategoryIds.isNotEmpty() || selectedAssetIds.isNotEmpty()) {
                        TextButton(onClick = onClearFilters) {
                            Text("Reset All", fontSize = 11.sp)
                        }
                    }
                }
                Text(
                    text = "Select categories or individual holdings to slice period-over-period performance (${custom.periodALabel} → ${custom.periodBLabel}):",
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate500
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategoryIds.contains(cat.id),
                            onClick = { onToggleCategory(cat.id) },
                            label = { Text("${cat.icon} ${cat.name}", fontSize = 11.sp) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    assets.take(20).forEach { asset ->
                        FilterChip(
                            selected = selectedAssetIds.contains(asset.id),
                            onClick = { onToggleAsset(asset.id) },
                            label = { Text(asset.name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }
        }

        // 3. Filtered Ad-Hoc Comparison Results
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Slate200)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Filtered Selection Summary (${custom.matchingAssets.size} Holdings)",
                    style = MaterialTheme.typography.titleSmall,
                    color = Slate900,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SummaryStatBox(
                        title = custom.periodALabel,
                        value = FinancialPrivacyManager.formatInrCompact(custom.filteredValuePeriodA, isPrivacyMasked),
                        subtitle = "Baseline Period",
                        valueColor = Slate800,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatBox(
                        title = custom.periodBLabel,
                        value = FinancialPrivacyManager.formatInrCompact(custom.filteredValuePeriodB, isPrivacyMasked),
                        subtitle = (if (custom.filteredChangeInr >= 0) "+" else "") + FinancialPrivacyManager.formatInrCompact(custom.filteredChangeInr, isPrivacyMasked),
                        valueColor = if (custom.filteredChangeInr >= 0) Color(0xFF16A34A) else Color(0xFFDC2626),
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                custom.matchingAssets.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.asset.name, style = MaterialTheme.typography.bodySmall, color = Slate900, fontWeight = FontWeight.SemiBold)
                            Text(item.categoryName, style = MaterialTheme.typography.labelSmall, color = Slate500, fontSize = 10.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${FinancialPrivacyManager.formatInrCompact(item.valueA, isPrivacyMasked)} → ${FinancialPrivacyManager.formatInrCompact(item.valueB, isPrivacyMasked)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Slate900,
                                fontWeight = FontWeight.Bold
                            )
                            val isPos = item.diffAmount >= 0
                            Text(
                                text = "${if (isPos) "+" else ""}${FinancialPrivacyManager.formatInrCompact(item.diffAmount, isPrivacyMasked)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isPos) Color(0xFF16A34A) else Color(0xFFDC2626),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    HorizontalDivider(color = Slate100)
                }
            }
        }
    }
}
