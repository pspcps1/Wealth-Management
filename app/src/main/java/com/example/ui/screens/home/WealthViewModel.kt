package com.example.ui.screens.home

import android.app.Application
import com.example.util.storeDocument
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.entity.*
import com.example.data.repository.*
import com.example.domain.finance.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.YearMonth

data class Household(
    val people: List<Investor> = listOf(Investor()),
    val slips: List<SalarySlip> = emptyList(),
    val plans: List<TaxPlan> = emptyList(),
    val rules: List<RecurringCashFlowEntity> = emptyList(),
    val debts: Double = 0.0
)

data class ReviewState(
    val ledger: ReviewLedger,
    val period: YearMonth,
    val history: List<MonthlyReview>,
    val schedule: List<Payout>,
    val ownerId: String? = null
) {
    val current = history.last()
    val investments = current.investments()
    val due = schedule.filter { YearMonth.from(it.date) == period }
    val incompleteTerms = current.rows.filter { row ->
        val a = row.asset
        a.status == "ACTIVE" && a.maturityDate.let { it.isBlank() || it.take(7) >= period.toString() } &&
            when (YieldTerms.forCategory(a.categoryId)) {
                YieldTerms.BOND, YieldTerms.FD -> a.investmentDate.isBlank() ||
                    (a.interestRate <= 0 && a.payoutFrequency == "NONE") ||
                    (frequencyMonths(a.payoutFrequency) == 0 && a.maturityDate.isBlank() && a.tenureMonths <= 0)
                YieldTerms.RD -> a.investmentDate.isBlank() || a.installmentAmount <= 0 || a.maturityDate.isBlank()
                else -> false
            }
    }
    fun cashFlow(family: Household) = reviewCashFlow(period, ownerId, ledger.assets, family.rules, family.slips)
}

class WealthViewModel @JvmOverloads constructor(application: Application,
    private val db: AppDatabase = AppDatabase.getInstance(application)
) : AndroidViewModel(application) {
    private val repo = PortfolioRepository(db)
    private val dao = db.portfolioDao()
    val owner = MutableStateFlow<String?>(null)
    val reviewTab = MutableStateFlow(0)
    val month = MutableStateFlow(YearMonth.now())
    private val debt = combine(db.loanDao().getAllLoans(), db.creditCardDao().getAllCards(), owner) { loans, cards, selected ->
        loans.filter { it.isActive && (selected == null || it.ownerId == selected) }.sumOf { it.currentOutstanding.coerceAtLeast(0.0) } +
            cards.filter { it.isActive && (selected == null || it.ownerId == selected) }.sumOf { it.totalDue.coerceAtLeast(0.0) }
    }
    val family = combine(dao.investors(), dao.slips(), dao.plans(), dao.getAllRecurringCashFlows(), debt) { people, slips, plans, rules, due ->
        Household(people.ifEmpty { listOf(Investor()) }, slips, plans, rules, due)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Household())

    val review = combine(dao.getAllAssets(), dao.getAllValues(), dao.getAllCategories(), dao.observeReceipts(), owner) {
            assets, values, categories, receipts, filter ->
        filter to ReviewLedger(assets.filter { filter == null || it.ownerId == filter }, values, categories, receipts)
    }.combine(month) { (ownerId, ledger), period ->
        val history = (5L downTo 0L).map { ledger.month(period.minusMonths(it)) }
        val schedule = ledger.assets.filter { it.status == "ACTIVE" }
            .flatMap { IncomeSchedule.payouts(it, period, period.plusMonths(11)) }.sortedBy { it.date }
        ReviewState(ledger, period, history, schedule, ownerId)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun resume() = viewModelScope.launch { repo.ensureDefaults() }
    fun save(person: Investor) = viewModelScope.launch {
        dao.saveInvestor(person)
        owner.value = person.id
    }
    fun assign(asset: AssetEntity, person: Investor) = viewModelScope.launch {
        dao.assign(asset.id, person.id)
    }
    fun save(slip: SalarySlip, uri: android.net.Uri? = null) = viewModelScope.launch {
        dao.saveSlip(slip)
        if (uri != null) try {
            db.storeDocument(getApplication(), uri, "Payslip/${slip.ownerId}/${slip.month}")
        } catch (e: java.lang.Exception) {
            android.widget.Toast.makeText(getApplication(), "Figures saved. Could not attach PDF.", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    fun delete(slip: SalarySlip) = viewModelScope.launch { dao.deleteSlip(slip); dao.removeDocument("Payslip/${slip.ownerId}/${slip.month}") }
    fun save(plan: TaxPlan) = viewModelScope.launch { dao.savePlan(plan) }
    fun save(receipt: IncomeReceipt) = viewModelScope.launch { dao.saveReceipt(receipt) }
    fun delete(receipt: IncomeReceipt) = viewModelScope.launch { dao.deleteReceipt(receipt) }
    fun configure(person: Investor, rules: List<CreditRule>) = viewModelScope.launch { repo.configureCredits(person, rules) }
}
