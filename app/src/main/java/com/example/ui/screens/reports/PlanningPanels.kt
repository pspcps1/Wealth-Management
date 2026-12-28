package com.example.ui.screens.reports

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.finance.*
import com.example.ui.components.CurrencyFormatter

private val navy = Color(0xff182E4D)
private val sea = Color(0xff087E76)
private val cobalt = Color(0xff335AD4)
private val muted = Color(0xff526780)
private fun money(n: Double) = CurrencyFormatter.formatInr(n)
private fun pct(n: Double?) = n?.let { "%.2f%%".format(it) } ?: "—"

@Composable private fun Block(title: String, body: @Composable ColumnScope.() -> Unit) {
    Surface(color = Color.White, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, Color(0xffDFE7F0))) {
        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = navy)
            body()
        }
    }
}

@Composable private fun Note(text: String) {
    Text(text, fontSize = 12.sp, lineHeight = 17.sp, color = muted)
}

@Composable private fun Line(label: String, value: String, color: Color = navy) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, Modifier.weight(1f), fontSize = 13.sp, color = muted)
        Text(value, fontWeight = FontWeight.SemiBold, color = color, fontSize = 14.sp)
    }
}

@Composable private fun Bar(ratio: Double, color: Color = sea) {
    Box(Modifier.fillMaxWidth().height(8.dp).background(Color(0xffEAF0F7), RoundedCornerShape(8.dp))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(ratio.coerceIn(0.0,1.0).toFloat()).background(color, RoundedCornerShape(8.dp)))
    }
}

@Composable private fun Amount(label: String, input: String, change: (String) -> Unit) {
    OutlinedTextField(input, change, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(label, fontSize = 13.sp) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}

@Composable private fun PerformanceRows(row: CategoryPerformance) {
    Line("Remaining cost", money(row.cost))
    Line("Unrealised gain / loss", money(row.value - row.cost), if (row.value >= row.cost) sea else Color(0xffB73749))
    if (row.gain != null) {
        Line("Net invested this month", money(row.deposits - row.withdrawals))
        Line("Gross distributions", money(row.income))
        Line("Month’s gain incl. payouts", money(row.gain))
    }
    Line("1 month  /  12 months", "${pct(row.monthly)}  /  ${pct(row.annual)}")
}

@Composable internal fun CategoryDetails(rows: List<CategoryPerformance>, category: String? = null) {
    val total = rows.sumOf { it.value }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Block("Investment categories") {
            Line(category ?: "Including property", money(total))
            Note("Monthly return uses the change less net deposits plus gross distributions, divided by opening value. Annual return links 12 monthly returns. A dash means the history is incomplete.")
        }
        rows.forEach { row ->
            var expanded by remember(row.name) { mutableStateOf(false) }
            Block(row.name) {
                val share = if (total > 0) row.value / total else 0.0
                Line(money(row.value), pct(100 * share), sea)
                Bar(share)
                PerformanceRows(row)
                TextButton({ expanded = !expanded }) {
                    Text(if (expanded) "Hide holdings" else "Show holdings (${row.holdings.size})")
                }
                if (expanded) row.holdings.forEach {
                    HorizontalDivider()
                    Line(it.name, money(it.value), cobalt)
                    PerformanceRows(it)
                }
            }
        }
    }
}

@Composable internal fun ProjectionPanel(source: Planning, mf: Boolean = false) {
    val plan = remember(source, mf) {
        if (mf) source.copy(buckets = source.buckets.filter { it.id == "mutual_funds" }) else source
    }
    var duration by remember { mutableStateOf("5") }
    var expected by remember { mutableStateOf("8") }
    var additional by remember(plan.buckets.map { it.id }) { mutableStateOf("") }
    var customize by remember { mutableStateOf(false) }
    val custom = remember(source.month) { mutableStateMapOf<String, String>() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Block(if (mf) "Mutual funds + future SIPs" else "Investment forecast") {
            Note("As of ${plan.month} • active profile")
            Line("Current value", money(plan.value))
            Line("Cost to date", money(plan.cost))
            Line("Due next month", money(plan.next))
            Note("Compare today’s holdings alone with continuing scheduled deposits. Add only a new SIP below.")
            plan.buckets.filter { it.rules.isNotEmpty() }.forEach { bucket ->
                Note("${bucket.name} · ${money(bucket.due(plan.month.plusMonths(1)))} next month")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2, 5, 10).forEach { n ->
                    FilterChip(duration == n.toString(), { duration = n.toString() }, label = { Text("${n}Y") })
                }
            }
            if (mf) Amount("Years (1–60)", duration) { duration = it }
            Amount("Annual return (%)", expected) { expected = it }
            Amount("Additional SIP per month (₹)", additional) { additional = it }
            if (!mf && plan.buckets.isNotEmpty()) {
                TextButton({ customize = !customize }) { Text(if (customize) "Use one rate" else "Set rates by category") }
                if (customize) plan.buckets.forEach { bucket ->
                    Amount("${bucket.name} (%)", custom[bucket.id].orEmpty()) { custom[bucket.id] = it }
                }
            }
        }
        val years = duration.toIntOrNull()
        val rate = expected.toDoubleOrNull()
        val extra = additional.ifBlank { "0" }.toDoubleOrNull()
        val rates = if (customize) custom.filterKeys { id -> plan.buckets.any { it.id == id } }.filterValues { it.isNotBlank() }.mapValues { it.value.toDoubleOrNull() ?: Double.NaN } else emptyMap()
        if (years == null || years !in 1..60 || rate == null || rate !in -99.0..100.0 || extra == null ||
            extra !in 0.0..1e12 || rates.values.any { it !in -99.0..100.0 }) {
            Note("Check the duration, additional SIP and annual rates (−99% to 100%).")
            return@Column
        }
        val series = remember(plan, years, rate, extra, rates) { plan.project(years, rate, extra, rates) }
        val end = series.last()
        Block("Stop vs continue · ${plan.month.plusYears(years.toLong())}") {
            Line("Stop · holdings only", money(end.existing), cobalt)
            Line("Continue · with deposits", money(end.value), sea)
            Line("Difference", money(end.future))
            Note("Stop assumes no new contributions. Continue includes scheduled SIPs, RD and PF deposits where applicable, plus the extra SIP. Both use the same rates.")
        }
        Block("Year by year") {
            Note("Blue · no new deposits     Green · continue investing")
            val peak = series.maxOf { it.value }.coerceAtLeast(1.0)
            series.drop(1).forEach { point ->
                val previous = series[point.year - 1]
                HorizontalDivider()
                Text("${plan.month.plusYears(point.year.toLong())}   ·   Year ${point.year}", fontWeight = FontWeight.SemiBold)
                Line("Stop", money(point.existing), cobalt)
                Bar(point.existing / peak, cobalt)
                Line("Continue", money(point.value), sea)
                Bar(point.value / peak, sea)
                Note("Added this year ${money(point.deposits - previous.deposits)} · gap ${money(point.future)}")
            }
        }
        Block("With deposits · year $years") {
            Line("Existing holdings at end", money(end.existing))
            Line("Growth on holdings", money(end.existing - plan.value))
            Line("Future deposits", money(end.deposits))
            Line("Growth on deposits", money(end.future - end.deposits))
            HorizontalDivider()
            Line("Total invested", money(plan.cost + end.deposits))
            Line("Estimated new gains", money(end.value - plan.value - end.deposits), sea)
            Note("Effective annual rates, compounded monthly. Contributions arrive at month end. Flat extra SIP, no taxes, fees or automatic reinvestment of salary.")
        }
        if (!mf) Block("By category · year $years") {
            plan.buckets.forEach { b ->
                val r = rates[b.id] ?: rate
                val result = plan.copy(buckets = listOf(b)).project(years, r).last()
                Text("${b.name} · $r%", fontWeight = FontWeight.SemiBold)
                Line("Stop", money(result.existing), cobalt)
                Line("Continue", money(result.value), sea)
                Bar(result.value / end.value.coerceAtLeast(1.0), cobalt)
                Note("Today ${money(b.value)}   +   deposits ${money(result.deposits)}   +   growth ${money(result.value - b.value - result.deposits)}")
            }
            if (extra > 0) Line("Extra SIP with growth", money(plan.copy(buckets = emptyList()).project(years, rate, extra).last().value))
        }
        Block("With deposits · compare rates") {
            listOf(rate - 2, rate, rate + 2).filter { it in -99.0..100.0 }.forEach { r ->
                Line("${pct(r)} annually", money(plan.project(years, r, extra).last().value))
            }
        }
    }
}

@Composable internal fun FireScenario(plan: Planning) {
    val settings = plan.resolved
    var extra by remember { mutableStateOf("") }
    var rate by remember(settings) { mutableStateOf(settings.expectedReturnRate.toString()) }
    var inflation by remember(settings) { mutableStateOf(settings.inflationRate.toString()) }
    var expenses by remember(settings) { mutableStateOf(settings.monthlyExpenses.toString()) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Block("FIRE · ${plan.month}") {
            Line("Net worth after debt", money(plan.netWorth))
            Line("Investments", money(plan.value))
            Line("Liabilities", money(plan.liabilities))
            Line("Starting corpus", money(plan.corpus))
            Line("Net pay + other inflows", money(plan.income))
            Line("Next contribution", money(settings.monthlyInvestment))
            Line("Monthly income less spending", money(plan.income - settings.monthlyExpenses))
            if (settings.monthlyInvestment > plan.income - settings.monthlyExpenses)
                Note("Planned contributions exceed the recorded surplus. Check payroll deductions and other funding before relying on the timeline.")
            Note("Expenses use the higher of recorded spending and recurring bills, then saved settings if both are missing. Only scheduled savings grow the portfolio. Liabilities reduce the starting corpus once.")
            Amount("Monthly expenses (₹)", expenses) { expenses = it }
            Amount("Expected annual return (%)", rate) { rate = it }
            Amount("Inflation (%)", inflation) { inflation = it }
            Amount("Extra monthly SIP (₹)", extra) { extra = it }
        }
        val r = rate.toDoubleOrNull()
        val i = inflation.toDoubleOrNull()
        val e = extra.ifBlank { "0" }.toDoubleOrNull()
        val spend = expenses.toDoubleOrNull()
        if (r == null || r !in -99.0..100.0 || i == null || i !in 0.0..100.0 || e == null || e !in 0.0..1e12 || spend == null || spend !in 0.01..1e12) {
            Note("Enter monthly expenses and valid assumptions to estimate FIRE.")
            return@Column
        }
        val scenario = settings.copy(expectedReturnRate = r, inflationRate = i, monthlyExpenses = spend)
        val base = remember(plan, scenario) { plan.fire(scenario) }
        val forecast = remember(plan, scenario, e) { plan.fire(scenario, e) }
        Block("Path to independence") {
            Note("Annual spending ÷ ${settings.swrRate}% withdrawal rate. The target rises with inflation. Annual SIP step-up is ${settings.annualStepUpRate}%.")
            Line("FIRE number today", money(forecast.targetFireCorpus))
            Line("Current plan", if (base.reachable) base.projectedFireYear.toString() else "Beyond 60 years")
            Line("With extra SIP", if (forecast.reachable) "%.1f years · %d".format(forecast.yearsToFire, forecast.projectedFireYear) else "Beyond 60 years", sea)
            val growth = listOf(forecast.projectedCorpus5Yrs, forecast.projectedCorpus10Yrs, forecast.projectedCorpus15Yrs)
            growth.forEachIndexed { index, v ->
                Line("Year ${5 * (index + 1)}", money(v))
                Bar(v / growth.max().coerceAtLeast(1.0))
            }
        }
    }
}

@Composable internal fun InvestmentCashFlow(flow: com.example.domain.model.CashFlowDeepDiveReport) {
    Block("Investment cash flow") {
        Line("Planned contributions", money(flow.plannedInvestments))
        Line("Recorded contributions", money(flow.actualInvestments))
        Line("Gross payouts", money(flow.grossReceipts))
        Line("TDS withheld", money(flow.withholding))
        Line("Income after TDS", money(flow.grossReceipts - flow.withholding), sea)
        Line("Principal returned", money(flow.principalReturned))
        Line("Scheduled interest after TDS", money(flow.scheduledInterest))
        Note("Only recorded receipts count as income. Principal is shown separately.")
    }
}
