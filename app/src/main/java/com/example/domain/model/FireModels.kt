package com.example.domain.model

import java.time.YearMonth
import kotlin.math.pow

data class FireSettings(
    val expectedReturnRate: Double = 12.0, // Default 12% as requested
    val inflationRate: Double = 6.0,       // Default 6% as requested
    val currentAge: Int = 28,
    val targetFireAge: Int = 45,
    val monthlyExpenses: Double = 0.0,
    val monthlyInvestment: Double = 0.0,
    val swrRate: Double = 3.5,            // Safe Withdrawal Rate (3.5% = ~28.5x rule)
    val annualStepUpRate: Double = 8.0     // Annual SIP increase %
)

data class FireForecastResult(
    val settings: FireSettings,
    val currentNetWorth: Double,
    val annualExpenses: Double,
    val targetFireCorpus: Double,
    val leanFireCorpus: Double,
    val fatFireCorpus: Double,
    val progressPercentage: Double,
    val yearsToFire: Double,
    val projectedFireAge: Double,
    val projectedFireYear: Int,
    val monthlyPassiveIncomeNow: Double,
    val monthlyPassiveIncomeAtFire: Double,
    val coastFireCorpus: Double,
    val isCoastFireAchieved: Boolean,
    val isFireAchieved: Boolean,
    val realAnnualReturnRate: Double,
    val reachable: Boolean = true,
    val projectedCorpus5Yrs: Double = 0.0,
    val projectedCorpus10Yrs: Double = 0.0,
    val projectedCorpus15Yrs: Double = 0.0
) {
    val targetFireNumberToday: Double get() = targetFireCorpus
    val fireProgressPercent: Double get() = progressPercentage
}

object FireCalculator {
    fun calculateForecast(
        settings: FireSettings,
        currentNetWorth: Double,
        start: YearMonth = YearMonth.now(),
        installment: (Int) -> Double = { settings.monthlyInvestment }
    ): FireForecastResult {
        val annualExpenses = settings.monthlyExpenses * 12.0
        val swrFraction = maxOf(0.0001, settings.swrRate / 100.0)
        
        // Base target corpus in today's purchasing power
        val targetFireCorpus = annualExpenses / swrFraction
        val leanFireCorpus = (annualExpenses * 0.75) / swrFraction
        val fatFireCorpus = (annualExpenses * 1.50) / swrFraction

        val progressPct = if (targetFireCorpus > 0) {
            (currentNetWorth / targetFireCorpus * 100.0).coerceIn(0.0,100.0)
        } else 0.0

        val isFireAchieved = targetFireCorpus > 0 && currentNetWorth >= targetFireCorpus

        // Fisher equation for Real Return: (1 + r) / (1 + i) - 1
        val nominalR = settings.expectedReturnRate / 100.0
        val inflationI = settings.inflationRate / 100.0
        val realReturn = if (1.0 + inflationI > 0) ((1.0 + nominalR) / (1.0 + inflationI)) - 1.0 else nominalR - inflationI

        val yearsToRetire = maxOf(0, settings.targetFireAge - settings.currentAge)
        val coastFireCorpus = targetFireCorpus / (1 + realReturn).pow(yearsToRetire)
        val isCoastFireAchieved = coastFireCorpus > 0 && currentNetWorth >= coastFireCorpus
        val growth = (1 + nominalR).pow(1.0/12)
        val inflation = (1 + inflationI).pow(1.0/12)
        val step = 1 + settings.annualStepUpRate / 100
        var corpus = currentNetWorth
        var target = targetFireCorpus
        var hit: Int? = if (isFireAchieved) 0 else null
        val annual = DoubleArray(16)
        for (n in 1..720) {
            corpus += corpus.coerceAtLeast(0.0) * (growth - 1) + installment(n) * step.pow((n - 1) / 12)
            target *= inflation
            if (hit == null && target > 0 && corpus >= target) hit = n
            if (n % 12 == 0 && n <= 180) annual[n / 12] = corpus
            if (n >= 180 && (hit != null || target == 0.0)) break
        }
        val yearsToFire = (hit ?: 720) / 12.0
        val projectedFireYear = hit?.let { start.plusMonths(it.toLong()).year } ?: 0
        val projectedFireAge = settings.currentAge + yearsToFire
        val monthlyPassiveIncomeNow = (currentNetWorth.coerceAtLeast(0.0) * swrFraction) / 12.0
        val monthlyPassiveIncomeAtFire = settings.monthlyExpenses
        return FireForecastResult(
            settings = settings,
            currentNetWorth = currentNetWorth,
            annualExpenses = annualExpenses,
            targetFireCorpus = targetFireCorpus,
            leanFireCorpus = leanFireCorpus,
            fatFireCorpus = fatFireCorpus,
            progressPercentage = progressPct,
            yearsToFire = yearsToFire,
            projectedFireAge = projectedFireAge,
            projectedFireYear = projectedFireYear,
            monthlyPassiveIncomeNow = monthlyPassiveIncomeNow,
            monthlyPassiveIncomeAtFire = monthlyPassiveIncomeAtFire,
            coastFireCorpus = coastFireCorpus,
            isCoastFireAchieved = isCoastFireAchieved,
            isFireAchieved = isFireAchieved,
            realAnnualReturnRate = realReturn * 100.0,
            reachable = hit != null,
            projectedCorpus5Yrs = annual[5],
            projectedCorpus10Yrs = annual[10],
            projectedCorpus15Yrs = annual[15]
        )
    }
}
