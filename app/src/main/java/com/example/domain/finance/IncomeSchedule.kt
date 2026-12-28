package com.example.domain.finance

import com.example.data.local.entity.AssetEntity
import com.example.data.local.entity.IncomeReceipt
import com.example.data.local.entity.RecurringCashFlowEntity
import kotlin.math.pow
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

fun Double.paise(): Double = BigDecimal.valueOf(this).setScale(2, RoundingMode.HALF_UP).toDouble()

fun YearMonth.fiscalStart(): Int = if (monthValue < 4) year - 1 else year
fun String.inFiscalYear(year: Int) = take(7) in "$year-04".."${year + 1}-03"

fun frequencyMonths(value: String) = when (value) {
    "MONTHLY" -> 1
    "QUARTERLY" -> 3
    "HALF_YEARLY" -> 6
    "ANNUALLY", "YEARLY" -> 12
    else -> 0
}

fun RecurringCashFlowEntity.amountDue(month: String): Double {
    if (!isActive || startMonth > month || (endMonth != null && endMonth < month)) return 0.0
    val interval = frequencyMonths(frequency)
    if (interval <= 1) return monthlyAmount
    val start = runCatching { YearMonth.parse(startMonth) }.getOrNull() ?: return 0.0
    val period = runCatching { YearMonth.parse(month) }.getOrNull() ?: return 0.0
    if (start.until(period, ChronoUnit.MONTHS) % interval != 0L) return 0.0
    return installmentAmount.takeIf { it > 0 } ?: monthlyAmount * interval
}

data class Payout(val asset: AssetEntity, val date: LocalDate, val gross: Double, val principal: Double) {
    val id = "${asset.id}:$date"
    val tds = (gross * asset.tdsPercent.coerceIn(0.0, 100.0) / 100).paise()
    val net = (gross - tds).paise()
    fun draft() = IncomeReceipt(id, asset.id, date.toString(), date.toString(), "Interest", gross, tds, principal)
}

/** Contract estimates. Receipts and the balance sheet are deliberately independent. */
object IncomeSchedule {
    fun payouts(asset: AssetEntity, from: YearMonth, through: YearMonth = from): List<Payout> {
        val kind = YieldTerms.forCategory(asset.categoryId)
        if (kind == YieldTerms.NONE || kind == YieldTerms.GOLD && asset.interestRate <= 0) return emptyList()
        val start = runCatching { LocalDate.parse(asset.investmentDate) }.getOrNull() ?: return emptyList()
        val maturity = when {
            asset.maturityDate.isNotBlank() -> runCatching { LocalDate.parse(asset.maturityDate) }.getOrNull() ?: return emptyList()
            asset.tenureMonths in 1..1200 -> start.plusMonths(asset.tenureMonths.toLong())
            else -> null
        }
        if (start > through.atEndOfMonth() || maturity != null && maturity < from.atDay(1)) return emptyList()
        if (kind == YieldTerms.RD) {
            if (maturity == null || maturity <= start || maturity > through.atEndOfMonth() ||
                asset.interestRate !in 0.0..100.0 || asset.installmentAmount !in 0.01..1e15) return emptyList()
            val interval = frequencyMonths(asset.installmentFrequency).coerceAtLeast(1)
            val compound = frequencyMonths(asset.compoundingFrequency)
            val rate = asset.interestRate / 100
            val months = YearMonth.from(start).until(YearMonth.from(maturity), ChronoUnit.MONTHS)
            if (months !in 1..1200) return emptyList()
            var gross = 0.0
            var principal = 0.0
            // First instalment at opening, last strictly before the maturity month.
            for (offset in 0L until months step interval.toLong()) {
                val paid = start.plusMonths(offset)
                val years = if (asset.dayCount == "ACT_365") ChronoUnit.DAYS.between(paid, maturity) / 365.0
                    else (months - offset) / 12.0
                val growth = if (compound == 0) rate * years
                    else (1 + rate * compound / 12).pow(years * 12 / compound) - 1
                principal += asset.installmentAmount
                gross += asset.installmentAmount * growth
            }
            return listOf(Payout(asset, maturity, gross.paise(), principal.paise()))
        }
        val original = asset.faceValue.takeIf { it > 0 } ?: asset.initialInvestedAmount
        if (original <= 0 || !original.isFinite() || asset.interestRate !in 0.0..100.0) return emptyList()
        val couponStep = frequencyMonths(asset.payoutFrequency)
        val cumulative = couponStep == 0
        if (cumulative && (maturity == null || asset.categoryId !in setOf("bonds", "fixed_deposits", "fd", "digital_gold") && asset.payoutFrequency != "AT_MATURITY")) return emptyList()
        val compound = cumulative && asset.compoundingFrequency != "SIMPLE"
        val step = if (cumulative) frequencyMonths(asset.compoundingFrequency).coerceAtLeast(1) else couponStep
        val custom = if (!cumulative && asset.firstCouponDate.isNotBlank())
            runCatching { LocalDate.parse(asset.firstCouponDate) }.getOrNull() ?: return emptyList()
        else null
        if (custom != null && custom <= start) return emptyList()
        // Advance from the original anchor, avoiding drift after February or a short month.
        fun coupon(n: Long) = custom?.plusMonths((n - 1) * step) ?: start.plusMonths(n * step)
        val amortStep = frequencyMonths(asset.principalPayoutFrequency)
        val repayment = if (!cumulative && amortStep > 0)
            (original * asset.principalPayoutPercent.coerceIn(0.0, 100.0) / 100).paise() else 0.0
        var balance = original
        var nextCoupon = 1L
        var nextPrincipal = 1L
        var lastCoupon = start
        var lastEvent = start
        var accrued = 0.0
        val result = mutableListOf<Payout>()
        while (balance > 0.004 && nextCoupon <= 1200 && nextPrincipal <= 1200) {
            val couponDate = coupon(nextCoupon)
            val amortDate = if (repayment > 0) start.plusMonths(nextPrincipal * amortStep) else LocalDate.MAX
            val date = minOf(couponDate, amortDate, maturity ?: LocalDate.MAX)
            if (date > through.atEndOfMonth() || date <= lastEvent) break
            val actualDays = ChronoUnit.DAYS.between(lastEvent, date).toDouble()
            val fraction = if (asset.dayCount == "ACT_365") actualDays / 365.0
                else step / 12.0 * actualDays / ChronoUnit.DAYS.between(lastCoupon, couponDate)
            accrued += balance * asset.interestRate / 100.0 * fraction
            val principal = when (date) {
                maturity -> original.coerceAtMost(balance)
                amortDate -> repayment.coerceAtMost(balance)
                else -> 0.0
            }
            val gross = when {
                date == maturity && cumulative -> balance - original + accrued
                !cumulative && (date == couponDate || date == maturity || principal >= balance) -> accrued
                else -> 0.0
            }.coerceAtLeast(0.0).paise()
            if (date >= from.atDay(1) && (principal > 0 || gross > 0)) {
                result += Payout(asset, date, gross, principal.paise())
            }
            if (date == maturity) break
            if (date == couponDate) {
                if (compound) balance += accrued
                if (!cumulative || compound) accrued = 0.0
                lastCoupon = date
                nextCoupon++
            }
            if (date == amortDate) {
                balance = (balance - principal).paise()
                nextPrincipal++
            }
            lastEvent = date
        }
        return result
    }
}

enum class YieldTerms(val title: String) {
    NONE(""), BOND("Bond coupons & principal"), FD("Fixed deposit interest"),
    RD("Recurring deposit instalments"), GOLD("Sovereign gold bond coupons");

    companion object {
        fun forCategory(id: String): YieldTerms = when (id) {
            "bonds" -> BOND
            "fixed_deposits", "fd" -> FD
            "recurring_deposits", "rd" -> RD
            "digital_gold" -> GOLD
            else -> NONE
        }
    }
}
