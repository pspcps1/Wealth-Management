package com.example

import com.example.data.local.entity.*
import com.example.data.repository.*
import com.example.domain.finance.*
import com.example.util.*
import org.junit.Assert.*
import org.junit.Test
import java.time.YearMonth

class WealthReviewTest {
    private val jan = YearMonth.of(2026, 1)
    private val bond = AssetEntity(id = 1, categoryId = "bonds", name = "Bond", initialInvestedAmount = 99000.0,
        faceValue = 100000.0, investmentDate = "2026-01-31", interestRate = 12.0, payoutFrequency = "QUARTERLY",
        tdsPercent = 10.0, maturityDate = "2027-01-31")
    private val salary = TaxPlan("self", 2026, annualSalary = 1275000.0)

    @Test fun couponUsesFaceValueAndOnlyPaysOnDueDates() {
        val rows = IncomeSchedule.payouts(bond, jan, jan.plusYears(1))
        assertEquals(listOf("2026-04-30", "2026-07-31", "2026-10-31", "2027-01-31"), rows.map { it.date.toString() })
        assertTrue(rows.all { it.gross == 3000.0 && it.net == 2700.0 && it.tds == 300.0 })
        assertEquals(100000.0, rows.sumOf { it.principal }, .001)
        assertTrue(IncomeSchedule.payouts(bond, jan.plusMonths(2)).isEmpty())
    }

    @Test fun actualDaysAndCustomFirstDate() {
        val rows = IncomeSchedule.payouts(bond.copy(dayCount = "ACT_365", firstCouponDate = "2026-03-01"), jan, jan.plusMonths(2))
        assertEquals(953.42, rows.single().gross, .001)
        assertEquals(95.34, rows.single().tds, .001)
    }

    @Test fun amortisingAndCumulative() {
        val amort = bond.copy(principalPayoutPercent = 25.0, principalPayoutFrequency = "QUARTERLY")
        val payouts = IncomeSchedule.payouts(amort, jan, jan.plusYears(1))
        assertEquals(listOf(3000.0, 2250.0, 1500.0, 750.0), payouts.map { it.gross })
        assertEquals(100000.0, payouts.sumOf { it.principal }, .01)
        val maturity = IncomeSchedule.payouts(bond.copy(payoutFrequency = "NONE"), jan, jan.plusYears(1)).single()
        assertEquals(12550.88, maturity.gross, .01)
        assertEquals(100000.0, maturity.principal, .01)
    }

    @Test fun payrollOnlyForOptedInOwnerAndDueMonth() {
        val rule = RecurringCashFlowEntity(name = "PF", type = "PPF_EPF_CONTRIBUTION", assetId = 1,
            monthlyAmount = 2500.50, startMonth = "2026-02", notes = CreditKind.PF.key("self"))
        val account = AssetEntity(id = 1, name = "EPF", categoryId = "epf")
        assertNull(payrollValue(rule, account, "2026-01", null, null))
        assertNull(payrollValue(rule, account.copy(ownerId = "other"), "2026-02", null, null))
        assertNull(payrollValue(rule.copy(notes = ""), account, "2026-02", null, null))
        val posted = payrollValue(rule, account, "2026-02", null, null)!!
        assertEquals(2500.50, posted.contributions, .001)
        assertNull(payrollValue(rule, account, "2026-02", posted, null))
        assertEquals(5001.0, payrollValue(rule, account, "2026-03", null, posted)!!.value, .001)
    }

    @Test fun parseTextAndRejectUnclearTotals() {
        val result = PaySlipReader.parse("""
            Pay slip for September 2026
            Gross Earnings ₹1,23,456.78
            Employer PF 2200
            Employee PF 1,800.00
            Income Tax (TDS) 4200
            Net Pay 1,17,456.78
            Meal Card 1500
            YTD TDS 48000
        """.trimIndent())
        assertEquals(SlipDraft("2026-09",123456.78,4200.0,1800.0,117456.78,1500.0), result)
        assertNull(PaySlipReader.parse("Gross salary 30000\nGross salary 60000").gross)
    }

    @Test fun actualPayIsSeparateFromFullPayAndMealIsNotAddedTwice() {
        val slip = PaySlipReader.parse("""
            Payslip for the month of June 2026
            Earnings Full Actual Deductions Actual
            BASIC 100000 90000 PF 6000
            HRA 30000 27000 PROF TAX 150
            ALLOWANCE 10000 9000 INCOME TAX 7300
            MEAL COUPON 3000 2700 MEAL DEDUCTION 2700
            Total Earnings:INR. 143000 128700 Total Deductions:INR. 16150
            Net Pay for the month ( Total Earnings - Total Deductions): 112550
        """.trimIndent())
        assertEquals(SlipDraft("2026-06",128700.0,7300.0,6000.0,112550.0,2700.0,16150.0,150.0), slip)
        val saved = SalarySlip("self", slip.month!!, slip.gross!!, slip.tds!!, slip.pf!!,
            slip.professionalTax, slip.takeHome, slip.meal)
        val estimate = SalaryTax.calculate(TaxPlan("self",2026), listOf(saved), emptyList())
        assertEquals(1544400.0, estimate.salary, .01)
        assertEquals(1469400.0, estimate.newRegime.taxable,.01)
        assertEquals(1488250.0, estimate.oldRegime.taxable,.01)
        assertEquals(7300.0, estimate.newRegime.credits,.01)
    }

    @Test fun salaryTaxHandlesRebateAndMarginalRelief() {
        fun tax(pay: Double) = SalaryTax.calculate(salary.copy(annualSalary = pay), emptyList(), emptyList())
        assertEquals(0.0, tax(1275000.0).newRegime.tax, .01)
        assertEquals(1040.0, tax(1276000.0).newRegime.tax, .01)
        assertEquals(312000.0, tax(2475000.0).newRegime.tax, .01)
        assertEquals(0.0, tax(550000.0).oldRegime.tax, .01)
        // After ₹50,000 standard deduction, the old slabs give 12,500 + 100,000 + 22,500 before cess.
        assertEquals(140400.0, tax(1125000.0).oldRegime.tax, .01)
    }

    @Test fun taxUsesActualCreditsAndNeverCountsPrincipal() {
        val slips = listOf(SalarySlip("self","2026-04",100000.0,5000.0,5000.0),
            SalarySlip("other","2026-04",200000.0,8000.0,5000.0),SalarySlip("self","2026-03",40000.0,2000.0,0.0))
        val receipts = listOf(IncomeReceipt("x",1,"","2026-04-30","Interest",3000.0,300.0,100000.0))
        val plan = salary.copy(annualSalary = 0.0, extra80C = 150000.0, nps = 60000.0)
        val result = SalaryTax.calculate(plan, slips, receipts)
        assertEquals(1200000.0, result.salary,.001)
        assertEquals(1128000.0, result.newRegime.taxable,.001)
        assertEquals(953000.0, result.oldRegime.taxable,.001)
        assertEquals(-5300.0, result.newRegime.balance,.001)
    }

    @Test fun returnStripsFlowsIncludesCouponsAndDoesNotRankCopiedMonths() {
        val a = AssetMonthlyValueEntity(1, "2026-01", 100000.0, 100000.0)
        val b = a.copy(snapshotId = "2026-02", value = 111000.0, contributions = 12000.0, withdrawals = 2000.0)
        val c = b.copy(snapshotId = "2026-03", notes = "Auto-copied from 2026-02")
        val credit = IncomeReceipt("x",1,"","2026-02-02","Interest",2000.0,200.0,0.0)
        val ledger = ReviewLedger(listOf(bond), listOf(a,b,c), emptyList(), listOf(credit))
        assertEquals(3.0, ledger.month(jan.plusMonths(1)).ranked.single().percent!!, .001)
        assertEquals(1800.0, ledger.month(jan.plusMonths(1)).net,.001)
        assertTrue(ledger.month(jan.plusMonths(2)).ranked.isEmpty())
    }

    @Test fun importUsesFolioAndOwnerAndPreservesZero() {
        val rows = InvestmentStatementParser.parseText("""
            Holdings as on 28/02/2026
            Scheme Name,Folio,ISIN,Invested,Current Value
            ABC,123,IND123,"₹1,20,000.25",0
            ABC,456,IND123,4000,4100
        """.trimIndent())
        assertEquals("2026-02", rows.targetSnapshotId)
        assertEquals(0.0, rows.holdings.first().currentValue, .001)
        val asset = AssetEntity(id = 3, categoryId = "mutual_funds", name = " ABC ", notes = "Folio: 123")
        val plan = planStatement(rows.holdings + rows.holdings[0], listOf(asset), "self")
        assertEquals(1, plan.duplicates)
        assertEquals(1, plan.newCount)
        assertEquals(2, planStatement(rows.holdings, listOf(asset), "mother").newCount)
    }

    @Test(expected = IllegalArgumentException::class)
    fun conflictingIdentifiersCannotOverwriteEachOther() {
        val holding = ParsedInvestmentHolding("ETF", "indian_stocks", identifier = "INE123", currentValue = 10.0)
        planStatement(listOf(holding, holding.copy(currentValue = 11.0)), emptyList(), "self")
    }

    @Test fun missingPurchaseDateDoesNotInventAnnualReturns() {
        val x = XirrEngine.calculateAssetXirr(bond.copy(investmentDate = ""),
            listOf(AssetMonthlyValueEntity(1, "2024-12", 1200.0, 1000.0)),
            listOf(MonthlySnapshotEntity("2024-12", 2024, 12)), 1200.0, "2024-12")
        assertNull(x.xirrPercentage)
        assertNull(XirrEngine.calculateAggregatedXirr(listOf(x), "2024-12-31"))
        assertEquals(200.0, x.absoluteGain, .01)
    }

    @Test fun xirrIncludesDistributionsAndSimultaneousWithdrawals() {
        val asset = bond.copy(investmentDate = "2024-01-01", initialInvestedAmount = 1000.0)
        val value = AssetMonthlyValueEntity(1, "2024-12", 1050.0, 1000.0, contributions = 100.0, withdrawals = 100.0)
        val snapshots = listOf(MonthlySnapshotEntity("2024-12", 2024, 12))
        val receipts = listOf(IncomeReceipt("x",1,"","2024-06-30","Interest",50.0,5.0,0.0))
        val undated = XirrEngine.calculateAssetXirr(asset, listOf(value), snapshots, 1050.0, "2024-12", receipts)
        assertEquals(100.0, undated.absoluteGain, .01)
        assertNull(undated.xirrPercentage)
        val trades = listOf(InvestmentTrade(assetId=1, date="2024-12-02", amount=100.0),
            InvestmentTrade(assetId=1, date="2024-12-27", amount=-100.0))
        val x = XirrEngine.calculateAssetXirr(asset, listOf(value), snapshots, 1050.0, "2024-12", receipts, trades)
        assertEquals(1100.0, x.totalInvested, .01)
        assertEquals(100.0, x.absoluteGain, .01)
        assertEquals(x.xirrPercentage!!, XirrEngine.calculateAggregatedXirr(listOf(x), "2024-12-31")!!,.01)
    }

    @Test fun equityScenarioSharesOneAllowancePerPersonWithoutGuessingDates() {
        val assets = (1L..4L).map { id ->
            AssetEntity(id = id, categoryId = "indian_stocks", name = "Stock $id",
                ownerId = if (id == 3L) "other" else "self",
                investmentDate = if (id == 4L) "" else "2023-01-01")
        }
        val values = assets.map { AssetMonthlyValueEntity(it.id,"2025-12",200000.0,100000.0) }
        val report = com.example.domain.engine.UnifiedFinancialEngine.calculatePerformanceReport(
            emptyList(), assets, values, emptyList(), null)
        assertEquals(300000.0, report.eligibleEquityLtcgGain,.01)
        assertEquals(225000.0, report.harvestableTaxFreeLtcgNow,.01)
        assertEquals(9375.0, report.estimatedTaxLiability,.01)
        assertNull(report.xirrPercent)
    }

    @Test fun firstStatementCanRankByCostButCannotReportMonthlyReturns() {
        val fund = AssetEntity(id = 2, categoryId = "mutual_funds", name = "Index")
        val bank = AssetEntity(id = 3, categoryId = "bank_balance", name = "Bank")
        val categories = listOf(CategoryEntity("bank_balance", "Bank", "CASH", "bank", "#000000"))
        val rows = listOf(AssetMonthlyValueEntity(2, "2026-01", 980.0, 1000.0),
            AssetMonthlyValueEntity(3, "2026-01", 2500.0, 1000.0),
            AssetMonthlyValueEntity(2, "2026-02", 1500.0, 1500.0, contributions = 500.0))
        val ledger = ReviewLedger(listOf(fund, bank), rows, categories, emptyList())
        val first = ledger.month(jan).investments()
        assertTrue(first.monthly.isEmpty())
        assertEquals(-2.0, first.sinceCost.single().percent, .001)
        assertEquals(1, first.missingDates)
        val second = ledger.month(jan.plusMonths(1)).investments()
        assertEquals(20.0, second.monthly.single().change, .01)
        assertEquals(20.0 / 980 * 100, second.monthly.single().percent, .001)
        assertEquals(0.0, second.sinceCost.single().change, .001)
        val carried = ledger.month(jan.plusMonths(2)).investments()
        assertEquals(1, carried.carried)
        assertTrue(carried.sinceCost.isEmpty() && carried.monthly.isEmpty())
    }
}
