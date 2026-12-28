package com.example

import com.example.data.local.entity.*
import com.example.domain.finance.*
import com.example.domain.model.FireSettings
import com.example.domain.model.FireCalculator
import org.junit.Assert.*
import org.junit.Test
import java.time.YearMonth
import kotlin.math.pow

class ConnectedFinanceTest {
    private val start = YearMonth.of(2024, 12)
    private val category = CategoryEntity("mutual_funds", "MF", "INVESTMENT", "", "")
    private val asset = AssetEntity(1, category.id, "Fund", investmentDate = "2023-12-31", initialInvestedAmount = 10000.0)
    private fun rule(kind: String, amount: Double) = RecurringCashFlowEntity(name = kind, type = kind,
        monthlyAmount = amount, startMonth = "2024-01")

    @Test fun salaryMealAndSipsAreNotProfit() {
        val pf = category.copy(id = "epf", groupType = "RETIREMENT")
        val cash = category.copy(id = "bank_balance", groupType = "CASH")
        val meal = category.copy(id = "meal_card", groupType = "BENEFIT")
        val assets = listOf(category,pf,cash,meal).mapIndexed { i,c -> asset.copy(id = i+1L, categoryId = c.id) }
        val previous = assets.map { AssetMonthlyValueEntity(it.id, "2024-11", 10000.0, 10000.0) }
        val rows = previous.mapIndexed { i,r ->
            val inflow = listOf(2000.0,3000.0,80000.0,1500.0)[i]
            r.copy(snapshotId = "2024-12", contributions = inflow,
                value = r.value + inflow + (if (i == 0) 120 else 0), investedAmount = r.investedAmount + inflow)
        }
        val cats = listOf(category,pf,cash,meal)
        val review = ReviewLedger(assets, previous + rows, cats, emptyList()).month(start)
        assertEquals(120.0, review.gain,.001)
        val flows = listOf(rule("SALARY", 80000.0), rule("MEAL_COUPON",1500.0),
            rule("SIP",2000.0),rule("PPF_EPF_CONTRIBUTION",3000.0).copy(categoryId="epf"),
            rule("FIXED_EXPENSE",15000.0))
        val plan = planning(start,assets,cats,rows,flows,
            listOf(SalarySlip("self","2024-12",90000.0,7000.0,3000.0,takeHome=80000.0)),
            0.0, 95000.0,10000.0, FireSettings(monthlyInvestment = 100000.0))
        assertEquals(80000.0,plan.income,.01)
        assertEquals(5000.0,plan.next,.01)
        assertEquals(15000.0,plan.expenses,.01)
        assertEquals(15120.0,plan.corpus,.01)
        assertEquals(120000.0,plan.project(2,0.0).last().deposits,.01)
        assertEquals(15000 * 12 / .035,plan.fire().targetFireCorpus,.01)
    }

    @Test fun horizonsUseEffectiveReturnsAndMonthEndContributions() {
        val bucket = InvestmentBucket("mutual_funds","MF",100000.0,80000.0,listOf(rule("SIP",1500.0)))
        val plan = Planning(start,listOf(bucket),0.0,1000.0,100000.0,0.0,FireSettings())
        for (years in listOf(2,5,10)) {
            val end = plan.project(years,8.0,500.0).last()
            assertEquals(100000.0 * 1.08.pow(years), end.existing, .01)
            assertEquals(2000 * (1.08.pow(years)-1)/(1.08.pow(1.0/12)-1),end.future,.01)
            assertEquals(years*24000.0,end.deposits,.01)
        }
        assertEquals(100000.0,plan.project(2,8.0, overrides = mapOf(bucket.id to 0.0)).last().existing,.01)
        val limited = bucket.copy(rules = listOf(rule("SIP",1500.0).copy(startMonth="2025-02",
            endMonth="2025-05",frequency="QUARTERLY", installmentAmount=4500.0)))
        val short = plan.copy(buckets=listOf(limited))
        assertEquals(9000.0,short.project(5,0.0).last().deposits,.01)
        assertEquals(109000.0,short.fire(FireSettings(expectedReturnRate=0.0,annualStepUpRate=0.0)).projectedCorpus5Yrs,.01)
    }

    @Test fun fireUsesInflatedTargetAndActualCalendar() {
        val settings = FireSettings(expectedReturnRate=0.0, inflationRate=0.0, monthlyExpenses=1000.0,
            swrRate=4.0, monthlyInvestment=10000.0, annualStepUpRate=0.0)
        val base = FireCalculator.calculateForecast(settings,290000.0,start)
        assertEquals(2025,base.projectedFireYear)
        assertEquals(1.0/12,base.yearsToFire,.001)
        assertTrue(FireCalculator.calculateForecast(settings.copy(inflationRate=10.0),290000.0,start).yearsToFire > base.yearsToFire)
        assertFalse(FireCalculator.calculateForecast(settings.copy(monthlyInvestment=0.0),0.0,start).reachable)
    }

    @Test fun categoryLinksTwelveReturnsWithoutCountingDeposits() {
        var balance = 10000.0
        val series = (0L..12L).associate { i ->
            val month = start.minusMonths(12-i).toString()
            if (i > 0) balance = balance*1.01 + 1000
            month to listOf(AssetMonthlyValueEntity(1,month,balance,10000.0+1000*i,1000.0))
        }
        val row = categoryPerformance(start,listOf(category),listOf(asset),series,emptyList()).single()
        assertEquals(1.0,row.monthly!!,.001)
        assertEquals((1.01.pow(12)-1)*100,row.annual!!,.001)
        assertEquals(row.value,row.holdings.single().value,.01)
        assertNull(categoryPerformance(start,listOf(category),listOf(asset),series - "2024-05",emptyList()).single().annual)
    }

    @Test fun entryXirrUsesTheEditedCloseAndRejectsAnUndatedSip() {
        val fund = asset.copy(investmentDate = "2022-12-31")
        val row = AssetMonthlyValueEntity(1, "2023-12", 11000.0, 10000.0)
        val history = com.example.ui.screens.monthlyupdate.EntryHistory()
        assertEquals(10.0, history.preview(fund, row).xirrPercentage!!, .01)
        assertEquals(-5.0, history.preview(fund, row.copy(value = 9500.0)).xirrPercentage!!, .01)
        val sip = row.copy(investedAmount = 11000.0, contributions = 1000.0)
        assertNull(history.preview(fund, sip).xirrPercentage)
        assertNull(history.preview(fund, row.copy(contributions = 500.0, withdrawals = 500.0)).xirrPercentage)
        val dated = history.copy(trades = listOf(InvestmentTrade(assetId=1, date="2023-12-05", amount=1000.0)))
        val result = dated.preview(fund, sip)
        assertEquals(0.0, result.xirrPercentage!!, .01)
        assertEquals(11000.0, result.totalInvested, .01)
    }

    @Test fun datedTransactionsMatchIndependentXirrAndUndatedCashIsFlagged() {
        val trades = listOf(InvestmentTrade(assetId=1,date="2024-04-02",amount=4000.0),
            InvestmentTrade(assetId=1,date="2024-04-28",amount=1000.0),
            InvestmentTrade(assetId=1,date="2024-10-20",amount=-2500.0))
        val rows = listOf(AssetMonthlyValueEntity(1,"2024-04",15400.0,15000.0,5000.0),
            AssetMonthlyValueEntity(1,"2024-10",13200.0,12700.0,withdrawals=2500.0))
        val end = 10000*1.10.pow(366.0/365) + 4000*1.10.pow(273.0/365) +
            1000*1.10.pow(247.0/365) - 2500*1.10.pow(72.0/365)
        val result = XirrEngine.calculateAssetXirr(asset,rows,emptyList(),end,"2024-12",trades=trades)
        assertEquals(10.0,result.xirrPercentage!!,.01)
        assertEquals(10.0,XirrEngine.calculateAggregatedXirr(listOf(result,result),"2024-12-31")!!,.01)
        assertNull(XirrEngine.calculateAssetXirr(asset,rows,emptyList(),end,"2024-12").xirrPercentage)
    }

    @Test fun equivalentDateUsesActual365ForPositiveAndNegativeReturns() {
        val close = java.time.LocalDate.parse("2025-03-31")
        assertEquals(close.minusDays(730), equivalentPurchaseDate(10000.0,12100.0,10.0,close))
        assertEquals(close.minusDays(365), equivalentPurchaseDate(10000.0,9000.0,-10.0,close))
        assertNull(equivalentPurchaseDate(10000.0,9000.0,10.0,close))
        assertNull(equivalentPurchaseDate(10000.0,10000.0,0.0,close))
        assertNull(equivalentPurchaseDate(0.0,10000.0,10.0,close))
        assertEquals(close,statementClose("2025-03",null,close.plusDays(1)))
        assertEquals(close.minusDays(10),statementClose("2025-03","2025-03-21",close))
    }

    @Test fun reportFilterRequiresRecordedInvestmentsForOwnerAndMonth() {
        val assets = listOf(asset,asset.copy(id=2, categoryId="bonds"),asset.copy(id=3,categoryId="epf"))
        val rows = listOf(AssetMonthlyValueEntity(1,"2025-02",1.0),
            AssetMonthlyValueEntity(2,"2025-01",0.0), AssetMonthlyValueEntity(3,"2025-01",100.0),
            AssetMonthlyValueEntity(4,"2025-01",500.0))
        val map = com.example.ui.screens.reports.fundedCategories(assets,rows)
        val state = com.example.ui.screens.reports.ReportsUiState(periodBId="2025-01", firstInvestment=map,
            categories=listOf(category,category.copy(id="bonds"),category.copy(id="epf",groupType="RETIREMENT")))
        assertNull(state.activeFilter)
        assertEquals(listOf("epf"),state.investmentOptions.map { it.id })
        assertEquals(2,state.copy(periodBId="2025-02").investmentOptions.size)
    }

    @Test fun decliningMarketShowsBothPathsEveryYear() {
        val b = InvestmentBucket("mutual_funds","MF",100000.0,80000.0,listOf(rule("SIP",1000.0).copy(endMonth="2025-12")))
        val plan = Planning(start,listOf(b),0.0,0.0,100000.0,0.0,FireSettings())
        for (p in plan.project(10,-10.0).drop(1)) {
            assertEquals(100000 * 0.9.pow(p.year),p.existing,.01)
            assertEquals(12000.0,p.deposits,.01)
            assertEquals(p.existing + 1000 * (1 - .9) / (1 - .9.pow(1.0/12)) * .9.pow(p.year - 1),p.value,.01)
        }
    }

    @Test fun productSpecificTermsAndRecurringMaturity() {
        listOf("mutual_funds","indian_stocks","epf","crypto","bank_balance","meal_card","real_estate").forEach {
            assertEquals(YieldTerms.NONE, YieldTerms.forCategory(it))
        }
        val rd = asset.copy(categoryId="recurring_deposits",investmentDate="2024-01-01",maturityDate="2025-01-01",
            installmentAmount=1000.0,interestRate=12.0,compoundingFrequency="SIMPLE",tdsPercent=10.0)
        val payout = IncomeSchedule.payouts(rd, YearMonth.of(2025,1)).single()
        assertEquals(12000.0,payout.principal,.01)
        assertEquals(780.0,payout.gross,.01)
        assertEquals(702.0,payout.net,.01)
        assertTrue(IncomeSchedule.payouts(rd.copy(categoryId="mutual_funds"),YearMonth.of(2025,1)).isEmpty())
    }

}
