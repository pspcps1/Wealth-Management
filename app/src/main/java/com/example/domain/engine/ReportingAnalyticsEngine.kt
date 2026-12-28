package com.example.domain.engine

import com.example.data.local.entity.*
import com.example.domain.finance.IncomeSchedule
import com.example.domain.finance.planning
import com.example.domain.finance.Planning
import com.example.domain.finance.valuationHistory
import com.example.domain.finance.countsForReturns
import com.example.domain.finance.amountDue
import com.example.domain.finance.XirrEngine
import com.example.domain.finance.capital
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
        targetAllocations: List<TargetAllocationBucket> = defaultTargetAllocations(),
        receipts: List<IncomeReceipt> = emptyList(),
        salarySlips: List<SalarySlip> = emptyList(),
        trades: List<InvestmentTrade> = emptyList(),
        focusedCategory: CategoryEntity? = null
    ): ComprehensiveAnalyticsPack {
        val sortedSnapshots = snapshots.sortedWith(compareBy({ it.year }, { it.month }))
        val targetSnap = sortedSnapshots.find { it.id == periodBId } ?: sortedSnapshots.lastOrNull()
        val period = targetSnap?.let { YearMonth.of(it.year, it.month) } ?: YearMonth.now()
        val baselineSnap = resolveBaselineSnapshot(sortedSnapshots, targetSnap, timeGranularity, periodAId)

        val balances = valuationHistory(assets, allValuesBySnapshot.values.flatten(), sortedSnapshots.map { it.id })
        val currentValues = targetSnap?.let { balances[it.id].orEmpty() }.orEmpty()
        val previousValues = baselineSnap?.let { balances[it.id].orEmpty() }.orEmpty()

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

        // Property may be modelled explicitly without counting the home in normal financial assets or FIRE.
        val includeProperty = focusedCategory?.id == "real_estate"
        val investmentCategories = categories.filter { it.countsForReturns() || (includeProperty && it.id == "real_estate") }.map { it.id }.toSet()
        val closingIds = currentValues.map { it.assetId }.toSet()
        val investments = assets.filter { it.id in closingIds && it.categoryId in investmentCategories }
            .map { if (it.status == "ACTIVE") it else it.copy(status = "ACTIVE") }
        val investmentIds = investments.map { it.id }.toSet()
        val history = sortedSnapshots.filter { YearMonth.of(it.year, it.month) <= period }
        val initialCosts = investments.associate { it.id to it.initialInvestedAmount }
        val netWorthTrend = buildNetWorthTrend(
            sortedSnapshots = history,
            allValuesBySnapshot = balances,
            categories = categories,
            assets = assets,
            loans = loans,
            creditCards = creditCards,
            insurancePolicies = insurancePolicies,
            granularity = timeGranularity
        )

        // Portfolio value and cost follow the same eligibility and cost rules as performance.
        val credits = receipts.filter { it.assetId in investmentIds }.groupBy { it.receivedDate.take(7) }
        val previous = mutableMapOf<Long, AssetMonthlyValueEntity>()
        val historicalPoints = history.filter { !balances[it.id].isNullOrEmpty() }.map { snap ->
            val rows = balances[snap.id].orEmpty().filter { it.assetId in investmentIds }
            val paid = credits[snap.id].orEmpty()
            val flows = rows.sumOf { row ->
                val principal = paid.filter { it.assetId == row.assetId }.sumOf { it.principal }
                row.capital(previous.put(row.assetId, row), principal).net
            }
            HistoricalDataPoint(snap.id, snap.year, snap.month, formatSnapshotLabel(snap),
                portfolioValue = rows.sumOf { it.value.coerceAtLeast(0.0) },
                investedValue = rows.sumOf { row ->
                    row.investedAmount.takeIf { it > 0 } ?: initialCosts[row.assetId]?.takeIf { it > 0 }
                        ?: row.value.coerceAtLeast(0.0)
                },
                netFlow = flows - paid.sumOf { it.gross })
        }
        val byAsset = history.flatMap { allValuesBySnapshot[it.id].orEmpty() }.groupBy { it.assetId }
        val closing = currentValues.associateBy { it.assetId }
        val datedFlows = investments.mapNotNull { asset ->
            val row = closing[asset.id] ?: return@mapNotNull null
            XirrEngine.calculateAssetXirr(asset, byAsset[asset.id].orEmpty(), history, row.value,
                period.toString(), receipts, trades)
        }
        val asOfDate = minOf(period.atEndOfMonth(), java.time.LocalDate.now()).toString()

        val basePerf = UnifiedFinancialEngine.calculatePerformanceReport(
            categories = categories,
            assets = investments,
            currentValues = currentValues,
            historicalPoints = historicalPoints,
            priorCosts = balances[period.minusMonths(1).toString()].orEmpty().associate { it.assetId to it.investedAmount },
            includeProperty = includeProperty,
            portfolioXirrPercent = XirrEngine.calculateAggregatedXirr(datedFlows, asOfDate),
            inflationRatePercent = fireSettings.inflationRate
        )

        val portfolioDeepDive = buildPortfolioDeepDive(
            basePerf = basePerf,
            categories = categories,
            assets = investments,
            currentValues = currentValues,
            recurringFlows = recurringFlows,
            period = period
        )

        val monthlyActiveSips = recurringFlows
            .filter { f ->
                f.isActive &&
                    (f.type == "SIP" || f.type == "RD" || f.type == "RECURRING_INVESTMENT" || f.type == "PPF_EPF_CONTRIBUTION")
            }
            .sumOf { it.amountDue(period.toString()) }

        val rebalancingReport = buildRebalancingReport(
            categories = categories,
            assets = assets,
            currentValues = currentValues,
            targetAllocations = targetAllocations,
            monthlySipBudget = monthlyActiveSips
        )

        // 3. DEBT ENGINE
        val payouts = assets.filter { it.status == "ACTIVE" }.flatMap { IncomeSchedule.payouts(it, period) }
        val activeRecFlows = recurringFlows.filterNot { it.type in setOf("INTEREST_PAYOUT", "PRINCIPAL_PAYOUT") && it.notes.startsWith("Auto-synced") }
            .map { it.copy(monthlyAmount = it.amountDue(period.toString())) }
        val recurringSummary = RecurringCashFlowSummary(
            totalActiveSipAmount = activeRecFlows.filter { it.type == "SIP" || it.type == "RECURRING_INVESTMENT" || it.type == "PPF_EPF_CONTRIBUTION" }.sumOf { it.monthlyAmount },
            totalActiveRdAmount = activeRecFlows.filter { it.type == "RD" }.sumOf { it.monthlyAmount },
            totalActiveInterestPayout = payouts.sumOf { it.net } + activeRecFlows.filter { it.type == "INTEREST_PAYOUT" }.sumOf { it.monthlyAmount },
            totalActivePrincipalPayout = payouts.sumOf { it.principal } + activeRecFlows.filter { it.type == "PRINCIPAL_PAYOUT" }.sumOf { it.monthlyAmount },
            totalActiveSalary = com.example.domain.finance.recurringIncome(period.toString(), recurringFlows, salarySlips, false),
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
            currentValues = currentValues.filter { it.assetId in investmentIds },
            receipts = receipts.filter { it.receivedDate.take(7) == period.toString() },
            salarySlips = salarySlips.filter { it.month == period.toString() },
            recordedExpenses = totalMonthlyExpense,
            expenseBreakdowns = expenseBreakdowns
        )

        // Current loan and card balances cannot prove a repayment in a prior month.
        val hasOpening = baselineSnap != null && baselineSnap.id < period.toString() && previousValues.isNotEmpty()
        val nwChange = if (hasOpening) netWorthReport.totalAssets - prevNetWorthReport.totalAssets else 0.0
        val lastValues = previousValues.associateBy { it.assetId }.toMutableMap()
        val capitalContributedInPeriod = if (!hasOpening) 0.0 else history
            .filter { it.id > baselineSnap!!.id }
            .flatMap { allValuesBySnapshot[it.id].orEmpty() }
            .sumOf { row -> row.capital(lastValues.put(row.assetId, row)).net }
        val debtReducedInPeriod = 0.0
        val marketMovementInPeriod = nwChange - capitalContributedInPeriod - debtReducedInPeriod
        val absTotalBasis = (abs(marketMovementInPeriod) + abs(capitalContributedInPeriod) + abs(debtReducedInPeriod)).coerceAtLeast(1.0)

        val attribution = NetWorthAttributionReport(
            periodLabel = "$compLabel → $activeLabel",
            startingNetWorth = prevNetWorthReport.trueNetWorth,
            endingNetWorth = netWorthReport.trueNetWorth,
            totalNetWorthChange = nwChange,
            totalChangePercent = if (hasOpening && prevNetWorthReport.trueNetWorth > 0.0) (nwChange / prevNetWorthReport.trueNetWorth) * 100.0 else null,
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

        val runwayTrend = if (monthlyBurnUsed <= 0.0) emptyList() else netWorthTrend
            .filter { !allValuesBySnapshot[it.snapshotId].isNullOrEmpty() }
            .map { pt ->
                val liquid = pt.liquidCash + if (includeNearCashInRunway) pt.nearCash else 0.0
                RunwayTrendPoint(pt.snapshotId, pt.label, liquid, liquid / monthlyBurnUsed)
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
        val plan = planning(period, assets, categories, currentValues, recurringFlows, salarySlips, totalMonthlyExpense,
            netWorthReport.trueNetWorth, netWorthReport.totalLiabilities, fireSettings, includeProperty)
        val goalsAndFireReport = buildGoalsAndFireReport(
            plan = plan,
            assets = assets,
            categories = categories,
            currentValues = currentValues,
            fireSettings = plan.resolved,
            trueNetWorth = plan.corpus,
            essentialMonthlyExpense = plan.resolved.monthlyExpenses
        )

        // 7. PROTECTION ENGINE
        val estAnnualIncome = recurringSummary.totalActiveSalary * 12.0
        val protectionReport = buildProtectionReport(
            insurancePolicies = insurancePolicies,
            annualIncome = estAnnualIncome
        )

        // 8. TAX & COMPLIANCE ENGINE (ESTIMATED)
        val taxReport = buildTaxComplianceReport(basePerf, period)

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

        val insights = if (focusedCategory != null) emptyList() else buildInsightCards(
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
            investmentCategory = focusedCategory?.name,
            activeSnapshotLabel = activeLabel,
            performanceByCategory = com.example.domain.finance.categoryPerformance(period, categories, assets, balances, receipts),
            plan = plan,
            hasOpeningBalance = hasOpening,
            carriedCount = currentValues.count { it.notes.startsWith("Auto-copied from ") },
            investmentHistory = historicalPoints,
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
            insights = insights.filter { hasOpening || it.id != "insight_nw_attribution" }
        )
    }

    fun defaultTargetAllocations(): List<TargetAllocationBucket> = listOf(
        TargetAllocationBucket("EQUITY", "Equity & Mutual Funds", 0.0, "#2563EB"),
        TargetAllocationBucket("FIXED_INCOME", "Fixed Income (FD/RD/Bonds)", 0.0, "#0D9488"),
        TargetAllocationBucket("RETIREMENT", "Retirement (EPF/PPF/NPS)", 0.0, "#7C3AED"),
        TargetAllocationBucket("GOLD_ALT", "Gold, Property & Digital", 0.0, "#F59E0B"),
        TargetAllocationBucket("LIQUID", "Liquid Cash & Near-Cash", 0.0, "#0EA5E9")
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
            val v = (valByAssetId[asset.id]?.value ?: 0.0).coerceAtLeast(0.0)
            if (v <= 0.0) continue
            val bucketId = mapCategoryToRebalanceBucket(catById[asset.categoryId], asset.categoryId)
            bucketTotals[bucketId] = (bucketTotals[bucketId] ?: 0.0) + v
        }

        val totalValue = bucketTotals.values.sum()
        val effectiveTargets = targetAllocations.ifEmpty { defaultTargetAllocations() }
        val targetSum = effectiveTargets.sumOf { it.targetPercent.coerceAtLeast(0.0) }
        if (targetSum == 0.0) return PortfolioRebalancingReport(totalValue, monthlySipBudget)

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
            val inv = vals.filter { row -> assets.any { it.id == row.assetId && it.status == "ACTIVE" } }
                .sumOf { it.investedAmount.coerceAtLeast(0.0) }
            NetWorthTrendPoint(
                snapshotId = snap.id,
                label = formatSnapshotLabel(snap),
                totalAssets = nw.totalAssets,
                totalLiabilities = nw.totalLiabilities,
                trueNetWorth = nw.trueNetWorth,
                investedCapital = inv,
                liquidCash = nw.liquidCashAssets,
                nearCash = nw.nearCashLiquidAssets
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
            val months = estimateHoldingMonths(asset.investmentDate, period)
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

        return PortfolioDeepDiveReport(
            performance = basePerf,
            dividendAndInterestIncomeAnnual = annualInterest,
            dividendAndInterestIncomeMonthly = effectiveMonthlyDividendInterest,
            assetClassAllocations = assetClassSlices,
            geographyAllocations = geoSlices,
            currencyAllocations = currencySlices,
            topContributors = topContributors,
            topDetractors = topDetractors,
            allHoldingsPerformance = sortedByGain
        )
    }

    private fun buildCashFlowDeepDive(
        waterfall: MonthlyCashFlowWaterfall,
        recurringSummary: RecurringCashFlowSummary,
        currentValues: List<AssetMonthlyValueEntity>,
        receipts: List<IncomeReceipt>,
        salarySlips: List<SalarySlip>,
        recordedExpenses: Double,
        expenseBreakdowns: List<ExpenseCategoryBreakdown>
    ): CashFlowDeepDiveReport {
        val plans = recurringSummary.totalActiveSipAmount + recurringSummary.totalActiveRdAmount
        val contributions = currentValues.sumOf { it.contributions }
        val salary = salarySlips.mapNotNull { it.takeHome }.takeIf { it.isNotEmpty() }?.sum()
        val gross = receipts.sumOf { it.gross }
        val tds = receipts.sumOf { it.tds }
        val net = gross - tds
        val scheduled = recurringSummary.totalActiveInterestPayout
        val plannedVsActual = listOf(
            PlannedVsActualCashFlowItem("Net salary from slips", recurringSummary.totalActiveSalary, salary ?: 0.0, isInflow = true),
            PlannedVsActualCashFlowItem("Passive income after TDS", scheduled, net, isInflow = true),
            PlannedVsActualCashFlowItem("Investment contributions", plans, contributions, isInflow = false)
        )
        return CashFlowDeepDiveReport(
            waterfall = waterfall,
            grossReceipts = gross, withholding = tds, principalReturned = receipts.sumOf { it.principal },
            salaryRecorded = salary, recordedExpenses = recordedExpenses, scheduledInterest = scheduled,
            receiptCount = receipts.size,
            plannedInflows = recurringSummary.totalActiveSalary + scheduled,
            actualInflows = (salary ?: 0.0) + net,
            plannedInvestments = plans,
            actualInvestments = contributions,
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
        plan: Planning,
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

        val monthlyFactor = Math.pow(1 + fireSettings.expectedReturnRate / 100, 1.0 / 12)
        val goalItems = rawBuckets.map { bucket ->
            val gap = (bucket.targetAmount - bucket.currentAllocatedValue).coerceAtLeast(0.0)
            val ids = assets.filter { asset ->
                GoalTagHelper.resolveGoalForAsset(asset, categories.find { it.id == asset.categoryId }).id == bucket.goal.id
            }.map { it.id }.toSet()
            val relevant = plan.buckets.flatMap { it.rules }.filter { it.assetId in ids }
            val factor = Math.pow(monthlyFactor, 60.0)
            val annuity = if (monthlyFactor == 1.0) 60.0 else (factor - 1) / (monthlyFactor - 1)
            val reqMonthly = ((bucket.targetAmount - bucket.currentAllocatedValue * factor) / annuity).coerceAtLeast(0.0)
            var simVal = bucket.currentAllocatedValue
            var m = 0
            while (simVal < bucket.targetAmount && m < 360) {
                m++
                simVal = simVal * monthlyFactor + relevant.sumOf { it.amountDue(plan.month.plusMonths(m.toLong()).toString()) }
            }
            val yrs = m / 12.0
            val compLabel = when {
                gap <= 0 -> "Achieved"
                simVal < bucket.targetAmount -> "Beyond 30 years"
                else -> "Yr ${plan.month.plusMonths(m.toLong()).year} (~${String.format(Locale.US, "%.1f", yrs)}y)"
            }
            GoalPlanningDetailItem(
                bucket = bucket,
                fundingGap = gap,
                requiredMonthlyContribution = reqMonthly,
                projectedCompletionLabel = compLabel,
                projectedYearsToComplete = yrs
            )
        }

        if (fireSettings.monthlyExpenses <= 0) return GoalsAndFirePlanningReport(goals = goalItems)
        val baseFire = plan.fire()
        val fireGap = (baseFire.targetFireCorpus - trueNetWorth).coerceAtLeast(0.0)

        val scenarios = listOf(FireScenarioProjection(
            scenarioName = "Your plan",
            nominalReturnPercent = fireSettings.expectedReturnRate,
            realReturnPercent = baseFire.realAnnualReturnRate,
            yearsToFire = baseFire.yearsToFire,
            projectedFireYear = baseFire.projectedFireYear,
            projectedCorpus10Yrs = baseFire.projectedCorpus10Yrs,
            successProbabilityLabel = "${fireSettings.expectedReturnRate}% return · ${fireSettings.inflationRate}% inflation"
        ))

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

        val recommendedLife = annualIncome * 10.0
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

    private fun buildTaxComplianceReport(basePerf: PortfolioPerformanceReport, period: YearMonth): TaxComplianceReport {
        val year = if (period.monthValue >= 4) period.year else period.year - 1
        val equityLtcgTaxable = basePerf.eligibleEquityLtcgGain - basePerf.harvestableTaxFreeLtcgNow
        val buckets = listOf(
            TaxCapitalGainBucket(
                bucketName = "Indian stocks & ELSS — LTCG",
                holdingPeriodRule = "> 12 Months Holding",
                applicableTaxRateLabel = "12.5% above ₹1.25L/yr",
                unrealizedGain = basePerf.eligibleEquityLtcgGain,
                realizedGain = 0.0,
                estimatedTaxInr = equityLtcgTaxable * 0.125
            ),
            TaxCapitalGainBucket(
                bucketName = "Indian stocks & ELSS — STCG",
                holdingPeriodRule = "≤ 12 Months Holding",
                applicableTaxRateLabel = "20.0% Flat (Sec 111A)",
                unrealizedGain = basePerf.eligibleEquityStcgGain,
                realizedGain = 0.0,
                estimatedTaxInr = basePerf.eligibleEquityStcgGain * 0.20
            ),
        )

        return TaxComplianceReport(
            taxYearLabel = "FY $year–${(year + 1) % 100}",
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
        cards.add(
            FinancialInsightCardModel(
                id = "insight_nw_attribution",
                title = "What changed",
                headline = "Assets changed by $nwDiffSign${CurrencyFormatter.formatInrCompact(attribution.totalNetWorthChange)} over ${attribution.periodLabel}",
                detail = "Net deposits ${CurrencyFormatter.formatInrCompact(attribution.capitalAndSavingsContribution)} · Other balance changes ${CurrencyFormatter.formatInrCompact(attribution.marketMovementContribution)}. Uses cost changes where flows are unavailable.",
                epistemicType = InsightEpistemicType.CALCULATION,
                tone = if (attribution.totalNetWorthChange >= 0) InsightTone.POSITIVE else InsightTone.WARNING,
                targetCategory = ReportCategoryTab.WEALTH
            )
        )

        // 2. Debt Service Ratio (DSR) Insight (CALCULATION)
        val dsr = debtReport.metrics.debtServiceRatioPercent ?: 0.0
        val thresh = debtReport.metrics.advisoryDsrThresholdPercent
        if (debtReport.metrics.debtServiceRatioPercent != null) cards.add(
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
        if (liquidityReport.emergencyReport.totalMonthlySurvivalBurn > 0) cards.add(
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
                    headline = "${CurrencyFormatter.formatInrCompact(taxReport.harvestableTaxFreeLtcg)} of potential long-term equity gains to review",
                    detail = "Assuming no exemption used, illustrative tax reduction of ${CurrencyFormatter.formatInrCompact(taxReport.potentialTaxSavedByHarvesting)} under Sec 112A ₹1.25L annual exemption (${taxReport.taxYearLabel}).",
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

    private fun estimateHoldingMonths(dateStr: String, period: YearMonth): Double {
        val purchase = runCatching { java.time.LocalDate.parse(dateStr) }.getOrNull() ?: return 0.0
        val end = minOf(java.time.LocalDate.now(), period.atEndOfMonth())
        return java.time.temporal.ChronoUnit.MONTHS.between(purchase, end).coerceAtLeast(0).toDouble()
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
