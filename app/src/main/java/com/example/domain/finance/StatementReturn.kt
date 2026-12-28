package com.example.domain.finance

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.roundToLong

/** A broker's annualised rate is evidence about one valuation, never a dated trade. */
fun statementClose(month: String, supplied: String? = null, today: LocalDate = LocalDate.now()): LocalDate {
    val end = YearMonth.parse(month).atEndOfMonth()
    val date = supplied?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    return date?.takeIf { YearMonth.from(it) == YearMonth.from(end) && it <= today } ?: minOf(end, today)
}

/** Inverse of ACT/365 XIRR for one initial outflow and one terminal value. */
fun equivalentPurchaseDate(cost: Double, value: Double, percent: Double, asOf: LocalDate): LocalDate? {
    if (!cost.isFinite() || !value.isFinite() || cost <= 0 || value <= 0 ||
        !percent.isFinite() || percent <= -100 || percent == 0.0) return null
    val days = 365.0 * ln(value / cost) / ln1p(percent / 100.0)
    if (!days.isFinite() || days < 0.5 || days > asOf.toEpochDay() - LocalDate.of(1900,1,1).toEpochDay()) return null
    return asOf.minusDays(days.roundToLong())
}

fun statementReturnLabel(cost: Double, value: Double, percent: Double, asOf: LocalDate): String {
    val date = equivalentPurchaseDate(cost, value, percent, asOf)
    return "Statement XIRR $percent% · $asOf\n" + if (date != null) "Approx. investment date · $date"
        else "Date unavailable. Check cost, value and rate. A zero rate cannot determine a date."
}
