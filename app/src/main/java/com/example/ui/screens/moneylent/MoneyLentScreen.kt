package com.example.ui.screens.moneylent

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.entity.AssetEntity
import com.example.ui.components.CurrencyFormatter
import com.example.ui.components.DateFieldWithPicker
import com.example.ui.components.GlobalPrivacyEyeButton
import com.example.ui.components.MathAmountTextField
import com.example.ui.screens.dashboard.DashboardViewModel
import com.example.ui.theme.*
import com.example.util.MathExpressionEvaluator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

enum class ReminderUrgency {
    OVERDUE,
    DUE_SOON,
    UPCOMING,
    OPEN_ENDED,
    RETURNED
}

data class MoneyLentReminderInfo(
    val urgency: ReminderUrgency,
    val badgeText: String,
    val detailText: String,
    val badgeBgColor: Color,
    val badgeBorderColor: Color,
    val badgeTextColor: Color,
    val daysDelta: Long
)

object MoneyLentReminderHelper {

    fun computeExpectedReturnDate(startDateStr: String, months: Int): String {
        if (months <= 0) return ""
        return try {
            val parts = startDateStr.trim().split("-")
            if (parts.size >= 2) {
                val y = parts[0].toInt()
                val m = parts[1].toInt()
                val d = if (parts.size >= 3) parts[2].toInt().coerceIn(1, 28) else 1
                val cal = Calendar.getInstance()
                cal.set(y, m - 1, d)
                cal.add(Calendar.MONTH, months)
                String.format(
                    Locale.US,
                    "%04d-%02d-%02d",
                    cal.get(Calendar.YEAR),
                    cal.get(Calendar.MONTH) + 1,
                    cal.get(Calendar.DAY_OF_MONTH)
                )
            } else ""
        } catch (_: Exception) {
            ""
        }
    }

    fun calculateExpectedReceivable(
        principal: Double,
        annualRatePercent: Double,
        tenureMonths: Int,
        givenDateStr: String
    ): Double {
        if (principal <= 0.0) return 0.0
        if (annualRatePercent <= 0.0) return principal
        val effectiveMonths = if (tenureMonths > 0) {
            tenureMonths.toDouble()
        } else {
            val daysSince = daysBetweenTodayAnd(givenDateStr)?.let { if (it < 0) abs(it) else 0L } ?: 0L
            (daysSince / 30.0).coerceAtLeast(1.0)
        }
        val interest = principal * (annualRatePercent / 100.0) * (effectiveMonths / 12.0)
        return principal + interest
    }

    private fun daysBetweenTodayAnd(targetDateStr: String): Long? {
        if (targetDateStr.isBlank()) return null
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            sdf.isLenient = false
            val targetDate = sdf.parse(targetDateStr.trim()) ?: return null
            val todayCal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val targetCal = Calendar.getInstance().apply {
                time = targetDate
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val diffMillis = targetCal.timeInMillis - todayCal.timeInMillis
            TimeUnit.MILLISECONDS.toDays(diffMillis)
        } catch (_: Exception) {
            null
        }
    }

    fun evaluateReminder(asset: AssetEntity): MoneyLentReminderInfo {
        if (asset.status == "CLOSED") {
            return MoneyLentReminderInfo(
                urgency = ReminderUrgency.RETURNED,
                badgeText = "Returned / Settled",
                detailText = if (asset.maturityDate.isNotBlank()) "Settled • Ref: ${asset.maturityDate}" else "Marked as returned",
                badgeBgColor = Color(0xFFECFDF5),
                badgeBorderColor = Color(0xFFA7F3D0),
                badgeTextColor = Color(0xFF047857),
                daysDelta = Long.MAX_VALUE
            )
        }

        val effectiveReturnDate = asset.maturityDate.ifBlank {
            if (asset.tenureMonths > 0 && asset.investmentDate.isNotBlank()) {
                computeExpectedReturnDate(asset.investmentDate, asset.tenureMonths)
            } else ""
        }

        val daysUntilDue = daysBetweenTodayAnd(effectiveReturnDate)
        if (daysUntilDue != null) {
            return when {
                daysUntilDue < 0 -> {
                    val overdueDays = abs(daysUntilDue)
                    MoneyLentReminderInfo(
                        urgency = ReminderUrgency.OVERDUE,
                        badgeText = "Overdue by ${overdueDays}d",
                        detailText = "Expected return was on $effectiveReturnDate (${overdueDays} days ago)",
                        badgeBgColor = Color(0xFFFEF2F2),
                        badgeBorderColor = Color(0xFFFECACA),
                        badgeTextColor = Color(0xFFDC2626),
                        daysDelta = daysUntilDue
                    )
                }
                daysUntilDue == 0L -> {
                    MoneyLentReminderInfo(
                        urgency = ReminderUrgency.DUE_SOON,
                        badgeText = "Due Today!",
                        detailText = "Expected return is today ($effectiveReturnDate)",
                        badgeBgColor = Color(0xFFFFFBEB),
                        badgeBorderColor = Color(0xFFFDE68A),
                        badgeTextColor = Color(0xFFD97706),
                        daysDelta = 0L
                    )
                }
                daysUntilDue <= 30L -> {
                    MoneyLentReminderInfo(
                        urgency = ReminderUrgency.DUE_SOON,
                        badgeText = "Due in ${daysUntilDue}d",
                        detailText = "Reminder: Return due on $effectiveReturnDate",
                        badgeBgColor = Color(0xFFFFFBEB),
                        badgeBorderColor = Color(0xFFFDE68A),
                        badgeTextColor = Color(0xFFD97706),
                        daysDelta = daysUntilDue
                    )
                }
                else -> {
                    MoneyLentReminderInfo(
                        urgency = ReminderUrgency.UPCOMING,
                        badgeText = "Due in ${daysUntilDue}d",
                        detailText = "Scheduled return on $effectiveReturnDate",
                        badgeBgColor = HighDensityPrimaryContainer,
                        badgeBorderColor = HighDensityPillBorder,
                        badgeTextColor = HighDensityOnPrimaryContainer,
                        daysDelta = daysUntilDue
                    )
                }
            }
        }

        // Open-ended (no fixed return date)
        val daysSinceGiven = daysBetweenTodayAnd(asset.investmentDate)?.let { if (it <= 0) abs(it) else 0L } ?: 0L
        val givenLabel = if (asset.investmentDate.isNotBlank()) "Given on ${asset.investmentDate} (${daysSinceGiven}d ago)" else "Open tenure reminder"
        return MoneyLentReminderInfo(
            urgency = ReminderUrgency.OPEN_ENDED,
            badgeText = if (daysSinceGiven > 0) "${daysSinceGiven}d Active" else "Active Reminder",
            detailText = "$givenLabel • Open Return Date",
            badgeBgColor = Color(0xFFF5F3FF),
            badgeBorderColor = Color(0xFFDDD6FE),
            badgeTextColor = Color(0xFF6D28D9),
            daysDelta = 9999L - daysSinceGiven
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoneyLentScreen(
    onNavigateBack: () -> Unit,
    viewModel: DashboardViewModel = viewModel()
) {
    BackHandler { onNavigateBack() }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedFilter by remember { mutableStateOf("ACTIVE") } // ALL, ACTIVE, WITH_INTEREST, WITHOUT_INTEREST, DUE_SOON, RETURNED
    var showAddDialog by remember { mutableStateOf(false) }
    var defaultWithInterest by remember { mutableStateOf(false) }
    var assetToEdit by remember { mutableStateOf<AssetEntity?>(null) }
    var assetToDelete by remember { mutableStateOf<AssetEntity?>(null) }
    var assetForPartialPayment by remember { mutableStateOf<AssetEntity?>(null) }

    val valuesMap = remember(state.currentValues) {
        state.currentValues.associateBy { it.assetId }
    }

    val allLentAssets = remember(state.assets) {
        state.assets.filter { it.categoryId == "money_lent" }
    }

    val activeLentAssets = remember(allLentAssets) {
        allLentAssets.filter { it.status != "CLOSED" }
    }

    val totalPrincipalActive = remember(activeLentAssets, valuesMap) {
        activeLentAssets.sumOf { asset ->
            val snapInv = valuesMap[asset.id]?.investedAmount ?: 0.0
            if (snapInv > 0.0) snapInv else asset.initialInvestedAmount
        }
    }

    val totalReceivableActive = remember(activeLentAssets, valuesMap) {
        activeLentAssets.sumOf { asset ->
            val snapVal = valuesMap[asset.id]?.value ?: 0.0
            val snapInv = valuesMap[asset.id]?.investedAmount ?: 0.0
            val prin = if (snapInv > 0.0) snapInv else asset.initialInvestedAmount
            if (snapVal > 0.0) snapVal else MoneyLentReminderHelper.calculateExpectedReceivable(
                principal = prin,
                annualRatePercent = asset.interestRate,
                tenureMonths = asset.tenureMonths,
                givenDateStr = asset.investmentDate
            )
        }
    }

    val totalExpectedInterest = (totalReceivableActive - totalPrincipalActive).coerceAtLeast(0.0)

    val overdueOrDueSoonCount = remember(activeLentAssets) {
        activeLentAssets.count {
            val r = MoneyLentReminderHelper.evaluateReminder(it)
            r.urgency == ReminderUrgency.OVERDUE || r.urgency == ReminderUrgency.DUE_SOON
        }
    }

    val filteredAssets = remember(allLentAssets, selectedFilter) {
        allLentAssets.filter { asset ->
            val reminder = MoneyLentReminderHelper.evaluateReminder(asset)
            when (selectedFilter) {
                "ACTIVE" -> asset.status != "CLOSED"
                "WITH_INTEREST" -> asset.status != "CLOSED" && asset.interestRate > 0.0
                "WITHOUT_INTEREST" -> asset.status != "CLOSED" && asset.interestRate <= 0.0
                "DUE_SOON" -> asset.status != "CLOSED" && (reminder.urgency == ReminderUrgency.OVERDUE || reminder.urgency == ReminderUrgency.DUE_SOON)
                "RETURNED" -> asset.status == "CLOSED"
                else -> true
            }
        }.sortedBy { MoneyLentReminderHelper.evaluateReminder(it).daysDelta }
    }

    Scaffold(
        containerColor = HighDensityBg,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Money Given / Lent",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = HighDensityTextPrimary
                        )
                        Text(
                            text = "Track personal lending with/without interest & reminders",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = HighDensityTextSecondary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("btn_back_money_lent")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = HighDensityTextPrimary
                        )
                    }
                },
                actions = {
                    GlobalPrivacyEyeButton()
                    Spacer(modifier = Modifier.width(6.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = HighDensityBg)
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 90.dp)
        ) {
            // Dual Quick-Add Top Buttons (Without Interest vs With Interest)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            assetToEdit = null
                            defaultWithInterest = false
                            showAddDialog = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("btn_add_lent_without_interest"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HighDensityPrimary,
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Default.Handshake, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "+ Without Interest",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = {
                            assetToEdit = null
                            defaultWithInterest = true
                            showAddDialog = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("btn_add_lent_with_interest"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFD97706),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Default.TrendingUp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "+ With Interest",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }

            // Hero Summary Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF78350F), Color(0xFFB45309), Color(0xFFD97706))
                                )
                            )
                            .padding(18.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column {
                                    Text(
                                        text = "TOTAL RECEIVABLE (ACTIVE)",
                                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                                        color = Color.White.copy(alpha = 0.8f),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = CurrencyFormatter.formatInr(totalReceivableActive),
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = if (overdueOrDueSoonCount > 0) Color(0xFFEF4444) else Color.White.copy(alpha = 0.2f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.NotificationsActive,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = if (overdueOrDueSoonCount > 0) "$overdueOrDueSoonCount Due / Overdue" else "${activeLentAssets.size} Active Reminders",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = Color.White.copy(alpha = 0.18f))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "Principal Given",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.75f)
                                    )
                                    Text(
                                        text = CurrencyFormatter.formatInr(totalPrincipalActive),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "Interest Receivable",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.75f)
                                    )
                                    Text(
                                        text = "+${CurrencyFormatter.formatInr(totalExpectedInterest)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color(0xFFA7F3D0),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "Returned / Closed",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.75f)
                                    )
                                    Text(
                                        text = "${allLentAssets.count { it.status == "CLOSED" }} Entries",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Filter Pills
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "ACTIVE" to "Active (${activeLentAssets.size})",
                        "DUE_SOON" to "Due / Overdue ($overdueOrDueSoonCount)",
                        "WITH_INTEREST" to "With Interest",
                        "WITHOUT_INTEREST" to "Without Interest",
                        "RETURNED" to "Returned",
                        "ALL" to "All (${allLentAssets.size})"
                    ).forEach { (key, label) ->
                        val selected = selectedFilter == key
                        FilterChip(
                            selected = selected,
                            onClick = { selectedFilter = key },
                            label = {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        )
                    }
                }
            }

            if (filteredAssets.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFFFFFBEB),
                                modifier = Modifier.size(56.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Handshake,
                                        contentDescription = null,
                                        tint = Color(0xFFD97706),
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Text(
                                text = "No Money Given Entries Here",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = HighDensityTextPrimary
                            )
                            Text(
                                text = "Tap '+ Without Interest' or '+ With Interest' above to record money given to friends, family, or borrowers and get automatic dashboard reminders.",
                                style = MaterialTheme.typography.bodySmall,
                                color = HighDensityTextSecondary
                            )
                        }
                    }
                }
            } else {
                items(filteredAssets, key = { it.id }) { asset ->
                    val snapEntry = valuesMap[asset.id]
                    val snapInv = snapEntry?.investedAmount ?: 0.0
                    val principal = if (snapInv > 0.0) snapInv else asset.initialInvestedAmount
                    val snapVal = snapEntry?.value ?: 0.0
                    val currentVal = if (snapVal > 0.0) snapVal else MoneyLentReminderHelper.calculateExpectedReceivable(
                        principal = principal,
                        annualRatePercent = asset.interestRate,
                        tenureMonths = asset.tenureMonths,
                        givenDateStr = asset.investmentDate
                    )
                    val interestPortion = (currentVal - principal).coerceAtLeast(0.0)
                    val reminder = MoneyLentReminderHelper.evaluateReminder(asset)

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("lent_card_${asset.id}"),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(
                            1.dp,
                            if (reminder.urgency == ReminderUrgency.OVERDUE) Color(0xFFFECACA)
                            else if (reminder.urgency == ReminderUrgency.DUE_SOON) Color(0xFFFDE68A)
                            else Color(0xFFE2E8F0)
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Top Row: Borrower Name + Lending Mode Badge + Reminder Status Pill
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = asset.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = HighDensityTextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val isInterestBearing = asset.interestRate > 0.0
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (isInterestBearing) Color(0xFFFFFBEB) else HighDensityPrimaryContainer,
                                            border = BorderStroke(
                                                0.5.dp,
                                                if (isInterestBearing) Color(0xFFFDE68A) else HighDensityPillBorder
                                            )
                                        ) {
                                            Text(
                                                text = if (isInterestBearing) {
                                                    val tPart = if (asset.tenureMonths > 0) " • ${asset.tenureMonths}M Tenure" else ""
                                                    "📈 ${asset.interestRate}% p.a.$tPart"
                                                } else {
                                                    val tPart = if (asset.tenureMonths > 0) " • ${asset.tenureMonths}M Tenure" else ""
                                                    "🤝 Without Interest$tPart"
                                                },
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                fontWeight = FontWeight.Bold,
                                                color = if (isInterestBearing) Color(0xFFB45309) else HighDensityOnPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = reminder.badgeBgColor,
                                    border = BorderStroke(1.dp, reminder.badgeBorderColor)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = when (reminder.urgency) {
                                                ReminderUrgency.OVERDUE -> Icons.Default.WarningAmber
                                                ReminderUrgency.DUE_SOON -> Icons.Default.NotificationsActive
                                                ReminderUrgency.RETURNED -> Icons.Default.CheckCircle
                                                else -> Icons.Default.Schedule
                                            },
                                            contentDescription = null,
                                            tint = reminder.badgeTextColor,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = reminder.badgeText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                            fontWeight = FontWeight.Bold,
                                            color = reminder.badgeTextColor
                                        )
                                    }
                                }
                            }

                            // Reminder Banner Bar
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = reminder.badgeBgColor.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = reminder.detailText,
                                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                        color = reminder.badgeTextColor,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (asset.investmentDate.isNotBlank()) {
                                        Text(
                                            text = "Given: ${asset.investmentDate}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = HighDensityTextSecondary
                                        )
                                    }
                                }
                            }

                            // Amounts Breakdown Row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFFF8FAFC), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Principal Given",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = HighDensityTextSecondary
                                    )
                                    Text(
                                        text = CurrencyFormatter.formatInr(principal),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = HighDensityTextPrimary
                                    )
                                }

                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "Interest",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = HighDensityTextSecondary
                                    )
                                    Text(
                                        text = if (asset.interestRate > 0.0) "+${CurrencyFormatter.formatInr(interestPortion)}" else "₹0 (0%)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (asset.interestRate > 0.0) Color(0xFF16A34A) else HighDensityTextSecondary
                                    )
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = if (asset.status == "CLOSED") "Settled Amount" else "Total Receivable",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = HighDensityTextSecondary
                                    )
                                    Text(
                                        text = CurrencyFormatter.formatInr(if (asset.status == "CLOSED") principal else currentVal),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (asset.status == "CLOSED") Color(0xFF059669) else Color(0xFFD97706)
                                    )
                                }
                            }

                            if (asset.notes.isNotBlank()) {
                                Text(
                                    text = "Note: ${asset.notes}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                    color = HighDensityTextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Action Footer
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.toggleMoneyLentStatus(asset, currentVal) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (asset.status == "CLOSED") Color(0xFFCBD5E1) else Color(0xFF10B981)
                                    ),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = if (asset.status == "CLOSED") HighDensityTextSecondary else Color(0xFF059669)
                                    )
                                ) {
                                    Icon(
                                        imageVector = if (asset.status == "CLOSED") Icons.Default.Replay else Icons.Default.CheckCircleOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (asset.status == "CLOSED") "Reopen Active" else "Mark Returned",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                if (asset.status != "CLOSED") {
                                    OutlinedButton(
                                        onClick = { assetForPartialPayment = asset },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        border = BorderStroke(1.dp, Color(0xFF93C5FD)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = HighDensityOnPrimaryContainer)
                                    ) {
                                        Icon(Icons.Default.Payments, contentDescription = "Partial Payment", modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Part Pay", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        assetToEdit = asset
                                        showAddDialog = true
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    border = BorderStroke(1.dp, Color(0xFFCBD5E1))
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit", modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Edit", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                                }

                                IconButton(
                                    onClick = { assetToDelete = asset },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Delete",
                                        tint = Color(0xFFEF4444),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        val editing = assetToEdit
        val snapEntry = editing?.let { valuesMap[it.id] }
        val snapInv = snapEntry?.investedAmount ?: 0.0
        val snapVal = snapEntry?.value ?: 0.0
        AddEditMoneyLentDialog(
            existingAsset = editing,
            initialPrincipal = if (snapInv > 0.0) snapInv else (editing?.initialInvestedAmount ?: 0.0),
            initialReceivable = if (snapVal > 0.0) snapVal else (editing?.initialInvestedAmount ?: 0.0),
            defaultWithInterest = if (editing != null) editing.interestRate > 0.0 else defaultWithInterest,
            onDismiss = {
                showAddDialog = false
                assetToEdit = null
            },
            onSave = { name, principal, receivable, rate, tenure, givenDate, returnDate, notes, status ->
                viewModel.saveMoneyLentEntry(
                    existingAsset = editing,
                    borrowerName = name,
                    principalGiven = principal,
                    currentReceivable = receivable,
                    interestRate = rate,
                    tenureMonths = tenure,
                    givenDate = givenDate,
                    expectedReturnDate = returnDate,
                    notes = notes,
                    status = status
                )
                showAddDialog = false
                assetToEdit = null
            }
        )
    }

    if (assetForPartialPayment != null) {
        val target = assetForPartialPayment!!
        val snapEntry = valuesMap[target.id]
        val currentPrincipal = snapEntry?.investedAmount?.takeIf { it > 0.0 } ?: target.initialInvestedAmount
        val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
        var principalReturnInput by remember(target) { mutableStateOf("") }
        var interestReceivedInput by remember(target) { mutableStateOf("") }
        var paymentDateInput by remember(target) { mutableStateOf(todayStr) }

        val evaluatedPrin = MathExpressionEvaluator.evaluate(principalReturnInput) ?: 0.0
        val evaluatedInt = MathExpressionEvaluator.evaluate(interestReceivedInput) ?: 0.0
        val remainingPrinAfter = (currentPrincipal - evaluatedPrin).coerceAtLeast(0.0)
        val monthlyInterestEstimate = if (target.interestRate > 0.0) {
            (currentPrincipal * (target.interestRate / 100.0)) / 12.0
        } else 0.0

        AlertDialog(
            onDismissRequest = { assetForPartialPayment = null },
            containerColor = Color.White,
            title = {
                Column {
                    Text(
                        text = "Record Partial Return / Interest",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = HighDensityTextPrimary
                    )
                    Text(
                        text = "${target.name} • Active Principal: ${CurrencyFormatter.formatInr(currentPrincipal)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = HighDensityTextSecondary
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MathAmountTextField(
                        value = principalReturnInput,
                        onValueChange = { principalReturnInput = it },
                        label = "Principal Returned Now (₹)",
                        placeholder = "e.g. 10000",
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Quick Principal % Chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(25 to "25%", 50 to "50%", 100 to "100% Full").forEach { (pct, label) ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFFF1F5F9),
                                border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        val amt = Math.round(currentPrincipal * (pct / 100.0)).toDouble()
                                        principalReturnInput = MathExpressionEvaluator.formatPlain(amt)
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 6.dp)) {
                                    Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = HighDensityTextPrimary)
                                }
                            }
                        }
                    }

                    MathAmountTextField(
                        value = interestReceivedInput,
                        onValueChange = { interestReceivedInput = it },
                        label = "Interest Received Now (₹)",
                        placeholder = if (monthlyInterestEstimate > 0) "1M Est: ₹${Math.round(monthlyInterestEstimate)}" else "0",
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (monthlyInterestEstimate > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFFFFFBEB),
                            border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    interestReceivedInput = MathExpressionEvaluator.formatPlain(Math.round(monthlyInterestEstimate).toDouble())
                                }
                        ) {
                            Text(
                                text = "💡 Tap to autofill 1 Month Interest: ${CurrencyFormatter.formatInr(monthlyInterestEstimate)} (${target.interestRate}% p.a.)",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFB45309),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    DateFieldWithPicker(
                        value = paymentDateInput,
                        onValueChange = { paymentDateInput = it },
                        label = "Payment Date",
                        modifier = Modifier.fillMaxWidth()
                    )

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFF0FDF4),
                        border = BorderStroke(1.dp, Color(0xFFBBF7D0)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Remaining Principal After:", style = MaterialTheme.typography.labelSmall, color = Color(0xFF166534))
                                Text(
                                    text = CurrencyFormatter.formatInr(remainingPrinAfter),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF15803D)
                                )
                            }
                            if (remainingPrinAfter <= 0.0 && evaluatedPrin > 0.0) {
                                Text(
                                    text = "✅ Full principal recovered — entry will be marked as RETURNED.",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF15803D)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.recordPartialMoneyLentPayment(
                            asset = target,
                            principalReturnedNow = evaluatedPrin,
                            interestReceivedNow = evaluatedInt,
                            paymentDate = paymentDateInput.ifBlank { todayStr }
                        )
                        assetForPartialPayment = null
                    },
                    enabled = evaluatedPrin > 0.0 || evaluatedInt > 0.0,
                    colors = ButtonDefaults.buttonColors(containerColor = HighDensityPrimary)
                ) {
                    Text("Save Payment", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { assetForPartialPayment = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (assetToDelete != null) {
        val target = assetToDelete!!
        AlertDialog(
            onDismissRequest = { assetToDelete = null },
            title = { Text("Delete Money Given Entry?", fontWeight = FontWeight.Bold) },
            text = { Text("Are you sure you want to delete '${target.name}' from your records?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteMoneyLentEntry(target)
                        assetToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) {
                    Text("Delete", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { assetToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditMoneyLentDialog(
    existingAsset: AssetEntity?,
    initialPrincipal: Double = 0.0,
    initialReceivable: Double = 0.0,
    defaultWithInterest: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (
        borrowerName: String,
        principalGiven: Double,
        currentReceivable: Double,
        interestRate: Double,
        tenureMonths: Int,
        givenDate: String,
        expectedReturnDate: String,
        notes: String,
        status: String
    ) -> Unit
) {
    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    var borrowerName by remember(existingAsset) { mutableStateOf(existingAsset?.name ?: "") }
    var principalText by remember(existingAsset, initialPrincipal) {
        mutableStateOf(if (initialPrincipal > 0.0) MathExpressionEvaluator.formatPlain(initialPrincipal) else "")
    }
    var receivableText by remember(existingAsset, initialReceivable) {
        mutableStateOf(if (initialReceivable > 0.0) MathExpressionEvaluator.formatPlain(initialReceivable) else "")
    }
    var isWithInterest by remember(existingAsset, defaultWithInterest) {
        mutableStateOf(if (existingAsset != null) existingAsset.interestRate > 0.0 else defaultWithInterest)
    }
    var interestRateText by remember(existingAsset, defaultWithInterest) {
        mutableStateOf(
            if (existingAsset != null && existingAsset.interestRate > 0.0) existingAsset.interestRate.toString()
            else if (defaultWithInterest) "12"
            else ""
        )
    }
    var tenureMonthsText by remember(existingAsset) {
        mutableStateOf(if (existingAsset != null && existingAsset.tenureMonths > 0) existingAsset.tenureMonths.toString() else "")
    }
    var givenDateText by remember(existingAsset) {
        mutableStateOf(existingAsset?.investmentDate?.ifBlank { todayStr } ?: todayStr)
    }
    var returnDateText by remember(existingAsset) {
        mutableStateOf(existingAsset?.maturityDate ?: "")
    }
    var notesText by remember(existingAsset) { mutableStateOf(existingAsset?.notes ?: "") }
    var statusText by remember(existingAsset) { mutableStateOf(existingAsset?.status ?: "ACTIVE") }

    val evalPrincipal = MathExpressionEvaluator.evaluate(principalText) ?: 0.0
    val evalRate = if (isWithInterest) (interestRateText.toDoubleOrNull() ?: 0.0) else 0.0
    val evalTenure = tenureMonthsText.toIntOrNull() ?: 0
    val autoReceivable = remember(evalPrincipal, evalRate, evalTenure, givenDateText) {
        MoneyLentReminderHelper.calculateExpectedReceivable(
            principal = evalPrincipal,
            annualRatePercent = evalRate,
            tenureMonths = if (evalTenure > 0) evalTenure else 12,
            givenDateStr = givenDateText
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Handshake,
                    contentDescription = null,
                    tint = Color(0xFFD97706)
                )
                Text(
                    text = if (existingAsset != null) "Edit Money Given / Lent" else "Add Money Given / Lent",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = HighDensityTextPrimary
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = borrowerName,
                    onValueChange = { borrowerName = it },
                    label = { Text("Person / Borrower Name *") },
                    placeholder = { Text("e.g., Rahul Sharma, Friend - Medical Help") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_dialog_lent_name"),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
                )

                // Toggle: Without Interest vs With Interest
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !isWithInterest,
                        onClick = {
                            isWithInterest = false
                            interestRateText = ""
                            if (evalPrincipal > 0.0) {
                                receivableText = MathExpressionEvaluator.formatPlain(evalPrincipal)
                            }
                        },
                        label = {
                            Text(
                                "🤝 Without Interest",
                                fontSize = 11.5.sp,
                                fontWeight = if (!isWithInterest) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = isWithInterest,
                        onClick = {
                            isWithInterest = true
                            if (interestRateText.isBlank()) interestRateText = "12"
                        },
                        label = {
                            Text(
                                "📈 With Interest (%)",
                                fontSize = 11.5.sp,
                                fontWeight = if (isWithInterest) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Individual Full-Width Row 1: Principal Amount Given
                MathAmountTextField(
                    value = principalText,
                    onValueChange = { newVal ->
                        principalText = newVal
                        val p = MathExpressionEvaluator.evaluate(newVal) ?: 0.0
                        if (!isWithInterest && p > 0.0) {
                            receivableText = MathExpressionEvaluator.formatPlain(p)
                        }
                    },
                    label = "Principal Amount Given (₹) *",
                    placeholder = "e.g. 50000 + 25000",
                    testTag = "input_dialog_lent_principal",
                    modifier = Modifier.fillMaxWidth()
                )

                if (isWithInterest) {
                    OutlinedTextField(
                        value = interestRateText,
                        onValueChange = { interestRateText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                        label = { Text("Annual Interest Rate (% p.a.)") },
                        suffix = { Text("%") },
                        placeholder = { Text("e.g. 12.0") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_dialog_lent_rate"),
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Quick Rate:", style = MaterialTheme.typography.labelSmall, color = Color(0xFF92400E), fontSize = 10.sp)
                        listOf("6", "9", "12", "15", "18", "24").forEach { preset ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (interestRateText == preset) Color(0xFFD97706) else Color(0xFFFFFBEB),
                                border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { interestRateText = preset }
                            ) {
                                Text(
                                    text = "$preset%",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (interestRateText == preset) Color.White else Color(0xFFB45309),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                // Tenure in Months + Quick Presets
                OutlinedTextField(
                    value = tenureMonthsText,
                    onValueChange = { newVal ->
                        val clean = newVal.filter { it.isDigit() }
                        tenureMonthsText = clean
                        val m = clean.toIntOrNull() ?: 0
                        if (m > 0) {
                            val computed = MoneyLentReminderHelper.computeExpectedReturnDate(givenDateText, m)
                            if (computed.isNotEmpty()) returnDateText = computed
                        }
                    },
                    label = { Text("Tenure / Duration in Months (Optional)") },
                    placeholder = { Text("e.g. 6 or 12 (Leave empty if open-ended)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_dialog_lent_tenure"),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp)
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
                        val isSel = tenureMonthsText == mVal
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isSel) Color(0xFFD97706) else Color(0xFFFFFBEB),
                            border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    tenureMonthsText = mVal
                                    val mInt = mVal.toIntOrNull() ?: 0
                                    returnDateText = if (mInt > 0) MoneyLentReminderHelper.computeExpectedReturnDate(givenDateText, mInt) else ""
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

                if (isWithInterest && evalPrincipal > 0.0 && evalRate > 0.0) {
                    val tDisplay = if (evalTenure > 0) evalTenure else 12
                    val interestAmt = autoReceivable - evalPrincipal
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
                                    text = "Expected Receivable (${tDisplay}M @ $evalRate%)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF065F46)
                                )
                                Text(
                                    text = "${CurrencyFormatter.formatInr(evalPrincipal)} + ${CurrencyFormatter.formatInr(interestAmt)} = ${CurrencyFormatter.formatInr(autoReceivable)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = Color(0xFF047857)
                                )
                            }
                            TextButton(
                                onClick = { receivableText = MathExpressionEvaluator.formatPlain(autoReceivable) }
                            ) {
                                Text("Apply", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF059669))
                            }
                        }
                    }
                }

                // Individual Full-Width Row 2: Current Receivable Value
                MathAmountTextField(
                    value = receivableText,
                    onValueChange = { receivableText = it },
                    label = "Current Receivable Value (₹)",
                    placeholder = "Auto-filled from principal + interest if left empty",
                    testTag = "input_dialog_lent_receivable",
                    modifier = Modifier.fillMaxWidth()
                )

                DateFieldWithPicker(
                    value = givenDateText,
                    onValueChange = { newDate ->
                        givenDateText = newDate
                        val m = tenureMonthsText.toIntOrNull() ?: 0
                        if (m > 0) {
                            val computed = MoneyLentReminderHelper.computeExpectedReturnDate(newDate, m)
                            if (computed.isNotEmpty()) returnDateText = computed
                        }
                    },
                    label = "Date Money Given",
                    modifier = Modifier.fillMaxWidth()
                )

                DateFieldWithPicker(
                    value = returnDateText,
                    onValueChange = { returnDateText = it },
                    label = "Expected Return / Reminder Date (Optional)",
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = notesText,
                    onValueChange = { notesText = it },
                    label = { Text("Purpose / Agreement Notes (Optional)") },
                    placeholder = { Text("e.g., Given via UPI, promised return after bonus...") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                    shape = RoundedCornerShape(10.dp)
                )
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val prin = MathExpressionEvaluator.evaluate(principalText) ?: 0.0
                        val rate = if (isWithInterest) (interestRateText.toDoubleOrNull() ?: 0.0) else 0.0
                        val tenure = tenureMonthsText.toIntOrNull() ?: 0
                        val enteredRec = MathExpressionEvaluator.evaluate(receivableText)
                        val finalRec = if (enteredRec != null && enteredRec > 0.0) {
                            enteredRec
                        } else {
                            MoneyLentReminderHelper.calculateExpectedReceivable(
                                principal = prin,
                                annualRatePercent = rate,
                                tenureMonths = tenure,
                                givenDateStr = givenDateText
                            )
                        }
                        onSave(
                            borrowerName,
                            prin,
                            finalRec,
                            rate,
                            tenure,
                            givenDateText,
                            returnDateText,
                            notesText,
                            statusText
                        )
                    },
                    enabled = borrowerName.isNotBlank() && (MathExpressionEvaluator.evaluate(principalText) ?: 0.0) > 0.0,
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("btn_save_dialog_lent"),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706))
                ) {
                    Text(
                        text = if (existingAsset != null) "Save Changes" else "Save Entry",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    )
}
