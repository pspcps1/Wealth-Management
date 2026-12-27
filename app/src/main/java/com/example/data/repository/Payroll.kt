package com.example.data.repository

import com.example.data.local.entity.*
import com.example.domain.finance.amountDue
import com.example.domain.finance.paise
import java.time.YearMonth

enum class CreditKind(val label: String, val category: String, val flowType: String) {
    SALARY("Take-home salary", "bank_balance", "SALARY"),
    PF("PF credit", "epf", "PPF_EPF_CONTRIBUTION"),
    MEAL("Meal card", "meal_card", "MEAL_COUPON");

    fun accepts(asset: AssetEntity) = asset.status == "ACTIVE" &&
        (asset.categoryId == category || this == SALARY && asset.categoryId in setOf("savings_account", "current_account"))

    fun key(ownerId: String) = "Payroll/$ownerId/$name"
}

data class CreditRule(val kind: CreditKind, val amount: Double, val account: Long?)

/** Replace only these opt-in rules, retaining past entries and unrelated recurring flows. */
suspend fun PortfolioRepository.configureCredits(owner: Investor, rules: List<CreditRule>, today: YearMonth = YearMonth.now()) = transaction {
    val next = today.plusMonths(1)
    val flows = portfolioDao.getAllRecurringCashFlowsList()
    val assets = portfolioDao.getAllAssetsList()
    for ((kind, amount, account) in rules) {
        require(amount >= 0 && amount.isFinite())
        val key = kind.key(owner.id)
        val previous = flows.filter { it.notes == key && it.isActive && it.endMonth == null }
        if (previous.singleOrNull()?.let { it.monthlyAmount == amount && it.assetId == account } == true) continue
        previous.forEach {
            if (it.startMonth >= next.toString()) portfolioDao.deleteRecurringCashFlow(it)
            else portfolioDao.updateRecurringCashFlow(it.copy(endMonth = today.toString()))
        }
        if (amount == 0.0) continue
        val name = "${owner.name} · ${kind.label}"
        val asset = if (account == null) {
            val created = AssetEntity(name = name, categoryId = kind.category, ownerId = owner.id, investmentDate = next.atDay(1).toString())
            created.copy(id = portfolioDao.insertAsset(created))
        } else assets.single { it.id == account && it.ownerId == owner.id && kind.accepts(it) }
        portfolioDao.insertRecurringCashFlow(RecurringCashFlowEntity(ownerId = owner.id,
            name = name, type = kind.flowType, assetId = asset.id, categoryId = asset.categoryId,
            monthlyAmount = amount.paise(), startMonth = next.toString(), dayOfMonth = 1, notes = key
        ))
    }
}

internal fun payrollValue(
    flow: RecurringCashFlowEntity, asset: AssetEntity, month: String,
    current: AssetMonthlyValueEntity?, previous: AssetMonthlyValueEntity?
): AssetMonthlyValueEntity? {
    val kind = CreditKind.values().singleOrNull { flow.notes == it.key(asset.ownerId) } ?: return null
    val amount = flow.amountDue(month)
    if (amount <= 0 || !kind.accepts(asset) || flow.assetId != asset.id) return null
    val marker = "[${flow.notes}/$month]"
    // A manually recorded or imported closing balance takes precedence.
    if (current != null && (!current.notes.startsWith("Auto-copied from ") || marker in current.notes)) return null
    val base = current ?: previous
    val balance = base?.value ?: asset.initialInvestedAmount
    val cost = base?.investedAmount ?: asset.initialInvestedAmount
    return AssetMonthlyValueEntity(asset.id, month, (balance + amount).paise(),
        ((if (kind == CreditKind.PF) cost else balance) + amount).paise(),
        contributions = amount, notes = marker)
}

internal suspend fun PortfolioRepository.postCredits(month: String, previousMonth: String?) {
    val rules = portfolioDao.getAllRecurringCashFlowsList().filter { it.notes.startsWith("Payroll/") && it.amountDue(month) > 0 }
    if (rules.isEmpty()) return
    val assets = portfolioDao.getAllAssetsList().associateBy { it.id }
    val current = portfolioDao.getValuesBySnapshotList(month).associateBy { it.assetId }
    val previous = previousMonth?.let { portfolioDao.getValuesBySnapshotList(it).associateBy { v -> v.assetId } }.orEmpty()
    for (flow in rules) {
        val asset = assets[flow.assetId] ?: continue
        val entry = payrollValue(flow, asset, month, current[asset.id], previous[asset.id]) ?: continue
        portfolioDao.insertAssetValue(entry)
        if (asset.categoryId == "epf") portfolioDao.insertTrades(listOf(
            InvestmentTrade(assetId = asset.id, date = "$month-01", amount = entry.contributions)))
    }
}
