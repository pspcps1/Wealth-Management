package com.example.domain.model

/**
 * Canonical Financial Event & Classification Taxonomy ( FINANCIAL_REFACTORING_PLAN v1.0 )
 * Ensures Asset Value, Cost Basis, Transfers, Income, Expense, Principal Repayment,
 * Interest Expense, Receivables, and Protection Cover are never conflated.
 */
enum class FinancialEventType {
    INCOME,
    EXPENSE,
    TRANSFER,
    INVESTMENT_BUY,
    INVESTMENT_SELL,
    INVESTMENT_CONTRIBUTION,
    INVESTMENT_WITHDRAWAL,
    DIVIDEND,
    INTEREST_INCOME,
    RENTAL_INCOME,
    DEBT_BORROWING,
    DEBT_PRINCIPAL_PAYMENT,
    DEBT_INTEREST_PAYMENT,
    CREDIT_CARD_PURCHASE,
    CREDIT_CARD_PAYMENT,
    CREDIT_CARD_REFUND,
    CREDIT_CARD_FEE,
    CASHBACK,
    REFUND,
    INSURANCE_PREMIUM,
    MONEY_LENT,
    MONEY_LENT_REPAYMENT,
    MONEY_LENT_INTEREST,
    TAX,
    FEE
}

enum class AssetClassification {
    LIQUID_CASH,             // Savings Account, Cash in Hand
    LIQUID_NEAR_CASH,        // Liquid Funds, Arbitrage Funds, Overnight Funds
    MARKET_INVESTMENT,       // Equity Mutual Funds, Indian/US Stocks, Gold, SGB, Crypto, REITs
    FIXED_INCOME,            // Fixed Deposits (FD), Recurring Deposits (RD), Bonds
    RETIREMENT_LONG_TERM,    // EPF, PPF, NPS, SSY
    ILLIQUID_PROPERTY,       // Real Estate & Property
    RECEIVABLE_PRINCIPAL,    // Money Lent / Given (Principal Outstanding only)
    EXCLUDED_NON_ASSET       // Insurance Sum Assured, Unused Credit Limit, Future Interest
}

enum class LiabilityClassification {
    SECURED_LOAN,            // Home Loan, Car Loan, Gold Loan, Property Mortgage
    UNSECURED_LOAN,          // Personal Loan, Education Loan
    CREDIT_CARD_OUTSTANDING, // Current unpaid Credit Card statement/total due (NOT credit limit)
    OTHER_LIABILITY
}

data class FinancialTransactionRecord(
    val id: String,
    val date: String,               // YYYY-MM-DD
    val timestampMillis: Long = 0L,
    val amount: Double,
    val type: FinancialEventType,
    val accountId: String = "",
    val counterpartyAccountId: String? = null,
    val categoryId: String = "",
    val assetId: Long? = null,
    val liabilityId: Long? = null,
    val referenceId: String? = null,
    val notes: String = ""
)

data class InvestmentTransactionRecord(
    val id: String,
    val assetId: Long,
    val date: String,               // YYYY-MM-DD
    val type: FinancialEventType,   // INVESTMENT_BUY, INVESTMENT_SELL, DIVIDEND, etc.
    val quantity: Double = 0.0,
    val unitPrice: Double = 0.0,
    val grossAmount: Double,
    val fees: Double = 0.0,
    val taxes: Double = 0.0,
    val netAmount: Double = grossAmount - fees - taxes,
    val sourceAccountId: String? = null,
    val destinationAccountId: String? = null
)

data class TaxRule(
    val taxYear: String,            // e.g. "FY 2025-26"
    val effectiveFrom: String,      // "2024-07-23"
    val effectiveTo: String? = null,
    val assetType: String,          // EQUITY, DEBT_FD, GOLD_SGB, CRYPTO
    val holdingPeriodMonths: Int,   // e.g. 12 for Equity LTCG, 24 for Gold/Property
    val ltcgRatePercent: Double,
    val stcgRatePercent: Double,
    val annualExemptionInr: Double = 0.0,
    val source: String = "Union Budget / Income Tax Act (Estimated)"
)

data class SchemeRate(
    val schemeCode: String,         // PPF, EPF, SSY, NSC, SCSS, PO_MIS
    val schemeName: String,
    val effectiveFrom: String,      // e.g. "2026-01-01"
    val effectiveTo: String? = null,
    val annualRatePercent: Double,
    val compoundingFrequency: String = "ANNUALLY",
    val source: String = "Ministry of Finance / EPFO Notification"
)

data class MoneyLentAccountingBreakdown(
    val assetId: Long,
    val borrowerName: String,
    val principalOutstanding: Double,
    val interestAccruedToDate: Double,
    val interestReceived: Double,
    val futureExpectedInterest: Double,
    val totalExpectedMaturityValue: Double,
    val netWorthRecognizedValue: Double // Strictly principalOutstanding (excludes future unreceived interest)
)

data class NetWorthReport(
    val totalAssets: Double = 0.0,
    val totalLiabilities: Double = 0.0,
    val trueNetWorth: Double = totalAssets - totalLiabilities,
    val investmentPortfolioValue: Double = 0.0,
    val liquidCashAndBankValue: Double = 0.0,
    val nearCashLiquidFundsValue: Double = 0.0,
    val retirementAssetsValue: Double = 0.0,
    val propertyAssetsValue: Double = 0.0,
    val receivablesPrincipalValue: Double = 0.0,
    val excludedFutureLentInterest: Double = 0.0,
    val loanLiabilitiesValue: Double = 0.0,
    val creditCardLiabilitiesValue: Double = 0.0,
    val excludedInsuranceCover: Double = 0.0,
    val excludedCreditCardLimit: Double = 0.0,
    val monthlyNetWorthChange: Double = 0.0,
    val monthlyNetWorthChangePercent: Double? = null
) {
    val liquidAssets: Double get() = liquidCashAndBankValue
    val nearCashAssets: Double get() = nearCashLiquidFundsValue
    val investableAssets: Double get() = investmentPortfolioValue
    val retirementLockedAssets: Double get() = retirementAssetsValue
    val illiquidAssets: Double get() = propertyAssetsValue
    val receivablesAssets: Double get() = receivablesPrincipalValue
    val loanLiabilities: Double get() = loanLiabilitiesValue
    val creditCardLiabilities: Double get() = creditCardLiabilitiesValue
    val liquidCashAssets: Double get() = liquidCashAndBankValue
    val nearCashLiquidAssets: Double get() = nearCashLiquidFundsValue
}

data class PortfolioPerformanceReport(
    val investedCapital: Double = 0.0,
    val currentPortfolioValue: Double = 0.0,
    val unrealizedGain: Double = currentPortfolioValue - investedCapital,
    val unrealizedGainPercent: Double? = if (investedCapital > 0) ((currentPortfolioValue - investedCapital) / investedCapital) * 100.0 else null,
    val realizedGain: Double = 0.0,
    val realizedComplete: Boolean = true,
    val dividendAndInterestIncome: Double = 0.0,
    val xirrPercent: Double? = null,
    val twrrPercent: Double? = null,
    val realXirrPercent: Double? = null,
    val realTwrrPercent: Double? = null,
    val inflationRateUsed: Double = 6.0,
    val estimatedTaxLiability: Double = 0.0,
    val estimatedPostTaxValue: Double = currentPortfolioValue,
    val estimatedPostTaxXirrPercent: Double? = null,
    val taxRuleVersionUsed: String = "FY 2025-26 (Estimated)",
    val eligibleEquityLtcgGain: Double = 0.0,
    val eligibleEquityStcgGain: Double = 0.0,
    val annualLtcgExemptionLimit: Double = 125000.0,
    val harvestableTaxFreeLtcgNow: Double = 0.0,
    val potentialTaxSavedByHarvesting: Double = 0.0,
    val maxDrawdownPercent: Double? = null,
    val annualizedVolatilityPercent: Double? = null,
    val sharpeRatio: Double? = null
) {
    val absoluteReturnPercent: Double? get() = unrealizedGainPercent
}

data class LoanEmiSplit(
    val loanId: Long,
    val loanName: String,
    val monthlyEmi: Double,
    val interestComponent: Double,
    val principalComponent: Double,
    val outstandingBalance: Double,
    val annualRatePercent: Double
) {
    val monthlyInterestComponent: Double get() = interestComponent
    val monthlyPrincipalComponent: Double get() = principalComponent
}

data class DebtMetricsReport(
    val totalLoanDebt: Double = 0.0,
    val totalCreditCardDebt: Double = 0.0,
    val totalDebt: Double = totalLoanDebt + totalCreditCardDebt,
    val totalMonthlyLoanEmi: Double = 0.0,
    val totalMonthlyLoanInterest: Double = 0.0,
    val totalMonthlyLoanPrincipal: Double = 0.0,
    val minimumCreditCardDue: Double = 0.0,
    val totalMonthlyDebtService: Double = totalMonthlyLoanEmi + minimumCreditCardDue,
    val debtToAssetRatioPercent: Double? = null,
    val debtToNetWorthRatioPercent: Double? = null,
    val debtServiceRatioPercent: Double? = null,
    val advisoryDsrThresholdPercent: Double = 35.0,
    val loanSplits: List<LoanEmiSplit> = emptyList()
) {
    val monthlyInterestCost: Double get() = totalMonthlyLoanInterest
    val monthlyPrincipalReduction: Double get() = totalMonthlyLoanPrincipal
    val totalLoanPrincipalOutstanding: Double get() = totalLoanDebt
}

data class EmergencyFundReport(
    val liquidCashAndBank: Double = 0.0,
    val nearCashLiquidFunds: Double = 0.0,
    val eligibleLiquidAssets: Double = liquidCashAndBank + nearCashLiquidFunds,
    val essentialMonthlyExpenses: Double = 0.0,
    val requiredMonthlyDebtPayments: Double = 0.0,
    val totalMonthlySurvivalBurn: Double = essentialMonthlyExpenses + requiredMonthlyDebtPayments,
    val essentialOnlyRunwayMonths: Double? = null,
    val fullObligationRunwayMonths: Double? = null,
    val targetRunwayMonths: Double = 6.0,
    val includeNearCashFunds: Boolean = true
) {
    val totalMonthlyEmergencyBurn: Double get() = totalMonthlySurvivalBurn
    val monthlyEssentialExpenses: Double get() = essentialMonthlyExpenses
    val monthlyRequiredDebtService: Double get() = requiredMonthlyDebtPayments
}

data class MonthlyCashFlowWaterfall(
    val netSalaryAndIncome: Double = 0.0,
    val essentialLivingExpenses: Double = 0.0,
    val discretionaryLivingExpenses: Double = 0.0,
    val grossConsumptionExpenses: Double = essentialLivingExpenses + discretionaryLivingExpenses,
    val cashbackEarned: Double = 0.0,
    val expenseRefunds: Double = 0.0,
    val netConsumptionExpenses: Double = (grossConsumptionExpenses - expenseRefunds - cashbackEarned).coerceAtLeast(0.0),
    val insurancePremiumsMonthly: Double = 0.0,
    val debtInterestComponent: Double = 0.0,
    val debtPrincipalComponent: Double = 0.0,
    val investmentContributions: Double = 0.0,
    val remainingUnallocatedCash: Double = netSalaryAndIncome -
        grossConsumptionExpenses -
        insurancePremiumsMonthly -
        debtInterestComponent -
        debtPrincipalComponent -
        investmentContributions,
    val savingsRatePercent: Double? = null,
    val investmentRatePercent: Double? = null
) {
    val cashbackAndRefundsReceived: Double get() = cashbackEarned + expenseRefunds
}

enum class AlertSeverity {
    OVERDUE,    // 🔴
    DUE_SOON,   // 🟠
    UPCOMING,   // 🔵
    HEALTHY     // 🟢
}

data class FinancialAlertItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val amount: Double? = null,
    val severity: AlertSeverity,
    val targetRoute: String
)
