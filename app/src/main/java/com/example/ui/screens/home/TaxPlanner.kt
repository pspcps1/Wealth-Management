package com.example.ui.screens.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.*
import com.example.data.repository.*
import com.example.domain.finance.*
import com.example.ui.components.CurrencyFormatter
import com.example.util.PaySlipReader
import com.example.util.SlipDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth

internal fun LazyListScope.taxReport(
    data: ReviewState, household: Household, person: Investor?, vm: WealthViewModel, profiles: () -> Unit
) {
    if (person == null) {
        item {
            Panel("Choose a taxpayer") {
                Hint("Each person gets a separate tax calculation, salary history and credit schedule.")
                household.people.forEach { p -> Action(p.name) { vm.owner.value = p.id } }
                TextButton(profiles) { Text("Manage profiles") }
            }
        }
        return
    }
    val year = data.period.fiscalStart()
    val slips = household.slips.filter { it.ownerId == person.id && it.month.inFiscalYear(year) }
    val plan = household.plans.firstOrNull { it.ownerId == person.id && it.year == year } ?: TaxPlan(person.id, year)
    val fy = "FY $year–${(year + 1) % 100}"
    item {
        var add by remember { mutableStateOf(false) }
        var credits by remember { mutableStateOf(false) }
        Panel("Payroll · ${person.name}") {
            Action("Upload or enter a payslip") { add = true }
            OutlinedButton({ credits = true }, Modifier.fillMaxWidth()) { Text("Automatic monthly credits") }
            val active = household.rules.filter { it.notes.startsWith("Payroll/${person.id}/") && it.endMonth == null && it.isActive }
            if (active.isEmpty()) Hint("Salary, PF and meal credits are off until you set them up.")
            active.forEach { Metric("${it.name} from ${it.startMonth}", precise(it.monthlyAmount)) }
        }
        if (add) SlipEditor(null, person, household, data, vm, { add = false })
        if (credits) CreditEditor(person, household, data, vm) { credits = false }
    }
    if (year in 2025..2026) {
        val totals = SalaryTax.calculate(plan, slips, data.ledger.credits)
        item {
            var declarations by remember { mutableStateOf(false) }
            var modern by rememberSaveable { mutableStateOf(true) }
            val selected = if (modern) totals.newRegime else totals.oldRegime
            val remaining = (1..12).count { offset ->
                val month = YearMonth.of(year, 4).plusMonths(offset.toLong() - 1)
                month >= YearMonth.now() && slips.none { it.month == month.toString() }
            }
            val missing = 12 - remaining - slips.size
            val rows = listOf(
                "Gross annual salary" to money(totals.salary),
                "Recorded taxable payouts" to money(totals.grossIncome),
                "Additional income" to money(plan.otherIncome),
                "Taxable income" to money(selected.taxable),
                "Tax with cess" to money(selected.tax),
                "Salary TDS" to money(totals.salaryTds),
                "Investment TDS" to money(totals.incomeTds),
                "Other tax paid" to money(plan.otherTaxPaid),
                (if (selected.balance < 0) "Potential excess paid" else "Tax remaining") to money(kotlin.math.abs(selected.balance)),
                "New regime tax" to money(totals.newRegime.tax),
                "Old regime tax" to money(totals.oldRegime.tax)
            )
            val scheduledPay = data.cashFlow(household).salary
            Panel("Tax planner · $fy") {
                if (slips.isEmpty() && plan.annualSalary == 0.0 && scheduledPay > 0) {
                    Metric("Scheduled salary · ${data.period.label()}", money(scheduledPay))
                    Hint("A credit schedule can be take-home pay. Add a payslip or declare gross annual salary for a tax estimate.")
                }
                if (slips.isEmpty() && plan.annualSalary == 0.0 && plan.otherIncome == 0.0 &&
                    totals.grossIncome == 0.0 && plan.otherTaxPaid == 0.0) {
                    if (scheduledPay == 0.0) Hint("Add a payslip or declare annual income to estimate tax for this profile.")
                    Action("Edit annual declarations") { declarations = true }
                    return@Panel
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(modern, { modern = true }, { Text("New regime") })
                    FilterChip(!modern, { modern = false }, { Text("Old regime") })
                }
                Hint(if (selected.balance < 0) "Estimated excess paid" else "Estimated tax remaining")
                Text(money(kotlin.math.abs(selected.balance)), color = ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                if (remaining > 0 && selected.balance > 0)
                    Hint("Before further TDS, ${money(selected.balance / remaining)} per remaining pay month ($remaining months).")
                if (missing > 0) Hint("$missing earlier months have no payslip. Add their TDS or enter it once under other tax paid. Missing credits can overstate the balance.", coral)
                val diff = totals.oldRegime.tax - totals.newRegime.tax
                if (kotlin.math.abs(diff) >= 1.0)
                    Hint("${if (diff > 0) "New" else "Old"} regime saves about ${money(kotlin.math.abs(diff))} on these inputs.", green)
                rows.take(8).forEach { (k,v) -> Metric(k,v) }
                HorizontalDivider()
                rows.takeLast(2).forEach { (k,v) -> Metric(k,v) }
                Hint(if (plan.annualSalary > 0) "Using your annual salary override."
                    else if (slips.isEmpty()) "No salary recorded. Add a payslip or enter expected annual salary."
                    else "Salary uses the average of ${slips.size} saved months × 12. Override for bonuses or job changes.")
                if (!modern) Metric("Professional tax paid", money(totals.professionalTax))
                Hint("Recorded PF ${money(totals.employeePf)}. Old regime 80C room ${money((150000 - totals.employeePf - plan.extra80C).coerceAtLeast(0.0))}.")
                Action("Edit annual declarations") { declarations = true }
                SaveReport(fy, if (modern) "New regime" else "Old regime", rows)
                Hint("Estimate for resident individuals with ordinary income. Includes standard deduction, rebate, marginal relief, surcharge and 4% cess. Recorded payouts are taxable here. Excludes special-rate gains, exempt income and future payouts. Verify with Form 16 and AIS.")
            }
            if (declarations) PlanEditor(plan, totals, vm) { declarations = false }
        }
    } else item {
        Panel(fy) {
            Hint("Tax estimates are supported for FY 2025–26 and 2026–27.")
            Action("Open FY 2026–27") { vm.month.value = YearMonth.of(2026, 4) }
        }
    }
    item { Text("Payslips · $fy", color = ink, fontWeight = FontWeight.Bold) }
    items(slips, key = { it.month }) { slip ->
        var edit by remember { mutableStateOf(false) }
        Panel(YearMonth.parse(slip.month).label()) {
            Metric("Gross pay", precise(slip.gross))
            Metric("TDS", precise(slip.tds))
            Metric("Employee PF", precise(slip.employeePf))
            slip.professionalTax?.let { Metric("Professional tax", precise(it)) }
            slip.meal?.let { Metric("Meal benefit", precise(it)) }
            slip.takeHome?.let { Metric("Net pay", precise(it), green) }
            TextButton({ edit = true }) { Text("Review payslip") }
        }
        if (edit) SlipEditor(slip, person, household, data, vm, { edit = false })
    }
}

@Composable
private fun PlanEditor(plan: TaxPlan, totals: AnnualTax, vm: WealthViewModel, close: () -> Unit) {
    val fields = listOf("Expected annual gross salary", "Other eligible 80C incl. planned PF", "Additional NPS · 80CCD(1B)",
        "Eligible 80D after applicable limits", "Eligible HRA exemption", "Self-occupied home interest",
        "Other slab income incl. expected interest", "Other TDS or advance tax paid", "Age at FY end")
    val inputs = remember { listOf(plan.annualSalary, plan.extra80C, plan.nps, plan.health, plan.hra, plan.homeInterest,
        plan.otherIncome, plan.otherTaxPaid, plan.age.toDouble()).map { it.input() }.toMutableStateList() }
    Sheet("Annual declarations", close) {
        Hint("Enter eligible annual rupee amounts. Leave salary blank to project from payslips. Recorded PF of ${money(totals.employeePf)} and investment receipts are already included.")
        fields.forEachIndexed { i, label ->
            if (i == 1) Hint("Old regime deductions", green)
            if (i == 6) Hint("Both regimes", green)
            Amount(label, inputs[i]) { inputs[i] = it }
        }
        Hint("80C including PF is capped at ₹1.5 lakh, extra NPS at ₹50,000 and home interest at ₹2 lakh. Age defaults to under 60.")
        val n = inputs.map { it.amount() ?: -1.0 }
        Action("Save declarations", n.all { it >= 0 } && n[8] <= 120 && n[8] % 1 == 0.0) {
            vm.save(TaxPlan(plan.ownerId, plan.year, n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7], n[8].toInt()))
            close()
        }
    }
}

@Composable
private fun SlipEditor(
    original: SalarySlip?, person: Investor, family: Household, data: ReviewState,
    vm: WealthViewModel, close: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var month by remember { mutableStateOf(original?.month ?: data.period.toString()) }
    var gross by remember { mutableStateOf(original?.gross?.input().orEmpty()) }
    var tds by remember { mutableStateOf(original?.tds?.input().orEmpty()) }
    var pf by remember { mutableStateOf(original?.employeePf?.input().orEmpty()) }
    var professional by remember { mutableStateOf(original?.professionalTax?.input().orEmpty()) }
    var net by remember { mutableStateOf(original?.takeHome?.input().orEmpty()) }
    var meal by remember { mutableStateOf(original?.meal?.input().orEmpty()) }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<SlipDraft?>(null) }
    var setup by remember { mutableStateOf(false) }
    var originalUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val result = withContext(Dispatchers.IO) { PaySlipReader.read(context, uri, password) }
                originalUri = uri
                draft = result
                month = result.month.orEmpty()
                gross = result.gross?.input().orEmpty()
                tds = result.tds?.input().orEmpty()
                pf = result.pf?.input().orEmpty()
                professional = result.professionalTax?.input().orEmpty()
                net = result.takeHome?.input().orEmpty()
                meal = result.meal?.input().orEmpty()
                message = if (result.gross == null) "Gross pay was unclear. Check the month and complete the missing fields."
                    else "Check every amount against the monthly column of your payslip."
            } catch (_: Exception) {
                message = "Could not read this PDF. Check its password or enter figures manually for a scanned slip."
            } finally {
                password = ""
                busy = false
            }
        }
    }
    if (setup) {
        CreditEditor(person, family, data, vm, draft, close)
        return
    }
    Sheet("Payslip · ${person.name}", close) {
        if (original == null) {
            Hint("Select a text-based PDF. Saving retains the original PDF and confirmed figures on this device and in full backups.")
            OutlinedTextField(password, { password = it }, label = { Text("PDF password if required") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
            Action(if (busy) "Reading…" else "Choose PDF", !busy) { pick.launch(arrayOf("application/pdf")) }
            if (message.isNotBlank()) Hint(message, green)
        }
        OutlinedTextField(month, { month = it }, enabled = original == null, singleLine = true,
            label = { Text("Salary month (YYYY-MM)") }, modifier = Modifier.fillMaxWidth())
        Amount("Monthly gross salary (₹)", gross) { gross = it }
        Amount("Monthly income tax / TDS (₹)", tds) { tds = it }
        Amount("Employee PF only (₹)", pf) { pf = it }
        Amount("Professional tax paid (₹)", professional) { professional = it }
        Amount("Net pay to bank (₹)", net) { net = it }
        Amount("Meal benefit (₹)", meal) { meal = it }
        draft?.deductions?.let { deductions ->
            Metric("Total deductions on slip", precise(deductions))
            if (net.isNotBlank() && kotlin.math.abs((gross.amount() ?: 0.0) - deductions - (net.amount() ?: 0.0)) > .01)
                Hint("Gross less deductions differs from net pay. Check the Actual column.", coral)
        }
        Hint("Net pay and meal benefit are used for credits. They are not added to gross salary.")
        val existing = family.slips.any { it.ownerId == person.id && it.month == month }
        if (existing) Hint("Saving replaces this person's payslip for $month.")
        Hint("Blank PF and TDS count as zero. Include all employers for the month.")
        val pay = gross.amount()
        val tax = tds.amount()
        val epf = pf.amount()
        if (month.period()?.let { it > YearMonth.now() } == true) Hint("Select a completed or current pay month.", coral)
        val valid = !busy && month.period()?.let { it <= YearMonth.now() } == true &&
            pay != null && pay > 0 && tax != null && epf != null && professional.amount() != null &&
            tax + epf + professional.amount()!! <= pay && net.amount()?.let { it <= pay } == true &&
            meal.amount() != null
        fun reviewedSlip() = SalarySlip(person.id, month, pay!!, tax!!, epf!!,
                professional.amount()?.takeIf { professional.isNotBlank() },
                net.amount()?.takeIf { net.isNotBlank() }, meal.amount()?.takeIf { meal.isNotBlank() })
        fun save() {
            vm.save(reviewedSlip(), originalUri)
            vm.month.value = month.period()!!
        }
        Action(if (existing) "Update payslip" else "Save payslip", valid) { save(); close() }
        if (original == null) {
            OutlinedButton({
                val slip = reviewedSlip()
                vm.save(slip, originalUri)
                draft = SlipDraft(month, pay, tax, epf, slip.takeHome, slip.meal)
                setup = true
            }, Modifier.fillMaxWidth(), enabled = valid) { Text("Save & set up auto credits") }
        } else {
            var confirm by remember { mutableStateOf(false) }
            TextButton({ if (confirm) { vm.delete(original); close() } else confirm = true }) {
                Text(if (confirm) "Confirm deletion" else "Delete payslip", color = coral)
            }
        }
    }
}

@Composable
private fun CreditEditor(
    person: Investor, family: Household, data: ReviewState, vm: WealthViewModel,
    draft: SlipDraft? = null, close: () -> Unit
) {
    val kinds = CreditKind.values()
    val prior = kinds.map { kind -> family.rules.find { it.notes == kind.key(person.id) && it.endMonth == null && it.isActive } }
    val amounts = remember { kinds.mapIndexed { i, kind ->
        (when (kind) {
            CreditKind.SALARY -> draft?.takeHome
            CreditKind.MEAL -> draft?.meal
            CreditKind.PF -> draft?.pf
        } ?: prior[i]?.monthlyAmount)?.input().orEmpty()
    }.toMutableStateList() }
    val targets = remember { prior.map { it?.assetId }.toMutableStateList() }
    Sheet("Monthly credits · ${person.name}", close) {
        Hint("Starting ${YearMonth.now().plusMonths(1).label()}, each amount posts once when the app opens. Leave blank to disable. Use net salary and the actual PF credit including any employer EPF share, excluding pension.")
        kinds.forEachIndexed { i, kind ->
            val options = data.ledger.assets.filter { it.ownerId == person.id && kind.accepts(it) }
            Amount("${kind.label} (₹)", amounts[i]) { amounts[i] = it }
            if ((amounts[i].amount() ?: 0.0) > 0) Choice("Credit to",
                options.find { it.id == targets[i] }?.name ?: "Create new account",
                listOf("Create new account") + options.map { it.name }) { targets[i] = options.getOrNull(it - 1)?.id }
        }
        Hint("These are entries in your tracker. Other recurring rules stay in place. Avoid scheduling the same amount twice.")
        Action("Save monthly credits", amounts.all { it.amount() != null }) {
            vm.configure(person, kinds.mapIndexed { i, kind ->
                CreditRule(kind, amounts[i].amount()!!, targets[i]?.takeIf { id ->
                    data.ledger.assets.any { it.id == id && it.ownerId == person.id && kind.accepts(it) }
                })
            })
            close()
        }
    }
}

@Composable
private fun SaveReport(year: String, regime: String, rows: List<Pair<String, String>>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null && !CurrencyFormatter.isMasked) scope.launch {
            val success = runCatching {
                withContext(Dispatchers.IO) {
                    val bitmap = Bitmap.createBitmap(1080, 1460, Bitmap.Config.ARGB_8888)
                    try {
                        val canvas = Canvas(bitmap)
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                        canvas.drawColor(0xFFF3F6F8.toInt())
                        paint.color = 0xFF102C42.toInt()
                        canvas.drawRect(0f, 0f, 1080f, 250f, paint)
                        paint.color = android.graphics.Color.WHITE
                        paint.textSize = 60f
                        paint.typeface = Typeface.DEFAULT_BOLD
                        canvas.drawText("Income tax estimate", 66f, 110f, paint)
                        paint.textSize = 38f
                        canvas.drawText("$year    /    $regime", 66f, 181f, paint)
                        rows.forEachIndexed { i, (label, amount) ->
                            val y = 350f + i * 90f
                            paint.color = if (i == 8) 0xFF006D61.toInt() else 0xFF102C42.toInt()
                            paint.typeface = if (i == 8) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                            paint.textAlign = Paint.Align.LEFT
                            paint.textSize = 36f
                            canvas.drawText(label, 66f, y, paint)
                            paint.textAlign = Paint.Align.RIGHT
                            if (paint.measureText(amount) > 480) paint.textSize = 28f
                            canvas.drawText(amount, 1014f, y, paint)
                        }
                        paint.textAlign = Paint.Align.LEFT
                        paint.textSize = 28f
                        canvas.drawText("Resident · Ordinary income only · Verify against Form 16 and AIS", 66f, 1370f, paint)
                        requireNotNull(context.contentResolver.openOutputStream(uri)).use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    } finally { bitmap.recycle() }
                }
            }.isSuccess
            Toast.makeText(context, if (success) "Tax summary saved" else "Could not save image", Toast.LENGTH_SHORT).show()
        }
    }
    OutlinedButton({ save.launch("Tax-$year.png") }, Modifier.fillMaxWidth(), enabled = !CurrencyFormatter.isMasked) {
        Text(if (CurrencyFormatter.isMasked) "Reveal amounts to save" else "Save tax summary as image")
    }
}
