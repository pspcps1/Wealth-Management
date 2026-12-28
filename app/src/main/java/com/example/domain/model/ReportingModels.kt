package com.example.domain.model

import com.example.data.local.entity.AssetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.InsuranceEntity
import com.example.data.local.entity.LoanEntity
import com.example.util.GoalBucketProgress

enum class ReportTimeGranularity(val label: String, val shortLabel: String) {
    MONTHLY("Monthly", "1M"),
    QUARTERLY("Quarterly", "3M / Qtr"),
    FINANCIAL_YEAR("Financial Year (Apr–Mar)", "FY"),
    CALENDAR_YEAR("Calendar Year (Jan–Dec)", "CY"),
    CUSTOM("Custom Period", "Custom")
}

enum class ReportCategoryTab(val id: String, val title: String, val emoji: String) {
    INSIGHTS("insights", "Insights Hub", "💡"),
    CATEGORIES("categories", "Categories", "📊"),
    FORECAST("forecast", "Forecast", "📈"),
    WEALTH("wealth", "1. Wealth", "🏛️"),
    PORTFOLIO("portfolio", "2. Portfolio", "📈"),
    CASH_FLOW("cash_flow", "3. Cash Flow", "💸"),
    DEBT("debt", "4. Debt", "🏦"),
    LIQUIDITY("liquidity", "5. Liquidity", "🛡️"),
    GOALS_FIRE("goals_fire", "6. Goals & FIRE", "🎯"),
    PROTECTION("protection", "7. Protection", "☂️"),
    TAX("tax", "8. Tax (Est.)", "⚖️"),
    CUSTOM_ADHOC("custom", "9. Custom & Export", "🛠️")
}

enum class InsightEpistemicType(val label: String) {
    FACT("FACT"),
    CALCULATION("CALCULATION"),
    ESTIMATE("ESTIMATE"),
    PROJECTION("PROJECTION")
}

enum class InsightTone {
    POSITIVE,
    WARNING,
    CRITICAL,
    NEUTRAL
}

data class FinancialInsightCardModel(
    val id: String,
    val title: String,
    val headline: String,
    val detail: String,
    val epistemicType: InsightEpistemicType,
    val tone: InsightTone,
    val targetCategory: ReportCategoryTab
)

data class NetWorthAttributionReport(
    val periodLabel: String = "",
    val startingNetWorth: Double = 0.0,
    val endingNetWorth: Double = 0.0,
    val totalNetWorthChange: Double = 0.0,
    val totalChangePercent: Double? = null,
    val marketMovementContribution: Double = 0.0,
    val capitalAndSavingsContribution: Double = 0.0,
    val debtPrincipalReductionContribution: Double = 0.0,
    val marketContributionSharePercent: Double = 0.0,
    val savingsContributionSharePercent: Double = 0.0,
    val debtReductionSharePercent: Double = 0.0
)

data class NetWorthTrendPoint(
    val snapshotId: String,
    val label: String,
    val totalAssets: Double,
    val totalLiabilities: Double,
    val trueNetWorth: Double,
    val investedCapital: Double,
    val liquidCash: Double = 0.0,
    val nearCash: Double = 0.0
)

data class HoldingPerformanceItem(
    val asset: AssetEntity,
    val categoryName: String,
    val geography: String,   // "India (Domestic)" or "Global / US"
    val currency: String,    // "INR" or "USD (INR-Eq)"
    val assetClassLabel: String,
    val investedCapital: Double,
    val currentValue: Double,
    val unrealizedGain: Double,
    val roiPercent: Double,
    val holdingMonths: Double,
    val isLongTerm: Boolean,
    val dividendOrInterestIncome: Double
)

data class AllocationDimensionSlice(
    val label: String,
    val amount: Double,
    val percentage: Double,
    val colorHex: String
)

data class PortfolioDeepDiveReport(
    val performance: PortfolioPerformanceReport = PortfolioPerformanceReport(),
    val dividendAndInterestIncomeAnnual: Double = 0.0,
    val dividendAndInterestIncomeMonthly: Double = 0.0,
    val assetClassAllocations: List<AllocationDimensionSlice> = emptyList(),
    val geographyAllocations: List<AllocationDimensionSlice> = emptyList(),
    val currencyAllocations: List<AllocationDimensionSlice> = emptyList(),
    val topContributors: List<HoldingPerformanceItem> = emptyList(),
    val topDetractors: List<HoldingPerformanceItem> = emptyList(),
    val allHoldingsPerformance: List<HoldingPerformanceItem> = emptyList()
)

data class TargetAllocationBucket(
    val bucketId: String,
    val label: String,
    val targetPercent: Double,
    val colorHex: String
)

data class RebalanceBucketStatus(
    val bucketId: String,
    val label: String,
    val colorHex: String,
    val currentValue: Double,
    val currentPercent: Double,
    val targetPercent: Double,
    val driftPercent: Double,
    val deltaAmountInr: Double,
    val suggestedMonthlySipShiftInr: Double = 0.0
)

data class PortfolioRebalancingReport(
    val totalRebalanceableValue: Double = 0.0,
    val monthlySipBudget: Double = 0.0,
    val maxAbsoluteDriftPercent: Double = 0.0,
    val isRebalanceRecommended: Boolean = false,
    val buckets: List<RebalanceBucketStatus> = emptyList()
)

data class PlannedVsActualCashFlowItem(
    val label: String,
    val plannedMonthly: Double,
    val actualMonthly: Double,
    val variance: Double = actualMonthly - plannedMonthly,
    val isInflow: Boolean
)

data class CashFlowDeepDiveReport(
    val waterfall: MonthlyCashFlowWaterfall = MonthlyCashFlowWaterfall(),
    val grossReceipts: Double = 0.0,
    val withholding: Double = 0.0,
    val principalReturned: Double = 0.0,
    val salaryRecorded: Double? = null,
    val recordedExpenses: Double = 0.0,
    val scheduledInterest: Double = 0.0,
    val receiptCount: Int = 0,
    val plannedInflows: Double = 0.0,
    val actualInflows: Double = 0.0,
    val plannedInvestments: Double = 0.0,
    val actualInvestments: Double = 0.0,
    val plannedVsActualItems: List<PlannedVsActualCashFlowItem> = emptyList(),
    val categoryExpenses: List<ExpenseCategoryBreakdown> = emptyList()
)

data class RankedLoanItem(
    val loan: LoanEntity,
    val monthlyInterestCost: Double,
    val monthlyPrincipalReduction: Double,
    val remainingMonths: Int,
    val paidOffPercent: Double,
    val totalRemainingInterestOverTenure: Double
)

data class DebtDeepDiveReport(
    val metrics: DebtMetricsReport = DebtMetricsReport(),
    val rankedByInterestRate: List<RankedLoanItem> = emptyList(),
    val totalOriginalLoanPrincipal: Double = 0.0,
    val cumulativePrincipalPaidOff: Double = 0.0,
    val overallPrincipalReductionPercent: Double = 0.0
)

data class RunwayTrendPoint(
    val snapshotId: String,
    val label: String,
    val liquidAssets: Double,
    val runwayMonths: Double
)

data class LiquidityResilienceReport(
    val emergencyReport: EmergencyFundReport = EmergencyFundReport(),
    val includeNearCash: Boolean = true,
    val includeDebtServiceInBurn: Boolean = true,
    val effectiveRunwayMonths: Double = 0.0,
    val runwayGapMonths: Double = 0.0,
    val runwaySurplusOrDeficitInr: Double = 0.0,
    val runwayTrend: List<RunwayTrendPoint> = emptyList()
)

data class GoalPlanningDetailItem(
    val bucket: GoalBucketProgress,
    val fundingGap: Double,
    val requiredMonthlyContribution: Double,
    val projectedCompletionLabel: String,
    val projectedYearsToComplete: Double
)

data class FireScenarioProjection(
    val scenarioName: String,
    val nominalReturnPercent: Double,
    val realReturnPercent: Double,
    val yearsToFire: Double,
    val projectedFireYear: Int,
    val projectedCorpus10Yrs: Double,
    val successProbabilityLabel: String
)

data class GoalsAndFirePlanningReport(
    val goals: List<GoalPlanningDetailItem> = emptyList(),
    val fireForecast: FireForecastResult? = null,
    val fireFundingGap: Double = 0.0,
    val fireScenarios: List<FireScenarioProjection> = emptyList()
)

data class PolicyCalendarItem(
    val policy: InsuranceEntity,
    val daysToRenewal: Long?,
    val statusBadge: String,
    val isEconomicallyRealSurrenderValue: Boolean = false
)

data class ProtectionReport(
    val totalLifeCover: Double = 0.0,
    val totalHealthCover: Double = 0.0,
    val totalOtherCover: Double = 0.0,
    val recommendedLifeCover: Double = 0.0, // 10x Annual Income rule
    val lifeCoverAdequacyPercent: Double = 0.0,
    val annualPremiumOutflow: Double = 0.0,
    val monthlyNormalizedPremium: Double = 0.0,
    val activePoliciesCount: Int = 0,
    val policiesCalendar: List<PolicyCalendarItem> = emptyList(),
    val surrenderValueRecognizedInNetWorth: Double = 0.0
)

data class TaxCapitalGainBucket(
    val bucketName: String,
    val holdingPeriodRule: String,
    val applicableTaxRateLabel: String,
    val unrealizedGain: Double,
    val realizedGain: Double,
    val estimatedTaxInr: Double
)

data class TaxComplianceReport(
    val taxYearLabel: String = "FY 2025-26 / AY 2026-27",
    val taxRuleVersion: String = "Finance Act (No. 2) 2024 — Version 2025.1 (Estimated)",
    val preTaxReturnXirr: Double? = null,
    val estimatedPostTaxReturnXirr: Double? = null,
    val totalUnrealizedGain: Double = 0.0,
    val totalRealizedGain: Double = 0.0,
    val totalEstimatedTaxLiability: Double = 0.0,
    val equityLtcgExemptionLimit: Double = 125000.0,
    val harvestableTaxFreeLtcg: Double = 0.0,
    val potentialTaxSavedByHarvesting: Double = 0.0,
    val gainBuckets: List<TaxCapitalGainBucket> = emptyList(),
    val taxRules: List<TaxRule> = emptyList()
)

data class CustomAdhocFilteredReport(
    val selectedCategoryIds: Set<String> = emptySet(),
    val selectedAssetIds: Set<Long> = emptySet(),
    val periodALabel: String = "",
    val periodBLabel: String = "",
    val filteredInvestedTotal: Double = 0.0,
    val filteredValuePeriodA: Double = 0.0,
    val filteredValuePeriodB: Double = 0.0,
    val filteredChangeInr: Double = 0.0,
    val filteredChangePercent: Double? = null,
    val matchingAssets: List<AssetComparisonItem> = emptyList()
)

data class ComprehensiveAnalyticsPack(
    val investmentCategory: String? = null,
    val performanceByCategory: List<com.example.domain.finance.CategoryPerformance> = emptyList(),
    val plan: com.example.domain.finance.Planning? = null,
    val activeSnapshotLabel: String = "",
    val hasOpeningBalance: Boolean = false,
    val comparisonSnapshotLabel: String = "",
    val timeGranularity: ReportTimeGranularity = ReportTimeGranularity.MONTHLY,
    val netWorthReport: NetWorthReport = NetWorthReport(),
    val netWorthAttribution: NetWorthAttributionReport = NetWorthAttributionReport(),
    val netWorthTrend: List<NetWorthTrendPoint> = emptyList(),
    val portfolioReport: PortfolioDeepDiveReport = PortfolioDeepDiveReport(),
    val rebalancingReport: PortfolioRebalancingReport = PortfolioRebalancingReport(),
    val cashFlowReport: CashFlowDeepDiveReport = CashFlowDeepDiveReport(),
    val debtReport: DebtDeepDiveReport = DebtDeepDiveReport(),
    val liquidityReport: LiquidityResilienceReport = LiquidityResilienceReport(),
    val goalsAndFireReport: GoalsAndFirePlanningReport = GoalsAndFirePlanningReport(),
    val protectionReport: ProtectionReport = ProtectionReport(),
    val taxReport: TaxComplianceReport = TaxComplianceReport(),
    val customReport: CustomAdhocFilteredReport = CustomAdhocFilteredReport(),
    val insights: List<FinancialInsightCardModel> = emptyList(),
    val investmentHistory: List<HistoricalDataPoint> = emptyList(),
    val carriedCount: Int = 0
)
