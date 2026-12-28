package com.example.data.repository

import com.example.data.local.entity.*
import com.example.domain.finance.paise
import java.time.LocalDate

/** A breakdown replaces the month's totals. It is never added to statement contributions again. */
suspend fun PortfolioRepository.recordTrades(row: AssetMonthlyValueEntity, entries: List<InvestmentTrade>) = transaction {
    val asset = getAllAssetsList().single { it.id == row.assetId }
    require(row.value.isFinite() && row.value >= 0 && row.investedAmount.isFinite() && row.investedAmount >= 0)
    require(portfolioDao.getSnapshotById(row.snapshotId) != null)
    require(entries.all {
        it.assetId == asset.id && it.date.take(7) == row.snapshotId && it.date >= asset.investmentDate &&
            LocalDate.parse(it.date) <= LocalDate.now() && it.amount.isFinite() && it.amount.paise() != 0.0
    })
    val existing = portfolioDao.getValuesBySnapshotList(row.snapshotId).singleOrNull { it.assetId == row.assetId }
    val clean = entries.map { it.copy(id = 0, amount = it.amount.paise()) }
    portfolioDao.removeTrades(row.assetId, row.snapshotId)
    portfolioDao.insertTrades(clean)
    val notes = existing?.notes.orEmpty().removePrefix("Auto-copied from ")
    saveAssetValue(row.copy(notes = notes, statementXirr = existing?.statementXirr, statementAsOf = existing?.statementAsOf,
        contributions = clean.sumOf { it.amount.coerceAtLeast(0.0) }.paise(),
        withdrawals = clean.sumOf { (-it.amount).coerceAtLeast(0.0) }.paise()))
}
