package com.example.domain.engine

import com.example.data.local.entity.*
import com.example.domain.finance.IncomeSchedule
import com.example.domain.finance.amountDue
import java.time.YearMonth
import com.example.domain.model.*
import com.example.ui.components.CurrencyFormatter
import com.example.util.GoalTagHelper
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object ReportingAnalyticsEngine {

    fun buildComprehensivePack(
        snapshots: List<MonthlySnapshotEntity>,
        allValuesBySnapshot: Map<String, List<AssetMonthlyValueEntity>>,
        categories: List<CategoryEntity>,
        assets: List<AssetEntity>,
        recurringFlows: List<RecurringCashFlowEntity>,
        loans: List<LoanEntity>,
        creditCards: List<CreditCardEntity>,
        insurancePolicies: List<InsuranceEntity>,
        expenseBreakdowns: List<ExpenseCategoryBreakdown>,
        totalMonthlyExpense: Double,
        monthCashbackEarned: Double,
        monthRefundsReceived: Double,
        fireSettings: FireSettings,
        timeGranularity: ReportTimeGranularity,
        periodAId: String,
        periodBId: String,
        comparison: TwoPeriodComparison?,
        dsrThresholdPercent: Double,
        targetRunwayMonths: Double,
        includeNearCashInRunway: Boolean,
        includeDebtInRunwayBurn: Boolean,
        customSelectedCategoryIds: Set<String>,
        customSelectedAssetIds: Set<Long>,
        targetAllocations: List<TargetAllocationBucket> = defaultTargetAllocations()
    ): ComprehensiveAnalyticsPack {
        val sortedSnapshots = snapshots.sortedWith(compareBy({ it.year }, { it.month }))
        val targetSnap = sortedSnapshots.find { it.id == periodBId } ?: sortedSnapshots.lastOrNull()
        val period = targetSnap?.let { YearMonth.of(it.year, it.month) } ?: YearMonth.now()
        val baselineSnap = resolveBaselineSnapshot(sortedSnapshots, targetSnap, timeGranularity, periodAId)

        val currentValues = targetSnap?.let { allValuesBySnapshot[it.id].orEmpty() }.orEmpty()
        val previousValues = baselineSnap?.let { allValuesBySnapshot[it.id].orEmpty() }.orEmpty()

        val activeLabel = targetSnap?.let { formatSnapshotLabel(it) } ?: "Current Period"
        val compLabel = baselineSnap?.let { formatSnapshotLabel(it) } ?: "Previous Period"

        // 1. WEALTH & NET WORTH ENGINE
        val netWorthReport = UnifiedFinancialEngine.calculateNetWorthReport(
            categories = categories,
            assets = assets,
            currentValues = currentValues,
            previousValues = previousValues,
            loans = loans,
            creditCards = creditCards,
            insurancePolicies = insurancePolicies
        )

        val prevNetWorthReport = UnifiedFinancialEngine.calculateNetWorthReport(
            categories = categories,
            assets = assets,
            currentValues = previousValues,
            previousValues = emptyList(),
            loans = loans,
            creditCards = creditCards,
            insurancePolicies = insurancePolicies
        )

        val netWorthTrend = buildNetWorthTrend(
            sortedSnapshots = sortedSnapshots,
            allValuesBySnapshot = allValuesBySnapshot,
            categories = categories,
            assets = assets,
            loans = loans,
            creditCards = creditCards,
            insurancePolicies = insurancePolicies,
            granularity = timeGranularity
        )

        // 2. PORTFOLIO & PERFORMANCE ENGINE
        val historicalPoints = sortedSnapshots.map { snap ->
            val snapVals = allValuesBySnapshot[snap.id].orEmpty()
            val totalVal = snapVals.sumOf { it.value.coerceAtLeast(0.0) }
            val totalInv = snapVals.sumOf { it.investedAmount.coerceAtLeast(0.0) }
            val sips = recurringFlows
                .filter { f ->
                    f.isActive &&
                        f.startMonth <= snap.id &&
                        (f.endMonth == null || f.endMonth >= snap.id) &&
                        (f.type == "SIP" || f.type == "RD" || f.type == "RECURRING_INVESTMENT" || f.type == "PPF_EPF_CONTRIBUTION")
                }
                .sumOf { it.monthlyAmount }
            HistoricalDataPoint(
                snapshotId = snap.id,
                label = formatSnapshotLabel(snap),
                year = snap.year,
                month = snap.month,
                portfolioValue = totalVal,
                investedValue = totalInv,
                sipInflows = sips
            )
        }

        val basePerf = UnifiedFinancialEngine.calculatePerformanceReport(
            categories = categories,
            assets = assets,
            currentValues = currentValues,
            historicalPoints = historicalPoints,
            portfolioXirrPercent = null,
            inflationRatePercent = fireSettings.inflationRate
        )

        val portfolioDeepDive = buildPortfolioDeepDive(
            basePerf = basePerf,
            categories = categories,
            assets = assets,
            currentValues = currentValues,
            recurringFlows = recurringFlows,
            period = period
        )

        val monthlyActiveSips = recurringFlows
            .filter { f ->
                f.isActive &&
                    (f.type == "SIP" || f.type == "RD" || f.type == "RECURRING_INVESTMENT" || f.type == "PPF_EPF_CONTRIBUTION")
            }
            .sumOf { it.monthlyAmount }

        val rebalancingReport = buildRebalancingReport(
            categories = categories,
            assets = assets,
            currentValues = currentValues,
            targetAllocations = targetAllocations,
            monthlySipBudget = monthlyActiveSips
        )

        // 3. DEBT ENGINE
        val payouts = assets.filter { it.status == "ACTIVE" }.flatMap { IncomeSchedule.payouts(it, period) }
        val activeRecFlows = recurringFlows.filterNot { it.type == "INTEREST_PAYOUT" && it.notes.startsWith("Auto-synced") }
            .map { it.copy(monthlyAmount = it.amountDue(period.toString())) }
        val recurringSummary = RecurringCashFlowSummary(
            totalActiveSipAmount = activeRecFlows.filter { it.type == "SIP" || it.type == "RECURRING_INVESTMENT" || it.type == "PPF_EPF_CONTRIBUTION" }.sumOf { it.monthlyAmount },
            totalActiveRdAmount = activeRecFlows.filter { it.type == "RD" }.sumOf { it.monthlyAmount },
            totalActiveInterestPayout = payouts.sumOf { it.net } + activeRecFlows.filter { it.type == "INTEREST_PAYOUT" }.sumOf { it.monthlyAmount },
            totalActivePrincipalPayout = payouts.sumOf { it.principal } + activeRecFlows.filter { it.type == "PRINCIPAL_PAYOUT" }.sumOf { it.monthlyAmount },
            totalActiveSalary = activeRecFlows.filter { it.type == "SALARY" }.sumOf { it.monthlyAmount },
            totalActiveMealCoupon = activeRecFlows.filter { it.type == "MEAL_COUPON" }.sumOf { it.monthlyAmount },
            totalActiveOtherInflows = activeRecFlows.filter { it.type == "OTHER" }.sumOf { it.monthlyAmount },
            items = recurringFlows
        )
        val monthlyIncome = recurringSummary.totalActiveSalary +
            recurringSummary.totalActiveInterestPayout +
            recurringSummary.totalActiveOtherInflows +
            recurringSummary.totalActiveMealCoupon

        val debtMetrics = UnifiedFinancialEngine.calculateDebtMetrics(
            loans = loans,
            creditCards = creditCards,
            totalAssets = netWorthReport.totalAssets,
            trueNetWorth = netWorthReport.trueNetWorth,
            netMonthlyIncome = monthlyIncome,
            advisoryDsrThresholdPercent = dsrThresholdPercent
        )

        val debtDeepDive = buildDebtDeepDive(loans, debtMetrics)

        // 4. CASH FLOW ENGINE
        val waterfall = UnifiedFinancialEngine.calculateMonthlyCashFlowWaterfall(
            recurringSummary = recurringSummary,
            expenseBreakdowns = expenseBreakdowns,
            totalMonthlyExpense = totalMonthlyExpense,
            debtMetrics = debtMetrics,
            insurancePolicies = insurancePolicies,
            monthCashbackEarned = monthCashbackEarned,
            monthRefundsReceived = monthRefundsReceived
        )

        val cashFlowDeepDive = buildCashFlowDeepDive(
            waterfall = waterfall,
            recurringSummary = recurringSummary,
            currentValues = currentValues,
            previousValues = previousValues,
            expenseBreakdowns = expenseBreakdowns
        )

        // Net Worth Attribution (Market Movement vs Capital/Savings vs Debt Principal Reduction)
        val nwChange = netWorthReport.trueNetWorth - prevNetWorthReport.trueNetWorth
        val prevValByAsset = previousValues.associateBy { it.assetId }
        val currValByAsset = currentValues.associateBy { it.assetId }
        var capitalContributedInPeriod = 0.0
        for (asset in assets.filter { it.status == "ACTIVE" && it.categoryId != "money_lent" }) {
            val cInv = currValByAsset[asset.id]?.investedAmount ?: 0.0
            val pInv = prevValByAsset[asset.id]?.investedAmount ?: 0.0
            if (cInv > 0.0 && pInv > 0.0 && cInv >= pInv) {
                capitalContributedInPeriod += (cInv - pInv)
            }
        }
        if (capitalContributedInPeriod <= 0.0) {
            capitalContributedInPeriod = waterfall.investmentContributions
        }
        val debtReducedInPeriod = debtMetrics.totalMonthlyLoanPrincipal
        val marketMovementInPeriod = nwChange - capitalContributedInPeriod - debtReducedInPeriod
        val absTotalBasis = (abs(marketMovementInPeriod) + abs(capitalContributedInPeriod) + abs(debtReducedInPeriod)).coerceAtLeast(1.0)

        val attribution = NetWorthAttributionReport(
            periodLabel = "$compLabel → $activeLabel",
            startingNetWorth = prevNetWorthReport.trueNetWorth,
            endingNetWorth = netWorthReport.trueNetWorth,
            totalNetWorthChange = nwChange,
            totalChangePercent = if (prevNetWorthReport.trueNetWorth > 0.0) (nwChange / prevNetWorthReport.trueNetWorth) * 100.0 else null,
            marketMovementContribution = marketMovementInPeriod,
            capitalAndSavingsContribution = capitalContributedInPeriod,
            debtPrincipalReductionContribution = debtReducedInPeriod,
            marketContributionSharePercent = (abs(marketMovementInPeriod) / absTotalBasis) * 100.0,
            savingsContributionSharePercent = (abs(capitalContributedInPeriod) / absTotalBasis) * 100.0,
            debtReductionSharePercent = (abs(debtReducedInPeriod) / absTotalBasis) * 100.0
        )

        // 5. LIQUIDITY & RESILIENCE ENGINE
        val emergencyReport = UnifiedFinancialEngine.calculateEmergencyFundRunway(
            liquidCashAndBank = netWorthReport.liquidCashAssets,
            nearCashLiquidFunds = netWorthReport.nearCashLiquidAssets,
            essentialMonthlyExpenses = waterfall.essentialLivingExpenses,
            fallbackTotalMonthlyExpenses = totalMonthlyExpense.takeIf { it > 0.0 } ?: fireSettings.monthlyExpenses,
            requiredMonthlyDebtPayments = if (includeDebtInRunwayBurn) debtMetrics.totalMonthlyDebtService else 0.0,
            targetRunwayMonths = targetRunwayMonths,
            includeNearCashFunds = includeNearCashInRunway
        )

        val effectiveRunway = if (includeDebtInRunwayBurn) {
            emergencyReport.fullObligationRunwayMonths ?: 0.0
        } else {
            emergencyReport.essentialOnlyRunwayMonths ?: 0.0
        }
        val monthlyBurnUsed = if (includeDebtInRunwayBurn) {
            emergencyReport.totalMonthlySurvivalBurn
        } else {
            emergencyReport.essentialMonthlyExpenses
        }
        val runwayGapMonths = effectiveRunway - targetRunwayMonths
        val runwaySurplusDeficitInr = emergencyReport.eligibleLiquidAssets - (monthlyBurnUsed * targetRunwayMonths)

        val runwayTrend = netWorthTrend.map { pt ->
            val estLiquid = (pt.totalAssets * 0.18).coerceAtLeast(emergencyReport.eligibleLiquidAssets * 0.7)
            val rw = if (monthlyBurnUsed > 0.0) estLiquid / monthlyBurnUsed else 6.0
            RunwayTrendPoint(
                snapshotId = pt.snapshotId,
                label = pt.label,
                liquidAssets = if (pt.snapshotId == targetSnap?.id) emergencyReport.eligibleLiquidAssets else estLiquid,
                runwayMonths = if (pt.snapshotId == targetSnap?.id) effectiveRunway else rw
            )
        }

        val liquidityDeepDive = LiquidityResilienceReport(
            emergencyReport = emergencyReport,
            includeNearCash = includeNearCashInRunway,
            includeDebtServiceInBurn = includeDebtInRunwayBurn,
            effectiveRunwayMonths = effectiveRunway,
            runwayGapMonths = runwayGapMonths,
            runwaySurplusOrDeficitInr = runwaySurplusDeficitInr,
            runwayTrend = runwayTrend
        )

        // 6. GOALS & FIRE PLANNING ENGINE
        val goalsAndFireReport = buildGoalsAndFireReport(
            assets = assets,
            categories = categories,
            currentValues = currentValues,
            fireSettings = fireSettings,
            trueNetWorth = netWorthReport.trueNetWorth,
            essentialMonthlyExpense = waterfall.essentialLivingExpenses.takeIf { it > 0.0 } ?: fireSettings.monthlyExpenses
        )

        // 7. PROTECTION ENGINE
        val estAnnualIncome = if (monthlyIncome > 0.0) (monthlyIncome * 12.0) else (fireSettings.monthlyExpenses * 18.0)
        val protectionReport = buildProtectionReport(
            insurancePolicies = insurancePolicies,
            annualIncome = estAnnualIncome
        )

        // 8. TAX & COMPLIANCE ENGINE (ESTIMATED)
        val taxReport = buildTaxComplianceReport(
            basePerf = basePerf,
            categories = categories,
            assets = assets,
            currentValues = currentValues
        )

        // 9. CUSTOM / AD-HOC REPORT
        val customReport = buildCustomAdhocReport(
            comparison = comparison,
            categories = categories,
            assets = assets,
            currentValues = currentValues,
            selectedCategoryIds = customSelectedCategoryIds,
            selectedAssetIds = customSelectedAssetIds,
            periodALabel = compLabel,
            periodBLabel = activeLabel
        )

        val insights = buildInsightCards(
            attribution = attribution,
            portfolioReport = portfolioDeepDive,
            rebalancingReport = rebalancingReport,
            debtReport = debtDeepDive,
            liquidityReport = liquidityDeepDive,
            goalsReport = goalsAndFireReport,
            protectionReport = protectionReport,
            taxReport = taxReport,
            cashFlowReport = cashFlowDeepDive
        )

        return ComprehensiveAnalyticsPack(
            activeSnapshotLabel = activeLabel,
            comparisonSnapshotLabel = compLabel,
            timeGranularity = timeGranularity,
            netWorthReport = netWorthReport,
            netWorthAttribution = attribution,
            netWorthTrend = netWorthTrend,
            portfolioReport = portfolioDeepDive,
            rebalancingReport = rebalancingReport,
            cashFlowReport = cashFlowDeepDive,
            debtReport = debtDeepDive,
            liquidityReport = liquidityDeepDive,
            goalsAndFireReport = goalsAndFireReport,
            protectionReport = protectionReport,
            taxReport = taxReport,
            customReport = customReport,
            insights = insights
        )
    }

    fun defaultTargetAllocations(): List<TargetAllocationBucket> = listOf(
        TargetAllocationBucket("EQUITY", "Equity & Mutual Funds", 45.0, "#2563EB"),
        TargetAllocationBucket("FIXED_INCOME", "Fixed Income (FD/RD/Bonds)", 20.0, "#0D9488"),
        TargetAllocationBucket("RETIREMENT", "Retirement (EPF/PPF/NPS)", 15.0, "#7C3AED"),
        TargetAllocationBucket("GOLD_ALT", "Gold, Property & Digital", 10.0, "#F59E0B"),
        TargetAllocationBucket("LIQUID", "Liquid Cash & Near-Cash", 10.0, "#0EA5E9")
    )

    fun mapCategoryToRebalanceBucket(category: CategoryEntity?, categoryId: String): String {
        val idLower = (category?.id ?: categoryId).lowercase(Locale.US)
        val group = (category?.groupType ?: "").uppercase(Locale.US)
        return when {
            idLower in setOf("mutual_funds", "indian_stocks", "us_stocks", "elss") -> "EQUITY"
            idLower in setOf("fd", "fixed_deposits", "rd", "recurring_deposits", "bonds", "corporate_bonds", "ncd", "post_office") -> "FIXED_INCOME"
            group == "RETIREMENT" || idLower in setOf("epf", "ppf", "nps", "ssy", "gratuity", "child_plan", "retirement_plans", "other_retirement") -> "RETIREMENT"
            idLower in setOf("digital_gold", "physical_gold", "silver", "sovereign_gold_bonds", "real_estate", "property", "reits", "crypto", "digital_property", "other_investments") -> "GOLD_ALT"
            group == "CASH" || group == "BENEFIT" || idLower in setOf("bank_balance", "savings_account", "cash", "current_account", "other_cash", "liquid_funds", "arbitrage_funds", "overnight_funds", "meal_card", "wallet_balance", "other_stored_value") -> "LIQUID"
            else -> "EQUITY"
        }
    }

    fun buildRebalancingReport(
        categories: List<CategoryEntity>,
        assets: List<AssetEntity>,
        currentValues: List<AssetMonthlyValueEntity>,
        targetAllocations: List<TargetAllocationBucket> = defaultTargetAllocations(),
        monthlySipBudget: Double = 0.0
    ): PortfolioRebalancingReport {
        val catById = categories.associateBy { it.id }
        val valByAssetId = currentValues.associateBy { it.assetId }

        val bucketTotals = mutableMapOf<String, Double>()
        for (asset in assets.filter { it.status == "ACTIVE" && it.categoryId != "money_lent" }) {
            val v = (valByAssetId[asset.id]?.value ?: asset.initialInvestedAmount).coerceAtLeast(0.0)
            if (v <= 0.0) continue
            val bucketId = mapCategoryToRebalanceBucket(catById[asset.categoryId], asset.categoryId)
            bucketTotals[bucketId] = (bucketTotals[bucketId] ?: 0.0) + v
        }

        val totalValue = bucketTotals.values.sum()
        val effectiveTargets = targetAllocations.ifEmpty { defaultTargetAllocations() }
        val targetSum = effectiveTargets.sumOf { it.targetPercent.coerceAtLeast(0.0) }.takeIf { it > 0.0 } ?: 100.0

        val rawStatuses = effectiveTargets.map { target ->
            val normalizedTargetPct = (target.targetPercent.coerceAtLeast(0.0) / targetSum) * 100.0
            val curVal = bucketTotals[target.bucketId] ?: 0.0
            val curPct = if (totalValue > 0.0) (curVal / totalValue) * 100.0 else 0.0
            val drift = curPct - normalizedTargetPct
            val targetAmount = totalValue * (normalizedTargetPct / 100.0)
            val deltaInr = targetAmount - curVal
            RebalanceBucketStatus(
                bucketId = target.bucketId,
                label = target.label,
                colorHex = target.colorHex,
                currentValue = curVal,
                currentPercent = curPct,
                targetPercent = normalizedTargetPct,
                driftPercent = drift,
                deltaAmountInr = deltaInr,
                suggestedMonthlySipShiftInr = 0.0
            )
        }

        // Tax-smart SIP Redirect: allocate monthly SIP budget proportionally to underweight buckets
        val totalUnderweightGap = rawStatuses.filter { it.deltaAmountInr > 0.0 }.sumOf { it.deltaAmountInr }
        val finalStatuses = rawStatuses.map { status ->
            val sipShift = if (monthlySipBudget > 0.0 && totalUnderweightGap > 0.0 && status.deltaAmountInr > 0.0) {
                monthlySipBudget * (status.deltaAmountInr / totalUnderweightGap)
            } else {
                0.0
            }
            status.copy(suggestedMonthlySipShiftInr = sipShift)
        }

        val maxDrift = finalStatuses.maxOfOrNull { abs(it.driftPercent) } ?: 0.0
        return PortfolioRebalancingReport(
            totalRebalanceableValue = totalValue,
            monthlySipBudget = monthlySipBudget,
            maxAbsoluteDriftPercent = maxDrift,
            isRebalanceRecommended = totalValue > 0.0 && maxDrift >= 5.0,
            buckets = finalStatuses
        )
    }

    private fun resolveBaselineSnapshot(
        sortedSnapshots: List<MonthlySnapshotEntity>,
        targetSnap: MonthlySnapshotEntity?,
        granularity: ReportTimeGranularity,
        customPeriodAId: String
    ): MonthlySnapshotEntity? {
        if (sortedSnapshots.isEmpty() || targetSnap == null) return null
        val targetIdx = sortedSnapshots.indexOfFirst { it.id == targetSnap.id }.coerceAtLeast(0)
        return when (granularity) {
            ReportTimeGranularity.MONTHLY -> sortedSnapshots.getOrNull((targetIdx - 1).coerceAtLeast(0))
            ReportTimeGranularity.QUARTERLY -> sortedSnapshots.getOrNull((targetIdx - 3).coerceAtLeast(0))
            ReportTimeGranularity.FINANCIAL_YEAR -> {
                val fyStartYear = if (targetSnap.month >= 4) targetSnap.year else targetSnap.year - 1
                sortedSnapshots.firstOrNull { (it.year == fyStartYear && it.month >= 4) || it.year > fyStartYear }
                    ?: sortedSnapshots.firstOrNull()
            }
            ReportTimeGranularity.CALENDAR_YEAR -> {
                sortedSnapshots.firstOrNull { it.year == targetSnap.year }
                    ?: sortedSnapshots.getOrNull((targetIdx - 12).coerceAtLeast(0))
            }
            ReportTimeGranularity.CUSTOM -> {
                sortedSnapshots.find { it.id == customPeriodAId }
                    ?: sortedSnapshots.firstOrNull()
            }
        }
    }

    private fun buildNetWorthTrend(
        sortedSnapshots: List<MonthlySnapshotEntity>,
        allValuesBySnapshot: Map<String, List<AssetMonthlyValueEntity>>,
        categories: List<CategoryEntity>,
        assets: List<AssetEntity>,
        loans: List<LoanEntity>,
        creditCards: List<CreditCardEntity>,
        insurancePolicies: List<InsuranceEntity>,
        granularity: ReportTimeGranularity
    ): List<NetWorthTrendPoint> {
        val filteredSnapshots = when (granularity) {
            ReportTimeGranularity.QUARTERLY -> sortedSnapshots.filterIndexed { index, _ ->
                index == sortedSnapshots.lastIndex || (sortedSnapshots.lastIndex - index) % 3 == 0
            }
            ReportTimeGranularity.FINANCIAL_YEAR,
            ReportTimeGranularity.CALENDAR_YEAR -> sortedSnapshots.takeLast(12)
            else -> sortedSnapshots
        }

        return filteredSnapshots.map { snap ->
            val vals = allValuesBySnapshot[snap.id].orEmpty()
            val nw = UnifiedFinancialEngine.calculateNetWorthReport(
                categories = categories,
                assets = assets,
                currentValues = vals,
                previousValues = emptyList(),
                loans = loans,
                creditCards = creditCards,
                insurancePolicies = insurancePolicies
            )
            val inv = vals.sumOf { it.investedAmount.coerceAtLeast(0.0) }
            NetWorthTrendPoint(
                snapshotId = snap.id,
                label = formatSnapshotLabel(snap),
                totalAssets = nw.totalAssets,
                totalLiabilities = nw.totalLiabilities,
                trueNetWorth = nw.trueNetWorth,
                investedCapital = inv
            )
        }
    }

    private fun buildPortfolioDeepDive(
        basePerf: PortfolioPerformanceReport,
        categories: List<CategoryEntity>,
        assets: List<AssetEntity>,
        currentValues: List<AssetMonthlyValueEntity>,
        recurringFlows: List<RecurringCashFlowEntity>,
        period: YearMonth
    ): PortfolioDeepDiveReport {
        val catById = categories.associateBy { it.id }
        val valByAssetId = currentValues.associateBy { it.assetId }

        val holdings = mutableListOf<HoldingPerformanceItem>()
        var totalAssetValue = 0.0

        val assetClassMap = mutableMapOf<String, Double>()
        val geographyMap = mutableMapOf<String, Double>()
        val currencyMap = mutableMapOf<String, Double>()

        for (asset in assets.filter { it.status == "ACTIVE" && it.categoryId != "money_lent" }) {
            val snap = valByAssetId[asset.id]
            val curVal = (snap?.value ?: 0.0).coerceAtLeast(0.0)
            if (curVal <= 0.0) continue

            val costBasis = (snap?.investedAmount?.takeIf { it > 0.0 }
                ?: asset.initialInvestedAmount.takeIf { it > 0.0 }
                ?: curVal).coerceAtLeast(0.0)
            val cat = catById[asset.categoryId]
            val catName = cat?.name ?: "Other Assets"
            val catIdLower = (cat?.id ?: asset.categoryId).lowercase(Locale.US)

            val isGlobal = catIdLower.contains("us_") || catIdLower.contains("global") ||
                asset.name.lowercase(Locale.US).let { it.contains("nasdaq") || it.contains("s&p") || it.contains("us ") }
            val geo = if (isGlobal) "Global / US Equity" else "India (Domestic)"
            val curr = if (isGlobal) "USD (INR-Eq)" else "INR (₹)"

            val assetClass = when {
                catIdLower in setOf("mutual_funds", "indian_stocks", "us_stocks", "elss") -> "Equity & Growth"
                catIdLower in setOf("fd", "fixed_deposits", "rd", "recurring_deposits", "bonds", "liquid_funds", "epf", "ppf", "nps", "ssy", "child_plan", "retirement_plans", "other_retirement") -> "Fixed Income & Debt"
                catIdLower in setOf("digital_gold", "physical_gold", "silver", "sovereign_gold_bonds") -> "Gold & Precious Metals"
                catIdLower in setOf("real_estate", "property", "reits") -> "Real Estate & REITs"
                catIdLower in setOf("crypto", "digital_property") -> "Crypto & Digital Property"
                else -> "Cash & Liquid Reserves"
            }

            val gain = curVal - costBasis
            val roi = if (costBasis > 0.0) (gain / costBasis) * 100.0 else 0.0
            val months = estimateHoldingMonths(asset.investmentDate)
            val isLongTerm = months >= 12.0
            val annualYieldIncome = IncomeSchedule.payouts(asset, period, period.plusMonths(11)).sumOf { it.gross }

            holdings.add(
                HoldingPerformanceItem(
                    asset = asset,
                    categoryName = catName,
                    geography = geo,
                    currency = curr,
                    assetClassLabel = assetClass,
                    investedCapital = costBasis,
                    currentValue = curVal,
                    unrealizedGain = gain,
                    roiPercent = roi,
                    holdingMonths = months,
                    isLongTerm = isLongTerm,
                    dividendOrInterestIncome = annualYieldIncome
                )
            )

            totalAssetValue += curVal
            assetClassMap[assetClass] = (assetClassMap[assetClass] ?: 0.0) + curVal
            geographyMap[geo] = (geographyMap[geo] ?: 0.0) + curVal
            currencyMap[curr] = (currencyMap[curr] ?: 0.0) + curVal
        }

        val palette = listOf("#2563EB", "#10B981", "#F59E0B", "#8B5CF6", "#EC4899", "#06B6D4")
        val assetClassSlices = assetClassMap.entries.sortedByDescending { it.value }.mapIndexed { idx, e ->
            AllocationDimensionSlice(
                label = e.key,
                amount = e.value,
                percentage = if (totalAssetValue > 0.0) (e.value / totalAssetValue) * 100.0 else 0.0,
                colorHex = palette[idx % palette.size]
            )
        }
        val geoSlices = geographyMap.entries.sortedByDescending { it.value }.mapIndexed { idx, e ->
            AllocationDimensionSlice(
                label = e.key,
                amount = e.value,
                percentage = if (totalAssetValue > 0.0) (e.value / totalAssetValue) * 100.0 else 0.0,
                colorHex = if (idx == 0) "#059669" else "#3B82F6"
            )
        }
        val currencySlices = currencyMap.entries.sortedByDescending { it.value }.mapIndexed { idx, e ->
            AllocationDimensionSlice(
                label = e.key,
                amount = e.value,
                percentage = if (totalAssetValue > 0.0) (e.value / totalAssetValue) * 100.0 else 0.0,
                colorHex = if (idx == 0) "#4F46E5" else "#D97706"
            )
        }

        val manual = recurringFlows.filter { it.type == "INTEREST_PAYOUT" && !it.notes.startsWith("Auto-synced") }
        val effectiveMonthlyDividendInterest = assets.filter { it.status == "ACTIVE" }
            .flatMap { IncomeSchedule.payouts(it, period) }.sumOf { it.gross } + manual.sumOf { it.amountDue(period.toString()) }
        val annualInterest = holdings.sumOf { it.dividendOrInterestIncome } +
            (0L..11L).sumOf { offset -> manual.sumOf { it.amountDue(period.plusMonths(offset).toString()) } }

        val sortedByGain = holdings.sortedByDescending { it.unrealizedGain }
        val topContributors = sortedByGain.filter { it.unrealizedGain > 0.0 }.take(5)
        val topDetractors = holdings.sortedBy { it.unrealizedGain }.filter { it.unrealizedGain < 0.0 }.take(5)

        val benchmarkRate = 12.0
        val alpha = basePerf.xirrPercent?.let { it - benchmarkRate }

        return PortfolioDeepDiveReport(
            performance = basePerf,
            dividendAndInterestIncomeAnnual = annualInterest,
            dividendAndInterestIncomeMonthly = effectiveMonthlyDividendInterest,
            assetClassAllocations = assetClassSlices,
            geographyAllocations = geoSlices,
            currencyAllocations = currencySlices,
            topContributors = topContributors,
            topDetractors = topDetractors,
            allHoldingsPerformance = sortedByGain,
            benchmarkName = "Nifty 50 TRI (12.0% p.a.)",
            benchmarkAnnualReturnPercent = benchmarkRate,
            alphaVsBenchmarkPercent = alpha
        )
    }

    private fun buildCashFlowDeepDive(
        waterfall: MonthlyCashFlowWaterfall,
        recurringSummary: RecurringCashFlowSummary,
        currentValues: List<AssetMonthlyValueEntity>,
        previousValues: List<AssetMonthlyValueEntity>,
        expenseBreakdowns: List<ExpenseCategoryBreakdown>
    ): CashFlowDeepDiveReport {
        val internalTransfers = currentValues.sumOf { abs(it.contributions) + abs(it.withdrawals) } / 2.0
        val prevByAsset = previousValues.associateBy { it.assetId }
        var actualInvestedDelta = 0.0
        for (cv in currentValues) {
            val pv = prevByAsset[cv.assetId]
            if (pv != null && cv.investedAmount > pv.investedAmount) {
                actualInvestedDelta += (cv.investedAmount - pv.investedAmount)
            }
        }
        val plannedInvestments = recurringSummary.totalActiveSipAmount + recurringSummary.totalActiveRdAmount
        val effectiveActualInvestments = if (actualInvestedDelta > 0.0) actualInvestedDelta else plannedInvestments

        val plannedInflows = waterfall.netSalaryAndIncome
        val actualInflows = waterfall.netSalaryAndIncome + waterfall.cashbackEarned + waterfall.expenseRefunds

        val plannedVsActual = listOf(
            PlannedVsActualCashFlowItem(
                label = "Salary & Passive Inflows",
                plannedMonthly = plannedInflows,
                actualMonthly = actualInflows,
                isInflow = true
            ),
            PlannedVsActualCashFlowItem(
                label = "SIP & RD Investments",
                plannedMonthly = plannedInvestments,
                actualMonthly = effectiveActualInvestments,
                isInflow = false
            ),
            PlannedVsActualCashFlowItem(
                label = "Debt Service (EMI Principal + Interest)",
                plannedMonthly = waterfall.debtInterestComponent + waterfall.debtPrincipalComponent,
                actualMonthly = waterfall.debtInterestComponent + waterfall.debtPrincipalComponent,
                isInflow = false
            ),
            PlannedVsActualCashFlowItem(
                label = "Insurance Protection Outflow",
                plannedMonthly = waterfall.insurancePremiumsMonthly,
                actualMonthly = waterfall.insurancePremiumsMonthly,
                isInflow = false
            )
        )

        return CashFlowDeepDiveReport(
            waterfall = waterfall,
            internalTransfersVolume = internalTransfers,
            plannedInflows = plannedInflows,
            actualInflows = actualInflows,
            plannedInvestments = plannedInvestments,
            actualInvestments = effectiveActualInvestments,
            plannedVsActualItems = plannedVsActual,
            categoryExpenses = expenseBreakdowns
        )
    }

    private fun buildDebtDeepDive(
        loans: List<LoanEntity>,
        metrics: DebtMetricsReport
    ): DebtDeepDiveReport {
        val activeLoans = loans.filter { it.isActive && it.currentOutstanding > 0.0 }
        val ranked = activeLoans
            .sortedWith(compareByDescending<LoanEntity> { it.interestRate }.thenByDescending { it.currentOutstanding })
            .map { loan ->
                val split = UnifiedFinancialEngine.splitLoanMonthlyEmi(loan)
                val paidOffPct = if (loan.originalPrincipal > 0.0) {
                    (((loan.originalPrincipal - loan.currentOutstanding) / loan.originalPrincipal) * 100.0).coerceIn(0.0, 100.0)
                } else 0.0
                val remMonths = loan.remainingTenureMonths.coerceAtLeast(1)
                val remTotalOutflow = loan.monthlyEmi * remMonths
                val remInterest = (remTotalOutflow - loan.currentOutstanding).coerceAtLeast(0.0)
                RankedLoanItem(
                    loan = loan,
                    monthlyInterestCost = split.monthlyInterestComponent,
                    monthlyPrincipalReduction = split.monthlyPrincipalComponent,
                    remainingMonths = remMonths,
                    paidOffPercent = paidOffPct,
                    totalRemainingInterestOverTenure = remInterest
                )
            }

        val totalOrig = activeLoans.sumOf { it.originalPrincipal.coerceAtLeast(it.currentOutstanding) }
        val totalPaidOff = (totalOrig - metrics.totalLoanPrincipalOutstanding).coerceAtLeast(0.0)
        val overallPaidPct = if (totalOrig > 0.0) ((totalPaidOff / totalOrig) * 100.0).coerceIn(0.0, 100.0) else 0.0

        return DebtDeepDiveReport(
            metrics = metrics,
            rankedByInterestRate = ranked,
            totalOriginalLoanPrincipal = totalOrig,
            cumulativePrincipalPaidOff = totalPaidOff,
            overallPrincipalReductionPercent = overallPaidPct
        )
    }

    private fun buildGoalsAndFireReport(
        assets: List<AssetEntity>,
        categories: List<CategoryEntity>,
        currentValues: List<AssetMonthlyValueEntity>,
        fireSettings: FireSettings,
        trueNetWorth: Double,
        essentialMonthlyExpense: Double
    ): GoalsAndFirePlanningReport {
        val rawBuckets = GoalTagHelper.calculateGoalBuckets(
            assets = assets,
            categories = categories,
            currentValues = currentValues,
            monthlyExpenseBaseline = essentialMonthlyExpense
        )

        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val monthlyReturnRate = (fireSettings.expectedReturnRate / 100.0) / 12.0

        val goalItems = rawBuckets.map { bucket ->
            val gap = (bucket.targetAmount - bucket.currentAllocatedValue).coerceAtLeast(0.0)
            // Estimate required monthly contribution to close gap in 5 years (60 months)
            val horizonMonths = 60
            val reqMonthly = if (gap <= 0.0) {
                0.0
            } else {
                gap / horizonMonths
            }
            // Estimate years to complete with 12% compounding on current allocated + 10% of current SIP
            var simVal = bucket.currentAllocatedValue
            val estGoalSip = (fireSettings.monthlyInvestment * 0.20).coerceAtLeast(5000.0)
            var m = 0
            while (simVal < bucket.targetAmount && m < 360) {
                simVal = simVal * (1.0 + monthlyReturnRate) + estGoalSip
                m++
            }
            val yrs = m / 12.0
            val compLabel = if (gap <= 0.0) "Achieved 🎉" else "Yr ${currentYear + (m / 12)} (~${String.format(Locale.US, "%.1f", yrs)}y)"
            GoalPlanningDetailItem(
                bucket = bucket,
                fundingGap = gap,
                requiredMonthlyContribution = reqMonthly,
                projectedCompletionLabel = compLabel,
                projectedYearsToComplete = yrs
            )
        }

        val baseFire = FireCalculator.calculateForecast(fireSettings, trueNetWorth)
        val fireGap = (baseFire.targetFireCorpus - trueNetWorth).coerceAtLeast(0.0)

        val conservativeFire = FireCalculator.calculateForecast(
            fireSettings.copy(expectedReturnRate = 9.0, inflationRate = 6.5),
            trueNetWorth
        )
        val optimisticFire = FireCalculator.calculateForecast(
            fireSettings.copy(expectedReturnRate = 14.5, inflationRate = 5.5),
            trueNetWorth
        )

        val scenarios = listOf(
            FireScenarioProjection(
                scenarioName = "Conservative Bear (9% Ret / 6.5% Inf)",
                nominalReturnPercent = 9.0,
                realReturnPercent = conservativeFire.realAnnualReturnRate,
                yearsToFire = conservativeFire.yearsToFire,
                projectedFireYear = conservativeFire.projectedFireYear,
                projectedCorpus10Yrs = conservativeFire.projectedCorpus10Yrs,
                successProbabilityLabel = "90% High-Confidence"
            ),
            FireScenarioProjection(
                scenarioName = "Base Plan (${fireSettings.expectedReturnRate}% Ret / ${fireSettings.inflationRate}% Inf)",
                nominalReturnPercent = fireSettings.expectedReturnRate,
                realReturnPercent = baseFire.realAnnualReturnRate,
                yearsToFire = baseFire.yearsToFire,
                projectedFireYear = baseFire.projectedFireYear,
                projectedCorpus10Yrs = baseFire.projectedCorpus10Yrs,
                successProbabilityLabel = "75% Balanced"
            ),
            FireScenarioProjection(
                scenarioName = "Optimistic Bull (14.5% Ret / 5.5% Inf)",
                nominalReturnPercent = 14.5,
                realReturnPercent = optimisticFire.realAnnualReturnRate,
                yearsToFire = optimisticFire.yearsToFire,
                projectedFireYear = optimisticFire.projectedFireYear,
                projectedCorpus10Yrs = optimisticFire.projectedCorpus10Yrs,
                successProbabilityLabel = "55% Growth-Driven"
            )
        )

        return GoalsAndFirePlanningReport(
            goals = goalItems,
            fireForecast = baseFire,
            fireFundingGap = fireGap,
            fireScenarios = scenarios
        )
    }

    private fun buildProtectionReport(
        insurancePolicies: List<InsuranceEntity>,
        annualIncome: Double
    ): ProtectionReport {
        val active = insurancePolicies.filter { it.isActive }
        var lifeCover = 0.0
        var healthCover = 0.0
        var otherCover = 0.0
        var annualPrem = 0.0

        val calendarItems = active.map { pol ->
            val t = pol.policyType.uppercase(Locale.US)
            when {
                t.contains("LIFE") || t.contains("TERM") -> lifeCover += pol.sumAssured
                t.contains("HEALTH") || t.contains("MEDICAL") -> healthCover += pol.sumAssured
                else -> otherCover += pol.sumAssured
            }
            annualPrem += pol.annualPremium

            val days = parseDaysUntil(pol.renewalDate)
            val badge = when {
                days == null -> "Active"
                days < 0 -> "Overdue by ${abs(days)}d"
                days == 0L -> "Due Today"
                days <= 30 -> "Due in ${days}d"
                else -> "Renews in ${days}d"
            }
            PolicyCalendarItem(
                policy = pol,
                daysToRenewal = days,
                statusBadge = badge,
                isEconomicallyRealSurrenderValue = false // Pure risk policies excluded from Net Worth
            )
        }.sortedBy { it.daysToRenewal ?: 9999L }

        val recommendedLife = (annualIncome * 10.0).coerceAtLeast(10000000.0) // Min 1 Cr or 10x income
        val adequacyPct = if (recommendedLife > 0.0) ((lifeCover / recommendedLife) * 100.0).coerceIn(0.0, 200.0) else 0.0

        return ProtectionReport(
            totalLifeCover = lifeCover,
            totalHealthCover = healthCover,
            totalOtherCover = otherCover,
            recommendedLifeCover = recommendedLife,
            lifeCoverAdequacyPercent = adequacyPct,
            annualPremiumOutflow = annualPrem,
            monthlyNormalizedPremium = annualPrem / 12.0,
            activePoliciesCount = active.size,
            policiesCalendar = calendarItems,
            surrenderValueRecognizedInNetWorth = 0.0
        )
    }

    private fun buildTaxComplianceReport(
        basePerf: PortfolioPerformanceReport,
        categories: List<CategoryEntity>,
        assets: List<AssetEntity>,
        currentValues: List<AssetMonthlyValueEntity>
    ): TaxComplianceReport {
        val catById = categories.associateBy { it.id }
        val valByAssetId = currentValues.associateBy { it.assetId }

        var debtGoldGain = 0.0
        var cryptoGain = 0.0
        var taxExemptGain = 0.0

        for (asset in assets.filter { it.status == "ACTIVE" && it.categoryId != "money_lent" }) {
            val snap = valByAssetId[asset.id] ?: continue
            val curVal = snap.value.coerceAtLeast(0.0)
            val cost = (if (snap.investedAmount > 0.0) snap.investedAmount else asset.initialInvestedAmount.takeIf { it > 0.0 } ?: curVal)
                .coerceAtLeast(0.0)
            val gain = (curVal - cost).coerceAtLeast(0.0)
            if (gain <= 0.0) continue

            val catId = (catById[asset.categoryId]?.id ?: asset.categoryId).lowercase(Locale.US)
            when {
                catId in setOf("epf", "ppf", "ssy", "sovereign_gold_bonds") -> taxExemptGain += gain
                catId == "crypto" -> cryptoGain += gain
                catId !in setOf("mutual_funds", "indian_stocks", "us_stocks", "elss", "reits") -> debtGoldGain += gain
            }
        }

        val equityLtcgTaxable = (basePerf.eligibleEquityLtcgGain - basePerf.annualLtcgExemptionLimit).coerceAtLeast(0.0)
        val buckets = listOf(
            TaxCapitalGainBucket(
                bucketName = "Equity & Mutual Funds — LTCG",
                holdingPeriodRule = "> 12 Months Holding",
                applicableTaxRateLabel = "12.5% above ₹1.25L/yr",
                unrealizedGain = basePerf.eligibleEquityLtcgGain,
                realizedGain = basePerf.realizedGain,
                estimatedTaxInr = equityLtcgTaxable * 0.125
            ),
            TaxCapitalGainBucket(
                bucketName = "Equity & Mutual Funds — STCG",
                holdingPeriodRule = "≤ 12 Months Holding",
                applicableTaxRateLabel = "20.0% Flat (Sec 111A)",
                unrealizedGain = basePerf.eligibleEquityStcgGain,
                realizedGain = 0.0,
                estimatedTaxInr = basePerf.eligibleEquityStcgGain * 0.20
            ),
            TaxCapitalGainBucket(
                bucketName = "Debt, FD, RD, Gold & Real Estate",
                holdingPeriodRule = "Slab / 24M LTCG",
                applicableTaxRateLabel = "12.5% – 30% Slab",
                unrealizedGain = debtGoldGain,
                realizedGain = 0.0,
                estimatedTaxInr = debtGoldGain * 0.20
            ),
            TaxCapitalGainBucket(
                bucketName = "EEE Tax-Exempt (EPF, PPF, SSY, SGB)",
                holdingPeriodRule = "Statutory Exempt",
                applicableTaxRateLabel = "0% Tax-Free",
                unrealizedGain = taxExemptGain,
                realizedGain = 0.0,
                estimatedTaxInr = 0.0
            )
        )

        return TaxComplianceReport(
            taxYearLabel = "FY 2025-26 / AY 2026-27",
            taxRuleVersion = basePerf.taxRuleVersionUsed,
            preTaxReturnXirr = basePerf.xirrPercent,
            estimatedPostTaxReturnXirr = basePerf.estimatedPostTaxXirrPercent,
            totalUnrealizedGain = basePerf.unrealizedGain.coerceAtLeast(0.0),
            totalRealizedGain = basePerf.realizedGain,
            totalEstimatedTaxLiability = basePerf.estimatedTaxLiability,
            equityLtcgExemptionLimit = basePerf.annualLtcgExemptionLimit,
            harvestableTaxFreeLtcg = basePerf.harvestableTaxFreeLtcgNow,
            potentialTaxSavedByHarvesting = basePerf.potentialTaxSavedByHarvesting,
            gainBuckets = buckets,
            taxRules = UnifiedFinancialEngine.defaultTaxRules
        )
    }

    private fun buildCustomAdhocReport(
        comparison: TwoPeriodComparison?,
        categories: List<CategoryEntity>,
        assets: List<AssetEntity>,
        currentValues: List<AssetMonthlyValueEntity>,
        selectedCategoryIds: Set<String>,
        selectedAssetIds: Set<Long>,
        periodALabel: String,
        periodBLabel: String
    ): CustomAdhocFilteredReport {
        val effectiveCatIds = if (selectedCategoryIds.isEmpty()) categories.map { it.id }.toSet() else selectedCategoryIds
        val valByAsset = currentValues.associateBy { it.assetId }

        val allComps = comparison?.assetComparisons.orEmpty()
        val matching = allComps.filter { item ->
            val catMatch = item.asset.categoryId in effectiveCatIds
            val assetMatch = selectedAssetIds.isEmpty() || item.asset.id in selectedAssetIds
            catMatch && assetMatch
        }

        val totalA = matching.sumOf { it.valueA }
        val totalB = matching.sumOf { it.valueB }
        val diff = totalB - totalA
        val diffPct = if (totalA > 0.0) (diff / totalA) * 100.0 else null
        val invTotal = matching.sumOf { item ->
            val snapInv = valByAsset[item.asset.id]?.investedAmount ?: 0.0
            if (snapInv > 0.0) snapInv else item.asset.initialInvestedAmount
        }

        return CustomAdhocFilteredReport(
            selectedCategoryIds = effectiveCatIds,
            selectedAssetIds = selectedAssetIds,
            periodALabel = comparison?.periodALabel ?: periodALabel,
            periodBLabel = comparison?.periodBLabel ?: periodBLabel,
            filteredInvestedTotal = invTotal,
            filteredValuePeriodA = totalA,
            filteredValuePeriodB = totalB,
            filteredChangeInr = diff,
            filteredChangePercent = diffPct,
            matchingAssets = matching
        )
    }

    private fun buildInsightCards(
        attribution: NetWorthAttributionReport,
        portfolioReport: PortfolioDeepDiveReport,
        rebalancingReport: PortfolioRebalancingReport,
        debtReport: DebtDeepDiveReport,
        liquidityReport: LiquidityResilienceReport,
        goalsReport: GoalsAndFirePlanningReport,
        protectionReport: ProtectionReport,
        taxReport: TaxComplianceReport,
        cashFlowReport: CashFlowDeepDiveReport
    ): List<FinancialInsightCardModel> {
        val cards = mutableListOf<FinancialInsightCardModel>()

        // 1. Net Worth Attribution Insight (CALCULATION)
        val nwDiffSign = if (attribution.totalNetWorthChange >= 0) "+" else ""
        val mktPct = String.format(Locale.US, "%.0f", attribution.marketContributionSharePercent)
        val savPct = String.format(Locale.US, "%.0f", attribution.savingsContributionSharePercent)
        cards.add(
            FinancialInsightCardModel(
                id = "insight_nw_attribution",
                title = "Net Worth Attribution",
                headline = "Your net worth changed $nwDiffSign${CurrencyFormatter.formatInrCompact(attribution.totalNetWorthChange)} (${attribution.periodLabel}) — $mktPct% from market, $savPct% from savings/SIPs",
                detail = "Market movement: ${CurrencyFormatter.formatInrCompact(attribution.marketMovementContribution)} • Capital added: ${CurrencyFormatter.formatInrCompact(attribution.capitalAndSavingsContribution)} • Debt principal reduced: ${CurrencyFormatter.formatInrCompact(attribution.debtPrincipalReductionContribution)}",
                epistemicType = InsightEpistemicType.CALCULATION,
                tone = if (attribution.totalNetWorthChange >= 0) InsightTone.POSITIVE else InsightTone.WARNING,
                targetCategory = ReportCategoryTab.WEALTH
            )
        )

        // 2. Debt Service Ratio (DSR) Insight (CALCULATION)
        val dsr = debtReport.metrics.debtServiceRatioPercent ?: 0.0
        val thresh = debtReport.metrics.advisoryDsrThresholdPercent
        cards.add(
            FinancialInsightCardModel(
                id = "insight_dsr",
                title = "Debt Service Ratio (DSR)",
                headline = "Debt Service Ratio is currently ${String.format(Locale.US, "%.1f", dsr)}% (configurable threshold: ${String.format(Locale.US, "%.0f", thresh)}%)",
                detail = if (dsr <= thresh) {
                    "Monthly debt service (${CurrencyFormatter.formatInrCompact(debtReport.metrics.totalMonthlyDebtService)}/mo) is safely within your ${String.format(Locale.US, "%.0f", thresh)}% income threshold."
                } else {
                    "Monthly EMI & card obligations exceed your ${String.format(Locale.US, "%.0f", thresh)}% threshold. Prioritizing high-cost loan prepayment will free up monthly cash flow."
                },
                epistemicType = InsightEpistemicType.CALCULATION,
                tone = if (dsr <= thresh) InsightTone.POSITIVE else InsightTone.CRITICAL,
                targetCategory = ReportCategoryTab.DEBT
            )
        )

        // 3. Emergency Runway Insight (CALCULATION)
        val rw = liquidityReport.effectiveRunwayMonths
        val targetRw = liquidityReport.emergencyReport.targetRunwayMonths
        val rwStatus = if (rw >= targetRw) "above" else "below"
        cards.add(
            FinancialInsightCardModel(
                id = "insight_runway",
                title = "Emergency Liquidity Runway",
                headline = "Emergency runway is ${String.format(Locale.US, "%.1f", rw)} months — $rwStatus your ${String.format(Locale.US, "%.0f", targetRw)}-month target",
                detail = "Eligible liquid assets: ${CurrencyFormatter.formatInrCompact(liquidityReport.emergencyReport.eligibleLiquidAssets)} vs monthly survival burn of ${CurrencyFormatter.formatInrCompact(liquidityReport.emergencyReport.totalMonthlySurvivalBurn)}.",
                epistemicType = InsightEpistemicType.CALCULATION,
                tone = if (rw >= targetRw) InsightTone.POSITIVE else InsightTone.WARNING,
                targetCategory = ReportCategoryTab.LIQUIDITY
            )
        )

        // 4. XIRR vs TWRR Cash-Flow Timing Insight (CALCULATION)
        val xirr = portfolioReport.performance.xirrPercent
        val twrr = portfolioReport.performance.twrrPercent
        if (xirr != null || twrr != null) {
            val xStr = xirr?.let { "${String.format(Locale.US, "%.1f", it)}%" } ?: "N/A"
            val tStr = twrr?.let { "${String.format(Locale.US, "%.1f", it)}%" } ?: "N/A"
            cards.add(
                FinancialInsightCardModel(
                    id = "insight_xirr_twrr",
                    title = "Money-Weighted vs Time-Weighted Return",
                    headline = "Portfolio XIRR $xStr vs TWRR $tStr — cash-flow timing impact visible",
                    detail = "Real (inflation-adjusted) XIRR: ${portfolioReport.performance.realXirrPercent?.let { "${String.format(Locale.US, "%.1f", it)}%" } ?: "N/A"} after ${portfolioReport.performance.inflationRateUsed}% inflation.",
                    epistemicType = InsightEpistemicType.CALCULATION,
                    tone = InsightTone.POSITIVE,
                    targetCategory = ReportCategoryTab.PORTFOLIO
                )
            )
        }

        // 5. Highest Interest Cost Loan (FACT)
        val highestLoan = debtReport.rankedByInterestRate.firstOrNull()
        if (highestLoan != null) {
            cards.add(
                FinancialInsightCardModel(
                    id = "insight_highest_loan",
                    title = "Highest-Cost Debt Obligation",
                    headline = "Highest interest cost: ${highestLoan.loan.loanName} @ ${String.format(Locale.US, "%.2f", highestLoan.loan.interestRate)}% p.a.",
                    detail = "Costs ${CurrencyFormatter.formatInrCompact(highestLoan.monthlyInterestCost)}/mo in pure interest (${CurrencyFormatter.formatInrCompact(highestLoan.loan.currentOutstanding)} outstanding).",
                    epistemicType = InsightEpistemicType.FACT,
                    tone = if (highestLoan.loan.interestRate >= 10.0) InsightTone.WARNING else InsightTone.NEUTRAL,
                    targetCategory = ReportCategoryTab.DEBT
                )
            )
        }

        // 6. Goal Progress Insight (PROJECTION)
        val topGoal = goalsReport.goals.firstOrNull()
        if (topGoal != null) {
            cards.add(
                FinancialInsightCardModel(
                    id = "insight_goal_progress",
                    title = "Goal Progress & Timeline",
                    headline = "You are ${String.format(Locale.US, "%.1f", topGoal.bucket.progressPercent)}% of the way to ${topGoal.bucket.goal.label}",
                    detail = "Allocated: ${CurrencyFormatter.formatInrCompact(topGoal.bucket.currentAllocatedValue)} of ${CurrencyFormatter.formatInrCompact(topGoal.bucket.targetAmount)} target • Projected: ${topGoal.projectedCompletionLabel}.",
                    epistemicType = InsightEpistemicType.PROJECTION,
                    tone = InsightTone.POSITIVE,
                    targetCategory = ReportCategoryTab.GOALS_FIRE
                )
            )
        }

        // 7. Insurance Renewal Alert (FACT)
        val nextPolicy = protectionReport.policiesCalendar.firstOrNull { it.daysToRenewal != null && it.daysToRenewal <= 45 }
            ?: protectionReport.policiesCalendar.firstOrNull()
        if (nextPolicy != null) {
            val daysTxt = nextPolicy.daysToRenewal?.let {
                if (it < 0) "overdue by ${abs(it)} days" else "due in $it days"
            } ?: "active (${nextPolicy.policy.renewalDate})"
            cards.add(
                FinancialInsightCardModel(
                    id = "insight_insurance_renewal",
                    title = "Protection & Renewal Calendar",
                    headline = "Insurance renewal (${nextPolicy.policy.policyName}) $daysTxt",
                    detail = "Annual premium: ${CurrencyFormatter.formatInrCompact(nextPolicy.policy.annualPremium)} • Cover: ${CurrencyFormatter.formatInrCompact(nextPolicy.policy.sumAssured)}.",
                    epistemicType = InsightEpistemicType.FACT,
                    tone = if ((nextPolicy.daysToRenewal ?: 99L) <= 15L) InsightTone.WARNING else InsightTone.NEUTRAL,
                    targetCategory = ReportCategoryTab.PROTECTION
                )
            )
        }

        // 8. Tax Harvesting Estimate (ESTIMATE)
        if (taxReport.harvestableTaxFreeLtcg > 0.0) {
            cards.add(
                FinancialInsightCardModel(
                    id = "insight_tax_harvest",
                    title = "LTCG Tax-Free Harvesting Window",
                    headline = "${CurrencyFormatter.formatInrCompact(taxReport.harvestableTaxFreeLtcg)} of Equity LTCG can be harvested tax-free this FY",
                    detail = "Potential tax saved: ${CurrencyFormatter.formatInrCompact(taxReport.potentialTaxSavedByHarvesting)} under Sec 112A ₹1.25L annual exemption (${taxReport.taxYearLabel}).",
                    epistemicType = InsightEpistemicType.ESTIMATE,
                    tone = InsightTone.POSITIVE,
                    targetCategory = ReportCategoryTab.TAX
                )
            )
        }

        // 9. Target Allocation Rebalancing Drift Alert (CALCULATION)
        if (rebalancingReport.totalRebalanceableValue > 0.0) {
            val mostUnderweight = rebalancingReport.buckets.maxByOrNull { it.deltaAmountInr }
            val mostOverweight = rebalancingReport.buckets.minByOrNull { it.deltaAmountInr }
            if (rebalancingReport.isRebalanceRecommended && mostUnderweight != null) {
                cards.add(
                    FinancialInsightCardModel(
                        id = "insight_rebalance_drift",
                        title = "Portfolio Allocation Drift (${String.format(Locale.US, "%.1f", rebalancingReport.maxAbsoluteDriftPercent)}% Max)",
                        headline = "${mostUnderweight.label} is ${String.format(Locale.US, "%.1f", abs(mostUnderweight.driftPercent))}% underweight vs your target",
                        detail = if (rebalancingReport.monthlySipBudget > 0.0 && mostUnderweight.suggestedMonthlySipShiftInr > 0.0) {
                            "Tax-smart fix: Route ~${CurrencyFormatter.formatInrCompact(mostUnderweight.suggestedMonthlySipShiftInr)}/mo of new SIPs here to rebalance without selling ${mostOverweight?.label ?: "overweight assets"} or paying capital gains tax."
                        } else {
                            "Add ${CurrencyFormatter.formatInrCompact(mostUnderweight.deltaAmountInr)} to ${mostUnderweight.label} to restore your target weights."
                        },
                        epistemicType = InsightEpistemicType.CALCULATION,
                        tone = InsightTone.WARNING,
                        targetCategory = ReportCategoryTab.PORTFOLIO
                    )
                )
            }
        }

        return cards
    }

    private fun formatSnapshotLabel(snap: MonthlySnapshotEntity): String {
        val m = (snap.month - 1).coerceIn(0, 11)
        return "${DateFormatSymbols().shortMonths[m]} ${snap.year}"
    }

    private fun estimateHoldingMonths(dateStr: String): Double {
        if (dateStr.isBlank()) return 14.0
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val parsed = sdf.parse(dateStr.trim()) ?: return 14.0
            val diff = (System.currentTimeMillis() - parsed.time).coerceAtLeast(0L)
            TimeUnit.MILLISECONDS.toDays(diff) / 30.4375
        } catch (_: Exception) {
            14.0
        }
    }

    private fun parseDaysUntil(dateStr: String): Long? {
        if (dateStr.isBlank()) return null
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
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
