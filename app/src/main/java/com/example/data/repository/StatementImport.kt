package com.example.data.repository

import com.example.data.local.entity.*
import com.example.util.*
import java.time.YearMonth
import com.example.domain.finance.statementClose

data class MatchedHolding(val row: ParsedInvestmentHolding, val asset: AssetEntity?)
data class StatementPlan(val rows: List<MatchedHolding>, val duplicates: Int) {
    val newCount = rows.count { it.asset == null }
    val existingCount = rows.size - newCount
}

private fun String.normalized() = trim().lowercase().replace(Regex("""\s+"""), " ")

fun planStatement(rows: List<ParsedInvestmentHolding>, assets: List<AssetEntity>, ownerId: String): StatementPlan {
    require(rows.isNotEmpty()) { "No holdings found." }
    val owned = assets.filter { it.ownerId == ownerId }.groupBy { it.categoryId }
    val unique = linkedMapOf<String, MatchedHolding>()
    val names = mutableMapOf<String, String>()
    for (row in rows) {
        require(row.name.isNotBlank() && row.currentValue.isFinite() && row.currentValue >= 0 &&
            row.investedAmount.isFinite() && row.investedAmount >= 0) { "Check the amounts for ${row.name}." }
        val name = row.name.normalized()
        val id = row.identifier.normalized()
        val fund = row.categoryId == "mutual_funds"
        val label = if (fund) "folio" else "isin"
        fun AssetEntity.identifier() = Regex("""(?i)\b$label:\s*([^•|]+)""").find(notes)?.groupValues?.get(1)?.normalized().orEmpty()
        val candidates = owned[row.categoryId].orEmpty()
        val same = candidates.filter { it.name.normalized() == name }
        val byId = if (id.isBlank()) emptyList() else (if (fund) same else candidates).filter { it.identifier() == id }
        val matches = byId.ifEmpty { same.filter { id.isBlank() || it.identifier().isBlank() } }
        require(matches.size <= 1) { "Multiple matches for ${row.name}. Check the $label or rename the holding." }
        val asset = matches.singleOrNull()
        require(asset == null || asset.status == "ACTIVE") { "${row.name} is inactive. Review it in Holdings." }
        val nameKey = "${row.categoryId}/$name"
        val prior = names.put(nameKey, id)
        require(prior == null || prior == id || prior.isNotBlank() && id.isNotBlank()) { "Missing $label for one of the rows named ${row.name}." }
        val key = asset?.id?.toString() ?: if (!fund && id.isNotBlank()) "${row.categoryId}/$id" else "$nameKey/$id"
        val previous = unique[key]?.row
        require(previous == null || previous.copy(name = name, identifier = id) == row.copy(name = name, identifier = id)
            && previous.identifier.normalized() == id) { "Conflicting rows for ${row.name}. Combine or correct them first." }
        unique[key] = MatchedHolding(row, asset)
    }
    return StatementPlan(unique.values.toList(), rows.size - unique.size)
}

suspend fun PortfolioRepository.previewStatement(
    statement: ParsedInvestmentStatement, month: String, owner: String
): StatementPlan {
    val plan = planStatement(statement.holdings, getAllAssetsList(), owner)
    if (plan.rows.none { it.row.rateOnly }) return plan
    val balances = getValuesBySnapshotList(month).associateBy { it.assetId }
    return plan.copy(rows = plan.rows.map { match ->
        if (!match.row.rateOnly) return@map match
        val saved = requireNotNull(balances[match.asset?.id]) {
            "No matching balance for ${match.row.name} in $month. Check profile, folio and month."
        }
        match.copy(row = match.row.copy(investedAmount = saved.investedAmount, currentValue = saved.value))
    })
}

suspend fun PortfolioRepository.importStatement(
    statement: ParsedInvestmentStatement, month: String, owner: String, update: Boolean
): InvestmentImportResult = transaction {
    val period = YearMonth.parse(month)
    require(period.year in 1900..2100)
    val plan = previewStatement(statement, month, owner)
    val selected = plan.rows.filter { update || it.asset == null }
    require(selected.isNotEmpty()) { "No new holdings to add." }
    val existing = getValuesBySnapshotList(month).associateBy { it.assetId }
    if (getSnapshotById(month) == null) saveSnapshot(MonthlySnapshotEntity(month, period.year, period.monthValue))
    for ((row, asset) in selected) {
        val rate = row.xirrPercent
        val asOf = rate?.let { statementClose(month, statement.statementDate).toString() }
        if (row.rateOnly) {
            val saved = existing.getValue(requireNotNull(asset).id)
            saveAssetValue(saved.copy(statementXirr = requireNotNull(rate), statementAsOf = asOf))
            continue
        }
        val label = if (row.categoryId == "mutual_funds") "Folio" else "ISIN"
        val identifier = row.identifier.takeIf { it.isNotBlank() }?.let { "$label: $it" }.orEmpty()
        val assetId = if (asset == null) {
            saveAsset(AssetEntity(name = row.name.trim(), ownerId = owner, categoryId = row.categoryId,
                notes = listOf(row.amcOrIssuer, identifier).filter(String::isNotBlank).joinToString(" • "),
                initialInvestedAmount = row.investedAmount))
        } else {
            val notes = if (identifier.isNotBlank() && !asset.notes.contains("$label:", true))
                listOf(asset.notes, identifier).filter(String::isNotBlank).joinToString(" • ") else asset.notes
            require(asset.investmentDate.take(7) <= month) { "Statement precedes the purchase date for ${row.name}." }
            portfolioDao.updateAsset(asset.copy(notes = notes))
            asset.id
        }
        val old = existing[assetId] ?: AssetMonthlyValueEntity(assetId, month, 0.0)
        val notes = old.notes.replace(Regex("""Auto-copied from \d{4}-\d{2}|\[Units: [^]]+]"""), "").trim()
        val units = if (row.units > 0) " [Units: ${row.units}]" else ""
        val cost = if (row.costKnown) row.investedAmount else old.investedAmount.takeIf { it > 0 }
            ?: asset?.initialInvestedAmount?.takeIf { it > 0 } ?: row.investedAmount
        saveAssetValue(old.copy(value = row.currentValue, investedAmount = cost, notes = (notes + units).trim(),
            statementXirr = rate ?: old.statementXirr, statementAsOf = asOf ?: old.statementAsOf))
    }
    val updated = selected.size - plan.newCount
    InvestmentImportResult(true, "${plan.newCount} added · $updated updated · ${statement.holdings.size - selected.size} skipped",
        plan.newCount, updated, month, selected.sumOf { it.row.investedAmount }, selected.sumOf { it.row.currentValue })
}
