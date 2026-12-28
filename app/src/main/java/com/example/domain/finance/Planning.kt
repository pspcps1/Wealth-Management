package com.example.domain.finance

import com.example.data.local.entity.*
import com.example.domain.model.*
import java.time.YearMonth
import kotlin.math.pow

val investmentTypes = setOf("SIP", "RD", "RECURRING_INVESTMENT", "PPF_EPF_CONTRIBUTION")

data class ProjectionPoint(val year: Int, val existing: Double, val deposits: Double, val future: Double) {
    val value get() = existing + future
}

data class InvestmentBucket(
    val id: String, val name: String, val value: Double, val cost: Double,
    val rules: List<RecurringCashFlowEntity>
) {
    fun due(period: YearMonth) = rules.sumOf { it.amountDue(period.toString()) }
}

data class Planning(
    val month: YearMonth, val buckets: List<InvestmentBucket>, val income: Double,
    val expenses: Double, val netWorth: Double, val liabilities: Double,
    val settings: FireSettings
) {
    val value = buckets.sumOf { it.value }
    val cost = buckets.sumOf { it.cost }
    val scheduled = buckets.any { it.rules.isNotEmpty() }
    fun due(offset: Int) = buckets.sumOf { it.due(month.plusMonths(offset.toLong())) }
    val next = due(1)
    val resolved = settings.copy(monthlyInvestment = if (scheduled) next else settings.monthlyInvestment,
        monthlyExpenses = expenses.takeIf { it > 0 } ?: settings.monthlyExpenses)
    // Cash, home equity and benefits are not assumed to earn the chosen investment rate.
    val corpus = value - liabilities
    fun fire(assumptions: FireSettings = resolved, extra: Double = 0.0) =
        FireCalculator.calculateForecast(assumptions, corpus, month) { n ->
            (if (scheduled) due(n) else assumptions.monthlyInvestment) + extra
        }

    fun project(years: Int, rate: Double, extra: Double = 0.0, overrides: Map<String, Double> = emptyMap()): List<ProjectionPoint> {
        require(years in 1..60 && extra.isFinite() && extra >= 0)
        val groups = buckets + InvestmentBucket("_extra", "", 0.0, 0.0, emptyList())
        val factors = groups.map {
            val r = overrides[it.id] ?: rate
            require(r in -99.0..100.0)
            (1.0 + r / 100).pow(1.0/12)
        }
        val initial = groups.map { it.value }.toDoubleArray()
        val newMoney = DoubleArray(groups.size)
        var paid = 0.0
        return buildList {
            add(ProjectionPoint(0, value, 0.0, 0.0))
            for (n in 1..years * 12) {
                val period = month.plusMonths(n.toLong())
                groups.forEachIndexed { i, group ->
                    val addition = if (i == groups.lastIndex) extra else group.due(period)
                    initial[i] *= factors[i]
                    newMoney[i] = newMoney[i] * factors[i] + addition
                    paid += addition
                }
                if (n % 12 == 0) add(ProjectionPoint(n/12, initial.sum(), paid, newMoney.sum()))
            }
        }
    }
}

fun planning(month: YearMonth, assets: List<AssetEntity>, categories: List<CategoryEntity>,
    closing: List<AssetMonthlyValueEntity>, flows: List<RecurringCashFlowEntity>,
    slips: List<SalarySlip>, spend: Double, netWorth: Double, liabilities: Double, settings: FireSettings,
    includeProperty: Boolean = false): Planning {
    val byId = assets.associateBy { it.id }
    val active = flows.filter { it.isActive && (it.endMonth == null || it.endMonth > month.toString()) &&
        (it.assetId == null || byId[it.assetId]?.status == "ACTIVE") }
    val rules = active.filter { it.type in investmentTypes }.groupBy { byId[it.assetId]?.categoryId ?: it.categoryId }
    val rows = closing.groupBy { byId[it.assetId]?.categoryId }
    val buckets = categories.filter {
        (it.countsForReturns() || (includeProperty && it.id == "real_estate")) && (it.id in rows || it.id in rules)
    }.map { category ->
        val values = rows[category.id].orEmpty()
        InvestmentBucket(category.id, category.name, values.sumOf { it.value },
            values.sumOf { it.costFor(byId.getValue(it.assetId)) }, rules[category.id].orEmpty())
    }.sortedByDescending { it.value }
    val income = recurringIncome(month.toString(), flows, slips)
    val budget = flows.filter { it.type in setOf("FIXED_EXPENSE", "RECURRING_EXPENSE") }.sumOf { it.amountDue(month.toString()) }
    return Planning(month, buckets, income, maxOf(spend, budget), netWorth, liabilities, settings)
}

/** Prefer a confirmed take-home amount to the forecast for that same taxpayer. */
fun recurringIncome(month: String, flows: List<RecurringCashFlowEntity>, slips: List<SalarySlip>,
                    includeOther: Boolean = true): Double {
    val pay = slips.filter { it.month == month && it.takeHome != null }.associateBy { it.ownerId }
    return pay.values.sumOf { it.takeHome!! } + flows.filter {
        (includeOther && it.type in setOf("OTHER", "INFLOW", "OTHER_INFLOW")) ||
            (it.type == "SALARY" && it.ownerId !in pay)
    }.sumOf { it.amountDue(month) }
}
