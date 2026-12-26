package com.example.domain.finance

import com.example.data.local.entity.IncomeReceipt
import com.example.data.local.entity.SalarySlip
import com.example.data.local.entity.TaxPlan
import kotlin.math.round

data class TaxEstimate(val taxable: Double, val tax: Double, val credits: Double) {
    val balance get() = round((tax - credits) / 10) * 10
}

data class AnnualTax(
    val salary: Double, val employeePf: Double, val grossIncome: Double,
    val salaryTds: Double, val incomeTds: Double, val months: Int,
    val newRegime: TaxEstimate, val oldRegime: TaxEstimate, val professionalTax: Double
)

/** Resident individuals, ordinary slab income only. FY 2025–26 and 2026–27. */
object SalaryTax {
    fun calculate(plan: TaxPlan, slips: List<SalarySlip>, receipts: List<IncomeReceipt>): AnnualTax {
        require(plan.year in 2025..2026)
        val paid = slips.filter { it.ownerId == plan.ownerId && it.month.inFiscalYear(plan.year) }.distinctBy { it.month }
        val recorded = receipts.filter { it.receivedDate.inFiscalYear(plan.year) }
        val salary = plan.annualSalary.takeIf { it > 0 } ?: (paid.sumOf { it.gross } * 12 / paid.size.coerceAtLeast(1))
        val employeePf = paid.sumOf { it.employeePf }
        val professionalTax = paid.sumOf { it.professionalTax ?: 0.0 }
        val grossIncome = recorded.sumOf { it.gross }
        val tds = paid.sumOf { it.tds }
        val withheld = recorded.sumOf { it.tds }
        val taxPaid = tds + withheld + plan.otherTaxPaid
        val other = grossIncome + plan.otherIncome
        val newIncome = (salary - 75000).coerceAtLeast(0.0) + other
        val oldIncome = (salary - plan.hra - professionalTax - 50000).coerceAtLeast(0.0) + other -
            (employeePf + plan.extra80C).coerceAtMost(150000.0) - plan.nps.coerceAtMost(50000.0) -
            plan.health.coerceAtMost(if (plan.age >= 60) 100000.0 else 75000.0) - plan.homeInterest.coerceAtMost(200000.0)
        return AnnualTax(salary, employeePf, grossIncome, tds, withheld, paid.size,
            liability(newIncome, taxPaid, true, plan.age), liability(oldIncome, taxPaid, false, plan.age), professionalTax)
    }

    private fun liability(income: Double, credits: Double, modern: Boolean, age: Int): TaxEstimate {
        val taxable = kotlin.math.floor((income.coerceAtLeast(0.0) + 5) / 10) * 10
        val exemption = when {
            age >= 80 -> 500000.0
            age >= 60 -> 300000.0
            else -> 250000.0
        }
        fun base(amount: Double): Double {
            fun band(lo: Double, hi: Double) = (minOf(amount, hi) - lo).coerceAtLeast(0.0)
            return if (modern) {
                if (amount <= 1200000) return 0.0
                val tax = (1..5).sumOf { i -> band(i * 400000.0, (i + 1) * 400000.0) * i * .05 } +
                    (amount - 2400000).coerceAtLeast(0.0) * .30
                minOf(tax, amount - 1200000) // marginal relief just above the rebate limit
            } else {
                if (amount <= 500000) return 0.0
                band(exemption, 500000.0) * .05 + band(500000.0, 1000000.0) * .20 +
                    (amount - 1000000).coerceAtLeast(0.0) * .30
            }
        }
        val bands = listOf(5000000.0 to .10, 10000000.0 to .15, 20000000.0 to .25, 50000000.0 to .37)
        var tax = base(taxable)
        var previousRate = 0.0
        for ((limit, rate) in bands) {
            if (taxable <= limit || modern && rate > .25) break
            val cap = base(limit) * (1 + previousRate) + taxable - limit
            tax = minOf(base(taxable) * (1 + rate), cap)
            previousRate = rate
        }
        return TaxEstimate(taxable, (tax * 1.04).paise(), credits)
    }
}
