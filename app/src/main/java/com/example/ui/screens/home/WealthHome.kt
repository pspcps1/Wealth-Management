package com.example.ui.screens.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.entity.*
import com.example.domain.finance.*
import com.example.ui.components.CurrencyFormatter
import com.example.ui.components.GlobalPrivacyEyeButton
import com.example.ui.screens.portfolio.InvestmentImportDialog
import com.example.ui.screens.portfolio.PortfolioViewModel
import java.time.YearMonth
import java.util.UUID

@Composable
fun WealthHome(
    vm: WealthViewModel, portfolio: PortfolioViewModel, entry: () -> Unit,
    reports: () -> Unit, detailed: () -> Unit
) {
    val selection by vm.owner.collectAsStateWithLifecycle()
    val household by vm.family.collectAsStateWithLifecycle()
    val data by vm.review.collectAsStateWithLifecycle()
    val person = household.people.find { it.id == selection }
    var profiles by rememberSaveable { mutableStateOf(false) }
    var importing by rememberSaveable { mutableStateOf(false) }
    val tab by vm.reviewTab.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    val review = data
    Column(Modifier.fillMaxSize().background(paper).statusBarsPadding().widthIn(max = 940.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 880.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clip(shape).clickable { profiles = true }.padding(6.dp)) {
                Hint("Monthly review")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(person?.name ?: "Household", color = ink, fontWeight = FontWeight.Bold, fontSize = 21.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                    Icon(Icons.Default.ExpandMore, "Manage profiles", tint = green)
                }
            }
            GlobalPrivacyEyeButton()
            Spacer(Modifier.width(6.dp))
            FilledTonalButton(onClick = { importing = true }, modifier = Modifier.testTag("import_home"),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = ink, contentColor = Color.White)) {
                Icon(Icons.Default.FileDownload, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Import")
            }
        }
        if (review == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            return@Column
        }
        val period = review.period
        Row(Modifier.widthIn(max = 560.dp).fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            IconButton(onClick = { vm.month.value = period.minusMonths(1) }) { Icon(Icons.Default.ChevronLeft, "Previous month") }
            TextButton(onClick = { picking = true }) {
                Icon(Icons.Default.CalendarMonth, null, Modifier.size(18.dp), tint = green)
                Text("  ${period.label()}  ", color = ink, fontWeight = FontWeight.Bold)
                Icon(Icons.Default.ExpandMore, "Change month", tint = green)
            }
            IconButton(onClick = { vm.month.value = period.plusMonths(1) }) { Icon(Icons.Default.ChevronRight, "Next month") }
        }
        val tabs = listOf("Overview", "Returns", "Income", "Tax")
        Row(Modifier.widthIn(max = 880.dp).padding(horizontal = 14.dp).fillMaxWidth()
            .background(Color.White, RoundedCornerShape(16.dp)).padding(4.dp)) {
            tabs.forEachIndexed { index, title ->
                Box(Modifier.weight(if (index == 3) .7f else 1f).clip(RoundedCornerShape(12.dp))
                    .background(if (index == tab) mint else Color.Transparent)
                    .clickable { vm.reviewTab.value = index }.heightIn(min = 42.dp), contentAlignment = Alignment.Center) {
                    Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = if (index == tab) green else muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        key(tab, selection, period) {
            LazyColumn(Modifier.widthIn(max = 880.dp).fillMaxSize(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (tab) {
                    0 -> {
                        item { WealthHero(review, if (person == null && period == YearMonth.now()) household.debts else null) }
                        if (review.current.rows.isEmpty()) item {
                            Panel("Start your portfolio") {
                                Hint("Import mutual funds, stocks or ETFs. Add bonds, deposits and cash from Entry.")
                                Action("Import a statement") { importing = true }
                                OutlinedButton(entry, Modifier.fillMaxWidth()) { Text("Add a holding") }
                            }
                        } else {
                            item { ReviewHighlights(review, entry) { vm.reviewTab.value = it } }
                            item { Allocation(review, household, person == null) }
                        }
                        item {
                            Panel("Salary & tax") {
                                Hint("Review a payslip, automate credits and compare both tax regimes for each family member.")
                                Action("Open tax planner") { vm.reviewTab.value = 3 }
                            }
                        }
                        item {
                            Panel("Detailed reports") {
                                Hint("Explore expenses, loans, goals and retirement for this selection.")
                                Action("View detailed reports", click = reports)
                                OutlinedButton(detailed, Modifier.fillMaxWidth()) { Text("Portfolio analysis & goals") }
                            }
                        }
                    }
                    1 -> returnsReport(review, household, vm)
                    2 -> incomeReport(review, household, vm)
                    3 -> taxReport(review, household, person, vm) { profiles = true }
                }
            }
        }
    }
    if (profiles) Profiles(household.people, selection, vm) { profiles = false }
    if (importing) InvestmentImportDialog(portfolio, onDismiss = { importing = false }, onApplied = { owner, month ->
        vm.owner.value = owner.ifBlank { null }
        vm.month.value = YearMonth.parse(month)
        vm.reviewTab.value = 0
    })
    if (picking) {
        var input by remember { mutableStateOf(vm.month.value.toString()) }
        Sheet("Review month", { picking = false }) {
            OutlinedTextField(input, { input = it }, label = { Text("Month (YYYY-MM)") }, modifier = Modifier.fillMaxWidth())
            Action("View month", input.period() != null) { vm.month.value = input.period()!!; picking = false }
            TextButton({ vm.month.value = YearMonth.now(); picking = false }) { Text("Go to this month") }
        }
    }
}

@Composable
internal fun Profiles(people: List<Investor>, selected: String?, vm: WealthViewModel, close: () -> Unit) {
    var editing by remember { mutableStateOf<Investor?>(null) }
    var name by remember { mutableStateOf("") }
    Sheet("Investment profiles", close) {
        Action("All household investments") { vm.owner.value = null; close() }
        people.forEach { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ vm.owner.value = p.id; close() }, Modifier.weight(1f)) {
                    if (selected == p.id) Icon(Icons.Default.Check, null)
                    Text(p.name, color = ink)
                }
                IconButton({ editing = p; name = p.name }) { Icon(Icons.Default.Edit, "Rename ${p.name}") }
            }
        }
        HorizontalDivider()
        OutlinedTextField(name, { name = it.take(40) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(if (editing == null) "New profile name" else "Rename profile") })
        Action(if (editing == null) "Add profile" else "Save name",
            name.isNotBlank() && people.none { it.name.equals(name.trim(), true) && it.id != editing?.id }) {
            vm.save(Investor(editing?.id ?: UUID.randomUUID().toString(), name.trim()))
            close()
        }
        Hint("Profiles share this device. Move an investment and its history from Returns. In Household, new entries default to ${people.find { it.id == "self" }?.name ?: "Me"} unless you select a different owner.")
    }
}

@Composable
private fun WealthHero(review: ReviewState, debts: Double?) {
    val period = review.current
    val prior = review.history.dropLast(1).last()
    val future = period.month > YearMonth.now()
    val series = review.history.dropWhile { it.rows.isEmpty() }
    Column(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(ink, Color(0xFF07565C))))
        .padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Hint(when { future -> "Last known assets"; debts != null -> "Household net worth"; else -> "Total assets" }, mint)
        Text(money(period.assets - (debts ?: 0.0)), color = Color.White, fontSize = 32.sp,
            lineHeight = 40.sp, fontWeight = FontWeight.Bold)
        if (debts != null) Hint("Assets ${money(period.assets)}   ·   Debt ${money(debts)}", mint)
        if (series.size > 1 && !future) {
            val amounts = series.map { it.assets }
            Canvas(Modifier.fillMaxWidth().height(78.dp).padding(vertical = 8.dp, horizontal = 3.dp)) {
                val low = amounts.min()
                val range = amounts.max() - low
                val points = amounts.mapIndexed { i, number ->
                    Offset(size.width * i / amounts.lastIndex,
                        size.height * if (range > 0) (1 - (number - low) / range).toFloat() else .5f)
                }
                val line = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    points.drop(1).forEach { lineTo(it.x, it.y) }
                }
                val accent = Color(0xFF7CE4C4)
                drawPath(line, accent, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                line.lineTo(size.width, size.height)
                line.lineTo(0f, size.height)
                line.close()
                drawPath(line, Brush.verticalGradient(listOf(accent.copy(alpha = .26f), Color.Transparent)))
                points.forEach { drawCircle(Color.White, 3.dp.toPx(), it) }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Hint(series.first().month.label(), mint)
                Hint("Asset value", mint)
                Hint(period.month.label(), mint)
            }
            if (prior.rows.isNotEmpty()) Hint("Asset change  ${money(period.assets - prior.assets, true)} this month", Color.White)
        }
        if (period.rows.any { it.stale }) Hint("Includes carried balances. Review them in Entry.", mint)
    }
}

@Composable
private fun ReviewHighlights(review: ReviewState, entry: () -> Unit, navigate: (Int) -> Unit) {
    val now = review.current
    val due = review.schedule.filter { YearMonth.from(it.date) == review.period }
    Panel("Monthly review") {
        Metric("Investment gain", if (now.ranked.isEmpty()) "Awaiting data" else money(now.gain, true),
            if (now.gain < 0) coral else green)
        Metric("Net income received", precise(now.net), green)
        Metric("Expected after TDS", precise(due.sumOf { it.net }))
        val leader = now.ranked.firstOrNull()
        if (leader != null) {
            HorizontalDivider(color = edge)
            Metric("Highest return · ${leader.asset.name}", CurrencyFormatter.formatGrowthPercentage(leader.percent))
            if (now.ranked.size > 1) Metric("Lowest return · ${now.ranked.last().asset.name}",
                CurrencyFormatter.formatGrowthPercentage(now.ranked.last().percent))
            Hint("Based on ${now.ranked.size} comparable investments. Includes gross payouts and excludes fresh capital.")
        } else Hint("Save two consecutive month-end balances to compare returns.")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ navigate(1) }) { Text("See returns", color = green) }
            TextButton({ navigate(2) }) { Text("Track income", color = green) }
        }
        if (now.rows.any { it.stale }) Action("Review balances", click = entry)
    }
}

@Composable
private fun Allocation(review: ReviewState, household: Household, all: Boolean) {
    val now = review.current
    val byOwner = all && household.people.size > 1
    val groups = now.rows.groupBy { row ->
        if (byOwner) household.people.find { it.id == row.asset.ownerId }?.name ?: "Other"
        else row.asset.categoryId.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }.mapValues { it.value.sumOf { row -> row.closing } }.toList().sortedByDescending { it.second }
    Panel(if (byOwner) "Assets by profile" else "Asset allocation") {
        groups.forEach { (name, amount) ->
            val fraction = if (now.assets > 0) (amount / now.assets).toFloat().coerceIn(0f, 1f) else 0f
            Metric(name, "${money(amount)}  ·  ${kotlin.math.round(fraction * 100).toInt()}%")
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(shape),
                color = green, trackColor = mint)
        }
    }
}
