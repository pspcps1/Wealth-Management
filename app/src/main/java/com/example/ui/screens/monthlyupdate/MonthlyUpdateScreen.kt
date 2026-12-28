package com.example.ui.screens.monthlyupdate

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.AssetEntity
import com.example.data.local.entity.AssetMonthlyValueEntity
import com.example.domain.finance.countsForReturns
import com.example.domain.finance.statementClose
import com.example.ui.screens.portfolio.TradeEditor
import com.example.ui.components.CurrencyFormatter
import com.example.util.GoalTagHelper
import com.example.ui.components.DateFieldWithPicker
import com.example.ui.components.GlobalPrivacyEyeButton
import com.example.ui.components.IconMapper
import com.example.ui.components.MonthPickerBottomSheet
import com.example.ui.components.SnapshotImportDialog
import com.example.ui.components.MathAmountTextField
import com.example.util.MathExpressionEvaluator
import com.example.ui.theme.*
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.data.local.entity.Investor
import com.example.ui.screens.home.Amount
import com.example.ui.screens.home.Choice
import com.example.ui.screens.home.Hint
import com.example.ui.screens.home.amount
import com.example.ui.screens.home.input
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthlyUpdateScreen(
    viewModel: MonthlyUpdateViewModel,
    person: Investor? = null,
    people: List<Investor> = listOf(Investor()),
    onSelectMonth: (String) -> Unit = {},
    onNavigateBack: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showMonthPicker by remember { mutableStateOf(false) }
    var showAddAssetDialog by remember { mutableStateOf(false) }
    var assetToEdit by remember { mutableStateOf<AssetEntity?>(null) }
    var tradeAssetId by remember(state.selectedSnapshotId) { mutableStateOf<Long?>(null) }
    state.assetEntries.firstOrNull { it.asset.id == tradeAssetId }?.let { entry ->
        TradeEditor(entry.asset, state.selectedSnapshotId, entry.currentValueDouble, entry.investedAmountDouble,
            MathExpressionEvaluator.evaluate(entry.contributions), MathExpressionEvaluator.evaluate(entry.withdrawals),
            viewModel::trades, viewModel::record) { tradeAssetId = null }
    }
    var showImportDialog by remember { mutableStateOf(false) }
    var showTransferDialog by remember { mutableStateOf(false) }
    var transferFromAssetId by remember { mutableStateOf<Long?>(null) }
    var assetToDelete by remember { mutableStateOf<AssetEntity?>(null) }
    var expandedCategoryIds by remember { mutableStateOf(setOf<String>()) }
    var expandedCapitalFlowAssetIds by remember { mutableStateOf(setOf<Long>()) }

    LaunchedEffect(state.saveSuccessMessage) {
        state.saveSuccessMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSuccessMessage()
        }
    }

    val currentTotal = remember(state.assetEntries) {
        state.assetEntries.sumOf { it.currentValueDouble }
    }
    val previousTotal = remember(state.assetEntries) {
        state.assetEntries.sumOf { it.previousValue }
    }
    val updatedCount = remember(state.assetEntries) {
        state.assetEntries.count { it.isUpdated }
    }
    val totalAssets = state.assetEntries.size

    val groupedEntries = remember(state.assetEntries) {
        state.assetEntries.groupBy { it.category }
    }

    val allActiveAssets = remember(state.assetEntries) {
        state.assetEntries.map { it.asset }
    }
    val currentValuesMap = remember(state.assetEntries) {
        state.assetEntries.associate { it.asset.id to (it.enteredValue.toDoubleOrNull() ?: it.previousValue) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HighDensityBg)
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // Header Bar
            Surface(
                color = HighDensityBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 8.dp, end = 12.dp, top = 6.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.size(38.dp).testTag("btn_back_to_dashboard")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = HighDensityTextPrimary
                            )
                        }

                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text(
                                text = person?.let { "Entry · ${it.name}" } ?: "Monthly Entry",
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                                fontWeight = FontWeight.Bold,
                                color = HighDensityTextPrimary,
                                maxLines = 1
                            )
                            val snapLabel = state.selectedSnapshotId.let { id ->
                                val parts = id.split("-")
                                val m = parts.getOrNull(1)?.toIntOrNull() ?: 1
                                val y = parts.getOrNull(0) ?: ""
                                "${DateFormatSymbols().months.getOrNull(m - 1) ?: m} $y"
                            }
                            Text(
                                text = "Updating $snapLabel",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = HighDensityPrimary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlobalPrivacyEyeButton(
                            size = 36.dp,
                            iconSize = 18.dp,
                            testTag = "btn_monthly_privacy_eye"
                        )

                        Button(
                            onClick = { 
                                transferFromAssetId = null
                                showTransferDialog = true 
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HighDensityPrimaryContainer,
                                contentColor = HighDensityOnPrimaryContainer
                            ),
                            border = BorderStroke(1.dp, HighDensityPillBorder),
                            modifier = Modifier.height(36.dp).testTag("btn_transfer_top")
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = "Transfer", tint = HighDensityOnPrimaryContainer, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("Transfer", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }

                        Surface(
                            shape = CircleShape,
                            color = HighDensityPrimary,
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable { showAddAssetDialog = true }
                                .testTag("btn_add_asset_top")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Add New Asset",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Lazy Column with Asset Entries
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp)
            ) {
            // Unified Snapshot Month, Progress & Quick Actions Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(brush = HeroCardGradient)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Month Picker Chip
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showMonthPicker = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CalendarMonth,
                                            contentDescription = null,
                                            tint = Color(0xFF5EEAD4),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        val currentSnapshot = state.snapshots.find { it.id == state.selectedSnapshotId }
                                        val isAutoCopied = currentSnapshot != null && !currentSnapshot.isReviewed
                                        Column {
                                            Text(
                                                text = "ACTIVE SNAPSHOT",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.6.sp),
                                                color = Color.White.copy(alpha = 0.72f),
                                                fontWeight = FontWeight.Bold
                                            )
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(
                                                    text = state.selectedSnapshotId.ifEmpty { "Select Month" },
                                                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = Color.White,
                                                    maxLines = 1
                                                )
                                                if (isAutoCopied) {
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = Color(0xFFF59E0B),
                                                        modifier = Modifier.padding(start = 2.dp)
                                                    ) {
                                                        Text(
                                                            text = "AUTO-COPIED",
                                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = Color.White,
                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Icon(
                                        Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            // Progress Badge
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "Progress",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.75f)
                                    )
                                    Text(
                                        text = "$updatedCount / $totalAssets",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = if (updatedCount == totalAssets && totalAssets > 0) Color(0xFF10B981) else Color.White.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = if (totalAssets > 0) "${(updatedCount * 100) / totalAssets}%" else "0%",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }

                        // Equal-width Action Row: Copy Previous & Apply SIPs/EMIs
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { viewModel.copyPreviousMonthValues() }
                                    .testTag("btn_copy_previous")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.ContentCopy,
                                        contentDescription = null,
                                        tint = Color(0xFF93C5FD),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Copy Prev Month",
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF10B981).copy(alpha = 0.25f),
                                border = BorderStroke(1.dp, Color(0xFF6EE7B7).copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { viewModel.applyMonthlySipsAndEmis() }
                                    .testTag("btn_auto_apply_sips_emis")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.Bolt,
                                        contentDescription = "Apply SIPs & EMIs",
                                        tint = Color(0xFF6EE7B7),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Apply SIPs/EMIs",
                                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.5.sp),
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Auto-Copied from previous month indicator banner
            val currentSnap = state.snapshots.find { it.id == state.selectedSnapshotId }
            if (currentSnap != null && !currentSnap.isReviewed) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFFFEF3C7),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("banner_auto_copied_notice")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFFF59E0B).copy(alpha = 0.2f),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = "Auto-copied notice",
                                        tint = Color(0xFFD97706),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-copied from previous month • Unreviewed",
                                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.5.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF92400E)
                                )
                                Text(
                                    text = "Values were carried forward automatically so your history has no gaps. Review your balances and click 'Save Monthly Snapshot' to confirm.",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = Color(0xFFB45309)
                                )
                            }
                        }
                    }
                }
            }

            // Category Show / Hide Quick Bar
            if (groupedEntries.isNotEmpty()) {
                item {
                    val allExpanded = groupedEntries.keys.all { expandedCategoryIds.contains(it.id) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CATEGORIES (${groupedEntries.size})",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            fontWeight = FontWeight.Bold,
                            color = HighDensityTextSecondary
                        )

                        TextButton(
                            onClick = {
                                expandedCategoryIds = if (allExpanded) {
                                    emptySet()
                                } else {
                                    groupedEntries.keys.map { it.id }.toSet()
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = if (allExpanded) Icons.Default.UnfoldLess else Icons.Default.UnfoldMore,
                                contentDescription = null,
                                tint = HighDensityPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (allExpanded) "Collapse All" else "Expand All",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = HighDensityPrimary
                            )
                        }
                    }
                }
            }

            if (state.assetEntries.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, HighDensityCardBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "No assets added yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = HighDensityTextPrimary
                            )
                            Text(
                                text = "Add your first asset (e.g. Parag Parikh Flexi Cap, HDFC Bank, EPF, NPS) to enter monthly values.",
                                style = MaterialTheme.typography.bodySmall,
                                color = HighDensityTextSecondary,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                            Button(
                                onClick = { showAddAssetDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = HighDensityPrimary)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add New Asset")
                            }
                        }
                    }
                }
            } else {
                // Grouped by Category Cards
                groupedEntries.forEach { (category, entries) ->
                    val isExpanded = expandedCategoryIds.contains(category.id)
                    val catSubtotal = entries.sumOf { it.enteredValue.toDoubleOrNull() ?: 0.0 }
                    val catColor = IconMapper.parseColor(category.colorHex)

                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, Color(0xFFF1F5F9)),
                            shadowElevation = 1.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                // Category Header (Clickable for Show / Hide)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            expandedCategoryIds = if (expandedCategoryIds.contains(category.id)) {
                                                expandedCategoryIds - category.id
                                            } else {
                                                expandedCategoryIds + category.id
                                            }
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = catColor.copy(alpha = 0.15f),
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = IconMapper.getIcon(category.iconName),
                                                contentDescription = null,
                                                tint = catColor,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = category.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = HighDensityTextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )

                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = CurrencyFormatter.formatInr(catSubtotal),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = HighDensityPrimary
                                        )
                                        Icon(
                                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = null,
                                            tint = HighDensityTextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                if (isExpanded) {
                                    HorizontalDivider(color = Color(0xFFF1F5F9))

                                    // Assets in this category
                                    entries.forEach { entry ->
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .clickable { assetToEdit = entry.asset }
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Text(
                                                            text = entry.asset.name,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = HighDensityTextPrimary
                                                        )
                                                        if (entry.asset.status != "ACTIVE") {
                                                            Surface(
                                                                shape = RoundedCornerShape(4.dp),
                                                                color = Color(0xFFE2E8F0)
                                                            ) {
                                                                Text(
                                                                    text = entry.asset.status,
                                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                                                    color = HighDensityTextSecondary,
                                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                    if (entry.previousValue > 0) {
                                                        Text(
                                                            text = "Prev: ${CurrencyFormatter.formatInr(entry.previousValue)}",
                                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                                            color = HighDensityTextSecondary
                                                        )
                                                    }
                                                    if (entry.asset.categoryId == "money_lent" || entry.asset.interestRate > 0 || entry.asset.tenureMonths > 0 || entry.asset.maturityDate.isNotBlank()) {
                                                        val interestTag = if (entry.asset.interestRate > 0) {
                                                            "📈 ${entry.asset.interestRate}% p.a."
                                                        } else if (entry.asset.categoryId == "money_lent") {
                                                            "🤝 Interest-Free (0%)"
                                                        } else null
                                                        val tenureTag = if (entry.asset.tenureMonths > 0) "⏱️ ${entry.asset.tenureMonths}M Tenure" else null
                                                        val dueTag = if (entry.asset.maturityDate.isNotBlank()) "🔔 Due: ${entry.asset.maturityDate}" else null
                                                        val metaParts = listOfNotNull(interestTag, tenureTag, dueTag)
                                                        if (metaParts.isNotEmpty()) {
                                                            Text(
                                                                text = metaParts.joinToString(" • "),
                                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = Color(0xFF0891B2)
                                                            )
                                                        }
                                                    }
                                                }

                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    // Quick Transfer / Reinvest button for this asset
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = HighDensityPrimary.copy(alpha = 0.10f),
                                                        modifier = Modifier
                                                            .clickable {
                                                                transferFromAssetId = entry.asset.id
                                                                showTransferDialog = true
                                                            }
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                        ) {
                                                            Icon(Icons.Default.SwapHoriz, contentDescription = null, tint = HighDensityPrimary, modifier = Modifier.size(13.dp))
                                                            Text(
                                                                text = "Transfer",
                                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                                fontWeight = FontWeight.Bold,
                                                                color = HighDensityPrimary
                                                            )
                                                        }
                                                    }

                                                    // Status Badge
                                                    if (entry.isUpdated) {
                                                        Surface(
                                                            shape = RoundedCornerShape(4.dp),
                                                            color = Color(0xFF22C55E).copy(alpha = 0.15f)
                                                        ) {
                                                            Text(
                                                                text = "Entered",
                                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                                fontWeight = FontWeight.Bold,
                                                                color = Color(0xFF16A34A),
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }

                                                        // Clear Entry Button
                                                        IconButton(
                                                            onClick = { viewModel.clearMonthlyEntry(entry.asset.id) },
                                                            modifier = Modifier.size(24.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Close,
                                                                contentDescription = "Clear Entry",
                                                                tint = Color(0xFF94A3B8),
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }
                                                    } else {
                                                        Surface(
                                                            shape = RoundedCornerShape(4.dp),
                                                            color = Color(0xFFF1F5F9)
                                                        ) {
                                                            Text(
                                                                text = "Pending",
                                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                                color = HighDensityTextSecondary,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }

                                                    // Edit Asset Button
                                                    IconButton(
                                                        onClick = { assetToEdit = entry.asset },
                                                        modifier = Modifier.size(24.dp).testTag("btn_edit_asset_${entry.asset.id}")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Edit,
                                                            contentDescription = "Edit Asset",
                                                            tint = HighDensityPrimary,
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                    }

                                                    // Delete Asset Button
                                                    IconButton(
                                                        onClick = { assetToDelete = entry.asset },
                                                        modifier = Modifier.size(24.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.DeleteOutline,
                                                            contentDescription = "Delete Asset",
                                                            tint = Color(0xFFEF4444),
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            // Individual Full-Width Rows for Current Value and Investment Value
                                            if (entry.isCashAsset) {
                                                // Bank / Cash account: Individual full-width row for Current Balance
                                                MonthlySnapshotAmountField(
                                                    value = entry.enteredValue,
                                                    onValueChange = {
                                                        viewModel.onValueChange(entry.asset.id, it)
                                                        viewModel.onInvestedChange(entry.asset.id, it)
                                                    },
                                                    label = "Current Balance",
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("input_asset_${entry.asset.id}")
                                                )
                                            } else {
                                                // Row 1: Current Value Text Field (Full Width)
                                                MonthlySnapshotAmountField(
                                                    value = entry.enteredValue,
                                                    onValueChange = { viewModel.onValueChange(entry.asset.id, it) },
                                                    label = if (entry.asset.categoryId == "money_lent") "Current Receivable Value" else "Current Value",
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("input_asset_${entry.asset.id}")
                                                )
                                            }

                                            // Real-time Math calculation preview for Current Value
                                            val evalCurrent = remember(entry.enteredValue) {
                                                if (MathExpressionEvaluator.hasExpression(entry.enteredValue)) {
                                                    MathExpressionEvaluator.evaluate(entry.enteredValue)
                                                } else null
                                            }
                                            if (evalCurrent != null) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = Color(0xFFECFDF5),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .clickable {
                                                            val formatted = MathExpressionEvaluator.formatEvaluated(evalCurrent)
                                                            viewModel.onValueChange(entry.asset.id, formatted)
                                                            if (entry.isCashAsset) {
                                                                viewModel.onInvestedChange(entry.asset.id, formatted)
                                                            }
                                                        }
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "Current Value: = ₹${CurrencyFormatter.formatInr(evalCurrent, ignorePrivacy = true).removePrefix("₹")}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color(0xFF059669)
                                                        )
                                                        Text(
                                                            text = "Tap to apply",
                                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = Color(0xFF059669)
                                                        )
                                                    }
                                                }
                                            }

                                            // Row 2: Investment Value Text Field (Full Width)
                                            if (!entry.isCashAsset) {
                                                MonthlySnapshotAmountField(
                                                    value = entry.enteredInvested,
                                                    onValueChange = { viewModel.onInvestedChange(entry.asset.id, it) },
                                                    label = if (entry.asset.categoryId == "money_lent") "Investment / Principal Given" else "Investment Value (Invested Amt)",
                                                    placeholder = entry.enteredValue.ifEmpty { "0" },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("input_invested_${entry.asset.id}")
                                                )

                                                val evalInv = remember(entry.enteredInvested) {
                                                    if (MathExpressionEvaluator.hasExpression(entry.enteredInvested)) {
                                                        MathExpressionEvaluator.evaluate(entry.enteredInvested)
                                                    } else null
                                                }
                                                if (evalInv != null) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = HighDensityPrimaryContainer,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .clickable {
                                                                val formatted = MathExpressionEvaluator.formatEvaluated(evalInv)
                                                                viewModel.onInvestedChange(entry.asset.id, formatted)
                                                            }
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Text(
                                                                text = "Invested: = ₹${CurrencyFormatter.formatInr(evalInv, ignorePrivacy = true).removePrefix("₹")}",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.Bold,
                                                                color = HighDensityPrimary
                                                            )
                                                            Text(
                                                                text = "Tap to apply",
                                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = HighDensityPrimary
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            if (entry.category.countsForReturns() && state.selectedSnapshotId.isNotEmpty()) {
                                                EntryXirr(entry.asset, state.selectedSnapshotId, entry.history,
                                                    entry.draft(state.selectedSnapshotId),
                                                    statement = if (entry.asset.categoryId == "mutual_funds") ({ assetToEdit = entry.asset }) else null
                                                ) { tradeAssetId = entry.asset.id }
                                            }

                                            // Capital Flows (Contributions & Withdrawals) toggle & Individual Save Button Row
                                            val isFlowExpanded = expandedCapitalFlowAssetIds.contains(entry.asset.id)
                                            val cVal = entry.contributions.toDoubleOrNull() ?: 0.0
                                            val wVal = entry.withdrawals.toDoubleOrNull() ?: 0.0
                                            val hasFlows = cVal > 0 || wVal > 0

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .clickable {
                                                                expandedCapitalFlowAssetIds = if (isFlowExpanded) {
                                                                    expandedCapitalFlowAssetIds - entry.asset.id
                                                                } else {
                                                                    expandedCapitalFlowAssetIds + entry.asset.id
                                                                }
                                                            }
                                                            .padding(vertical = 2.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        Icon(
                                                            if (isFlowExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                            contentDescription = null,
                                                            tint = if (hasFlows) HighDensityPrimary else HighDensityTextSecondary,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                        Text(
                                                            text = if (hasFlows) "Capital Flows: +₹${Math.round(cVal)} / -₹${Math.round(wVal)}" else "Adjust Inflows / Redemptions",
                                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                                            fontWeight = if (hasFlows) FontWeight.Bold else FontWeight.Normal,
                                                            color = if (hasFlows) HighDensityPrimary else HighDensityTextSecondary
                                                        )
                                                    }

                                                    // Real-time Gain/Loss Indicator
                                                    if (entry.enteredValue.isNotEmpty() && entry.enteredInvested.isNotEmpty()) {
                                                        val gainLoss = entry.gainLossAmount
                                                        val returnPct = entry.returnPercentage
                                                        val isGain = gainLoss >= 0
                                                        val badgeColor = if (isGain) Color(0xFF16A34A) else Color(0xFFDC2626)
                                                        val badgeBg = if (isGain) Color(0xFF22C55E).copy(alpha = 0.12f) else Color(0xFFEF4444).copy(alpha = 0.12f)

                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = badgeBg
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                            ) {
                                                                Text(
                                                                    text = if (isGain) "📈 Gain: " else "📉 Loss: ",
                                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = badgeColor
                                                                )
                                                                Text(
                                                                    text = "${CurrencyFormatter.formatInr(gainLoss, showSign = true)} (${CurrencyFormatter.formatGrowthPercentage(returnPct)})",
                                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = badgeColor
                                                                )
                                                            }
                                                        }
                                                    }
                                                }

                                                Spacer(modifier = Modifier.width(8.dp))

                                                // Individual Save Button
                                                FilledTonalButton(
                                                    onClick = { viewModel.saveSingleAssetEntry(entry.asset.id) },
                                                    shape = RoundedCornerShape(10.dp),
                                                    colors = ButtonDefaults.filledTonalButtonColors(
                                                        containerColor = HighDensityPrimary,
                                                        contentColor = Color.White
                                                    ),
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                    modifier = Modifier
                                                        .height(38.dp)
                                                        .testTag("btn_save_entry_${entry.asset.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Save,
                                                        contentDescription = "Save ${entry.asset.name}",
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = "Save",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }

                                            if (isFlowExpanded) {
                                                Column(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    MonthlySnapshotAmountField(
                                                        value = entry.contributions,
                                                        onValueChange = { viewModel.onContributionsChange(entry.asset.id, it) },
                                                        label = "Deposit/Inflow (+)",
                                                        modifier = Modifier.fillMaxWidth(),
                                                        prefixText = "+₹ ",
                                                        prefixColor = Color(0xFF16A34A)
                                                    )

                                                    MonthlySnapshotAmountField(
                                                        value = entry.withdrawals,
                                                        onValueChange = { viewModel.onWithdrawalsChange(entry.asset.id, it) },
                                                        label = "Redeemed/Outflow (-)",
                                                        modifier = Modifier.fillMaxWidth(),
                                                        prefixText = "-₹ ",
                                                        prefixColor = Color(0xFFDC2626)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

            // Bottom Action Bar
            Surface(
                color = Color.White,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Entered Total",
                                style = MaterialTheme.typography.labelSmall,
                                color = HighDensityTextSecondary
                            )
                            Text(
                                text = CurrencyFormatter.formatInr(currentTotal),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = HighDensityTextPrimary
                            )
                        }

                        if (previousTotal > 0) {
                            val diff = currentTotal - previousTotal
                            val isPos = diff >= 0
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (isPos) Color(0xFF22C55E).copy(alpha = 0.15f) else Color(0xFFEF4444).copy(alpha = 0.15f)
                            ) {
                                Text(
                                    text = "${if (isPos) "+" else ""}${CurrencyFormatter.formatInr(diff)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isPos) Color(0xFF16A34A) else Color(0xFFDC2626),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { viewModel.saveSnapshotValues() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .testTag("btn_save_snapshot"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = HighDensityPrimary),
                        enabled = !state.isSaving
                    ) {
                        if (state.isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Saving Snapshot...")
                        } else {
                            Icon(Icons.Default.Save, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Save Monthly Snapshot",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 80.dp)
        )
    }

    // Month Picker Modal Sheet
    if (showMonthPicker) {
        MonthPickerBottomSheet(
            snapshots = state.snapshots,
            selectedSnapshotId = state.selectedSnapshotId,
            onSnapshotSelected = { viewModel.selectSnapshot(it); onSelectMonth(it) },
            onCreateSnapshot = { y, m -> viewModel.createNewSnapshot(y, m) },
            onDeleteSnapshot = { viewModel.deleteSnapshot(it) },
            onDismiss = { showMonthPicker = false }
        )
    }

    // Delete Asset Confirmation Dialog
    if (assetToDelete != null) {
        val asset = assetToDelete!!
        AlertDialog(
            onDismissRequest = { assetToDelete = null },
            shape = RoundedCornerShape(16.dp),
            containerColor = Color.White,
            title = {
                Text(
                    text = "Delete Asset Holding?",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = HighDensityTextPrimary
                )
            },
            text = {
                Text(
                    text = "Are you sure you want to delete '${asset.name}'? This will permanently remove this asset and all its historical valuations from your portfolio.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = HighDensityTextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteAsset(asset)
                        assetToDelete = null
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) {
                    Text("Delete Asset", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { assetToDelete = null }) {
                    Text("Cancel", color = HighDensityTextSecondary)
                }
            }
        )
    }

    // Add / Edit Asset Dialog
    if (showAddAssetDialog || assetToEdit != null) {
        val editingAsset = assetToEdit
        val existingEntry = editingAsset?.let { a -> state.assetEntries.firstOrNull { it.asset.id == a.id } }

        val defaultStartDate = if (state.selectedSnapshotId.isNotBlank()) "${state.selectedSnapshotId}-01"
            else SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        var assetName by remember(editingAsset) { mutableStateOf(editingAsset?.name ?: "") }
        var selectedCatId by remember(editingAsset) { mutableStateOf(editingAsset?.categoryId ?: state.categories.firstOrNull()?.id ?: "mutual_funds") }
        var assetStatus by remember(editingAsset) { mutableStateOf(editingAsset?.status ?: "ACTIVE") }
        var assetInvestmentDate by remember(editingAsset, selectedCatId == "mutual_funds") {
            mutableStateOf(editingAsset?.investmentDate?.takeIf { it.isNotBlank() }
                ?: if (selectedCatId == "mutual_funds") "" else defaultStartDate)
        }
        var initialAmount by remember(editingAsset) {
            mutableStateOf(existingEntry?.enteredValue ?: "")
        }
        var initialInvested by remember(editingAsset) {
            mutableStateOf(
                if (editingAsset != null && editingAsset.initialInvestedAmount > 0) editingAsset.initialInvestedAmount.input()
                else existingEntry?.enteredInvested ?: ""
            )
        }
        var rateText by remember(editingAsset, state.selectedSnapshotId) {
            mutableStateOf(existingEntry?.statementXirr?.toString().orEmpty())
        }
        val fundSelected = selectedCatId == "mutual_funds"
        val statementRate = if (fundSelected) rateText.trim().removeSuffix("%").toDoubleOrNull() else null
        val statementDate = statementRate?.let {
            statementClose(state.selectedSnapshotId, existingEntry?.statementAsOf).toString()
        }
        var expandAdvancedYield by remember(editingAsset) {
            mutableStateOf(
                (editingAsset != null && (editingAsset.interestRate > 0 || editingAsset.installmentAmount > 0 || editingAsset.payoutFrequency != "NONE" || editingAsset.maturityDate.isNotEmpty()))
            )
        }
        var assetInterestRate by remember(editingAsset) {
            mutableStateOf(if (editingAsset != null && editingAsset.interestRate > 0) editingAsset.interestRate.toString() else "")
        }
        var assetTenureMonths by remember(editingAsset) {
            mutableStateOf(if (editingAsset != null && editingAsset.tenureMonths > 0) editingAsset.tenureMonths.toString() else "")
        }
        var isWithInterest by remember(editingAsset, selectedCatId) {
            mutableStateOf((editingAsset?.interestRate ?: 0.0) > 0.0)
        }
        var assetPayoutFrequency by remember(editingAsset) {
            mutableStateOf(editingAsset?.payoutFrequency ?: "NONE")
        }
        var owner by remember(editingAsset) { mutableStateOf(editingAsset?.ownerId ?: person?.id ?: "self") }
        var face by remember(editingAsset) { mutableStateOf(editingAsset?.faceValue?.input().orEmpty()) }
        var first by remember(editingAsset) { mutableStateOf(editingAsset?.firstCouponDate.orEmpty()) }
        var withholding by remember(editingAsset) { mutableStateOf(editingAsset?.tdsPercent?.input().orEmpty()) }
        var dayCount by remember(editingAsset) { mutableStateOf(editingAsset?.dayCount ?: "PERIODIC") }
        var compound by remember(editingAsset) { mutableStateOf(editingAsset?.compoundingFrequency ?: "QUARTERLY") }
        var repayments by remember(editingAsset) { mutableStateOf(editingAsset?.principalPayoutFrequency ?: "QUARTERLY") }
        var assetPrincipalPayoutPercent by remember(editingAsset) {
            mutableStateOf(if (editingAsset != null && editingAsset.principalPayoutPercent > 0) editingAsset.principalPayoutPercent.toString() else "")
        }
        var isRecurringDeposit by remember(editingAsset) {
            mutableStateOf(editingAsset?.installmentAmount != null && editingAsset.installmentAmount > 0)
        }
        var assetInstallmentAmount by remember(editingAsset) {
            mutableStateOf(if (editingAsset != null && editingAsset.installmentAmount > 0) editingAsset.installmentAmount.toLong().toString() else "")
        }
        var assetInstallmentFrequency by remember(editingAsset) {
            mutableStateOf(editingAsset?.installmentFrequency?.ifEmpty { "MONTHLY" } ?: "MONTHLY")
        }
        var assetMaturityDate by remember(editingAsset) {
            mutableStateOf(editingAsset?.maturityDate ?: "")
        }
        var selectedGoalId by remember(editingAsset) {
            mutableStateOf(GoalTagHelper.extractExplicitGoalId(editingAsset?.notes ?: "") ?: "AUTO")
        }
        var assetNotes by remember(editingAsset) {
            mutableStateOf(GoalTagHelper.stripGoalTag(editingAsset?.notes ?: ""))
        }

        val isMoneyLentCat = selectedCatId == "money_lent"

        val periodic = assetPayoutFrequency !in listOf("NONE", "AT_MATURITY")
        val start = runCatching { LocalDate.parse(assetInvestmentDate.ifBlank { defaultStartDate }) }.getOrNull()
        val end = runCatching { LocalDate.parse(assetMaturityDate) }.getOrNull()
        val coupon = runCatching { LocalDate.parse(first) }.getOrNull()
        val validTerms = start != null && (selectedCatId != "mutual_funds" ||
            ((rateText.isBlank() || statementRate != null && statementRate.isFinite() && statementRate >= -100) &&
                (assetInvestmentDate.isBlank() || start <= LocalDate.now() && start.toString().take(7) <= state.selectedSnapshotId) &&
                (MathExpressionEvaluator.evaluate(initialInvested) ?: 0.0) > 0 &&
                (statementRate == null || MathExpressionEvaluator.evaluate(initialAmount) != null))) && (end == null && assetMaturityDate.isBlank() || end != null && end > start) &&
            (!periodic || first.isBlank() || coupon != null && coupon > start && (end == null || coupon <= end)) &&
            listOf(withholding, assetInterestRate, assetPrincipalPayoutPercent).all { (it.amount() ?: -1.0) in 0.0..100.0 } &&
            face.amount() != null

        fun computeExpectedReturnDate(startDateStr: String, months: Int): String {
            if (months <= 0) return ""
            return try {
                val parts = startDateStr.trim().split("-")
                if (parts.size >= 2) {
                    val y = parts[0].toInt()
                    val m = parts[1].toInt()
                    val d = if (parts.size >= 3) parts[2].toInt().coerceIn(1, 28) else 1
                    val cal = java.util.Calendar.getInstance()
                    cal.set(y, m - 1, d)
                    cal.add(java.util.Calendar.MONTH, months)
                    String.format(
                        Locale.US,
                        "%04d-%02d-%02d",
                        cal.get(java.util.Calendar.YEAR),
                        cal.get(java.util.Calendar.MONTH) + 1,
                        cal.get(java.util.Calendar.DAY_OF_MONTH)
                    )
                } else ""
            } catch (_: Exception) {
                ""
            }
        }

        ModalBottomSheet(
            onDismissRequest = {
                showAddAssetDialog = false
                assetToEdit = null
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color.White,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                editingAsset != null && isMoneyLentCat -> "Edit Money Given / Lent"
                                editingAsset != null -> "Edit Asset / Holding"
                                isMoneyLentCat -> "Add Money Given / Lent"
                                else -> "Add New Asset / Holding"
                            },
                            fontWeight = FontWeight.ExtraBold,
                            style = MaterialTheme.typography.titleLarge,
                            color = HighDensityTextPrimary
                        )
                        Text(
                            text = "Configure category, valuation, cost basis & goal tags",
                            style = MaterialTheme.typography.bodySmall,
                            color = HighDensityTextSecondary
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = HighDensityPrimaryContainer
                    ) {
                        Text(
                            text = if (editingAsset != null) "ID #${editingAsset.id}" else "New Holding",
                            style = MaterialTheme.typography.labelSmall,
                            color = HighDensityPrimary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                HorizontalDivider(color = Color(0xFFE2E8F0))
                    // Section 1 Header
                    Text(
                        text = "1. CATEGORY & IDENTITY",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        fontWeight = FontWeight.ExtraBold,
                        color = HighDensityPrimary
                    )

                    if (editingAsset == null && person == null && people.size > 1) {
                        Choice("Investment owner", people.find { it.id == owner }?.name ?: "Me", people.map { it.name }) {
                            owner = people[it].id
                        }
                    }
                    // Category Selection
                    var catDropdownExpanded by remember { mutableStateOf(false) }
                    val selectedCategoryName = state.categories.firstOrNull { it.id == selectedCatId }?.name ?: selectedCatId

                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = selectedCategoryName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Asset Category") },
                            trailingIcon = {
                                Icon(
                                    imageVector = if (catDropdownExpanded) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    tint = HighDensityTextPrimary
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("select_modal_category"),
                            shape = RoundedCornerShape(10.dp)
                        )

                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { catDropdownExpanded = true }
                        )

                        DropdownMenu(
                            expanded = catDropdownExpanded,
                            onDismissRequest = { catDropdownExpanded = false }
                        ) {
                            state.categories.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat.name) },
                                    onClick = {
                                        selectedCatId = cat.id
                                        catDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    // Name
                    OutlinedTextField(
                        value = assetName,
                        onValueChange = { assetName = it },
                        label = { Text(if (isMoneyLentCat) "Person / Borrower Name *" else "Asset / Holding Name *") },
                        placeholder = {
                            Text(
                                if (isMoneyLentCat) "e.g. Rahul Sharma, Friend - Medical Help"
                                else "e.g. Parag Parikh Flexi Cap, HDFC FD"
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("input_modal_asset_name"),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp)
                    )

                    // Status selection
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Status", style = MaterialTheme.typography.labelSmall, color = HighDensityTextSecondary)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf("ACTIVE", "INACTIVE", "CLOSED").forEach { statusOption ->
                                val isSelected = assetStatus == statusOption
                                val statusDisplay = if (isMoneyLentCat) {
                                    when (statusOption) {
                                        "ACTIVE" -> "ACTIVE"
                                        "CLOSED" -> "RETURNED"
                                        else -> statusOption
                                    }
                                } else statusOption
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (isSelected) HighDensityPrimaryContainer else Color(0xFFF1F5F9),
                                    border = BorderStroke(1.dp, if (isSelected) HighDensityPrimary else Color(0xFFE2E8F0)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { assetStatus = statusOption }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = statusDisplay,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) HighDensityOnPrimaryContainer else HighDensityTextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Section 2 Header
                    HorizontalDivider(color = Color(0xFFE2E8F0), modifier = Modifier.padding(vertical = 2.dp))
                    Text(
                        text = "2. VALUATION & COST BASIS",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        fontWeight = FontWeight.ExtraBold,
                        color = HighDensityPrimary
                    )

                    // Valuation & Invested Amount (Separate Full-Width Rows)
                    val selectedCategory = state.categories.firstOrNull { it.id == selectedCatId }
                    val isBankOrCash = selectedCategory?.groupType in setOf("CASH", "BENEFIT") || selectedCatId == "bank_balance" || selectedCatId == "cash"

                    if (isBankOrCash) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            MathAmountTextField(
                                value = initialAmount,
                                onValueChange = {
                                    initialAmount = it
                                    initialInvested = it
                                },
                                label = "Current Bank Balance *",
                                placeholder = "e.g. 75000 + 25000",
                                testTag = "input_modal_current_value",
                                modifier = Modifier.fillMaxWidth()
                            )

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFF1F5F9),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        tint = HighDensityTextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "For bank accounts & cash, current balance is sufficient (no separate invested amount needed).",
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                        color = HighDensityTextSecondary
                                    )
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            MathAmountTextField(
                                value = initialAmount,
                                onValueChange = { initialAmount = it },
                                label = if (isMoneyLentCat) "Current Receivable Value *" else "Current Value *",
                                placeholder = "e.g. 50000 + 15000",
                                testTag = "input_modal_current_value",
                                modifier = Modifier.fillMaxWidth()
                            )

                            MathAmountTextField(
                                value = initialInvested,
                                onValueChange = { newInv ->
                                    initialInvested = newInv
                                    if (isMoneyLentCat && initialAmount.isBlank()) {
                                        initialAmount = newInv
                                    }
                                },
                                label = if (isMoneyLentCat) "Principal Amount Given (₹)" else if (fundSelected) "Invested amount (₹) *" else "Invested Amount",
                                placeholder = "e.g. 40000 + 10000",
                                testTag = "input_modal_invested_amount",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    if (fundSelected) {
                        OutlinedTextField(rateText, { rateText = it }, singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("input_statement_xirr"),
                            label = { Text("Statement XIRR (%)") }, placeholder = { Text("e.g. 12.5 or -4.2") })
                        Hint("Leave the purchase date blank for an estimate. Enter the annual rate shown by your fund.")
                    }
                    DateFieldWithPicker(
                        value = assetInvestmentDate,
                        onValueChange = { newDate ->
                            assetInvestmentDate = newDate
                            val tMonths = assetTenureMonths.toIntOrNull() ?: 0
                            if (isMoneyLentCat && tMonths > 0) {
                                val computed = computeExpectedReturnDate(newDate, tMonths)
                                if (computed.isNotEmpty()) assetMaturityDate = computed
                            }
                        },
                        label = if (isMoneyLentCat) "Date Money Given" else if (fundSelected) "Actual purchase date (optional)" else "Investment / Start Date",
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (selectedCatId == "mutual_funds" && state.selectedSnapshotId.isNotBlank()) {
                        val cost = MathExpressionEvaluator.evaluate(initialInvested)
                        val value = MathExpressionEvaluator.evaluate(initialAmount)
                        val fund = (editingAsset ?: AssetEntity(categoryId = selectedCatId, name = assetName))
                            .copy(investmentDate = assetInvestmentDate, initialInvestedAmount = cost ?: 0.0)
                        val draft = existingEntry?.draft(state.selectedSnapshotId)
                        EntryXirr(fund, state.selectedSnapshotId, existingEntry?.history ?: EntryHistory(),
                            if (cost == null || cost <= 0 || value == null) null
                            else (draft ?: AssetMonthlyValueEntity(fund.id, state.selectedSnapshotId, value, cost))
                                .copy(value = value, investedAmount = if (draft != null &&
                                    (draft.investedAmount != editingAsset?.initialInvestedAmount || existingEntry?.history?.trades?.isNotEmpty() == true))
                                    draft.investedAmount else cost, statementXirr = statementRate, statementAsOf = statementDate))
                    }
                    if (isMoneyLentCat) {
                        // Dedicated Money Given / Lending Terms Card (With or Without Interest & Tenure)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFFFFBEB),
                            border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Handshake,
                                        contentDescription = null,
                                        tint = Color(0xFFD97706),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Lending Terms (With / Without Interest & Tenure)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF92400E)
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = !isWithInterest,
                                        onClick = {
                                            isWithInterest = false
                                            assetInterestRate = ""
                                            val prin = MathExpressionEvaluator.evaluate(initialInvested) ?: 0.0
                                            if (prin > 0) {
                                                initialAmount = MathExpressionEvaluator.formatPlain(prin)
                                            }
                                        },
                                        label = {
                                            Text(
                                                "🤝 Without Interest",
                                                fontSize = 11.sp,
                                                fontWeight = if (!isWithInterest) FontWeight.Bold else FontWeight.Medium
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("chip_lent_without_interest")
                                    )
                                    FilterChip(
                                        selected = isWithInterest,
                                        onClick = {
                                            isWithInterest = true
                                            if (assetInterestRate.isBlank()) assetInterestRate = "12"
                                        },
                                        label = {
                                            Text(
                                                "📈 With Interest (%)",
                                                fontSize = 11.sp,
                                                fontWeight = if (isWithInterest) FontWeight.Bold else FontWeight.Medium
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("chip_lent_with_interest")
                                    )
                                }

                                if (isWithInterest) {
                                    OutlinedTextField(
                                        value = assetInterestRate,
                                        onValueChange = { assetInterestRate = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                        label = { Text("Interest Rate (% p.a.)") },
                                        suffix = { Text("%") },
                                        placeholder = { Text("e.g. 12.0") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("input_lent_interest_rate"),
                                        singleLine = true,
                                        shape = RoundedCornerShape(8.dp)
                                    )

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Quick Rate:", style = MaterialTheme.typography.labelSmall, color = Color(0xFF92400E), fontSize = 10.sp)
                                        listOf("6", "9", "12", "15", "18", "24").forEach { ratePreset ->
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (assetInterestRate == ratePreset) Color(0xFFD97706) else Color.White,
                                                border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable { assetInterestRate = ratePreset }
                                            ) {
                                                Text(
                                                    text = "$ratePreset%",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (assetInterestRate == ratePreset) Color.White else Color(0xFFB45309),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = assetTenureMonths,
                                    onValueChange = { newTenure ->
                                        val clean = newTenure.filter { ch -> ch.isDigit() }
                                        assetTenureMonths = clean
                                        val m = clean.toIntOrNull() ?: 0
                                        if (m > 0) {
                                            val computed = computeExpectedReturnDate(assetInvestmentDate, m)
                                            if (computed.isNotEmpty()) assetMaturityDate = computed
                                        }
                                    },
                                    label = { Text("Tenure / Duration in Months (Optional)") },
                                    placeholder = { Text("e.g. 6 or 12 (Leave empty if open-ended)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("input_lent_tenure_months"),
                                    singleLine = true,
                                    shape = RoundedCornerShape(8.dp)
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Quick Tenure:", style = MaterialTheme.typography.labelSmall, color = Color(0xFF92400E), fontSize = 10.sp)
                                    listOf("1" to "1M", "3" to "3M", "6" to "6M", "12" to "1Y", "24" to "2Y", "" to "Open").forEach { (mVal, mLabel) ->
                                        val isSel = assetTenureMonths == mVal
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isSel) Color(0xFFD97706) else Color.White,
                                            border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable {
                                                    assetTenureMonths = mVal
                                                    val mInt = mVal.toIntOrNull() ?: 0
                                                    assetMaturityDate = if (mInt > 0) computeExpectedReturnDate(assetInvestmentDate, mInt) else ""
                                                }
                                        ) {
                                            Text(
                                                text = mLabel,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSel) Color.White else Color(0xFFB45309),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }

                                DateFieldWithPicker(
                                    value = assetMaturityDate,
                                    onValueChange = { assetMaturityDate = it },
                                    label = "Expected Return / Reminder Date",
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp)
                                )

                                val principalVal = MathExpressionEvaluator.evaluate(initialInvested) ?: 0.0
                                val rateVal = if (isWithInterest) (assetInterestRate.toDoubleOrNull() ?: 0.0) else 0.0
                                val tenureVal = assetTenureMonths.toIntOrNull() ?: 12
                                if (principalVal > 0.0 && rateVal > 0.0) {
                                    val expectedInterest = principalVal * (rateVal / 100.0) * (tenureVal / 12.0)
                                    val totalReceivable = principalVal + expectedInterest
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xFFECFDF5),
                                        border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Expected Receivable (${tenureVal}M @ ${rateVal}%)",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color(0xFF065F46),
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = "Principal ${CurrencyFormatter.formatInr(principalVal)} + Interest ${CurrencyFormatter.formatInr(expectedInterest)} = ${CurrencyFormatter.formatInr(totalReceivable)}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = Color(0xFF047857),
                                                    fontSize = 11.sp
                                                )
                                            }
                                            TextButton(
                                                onClick = {
                                                    initialAmount = MathExpressionEvaluator.formatPlain(totalReceivable)
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Text("Apply", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF059669))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Advanced Yield & Fixed Income Section (Expandable)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFF8FAFC),
                            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { expandAdvancedYield = !expandAdvancedYield },
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Percent,
                                            contentDescription = null,
                                            tint = HighDensityPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Interest, RD & Payout Options",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = HighDensityTextPrimary
                                        )
                                    }
                                    Icon(
                                        imageVector = if (expandAdvancedYield) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Toggle",
                                        tint = HighDensityTextSecondary
                                    )
                                }

                                if (expandAdvancedYield) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        // Interest Rate
                                        OutlinedTextField(
                                            value = assetInterestRate,
                                            onValueChange = { assetInterestRate = it },
                                            label = { Text("Interest Rate (% p.a.)") },
                                            suffix = { Text("%") },
                                            placeholder = { Text("e.g. 7.5") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.fillMaxWidth(),
                                            singleLine = true,
                                            shape = RoundedCornerShape(8.dp)
                                        )

                                        val intervals = listOf("MONTHLY", "QUARTERLY", "HALF_YEARLY", "ANNUALLY")
                                        val names = listOf("Monthly", "Quarterly", "Half-yearly", "Annual")
                                        val frequencies = listOf("NONE") + intervals
                                        val labels = listOf("At maturity") + names
                                        Choice("Coupon payment", labels[frequencies.indexOf(assetPayoutFrequency).coerceAtLeast(0)], labels) {
                                            assetPayoutFrequency = frequencies[it]
                                        }
                                        Amount("Total face value (₹, optional)", face) { face = it }
                                        Hint("Leave blank to use the initial investment. A bond bought at a premium or discount pays interest on face value.")
                                        Amount("Estimated TDS (%)", withholding) { withholding = it }
                                        if (periodic) {
                                            DateFieldWithPicker(first, { first = it }, "First coupon date (optional)", modifier = Modifier.fillMaxWidth())
                                            Hint("Defaults to one full period after purchase. Equal coupons assume a full first coupon. Actual/365 uses days held.")
                                            Amount("Principal repaid per instalment (%)", assetPrincipalPayoutPercent) { assetPrincipalPayoutPercent = it }
                                            if ((assetPrincipalPayoutPercent.amount() ?: 0.0) > 0) {
                                                Choice("Repay principal every", names[intervals.indexOf(repayments).coerceAtLeast(0)], names) {
                                                    repayments = intervals[it]
                                                }
                                                Hint("Percentage of original face value, starting one interval after purchase. Remaining principal is due at maturity.")
                                            }
                                        } else {
                                            val options = listOf("Simple interest") + names
                                            val keys = listOf("SIMPLE") + intervals
                                            Choice("Compounding", options[keys.indexOf(compound).coerceAtLeast(0)], options) {
                                                compound = keys[it]
                                            }
                                        }
                                        val bases = listOf("Equal periods", "Actual days / 365")
                                        Choice("Interest basis", bases[if (dayCount == "ACT_365") 1 else 0], bases) {
                                            dayCount = if (it == 1) "ACT_365" else "PERIODIC"
                                        }
                                        Hint("See scheduled bond and FD payouts in Home → Income. No automatic bank entry is made.")

                                        // Recurring Deposit (RD) Checkbox
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { isRecurringDeposit = !isRecurringDeposit }
                                                .padding(vertical = 4.dp)
                                        ) {
                                            Checkbox(
                                                checked = isRecurringDeposit,
                                                onCheckedChange = { isRecurringDeposit = it }
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Recurring Deposit (RD) / Periodic Installment",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }

                                        if (isRecurringDeposit) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                MathAmountTextField(
                                                    value = assetInstallmentAmount,
                                                    onValueChange = { assetInstallmentAmount = it },
                                                    label = "Installment (₹)",
                                                    placeholder = "5000",
                                                    modifier = Modifier.weight(1f),
                                                    shape = RoundedCornerShape(8.dp)
                                                )

                                                var instFreqExpanded by remember { mutableStateOf(false) }
                                                Box(modifier = Modifier.weight(1f)) {
                                                    OutlinedTextField(
                                                        value = assetInstallmentFrequency,
                                                        onValueChange = {},
                                                        readOnly = true,
                                                        label = { Text("Frequency") },
                                                        trailingIcon = {
                                                            Icon(
                                                                imageVector = if (instFreqExpanded) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                                                                contentDescription = null,
                                                                tint = HighDensityTextPrimary
                                                            )
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        shape = RoundedCornerShape(8.dp)
                                                    )

                                                    Box(
                                                        modifier = Modifier
                                                            .matchParentSize()
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .clickable { instFreqExpanded = true }
                                                    )

                                                    DropdownMenu(
                                                        expanded = instFreqExpanded,
                                                        onDismissRequest = { instFreqExpanded = false }
                                                    ) {
                                                        listOf("MONTHLY", "QUARTERLY").forEach { freq ->
                                                            DropdownMenuItem(
                                                                text = { Text(freq) },
                                                                onClick = {
                                                                    assetInstallmentFrequency = freq
                                                                    instFreqExpanded = false
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }

                                        // Maturity Date (Supports typing and DatePicker popup)
                                        DateFieldWithPicker(
                                            value = assetMaturityDate,
                                            onValueChange = { assetMaturityDate = it },
                                            label = "Maturity Date",
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (!validTerms) Hint("Check the dates and enter percentages between 0 and 100. Maturity and first coupon must follow the start date.", Color.Red)
                    // Financial Goal Tagging Section (for non-Money Lent assets)
                    if (!isMoneyLentCat) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "3. FINANCIAL GOAL TAG",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                fontWeight = FontWeight.ExtraBold,
                                color = HighDensityPrimary
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val autoSelected = selectedGoalId == "AUTO"
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (autoSelected) HighDensityPrimary else Color(0xFFF1F5F9),
                                    border = BorderStroke(1.dp, if (autoSelected) HighDensityPrimary else Color(0xFFCBD5E1)),
                                    modifier = Modifier.clickable { selectedGoalId = "AUTO" }
                                ) {
                                    Text(
                                        text = "✨ Auto-Match",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (autoSelected) Color.White else HighDensityTextPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }

                                GoalTagHelper.presetGoals.forEach { goalOpt ->
                                    val isGoalSel = selectedGoalId == goalOpt.id
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (isGoalSel) HighDensityPrimary else Color(0xFFF8FAFC),
                                        border = BorderStroke(1.dp, if (isGoalSel) HighDensityPrimary else Color(0xFFE2E8F0)),
                                        modifier = Modifier.clickable { selectedGoalId = goalOpt.id }
                                    ) {
                                        Text(
                                            text = "${goalOpt.emoji} ${goalOpt.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (isGoalSel) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isGoalSel) Color.White else HighDensityTextPrimary,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Notes
                    OutlinedTextField(
                        value = assetNotes,
                        onValueChange = { assetNotes = it },
                        label = { Text(if (isMoneyLentCat) "Purpose / Agreement Notes (Optional)" else "Notes (Optional)", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                        placeholder = {
                            Text(
                                if (isMoneyLentCat) "e.g. Given via UPI for medical/business, promised return in 6 months..."
                                else "Account / Folio number, advisor info..."
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = false,
                        maxLines = 3,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = HighDensityPrimary,
                            unfocusedBorderColor = Color(0xFFCBD5E1),
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color(0xFFF8FAFC)
                        )
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    // Action Buttons inside ModalBottomSheet
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (editingAsset != null) {
                            OutlinedButton(
                                onClick = {
                                    val toDel = editingAsset
                                    showAddAssetDialog = false
                                    assetToEdit = null
                                    assetToDelete = toDel
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFFEF4444)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDC2626)),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                showAddAssetDialog = false
                                assetToEdit = null
                            },
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = HighDensityTextPrimary)
                        ) {
                            Text("Cancel", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }

                        Button(
                            onClick = {
                                if (assetName.isNotBlank()) {
                                    val enteredInvDbl = MathExpressionEvaluator.evaluate(initialInvested)
                                    val enteredValDbl = MathExpressionEvaluator.evaluate(initialAmount)
                                    val valDbl = enteredValDbl ?: enteredInvDbl
                                    val selectedCat = state.categories.firstOrNull { it.id == selectedCatId }
                                    val isBankOrCash = selectedCat?.groupType in setOf("CASH", "BENEFIT") || selectedCatId == "bank_balance" || selectedCatId == "cash"
                                    val investedDbl = if (isBankOrCash) (valDbl ?: 0.0) else (enteredInvDbl ?: valDbl ?: 0.0)
                                    val finalInvestDate = assetInvestmentDate.trim().ifEmpty { if (fundSelected) "" else defaultStartDate }
                                    val rateDbl = if (isMoneyLentCat && !isWithInterest) 0.0 else (assetInterestRate.amount() ?: 0.0)
                                    val tenureInt = assetTenureMonths.toIntOrNull() ?: 0
                                    val prinDbl = if (periodic) assetPrincipalPayoutPercent.amount() ?: 0.0 else 0.0
                                    val instDbl = if (!isMoneyLentCat && isRecurringDeposit) (MathExpressionEvaluator.evaluate(assetInstallmentAmount) ?: 0.0) else 0.0

                                    val finalNotesWithGoal = if (isMoneyLentCat) {
                                        assetNotes.trim()
                                    } else {
                                        GoalTagHelper.embedGoalTag(assetNotes.trim(), selectedGoalId)
                                    }

                                    val assetToSave = (editingAsset ?: AssetEntity(categoryId = selectedCatId, name = assetName)).copy(
                                        ownerId = owner, name = assetName.trim(), categoryId = selectedCatId,
                                        notes = finalNotesWithGoal, status = assetStatus, investmentDate = finalInvestDate,
                                        initialInvestedAmount = investedDbl, interestRate = rateDbl, tenureMonths = tenureInt,
                                        payoutFrequency = assetPayoutFrequency,
                                        payoutType = if (!periodic) "CUMULATIVE" else if (prinDbl > 0) "INTEREST_AND_PRINCIPAL" else "INTEREST_ONLY",
                                        faceValue = face.amount() ?: 0.0, tdsPercent = withholding.amount() ?: 0.0,
                                        firstCouponDate = if (periodic) first.trim() else "", dayCount = dayCount,
                                        compoundingFrequency = compound, principalPayoutFrequency = repayments,
                                        principalPayoutPercent = prinDbl, maturityDate = assetMaturityDate.trim(),
                                        installmentAmount = instDbl, installmentFrequency = assetInstallmentFrequency
                                    )

                                    viewModel.saveOrUpdateAsset(assetToSave, valDbl, statementRate, statementDate)
                                    showAddAssetDialog = false
                                    assetToEdit = null
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = HighDensityPrimary),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1.4f).height(48.dp).testTag("btn_save_asset_modal"),
                            enabled = assetName.isNotBlank() && validTerms &&
                                (initialAmount.isBlank() || (MathExpressionEvaluator.evaluate(initialAmount) ?: -1.0) >= 0) &&
                                (initialInvested.isBlank() || (MathExpressionEvaluator.evaluate(initialInvested) ?: -1.0) >= 0)
                        ) {
                            Text(
                                text = if (editingAsset != null) "Save Changes" else if (isMoneyLentCat) "Add Money Given" else "Add Holding",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
            }
        }
    }

    if (showImportDialog) {
        SnapshotImportDialog(
            destination = person?.name,
            onDismiss = { showImportDialog = false },
            onImportConfirmed = { json ->
                showImportDialog = false
                viewModel.importJsonSnapshot(json)
            }
        )
    }

    if (showTransferDialog) {
        com.example.ui.components.TransferAssetDialog(
            snapshotId = state.selectedSnapshotId,
            assets = allActiveAssets,
            categories = state.categories,
            currentValues = currentValuesMap,
            preselectedFromAssetId = transferFromAssetId,
            onDismiss = { showTransferDialog = false },
            onConfirmTransfer = { fromId, toId, amount, closeSource, notes ->
                showTransferDialog = false
                viewModel.transferAsset(fromId, toId, amount, closeSource, notes)
            }
        )
    }
}

@Composable
private fun MonthlySnapshotAmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "0",
    prefixText: String = "₹ ",
    prefixColor: Color = HighDensityTextPrimary,
    testTag: String? = null
) {
    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(text = value, selection = TextRange(value.length)))
    }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(value) {
        if (value != textFieldValue.text) {
            textFieldValue = TextFieldValue(
                text = value,
                selection = TextRange(value.length)
            )
        }
    }

    OutlinedTextField(
        value = textFieldValue,
        onValueChange = { tfv ->
            val sanitized = MathExpressionEvaluator.sanitizeMathInput(tfv.text)
            val diff = tfv.text.length - sanitized.length
            val newSelection = if (diff != 0) {
                val newCursor = (tfv.selection.end - diff).coerceIn(0, sanitized.length)
                TextRange(newCursor)
            } else {
                tfv.selection
            }
            textFieldValue = tfv.copy(text = sanitized, selection = newSelection)
            onValueChange(sanitized)
        },
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        },
        modifier = modifier
            .focusRequester(focusRequester)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        prefix = { Text(prefixText, fontWeight = FontWeight.Bold, color = prefixColor) },
        trailingIcon = {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = HighDensityPrimaryContainer,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        val currentText = textFieldValue.text
                        val trimmed = currentText.trimEnd()
                        if (trimmed.isNotEmpty() && !trimmed.endsWith("+") && !trimmed.endsWith("-")) {
                            val newText = "$trimmed + "
                            textFieldValue = TextFieldValue(
                                text = newText,
                                selection = TextRange(newText.length)
                            )
                            onValueChange(newText)
                            focusRequester.requestFocus()
                        }
                    }
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("+", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = HighDensityPrimary)
                }
            }
        },
        placeholder = { Text(placeholder, color = HighDensityTextSecondary.copy(alpha = 0.5f), maxLines = 1) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = Color(0xFFF8FAFC),
            focusedContainerColor = Color.White,
            unfocusedBorderColor = Color(0xFFCBD5E1),
            focusedBorderColor = HighDensityPrimary
        )
    )
}

