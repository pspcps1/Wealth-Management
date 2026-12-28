package com.example.ui.screens.reports

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.entity.MonthlySnapshotEntity
import com.example.domain.model.ReportCategoryTab
import com.example.domain.model.ReportTimeGranularity
import com.example.ui.theme.*
import com.example.util.FinancialPrivacyManager
import com.example.util.ReportPackExporter
import java.text.DateFormatSymbols

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    onNavigateBack: () -> Unit,
    viewModel: ReportsViewModel = viewModel(),
    profileName: String = "Household",
    onSelectMonth: (String) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isPrivacyMasked by FinancialPrivacyManager.isPrivacyMasked.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pack = uiState.analyticsPack

    Scaffold(
        topBar = {
            Surface(
                color = HighDensityBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("reports_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = HighDensityTextPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Reports",
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                                fontWeight = FontWeight.ExtraBold,
                                color = HighDensityTextPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = "$profileName · ${uiState.periodBId}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = HighDensityTextSecondary,
                                maxLines = 1
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = { FinancialPrivacyManager.togglePrivacyMask() },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("reports_privacy_toggle")
                        ) {
                            Icon(
                                imageVector = if (isPrivacyMasked) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "Toggle Privacy Masking",
                                tint = if (isPrivacyMasked) HighDensityPrimary else Slate700,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        if (pack != null) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White,
                                border = BorderStroke(1.dp, Slate200),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        ReportPackExporter.exportAndShareCsv(
                                            context = context,
                                            pack = pack,
                                            activeCategory = uiState.activeCategory
                                        )
                                    }
                                    .testTag("reports_export_csv_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.TableView,
                                        contentDescription = "Export CSV",
                                        tint = Slate700,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "CSV",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = Slate800
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = HighDensityPrimary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        ReportPackExporter.exportAndSharePdfPack(
                                            context = context,
                                            pack = pack
                                        )
                                    }
                                    .testTag("reports_export_pdf_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PictureAsPdf,
                                        contentDescription = "Export PDF Report Pack",
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "PDF",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        containerColor = HighDensityBg
    ) { paddingValues ->
        if (uiState.snapshots.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Add at least one monthly entry to generate comprehensive reports & insights.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Slate500
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp)
            ) {
                // 1. Sovereign Executive Period & Time Granularity Controls Card
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = SovereignNavy),
                        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(HeroCardGradient)
                                .padding(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ReportTimeGranularity.entries.forEach { gran ->
                                        val selected = uiState.timeGranularity == gran
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (selected) Emerald500 else Color.White.copy(alpha = 0.1f),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { viewModel.selectTimeGranularity(gran) }
                                                .testTag("granularity_${gran.name.lowercase()}")
                                        ) {
                                            Text(
                                                text = gran.shortLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    PeriodDropdownBox(
                                        label = "Baseline (From)",
                                        selectedId = uiState.periodAId,
                                        snapshots = uiState.snapshots,
                                        onSelect = { viewModel.setPeriodA(it) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        imageVector = Icons.Default.CompareArrows,
                                        contentDescription = "Compare",
                                        tint = Emerald300,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    PeriodDropdownBox(
                                        label = "Active Period (To)",
                                        selectedId = uiState.periodBId,
                                        snapshots = uiState.snapshots,
                                        onSelect = { viewModel.setPeriodB(it); onSelectMonth(it) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    InvestmentFilter(uiState, viewModel::filterInvestments)
                }

                // 2. Scrollable 10-Tab Report Category Bar (Insights Hub + 9 Core Categories)
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReportCategoryTab.entries.forEach { tab ->
                            val isSelected = uiState.activeCategory == tab
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) HighDensityPrimary else Color.White,
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isSelected) HighDensityPrimary else Slate200
                                ),
                                shadowElevation = if (isSelected) 2.dp else 0.dp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { viewModel.selectCategoryTab(tab) }
                                    .testTag("report_tab_${tab.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (tab == ReportCategoryTab.INSIGHTS) "Summary" else tab.title.substringAfter(". "),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isSelected) Color.White else Slate700,
                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Active Report Category Content
                if (pack == null && uiState.isLoading) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Teal600)
                        }
                    }
                } else if (pack != null) {
                    // Show a contextual insight banner at the top of specific tabs
                    if (uiState.activeCategory != ReportCategoryTab.INSIGHTS) {
                        val relevantInsight = pack.insights.firstOrNull { it.targetCategory == uiState.activeCategory }
                        if (relevantInsight != null) {
                            item {
                                InsightCardItem(
                                    insight = relevantInsight,
                                    isPrivacyMasked = isPrivacyMasked,
                                    onClick = { viewModel.selectCategoryTab(ReportCategoryTab.INSIGHTS) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    item {
                        when (uiState.activeCategory) {
                            ReportCategoryTab.INSIGHTS -> InsightsHubTabContent(
                                pack = pack,
                                isPrivacyMasked = isPrivacyMasked,
                                onSelectCategory = { viewModel.selectCategoryTab(it) }
                            )
                            ReportCategoryTab.CATEGORIES -> CategoryDetails(pack.performanceByCategory, pack.investmentCategory)
                            ReportCategoryTab.FORECAST -> pack.plan?.let { ProjectionPanel(it) }
                            ReportCategoryTab.WEALTH -> WealthReportSectionContent(
                                pack = pack,
                                isPrivacyMasked = isPrivacyMasked
                            )
                            ReportCategoryTab.PORTFOLIO -> PortfolioReportSectionContent(
                                pack = pack,
                                isPrivacyMasked = isPrivacyMasked,
                                targetAllocations = uiState.targetAllocations,
                                onUpdateTargetAllocations = { viewModel.updateTargetAllocations(it) },
                                onResetTargetAllocations = { viewModel.resetDefaultTargetAllocations() }
                            )
                            ReportCategoryTab.CASH_FLOW -> if (pack.investmentCategory != null) {
                                InvestmentCashFlow(pack.cashFlowReport)
                            } else CashFlowReportSectionContent(
                                pack = pack,
                                isPrivacyMasked = isPrivacyMasked
                            )
                            ReportCategoryTab.DEBT -> DebtReportSectionContent(
                                pack = pack,
                                dsrThresholdPercent = uiState.dsrThresholdPercent,
                                onUpdateDsrThreshold = { viewModel.updateDsrThreshold(it) },
                                isPrivacyMasked = isPrivacyMasked
                            )
                            ReportCategoryTab.LIQUIDITY -> LiquidityReportSectionContent(
                                pack = pack,
                                targetRunwayMonths = uiState.targetRunwayMonths,
                                includeNearCash = uiState.includeNearCashInRunway,
                                includeDebtBurn = uiState.includeDebtInRunwayBurn,
                                onUpdateTargetRunway = { viewModel.updateTargetRunwayMonths(it) },
                                onToggleNearCash = { viewModel.toggleNearCashInRunway(it) },
                                onToggleDebtBurn = { viewModel.toggleDebtInRunwayBurn(it) },
                                isPrivacyMasked = isPrivacyMasked
                            )
                            ReportCategoryTab.GOALS_FIRE -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                pack.plan?.let { FireScenario(it) }
                                GoalsFireReportSectionContent(pack = pack, isPrivacyMasked = isPrivacyMasked)
                            }
                            ReportCategoryTab.PROTECTION -> ProtectionReportSectionContent(
                                pack = pack,
                                isPrivacyMasked = isPrivacyMasked
                            )
                            ReportCategoryTab.TAX -> TaxComplianceReportSectionContent(
                                pack = pack,
                                isPrivacyMasked = isPrivacyMasked
                            )
                            ReportCategoryTab.CUSTOM_ADHOC -> CustomAdhocReportSectionContent(
                                pack = pack,
                                categories = uiState.categories.filter { uiState.filterId == null || it.id == uiState.filterId },
                                assets = uiState.assets.filter { uiState.filterId == null || it.categoryId == uiState.filterId },
                                selectedCategoryIds = uiState.customSelectedCategoryIds,
                                selectedAssetIds = uiState.customSelectedAssetIds,
                                onToggleCategory = { viewModel.toggleCustomCategoryFilter(it) },
                                onToggleAsset = { viewModel.toggleCustomAssetFilter(it) },
                                onClearFilters = { viewModel.clearCustomFilters() },
                                onExportCsv = {
                                    ReportPackExporter.exportAndShareCsv(
                                        context = context,
                                        pack = pack,
                                        activeCategory = uiState.activeCategory
                                    )
                                },
                                onExportPdf = {
                                    ReportPackExporter.exportAndSharePdfPack(
                                        context = context,
                                        pack = pack
                                    )
                                },
                                isPrivacyMasked = isPrivacyMasked
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodDropdownBox(
    label: String,
    selectedId: String,
    snapshots: List<MonthlySnapshotEntity>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedSnap = snapshots.find { it.id == selectedId }
    val displayLabel = selectedSnap?.let {
        val m = DateFormatSymbols().shortMonths.getOrNull(it.month - 1) ?: ""
        "$m ${it.year}"
    } ?: selectedId

    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = Slate50,
            border = BorderStroke(1.dp, Slate200),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { expanded = true }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = Slate500, fontSize = 9.sp)
                    Text(displayLabel, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = Slate900)
                }
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = Slate500, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            snapshots.sortedWith(compareByDescending<MonthlySnapshotEntity> { it.year }.thenByDescending { it.month }).forEach { snap ->
                val m = DateFormatSymbols().shortMonths.getOrNull(snap.month - 1) ?: ""
                DropdownMenuItem(
                    text = { Text("$m ${snap.year}", fontWeight = if (snap.id == selectedId) FontWeight.Bold else FontWeight.Normal) },
                    onClick = {
                        onSelect(snap.id)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun InvestmentFilter(state: ReportsUiState, choose: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selected = state.investmentOptions.find { it.id == state.filterId }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                OutlinedButton({ expanded = true }, Modifier.fillMaxWidth().testTag("report_category_filter"),
                    shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White)) {
                    Icon(Icons.Default.FilterList, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Category · ${selected?.name ?: "Overall"}", Modifier.weight(1f))
                    Icon(Icons.Default.ExpandMore, null)
                }
                DropdownMenu(expanded, { expanded = false }) {
                    DropdownMenuItem({ Text("Overall") }, { expanded = false; choose(null) })
                    if (state.investmentOptions.isEmpty()) {
                        DropdownMenuItem({ Text("No investments recorded through this month") }, {}, enabled = false)
                    }
                    state.investmentOptions.forEach { category ->
                        DropdownMenuItem(text = { Text(category.name) },
                            modifier = Modifier.testTag("report_filter_${category.id}"),
                            onClick = { expanded = false; choose(category.id) })
                    }
                }
            }
            if (selected != null) IconButton({ choose(null) }, Modifier.testTag("report_filter_reset")) {
                Icon(Icons.Default.Close, "Clear investment filter")
            }
        }
        if (selected != null && state.activeCategory.profileOnly()) {
            Text("This report and its exports use the full profile. Your investment filter resumes on the other tabs.",
                style = MaterialTheme.typography.bodySmall, color = HighDensityTextSecondary)
        }
    }
}
