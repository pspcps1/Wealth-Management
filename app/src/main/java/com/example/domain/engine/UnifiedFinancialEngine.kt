package com.example.domain.engine

import com.example.data.local.entity.*
import com.example.domain.model.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.pow

/**
 * Unified Financial Engines implementing FINANCIAL_REFACTORING_PLAN v1.0.
 *
 * Guarantees:
 * 1. True Net Worth = Total Assets - Total Liabilities (Loans + Credit Card Unpaid Dues).
 * 2. Insurance Sum Assured, Unused Credit Limits, and Future Expected Interest on Money Lent
 *    NEVER inflate Assets or Net Worth.
 * 3. Internal Transfers have 0.0 Net Worth impact.
 * 4. Loan EMIs are split into Principal Repayment (liability reduction) and Interest (expense).
 * 5. XIRR (money-weighted) and TWRR (time-weighted) are computed separately, along with Real Return.
 * 6. Monthly Cash Flow Waterfall separates Living Expenses, Insurance, Debt Interest,
 *    Debt Principal, and Investment Contributions.
 */
object UnifiedFinancialEngine {

    // =========================================================================
    // 1. ASSET & LIABILITY CLASSIFICATION
    // =========================================================================

    fun classifyCategory(category: CategoryEntity): AssetClassification {
        val id = category.id.lowercase(Locale.US)
        val group = category.groupType.uppercase(Locale.US)
        return when {
            id == "money_lent" -> AssetClassification.RECEIVABLE_PRINCIPAL
            group == "CASH" || id in setOf("bank_balance", "cash", "savings_account", "current_account", "other_cash") ->
                AssetClassification.LIQUID_CASH
            id == "liquid_funds" || id == "arbitrage_funds" || id == "overnight_funds" ->
                AssetClassification.LIQUID_NEAR_CASH
            id == "real_estate" || id == "property" ->
                AssetClassification.ILLIQUID_PROPERTY
            group == "RETIREMENT" || id in setOf("epf", "ppf", "nps", "ssy", "gratuity", "child_plan", "retirement_plans", "other_retirement") ->
                AssetClassification.RETIREMENT_LONG_TERM
            id in setOf("fd", "fixed_deposits", "rd", "recurring_deposits", "bonds", "corporate_bonds", "ncd", "post_office") ->
                AssetClassification.FIXED_INCOME
            group == "BENEFIT" -> AssetClassification.LIQUID_NEAR_CASH
            else -> AssetClassification.MARKET_INVESTMENT
        }
    }

    // =========================================================================
    // 2. MONEY LENT ACCOUNTING (Section 22)
    // =========================================================================

    fun evaluateMoneyLentAccounting(
        asset: AssetEntity,
        snapshotValuation: AssetMonthlyValueEntity?,
        asOfDateStr: String? = null
    ): MoneyLentAccountingBreakdown {
        val principal = (snapshotValuation?.investedAmount?.takeIf { it > 0.0 }
            ?: asset.initialInvestedAmount).coerceAtLeast(0.0)
        val recordedInterestReceived = (snapshotValuation?.withdrawals ?: 0.0).coerceAtLeast(0.0)

        if (asset.status == "CLOSED") {
            return MoneyLentAccountingBreakdown(
                assetId = asset.id,
                borrowerName = asset.name,
                principalOutstanding = 0.0,
                interestAccruedToDate = 0.0,
                interestReceived = recordedInterestReceived + ((snapshotValuation?.value ?: principal) - principal).coerceAtLeast(0.0),
                futureExpectedInterest = 0.0,
                totalExpectedMaturityValue = 0.0,
                netWorthRecognizedValue = 0.0
            )
        }

        val rate = asset.interestRate.coerceAtLeast(0.0)
        val tenureMonths = if (asset.tenureMonths > 0) asset.tenureMonths else 12
        val totalExpectedInterest = if (rate > 0.0) {
            principal * (rate / 100.0) * (tenureMonths / 12.0)
        } else 0.0

        val elapsedMonths = calculateElapsedMonths(asset.investmentDate, asOfDateStr)
            .coerceIn(0.0, tenureMonths.toDouble())
        val accruedToDate = if (rate > 0.0) {
            (principal * (rate / 100.0) * (elapsedMonths / 12.0) - recordedInterestReceived).coerceAtLeast(0.0)
        } else 0.0

        val futureInterest = (totalExpectedInterest - accruedToDate - recordedInterestReceived).coerceAtLeast(0.0)

        // Section 22 Invariant: Do NOT add expected future interest to Net Worth.
        // Only the principal receivable is recognized in Net Worth until interest is actually received.
        return MoneyLentAccountingBreakdown(
            assetId = asset.id,
            borrowerName = asset.name,
            principalOutstanding = principal,
            interestAccruedToDate = accruedToDate,
            interestReceived = recordedInterestReceived,
            futureExpectedInterest = futureInterest,
            totalExpectedMaturityValue = principal + (totalExpectedInterest - recordedInterestReceived).coerceAtLeast(0.0),
            netWorthRecognizedValue = principal
        )
    }

    // =========================================================================
    // 3. TRUE NET WORTH ENGINE (Sections 12, 13, 14, 24, 25)
    // =========================================================================

    fun calculateNetWorthReport(
        categories: List<CategoryEntity>,
        assets: List<AssetEntity>,
        currentValues: List<AssetMonthlyValueEntity>,
        previousValues: List<AssetMonthlyValueEntity> = emptyList(),
        loans: List<LoanEntity> = emptyList(),
        creditCards: List<CreditCardEntity> = emptyList(),
        insurancePolicies: List<InsuranceEntity> = emptyList()
    ): NetWorthReport {
        val catById = categories.associateBy { it.id }
        val valByAssetId = currentValues.associateBy { it.assetId }
        val prevByAssetId = previousValues.associateBy { it.assetId }

        var liquidCash = 0.0
        var nearCash = 0.0
        var marketAndFixedInvestments = 0.0
        var retirementAssets = 0.0
        var propertyAssets = 0.0
        var receivablesPrincipal = 0.0
        var excludedFutureInterest = 0.0

        val activeAssets = assets.filter { it.status == "ACTIVE" }
        for (asset in activeAssets) {
            val cat = catById[asset.categoryId]
            val snapVal = valByAssetId[asset.id]
            val classification = if (cat != null) classifyCategory(cat) else AssetClassification.MARKET_INVESTMENT

            if (classification == AssetClassification.RECEIVABLE_PRINCIPAL || asset.categoryId == "money_lent") {
                val lentBreakdown = evaluateMoneyLentAccounting(asset, snapVal)
                receivablesPrincipal += lentBreakdown.netWorthRecognizedValue
                val enteredTotal = snapVal?.value ?: 0.0
                val unreceivedInterestInEntered = (enteredTotal - lentBreakdown.principalOutstanding).coerceAtLeast(0.0)
                excludedFutureInterest += maxOf(lentBreakdown.futureExpectedInterest, unreceivedInterestInEntered)
            } else {
                val v = (snapVal?.value ?: 0.0).coerceAtLeast(0.0)
                when (classification) {
                    AssetClassification.LIQUID_CASH -> liquidCash += v
                    AssetClassification.LIQUID_NEAR_CASH -> nearCash += v
                    AssetClassification.MARKET_INVESTMENT,
                    AssetClassification.FIXED_INCOME -> marketAndFixedInvestments += v
                    AssetClassification.RETIREMENT_LONG_TERM -> retirementAssets += v
                    AssetClassification.ILLIQUID_PROPERTY -> propertyAssets += v
                    else -> {}
                }
            }
        }

        val totalAssets = liquidCash + nearCash + marketAndFixedInvestments + retirementAssets + propertyAssets + receivablesPrincipal
        val investmentPortfolio = nearCash + marketAndFixedInvestments + retirementAssets

        // Liabilities: Active Loans Outstanding + Active Credit Cards Unpaid Total Due
        val activeLoans = loans.filter { it.isActive }
        val loanDebt = activeLoans.sumOf { it.currentOutstanding.coerceAtLeast(0.0) }

        val activeCards = creditCards.filter { it.isActive }
        val cardDebt = activeCards.sumOf { it.totalDue.coerceAtLeast(0.0) }
        val excludedCardLimit = activeCards.sumOf { it.creditLimit.coerceAtLeast(0.0) }

        // Insurance Cover is strictly protection, NEVER an asset
        val activeInsuranceCover = insurancePolicies.filter { it.isActive }
            .sumOf { it.sumInsured.coerceAtLeast(0.0) }

        val totalLiabilities = loanDebt + cardDebt
        val trueNetWorth = totalAssets - totalLiabilities

        // Previous period Net Worth comparison
        var prevTotalAssets = 0.0
        if (previousValues.isNotEmpty()) {
            for (asset in activeAssets) {
                val prevSnap = prevByAssetId[asset.id] ?: continue
                if (asset.categoryId == "money_lent") {
                    prevTotalAssets += (prevSnap.investedAmount.takeIf { it > 0.0 } ?: asset.initialInvestedAmount)
                } else {
                    prevTotalAssets += prevSnap.value.coerceAtLeast(0.0)
                }
            }
        }
        val prevNetWorth = if (prevTotalAssets > 0.0) prevTotalAssets - totalLiabilities else 0.0
        val nwChange = if (prevTotalAssets > 0.0) trueNetWorth - prevNetWorth else 0.0
        val nwChangePct = if (prevNetWorth > 0.0) (nwChange / prevNetWorth) * 100.0 else null

        return NetWorthReport(
            totalAssets = totalAssets,
            totalLiabilities = totalLiabilities,
            trueNetWorth = trueNetWorth,
            investmentPortfolioValue = investmentPortfolio,
            liquidCashAndBankValue = liquidCash,
            nearCashLiquidFundsValue = nearCash,
            retirementAssetsValue = retirementAssets,
            propertyAssetsValue = propertyAssets,
            receivablesPrincipalValue = receivablesPrincipal,
            excludedFutureLentInterest = excludedFutureInterest,
            loanLiabilitiesValue = loanDebt,
            creditCardLiabilitiesValue = cardDebt,
            excludedInsuranceCover = activeInsuranceCover,
            excludedCreditCardLimit = excludedCardLimit,
            monthlyNetWorthChange = nwChange,
            monthlyNetWorthChangePercent = nwChangePct
        )
    }

    // =========================================================================
    // 4. PERFORMANCE ENGINE: XIRR, TWRR, REAL RETURN & POST-TAX (Sections 19, 20, 21, 36, 37)
    // =========================================================================

    /**
     * Calculates Time-Weighted Rate of Return (TWRR) across historical points.
     * Sub-period return: r_t = (V_t - (V_{t-1} + CF_t)) / V_{t-1}
     * Chained TWRR = (Product(1 + r_t)) - 1, annualized if span >= 12 months.
     */
    fun calculateTwrr(historicalPoints: List<HistoricalDataPoint>): Double? {
        val sorted = historicalPoints
            .filter { it.portfolioValue > 0.0 }
            .sortedWith(compareBy<HistoricalDataPoint> { it.year }.thenBy { it.month })

        if (sorted.size < 2) return null

        var compoundFactor = 1.0
        var validPeriods = 0

        for (i in 1 until sorted.size) {
            val prev = sorted[i - 1]
            val curr = sorted[i]
            if (prev.portfolioValue <= 0.0) continue

            // External net capital flow during period: change in invested cost basis or explicit SIP inflows
            val investedDelta = if (curr.investedValue > 0.0 && prev.investedValue > 0.0) {
                (curr.investedValue - prev.investedValue)
            } else {
                curr.sipInflows
            }

            val periodGain = (curr.portfolioValue - prev.portfolioValue) - investedDelta
            val subPeriodReturn = (periodGain / prev.portfolioValue).coerceIn(-0.95, 5.0)
            compoundFactor *= (1.0 + subPeriodReturn)
            validPeriods++
        }

        if (validPeriods == 0) return null

        val first = sorted.first()
        val last = sorted.last()
        val totalMonths = ((last.year - first.year) * 12 + (last.month - first.month)).coerceAtLeast(1)

        val rawCumulative = compoundFactor - 1.0
        val annualized = if (totalMonths >= 12) {
            val years = totalMonths / 12.0
            compoundFactor.pow(1.0 / years) - 1.0
        } else {
            rawCumulative
        }

        return annualized * 100.0
    }

    data class PortfolioRiskMetrics(
        val maxDrawdownPercent: Double? = null,
        val annualizedVolatilityPercent: Double? = null,
        val sharpeRatio: Double? = null
    )

    /**
     * Computes flow-adjusted Time-Weighted Peak-to-Trough Max Drawdown (%) and Annualized Volatility (%)
     * across chronological HistoricalDataPoint snapshots, plus Sharpe ratio vs Indian risk-free rate (7.0% p.a.).
     */
    fun calculatePortfolioRiskMetrics(
        historicalPoints: List<HistoricalDataPoint>,
        annualizedReturnPercent: Double? = null,
        riskFreeRatePercent: Double = 7.0
    ): PortfolioRiskMetrics {
        val sorted = historicalPoints
            .filter { it.portfolioValue > 0.0 }
            .sortedWith(compareBy<HistoricalDataPoint> { it.year }.thenBy { it.month })

        if (sorted.size < 2) return PortfolioRiskMetrics()

        var wealthIndex = 1.0
        var peakIndex = 1.0
        var maxDrawdown = 0.0
        val subPeriodReturns = mutableListOf<Double>()

        for (i in 1 until sorted.size) {
            val prev = sorted[i - 1]
            val curr = sorted[i]
            if (prev.portfolioValue <= 0.0) continue

            val investedDelta = if (curr.investedValue > 0.0 && prev.investedValue > 0.0) {
                curr.investedValue - prev.investedValue
            } else {
                curr.sipInflows
            }

            val periodGain = (curr.portfolioValue - prev.portfolioValue) - investedDelta
            val r = (periodGain / prev.portfolioValue).coerceIn(-0.95, 5.0)
            subPeriodReturns.add(r)

            wealthIndex *= (1.0 + r)
            if (wealthIndex > peakIndex) {
                peakIndex = wealthIndex
            }
            if (peakIndex > 0.0) {
                val drawdownPct = ((peakIndex - wealthIndex) / peakIndex) * 100.0
                if (drawdownPct > maxDrawdown) {
                    maxDrawdown = drawdownPct
                }
            }
        }

        val annualizedVol = if (subPeriodReturns.size >= 2) {
            val mean = subPeriodReturns.average()
            val sampleVariance = subPeriodReturns.sumOf { (it - mean) * (it - mean) } / (subPeriodReturns.size - 1)
            kotlin.math.sqrt(sampleVariance.coerceAtLeast(0.0)) * kotlin.math.sqrt(12.0) * 100.0
        } else null

        val sharpe = if (annualizedReturnPercent != null && annualizedVol != null && annualizedVol > 0.05) {
            (annualizedReturnPercent - riskFreeRatePercent) / annualizedVol
        } else null

        return PortfolioRiskMetrics(
            maxDrawdownPercent = maxDrawdown,
            annualizedVolatilityPercent = annualizedVol,
            sharpeRatio = sharpe
        )
    }

    /**
     * Real (Inflation-Adjusted) Return:
     * Real Return = ((1 + Nominal) / (1 + Inflation)) - 1
     */
    fun calculateRealReturnPercent(nominalReturnPercent: Double, inflationRatePercent: Double): Double {
        val nom = nominalReturnPercent / 100.0
        val inf = inflationRatePercent / 100.0
        if (1.0 + inf <= 0.0) return nominalReturnPercent
        return (((1.0 + nom) / (1.0 + inf)) - 1.0) * 100.0
    }

    fun calculatePerformanceReport(
        categories: List<CategoryEntity>,
        assets: List<AssetEntity>,
        currentValues: List<AssetMonthlyValueEntity>,
        historicalPoints: List<HistoricalDataPoint>,
        portfolioXirrPercent: Double?,
        inflationRatePercent: Double = 6.0
    ): PortfolioPerformanceReport {
        val catById = categories.associateBy { it.id }
        val valByAssetId = currentValues.associateBy { it.assetId }

        var investedCapital = 0.0
        var currentPortfolioValue = 0.0
        var realizedGain = 0.0
        var estimatedTax = 0.0
        var eligibleEquityLtcg = 0.0
        var eligibleEquityStcg = 0.0

        val activeAssets = assets.filter { it.status == "ACTIVE" }
        for (asset in activeAssets) {
            val cat = catById[asset.categoryId]
            val classification = if (cat != null) classifyCategory(cat) else AssetClassification.MARKET_INVESTMENT
            // Portfolio performance focuses on Investment & Retirement holdings (excludes bank cash & personal lending)
            if (classification == AssetClassification.LIQUID_CASH ||
                classification == AssetClassification.RECEIVABLE_PRINCIPAL ||
                classification == AssetClassification.ILLIQUID_PROPERTY
            ) {
                continue
            }

            val snap = valByAssetId[asset.id] ?: continue
            val curVal = snap.value.coerceAtLeast(0.0)
            val costBasis = (if (snap.investedAmount > 0.0) snap.investedAmount else asset.initialInvestedAmount.takeIf { it > 0.0 } ?: curVal)
                .coerceAtLeast(0.0)

            currentPortfolioValue += curVal
            investedCapital += costBasis

            if (snap.withdrawals > 0.0) {
                // Estimate realized portion from redemptions when value > cost
                val gainRatio = if (curVal > costBasis && curVal > 0.0) (curVal - costBasis) / curVal else 0.0
                realizedGain += snap.withdrawals * gainRatio
            }

            val assetGain = (curVal - costBasis).coerceAtLeast(0.0)
            if (assetGain > 0.0) {
                val catIdLower = (cat?.id ?: asset.categoryId).lowercase(Locale.US)
                if (catIdLower in setOf("mutual_funds", "indian_stocks", "us_stocks", "elss", "reits")) {
                    val elapsedMonths = calculateElapsedMonths(asset.investmentDate, null)
                    if (elapsedMonths >= 12.0) {
                        eligibleEquityLtcg += assetGain
                    } else {
                        eligibleEquityStcg += assetGain
                    }
                }
                estimatedTax += estimateAssetTax(asset, cat, assetGain)
            }
        }

        val ltcgExemptionLimit = 125000.0
        val harvestableNow = minOf(eligibleEquityLtcg, (ltcgExemptionLimit - realizedGain).coerceAtLeast(0.0))
        val taxSavedByHarvesting = harvestableNow * 0.125

        val unrealizedGain = currentPortfolioValue - investedCapital
        val twrr = calculateTwrr(historicalPoints)

        // Fallback XIRR if not provided by XirrEngine
        val effectiveXirr = portfolioXirrPercent ?: run {
            if (investedCapital > 0.0 && currentPortfolioValue > 0.0) {
                val months = historicalPoints.size.coerceAtLeast(12)
                val years = (months / 12.0).coerceAtLeast(1.0)
                ((currentPortfolioValue / investedCapital).pow(1.0 / years) - 1.0) * 100.0
            } else null
        }

        val realXirr = effectiveXirr?.let { calculateRealReturnPercent(it, inflationRatePercent) }
        val realTwrr = twrr?.let { calculateRealReturnPercent(it, inflationRatePercent) }

        val postTaxValue = (currentPortfolioValue - estimatedTax).coerceAtLeast(0.0)
        val postTaxXirr = if (effectiveXirr != null && unrealizedGain > 0.0 && currentPortfolioValue > 0.0) {
            val taxDragFactor = (1.0 - (estimatedTax / unrealizedGain)).coerceIn(0.6, 1.0)
            effectiveXirr * taxDragFactor
        } else effectiveXirr

        val riskMetrics = calculatePortfolioRiskMetrics(
            historicalPoints = historicalPoints,
            annualizedReturnPercent = twrr ?: effectiveXirr
        )

        return PortfolioPerformanceReport(
            investedCapital = investedCapital,
            currentPortfolioValue = currentPortfolioValue,
            unrealizedGain = unrealizedGain,
            realizedGain = realizedGain,
            xirrPercent = effectiveXirr,
            twrrPercent = twrr,
            realXirrPercent = realXirr,
            realTwrrPercent = realTwrr,
            inflationRateUsed = inflationRatePercent,
            estimatedTaxLiability = estimatedTax,
            estimatedPostTaxValue = postTaxValue,
            estimatedPostTaxXirrPercent = postTaxXirr,
            taxRuleVersionUsed = "FY 2025-26 / 2026-27 India Tax Rules (Estimated)",
            eligibleEquityLtcgGain = eligibleEquityLtcg,
            eligibleEquityStcgGain = eligibleEquityStcg,
            annualLtcgExemptionLimit = ltcgExemptionLimit,
            harvestableTaxFreeLtcgNow = harvestableNow,
            potentialTaxSavedByHarvesting = taxSavedByHarvesting,
            maxDrawdownPercent = riskMetrics.maxDrawdownPercent,
            annualizedVolatilityPercent = riskMetrics.annualizedVolatilityPercent,
            sharpeRatio = riskMetrics.sharpeRatio
        )
    }

    // =========================================================================
    // 5. LOAN AMORTIZATION & DEBT METRICS ENGINE (Sections 23, 35)
    // =========================================================================

    fun splitLoanMonthlyEmi(loan: LoanEntity): LoanEmiSplit {
        val outstanding = loan.currentOutstanding.coerceAtLeast(0.0)
        val emi = loan.monthlyEmi.coerceAtLeast(0.0)
        val annualRate = loan.annualInterestRate.coerceAtLeast(0.0)

        if (outstanding <= 0.0 || emi <= 0.0) {
            return LoanEmiSplit(
                loanId = loan.id,
                loanName = loan.name,
                monthlyEmi = emi,
                interestComponent = 0.0,
                principalComponent = 0.0,
                outstandingBalance = outstanding,
                annualRatePercent = annualRate
            )
        }

        val monthlyRate = (annualRate / 100.0) / 12.0
        val rawInterest = outstanding * monthlyRate
        val interestComp = rawInterest.coerceAtMost(emi)
        val principalComp = (emi - interestComp).coerceAtLeast(0.0)

        return LoanEmiSplit(
            loanId = loan.id,
            loanName = loan.name,
            monthlyEmi = emi,
            interestComponent = interestComp,
            principalComponent = principalComp,
            outstandingBalance = outstanding,
            annualRatePercent = annualRate
        )
    }

    fun calculateDebtMetrics(
        loans: List<LoanEntity>,
        creditCards: List<CreditCardEntity>,
        totalAssets: Double,
        trueNetWorth: Double,
        netMonthlyIncome: Double,
        advisoryDsrThresholdPercent: Double = 35.0
    ): DebtMetricsReport {
        val activeLoans = loans.filter { it.isActive }
        val splits = activeLoans.map { splitLoanMonthlyEmi(it) }

        val totalLoanDebt = activeLoans.sumOf { it.currentOutstanding.coerceAtLeast(0.0) }
        val totalMonthlyEmi = splits.sumOf { it.monthlyEmi }
        val totalLoanInterest = splits.sumOf { it.interestComponent }
        val totalLoanPrincipal = splits.sumOf { it.principalComponent }

        val activeCards = creditCards.filter { it.isActive }
        val totalCardDebt = activeCards.sumOf { it.totalDue.coerceAtLeast(0.0) }
        val minCardDue = activeCards.sumOf {
            if (it.minDue > 0.0) it.minDue else (it.totalDue * 0.05)
        }

        val totalDebt = totalLoanDebt + totalCardDebt
        val totalMonthlyDebtService = totalMonthlyEmi + minCardDue

        val debtToAssets = if (totalAssets > 0.0) (totalDebt / totalAssets) * 100.0 else null
        val debtToNetWorth = if (trueNetWorth > 0.0) (totalDebt / trueNetWorth) * 100.0 else null
        val dsr = if (netMonthlyIncome > 0.0) (totalMonthlyDebtService / netMonthlyIncome) * 100.0 else null

        return DebtMetricsReport(
            totalLoanDebt = totalLoanDebt,
            totalCreditCardDebt = totalCardDebt,
            totalDebt = totalDebt,
            totalMonthlyLoanEmi = totalMonthlyEmi,
            totalMonthlyLoanInterest = totalLoanInterest,
            totalMonthlyLoanPrincipal = totalLoanPrincipal,
            minimumCreditCardDue = minCardDue,
            totalMonthlyDebtService = totalMonthlyDebtService,
            debtToAssetRatioPercent = debtToAssets,
            debtToNetWorthRatioPercent = debtToNetWorth,
            debtServiceRatioPercent = dsr,
            advisoryDsrThresholdPercent = advisoryDsrThresholdPercent,
            loanSplits = splits
        )
    }

    // =========================================================================
    // 6. LIQUIDITY & EMERGENCY FUND RUNWAY ENGINE (Section 30)
    // =========================================================================

    fun calculateEmergencyFundRunway(
        liquidCashAndBank: Double,
        nearCashLiquidFunds: Double,
        essentialMonthlyExpenses: Double,
        fallbackTotalMonthlyExpenses: Double,
        requiredMonthlyDebtPayments: Double,
        targetRunwayMonths: Double = 6.0,
        includeNearCashFunds: Boolean = true
    ): EmergencyFundReport {
        val eligibleLiquid = if (includeNearCashFunds) {
            liquidCashAndBank + nearCashLiquidFunds
        } else {
            liquidCashAndBank
        }

        val effectiveEssential = if (essentialMonthlyExpenses > 0.0) {
            essentialMonthlyExpenses
        } else {
            // If expenses aren't split yet, estimate 70% of total expenses as essential baseline
            fallbackTotalMonthlyExpenses * 0.70
        }

        val survivalBurnWithDebt = effectiveEssential + requiredMonthlyDebtPayments
        val essentialOnlyRunway = if (effectiveEssential > 0.0) eligibleLiquid / effectiveEssential else null
        val fullObligationRunway = if (survivalBurnWithDebt > 0.0) eligibleLiquid / survivalBurnWithDebt else essentialOnlyRunway

        return EmergencyFundReport(
            liquidCashAndBank = liquidCashAndBank,
            nearCashLiquidFunds = nearCashLiquidFunds,
            eligibleLiquidAssets = eligibleLiquid,
            essentialMonthlyExpenses = effectiveEssential,
            requiredMonthlyDebtPayments = requiredMonthlyDebtPayments,
            totalMonthlySurvivalBurn = survivalBurnWithDebt,
            essentialOnlyRunwayMonths = essentialOnlyRunway,
            fullObligationRunwayMonths = fullObligationRunway,
            targetRunwayMonths = targetRunwayMonths,
            includeNearCashFunds = includeNearCashFunds
        )
    }

    // =========================================================================
    // 7. MONTHLY CASH FLOW WATERFALL ENGINE (Sections 25, 26, 31, 33, 34)
    // =========================================================================

    fun calculateMonthlyCashFlowWaterfall(
        recurringSummary: RecurringCashFlowSummary,
        expenseBreakdowns: List<ExpenseCategoryBreakdown>,
        totalMonthlyExpense: Double,
        debtMetrics: DebtMetricsReport,
        insurancePolicies: List<InsuranceEntity>,
        monthCashbackEarned: Double = 0.0,
        monthRefundsReceived: Double = 0.0
    ): MonthlyCashFlowWaterfall {
        // Net Income: Salary + Interest/Principal Payouts + Other Inflows (Excludes Meal Coupons unless spent)
        val netIncome = recurringSummary.totalActiveSalary +
            recurringSummary.totalActiveInterestPayout +
            recurringSummary.totalActiveOtherInflows +
            recurringSummary.totalActiveMealCoupon

        // Split Expenses into Essential (Needs) vs Discretionary (Wants),
        // while excluding any EMI/Loan or Insurance expenses already tracked via LoanEntity / InsuranceEntity
        // so they are NEVER double-counted in the Monthly Cash Flow Waterfall.
        var essentialExp = 0.0
        var discretionaryExp = 0.0
        var loggedLoanEmiInExpenses = 0.0
        var loggedInsuranceInExpenses = 0.0

        if (expenseBreakdowns.isNotEmpty()) {
            for (b in expenseBreakdowns) {
                val catKey = "${b.category.id.lowercase(Locale.US)} ${b.category.name.lowercase(Locale.US)}"
                val isLoanEmiCat = catKey.contains("emi") || catKey.contains("loan")
                val isInsuranceCat = catKey.contains("insur") || catKey.contains("premium") || catKey.contains("policy")

                if (isLoanEmiCat && debtMetrics.totalMonthlyLoanEmi > 0.0) {
                    loggedLoanEmiInExpenses += b.totalAmount
                } else if (isInsuranceCat && insurancePolicies.any { it.isActive }) {
                    loggedInsuranceInExpenses += b.totalAmount
                } else if (isEssentialExpenseCategory(b.category.id, b.category.name)) {
                    essentialExp += b.totalAmount
                } else {
                    discretionaryExp += b.totalAmount
                }
            }
        } else {
            essentialExp = totalMonthlyExpense * 0.70
            discretionaryExp = totalMonthlyExpense * 0.30
        }

        val grossConsumption = essentialExp + discretionaryExp
        val netConsumption = (grossConsumption - monthRefundsReceived - monthCashbackEarned).coerceAtLeast(0.0)

        // Monthly Normalized Insurance Premiums (Section 25: Protection expense, de-duplicated with logged expenses)
        val scheduledInsurancePremium = insurancePolicies
            .filter { it.isActive }
            .sumOf { it.annualPremium / 12.0 }
        val monthlyInsurancePremium = maxOf(scheduledInsurancePremium, loggedInsuranceInExpenses)

        // Loan Interest vs Principal Split (Section 23, de-duplicated with logged EMI expenses)
        val debtInterest = debtMetrics.totalMonthlyLoanInterest
        val debtPrincipal = maxOf(
            debtMetrics.totalMonthlyLoanPrincipal,
            (loggedLoanEmiInExpenses - debtInterest).coerceAtLeast(0.0)
        )

        // Investment Contributions (Section 31: SIPs + RDs are wealth-building outflows, NOT consumption)
        val investmentContributions = recurringSummary.totalActiveSipAmount + recurringSummary.totalActiveRdAmount

        val remainingCash = netIncome -
            netConsumption -
            monthlyInsurancePremium -
            debtInterest -
            debtPrincipal -
            investmentContributions

        // Section 33: Savings Rate = (Net Income - Net Consumption - Debt Interest - Insurance) / Net Income
        val trueEconomicSavings = netIncome - netConsumption - debtInterest - monthlyInsurancePremium
        val savingsRate = if (netIncome > 0.0) {
            ((trueEconomicSavings / netIncome) * 100.0).coerceIn(-100.0, 100.0)
        } else null

        // Section 34: Investment Rate = Investment Contributions / Net Income
        val investmentRate = if (netIncome > 0.0) {
            ((investmentContributions / netIncome) * 100.0).coerceIn(0.0, 100.0)
        } else null

        return MonthlyCashFlowWaterfall(
            netSalaryAndIncome = netIncome,
            essentialLivingExpenses = essentialExp,
            discretionaryLivingExpenses = discretionaryExp,
            grossConsumptionExpenses = grossConsumption,
            cashbackEarned = monthCashbackEarned,
            expenseRefunds = monthRefundsReceived,
            netConsumptionExpenses = netConsumption,
            insurancePremiumsMonthly = monthlyInsurancePremium,
            debtInterestComponent = debtInterest,
            debtPrincipalComponent = debtPrincipal,
            investmentContributions = investmentContributions,
            remainingUnallocatedCash = remainingCash,
            savingsRatePercent = savingsRate,
            investmentRatePercent = investmentRate
        )
    }

    fun isEssentialExpenseCategory(categoryId: String, categoryName: String): Boolean {
        val key = "${categoryId.lowercase(Locale.US)} ${categoryName.lowercase(Locale.US)}"
        val essentialKeywords = listOf(
            "grocer", "supermarket", "ration", "vegetable", "milk", "kirana", "provisions", "daily",
            "rent", "hous", "utilit", "bill", "electr", "water", "wifi", "gas", "cylinder",
            "transport", "fuel", "petrol", "diesel", "cab", "auto", "commute", "bus", "metro",
            "educat", "course", "school", "college", "tuition", "book", "fee",
            "medic", "health", "doctor", "hospital", "pharma", "medicine", "clinic",
            "insur", "emi", "loan", "maintenance", "tax", "essential", "need"
        )
        return essentialKeywords.any { key.contains(it) }
    }

    // =========================================================================
    // 8. VERSIONED TAX & GOVERNMENT SCHEME RATES (Sections 37, 38)
    // =========================================================================

    val defaultTaxRules: List<TaxRule> = listOf(
        TaxRule(
            taxYear = "FY 2025-26",
            effectiveFrom = "2024-07-23",
            assetType = "EQUITY",
            holdingPeriodMonths = 12,
            ltcgRatePercent = 12.5,
            stcgRatePercent = 20.0,
            annualExemptionInr = 125000.0,
            source = "Finance Act (No. 2) 2024 / Sec 112A & 111A (Estimated)"
        ),
        TaxRule(
            taxYear = "FY 2025-26",
            effectiveFrom = "2024-07-23",
            assetType = "GOLD_SGB",
            holdingPeriodMonths = 24,
            ltcgRatePercent = 12.5,
            stcgRatePercent = 30.0,
            annualExemptionInr = 0.0,
            source = "Finance Act 2024 (SGB maturity redemption tax-free)"
        ),
        TaxRule(
            taxYear = "FY 2025-26",
            effectiveFrom = "2024-04-01",
            assetType = "DEBT_FD",
            holdingPeriodMonths = 36,
            ltcgRatePercent = 30.0,
            stcgRatePercent = 30.0,
            annualExemptionInr = 0.0,
            source = "Sec 50AA / Income Tax Slab Rate (Estimated)"
        ),
        TaxRule(
            taxYear = "FY 2025-26",
            effectiveFrom = "2022-04-01",
            assetType = "CRYPTO",
            holdingPeriodMonths = 12,
            ltcgRatePercent = 30.0,
            stcgRatePercent = 30.0,
            annualExemptionInr = 0.0,
            source = "Sec 115BBH VDA Flat 30% (Estimated)"
        )
    )

    val defaultSchemeRates: List<SchemeRate> = listOf(
        SchemeRate("PPF", "Public Provident Fund", "2026-01-01", null, 7.1, "ANNUALLY", "DEA / Ministry of Finance"),
        SchemeRate("EPF", "Employees' Provident Fund", "2025-04-01", null, 8.25, "ANNUALLY", "EPFO Central Board"),
        SchemeRate("SSY", "Sukanya Samriddhi Yojana", "2026-01-01", null, 8.2, "ANNUALLY", "DEA / Ministry of Finance"),
        SchemeRate("SCSS", "Senior Citizen Savings Scheme", "2026-01-01", null, 8.2, "QUARTERLY", "DEA / Ministry of Finance"),
        SchemeRate("NSC", "National Savings Certificate", "2026-01-01", null, 7.7, "ANNUALLY", "DEA / Ministry of Finance"),
        SchemeRate("PO_MIS", "Post Office Monthly Income Scheme", "2026-01-01", null, 7.4, "MONTHLY", "DEA / Ministry of Finance")
    )

    private fun estimateAssetTax(asset: AssetEntity, category: CategoryEntity?, gain: Double): Double {
        if (gain <= 0.0) return 0.0
        val catId = (category?.id ?: asset.categoryId).lowercase(Locale.US)
        // Tax-exempt categories (EPF, PPF, SSY, SGB held to maturity)
        if (catId in setOf("epf", "ppf", "ssy", "sovereign_gold_bonds")) return 0.0

        val elapsedMonths = calculateElapsedMonths(asset.investmentDate, null)
        return when {
            catId in setOf("mutual_funds", "indian_stocks", "us_stocks", "elss", "reits") -> {
                val rule = defaultTaxRules.first { it.assetType == "EQUITY" }
                if (elapsedMonths >= rule.holdingPeriodMonths) {
                    val taxable = (gain - rule.annualExemptionInr).coerceAtLeast(0.0)
                    taxable * (rule.ltcgRatePercent / 100.0)
                } else {
                    gain * (rule.stcgRatePercent / 100.0)
                }
            }
            catId == "crypto" -> gain * 0.30
            catId in setOf("digital_gold", "physical_gold", "silver", "real_estate") -> {
                if (elapsedMonths >= 24.0) gain * 0.125 else gain * 0.20
            }
            catId in setOf("fd", "fixed_deposits", "rd", "recurring_deposits", "bonds", "liquid_funds") -> {
                gain * 0.20 // Estimated average slab tax on interest
            }
            else -> gain * 0.125
        }
    }

    // =========================================================================
    // 9. DASHBOARD COMPACT ALERTS ENGINE (Section 44)
    // =========================================================================

    fun buildUrgentAlerts(
        creditCards: List<CreditCardEntity>,
        insurancePolicies: List<InsuranceEntity>,
        assets: List<AssetEntity>,
        loans: List<LoanEntity>
    ): List<FinancialAlertItem> {
        val alerts = mutableListOf<FinancialAlertItem>()

        // 1. Credit Card Dues
        creditCards.filter { it.isActive && it.totalDue > 0.0 }.forEach { card ->
            val days = daysUntilDate(card.dueDate)
            val severity = when {
                days != null && days < 0 -> AlertSeverity.OVERDUE
                days != null && days <= 7 -> AlertSeverity.DUE_SOON
                else -> AlertSeverity.UPCOMING
            }
            val sub = when {
                days != null && days < 0 -> "Overdue by ${abs(days)}d (${card.dueDate})"
                days != null && days == 0L -> "Due Today (${card.dueDate})"
                days != null -> "Due in ${days}d (${card.dueDate})"
                else -> "Unpaid bill due"
            }
            alerts.add(
                FinancialAlertItem(
                    id = "cc_${card.id}",
                    title = "${card.bankName} ${card.cardName} Bill",
                    subtitle = sub,
                    amount = card.totalDue,
                    severity = severity,
                    targetRoute = "credit_cards"
                )
            )
        }

        // 2. Money Lent Reminders
        assets.filter { it.categoryId == "money_lent" && it.status == "ACTIVE" }.forEach { lent ->
            val days = daysUntilDate(lent.maturityDate)
            if (days != null && days <= 30) {
                val severity = when {
                    days < 0 -> AlertSeverity.OVERDUE
                    days <= 7 -> AlertSeverity.DUE_SOON
                    else -> AlertSeverity.UPCOMING
                }
                val sub = when {
                    days < 0 -> "Overdue by ${abs(days)}d (${lent.maturityDate})"
                    days == 0L -> "Return expected today"
                    else -> "Return due in ${days}d (${lent.maturityDate})"
                }
                alerts.add(
                    FinancialAlertItem(
                        id = "lent_${lent.id}",
                        title = "Money Lent: ${lent.name}",
                        subtitle = sub,
                        amount = lent.initialInvestedAmount,
                        severity = severity,
                        targetRoute = "money_lent"
                    )
                )
            }
        }

        // 3. Insurance Renewals
        insurancePolicies.filter { it.isActive && it.renewalDate.isNotBlank() }.forEach { pol ->
            val days = daysUntilDate(pol.renewalDate)
            if (days != null && days <= 30) {
                val severity = when {
                    days < 0 -> AlertSeverity.OVERDUE
                    days <= 10 -> AlertSeverity.DUE_SOON
                    else -> AlertSeverity.UPCOMING
                }
                val sub = when {
                    days < 0 -> "Renewal overdue by ${abs(days)}d"
                    days == 0L -> "Renewal due today"
                    else -> "Renewal in ${days}d (${pol.renewalDate})"
                }
                alerts.add(
                    FinancialAlertItem(
                        id = "ins_${pol.id}",
                        title = "${pol.policyName} Renewal",
                        subtitle = sub,
                        amount = pol.annualPremium,
                        severity = severity,
                        targetRoute = "insurance"
                    )
                )
            }
        }

        // 4. FD / Bond Maturities within 30 days
        assets.filter { it.categoryId != "money_lent" && it.status == "ACTIVE" && it.maturityDate.isNotBlank() }.forEach { asset ->
            val days = daysUntilDate(asset.maturityDate)
            if (days != null && days in -7..30) {
                val severity = if (days <= 7) AlertSeverity.DUE_SOON else AlertSeverity.UPCOMING
                alerts.add(
                    FinancialAlertItem(
                        id = "mat_${asset.id}",
                        title = "${asset.name} Maturity",
                        subtitle = if (days < 0) "Matured ${abs(days)}d ago" else "Matures in ${days}d (${asset.maturityDate})",
                        amount = asset.initialInvestedAmount,
                        severity = severity,
                        targetRoute = "portfolio"
                    )
                )
            }
        }

        return alerts.sortedBy { it.severity.ordinal }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private fun calculateElapsedMonths(startDateStr: String, endDateStr: String?): Double {
        if (startDateStr.isBlank()) return 12.0
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val start = sdf.parse(startDateStr.trim()) ?: return 12.0
            val end = if (!endDateStr.isNullOrBlank()) sdf.parse(endDateStr.trim()) ?: java.util.Date() else java.util.Date()
            val diffDays = TimeUnit.MILLISECONDS.toDays(end.time - start.time).coerceAtLeast(0L)
            diffDays / 30.4375
        } catch (_: Exception) {
            12.0
        }
    }

    private fun daysUntilDate(dateStr: String): Long? {
        if (dateStr.isBlank()) return null
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            sdf.isLenient = false
            val target = sdf.parse(dateStr.trim()) ?: return null
            val todayCal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val targetCal = Calendar.getInstance().apply {
                time = target
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            TimeUnit.MILLISECONDS.toDays(targetCal.timeInMillis - todayCal.timeInMillis)
        } catch (_: Exception) {
            null
        }
    }
}
