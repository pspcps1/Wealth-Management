package com.example.util

import java.time.YearMonth
import kotlinx.coroutines.flow.first
import com.example.data.local.entity.Investor
import com.example.data.local.entity.AssetEntity
import com.example.data.local.entity.AssetMonthlyValueEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.MonthlySnapshotEntity
import com.example.data.local.entity.RecurringCashFlowEntity
import com.example.data.repository.PortfolioRepository
import org.json.JSONArray
import org.json.JSONObject

data class ImportResult(
    val success: Boolean,
    val message: String,
    val snapshotId: String = "",
    val snapshotLabel: String = "",
    val holdingsCount: Int = 0,
    val sipsCount: Int = 0,
    val totalValue: Double = 0.0
)

data class ImportPreview(
    val snapshotId: String,
    val snapshotLabel: String,
    val totalValue: Double,
    val holdingsCount: Int,
    val sipsCount: Int,
    val sampleHoldings: List<String>,
    val profileCount: Int,
    val profileNames: List<String>,
    val addMissingOnly: Boolean,
    val months: List<String>
)

object SnapshotImporter {
    private fun ownerFor(row: JSONObject, destination: String?): String {
        val owner = row.optString("ownerId", "").takeIf { it.isNotBlank() } ?: destination ?: "self"
        require(destination == null || owner == destination) {
            "This snapshot contains another profile. Switch to Household before importing."
        }
        return owner
    }

    private fun validate(root: JSONObject): String {
        val month = YearMonth.parse(root.getString("snapshotId"))
        require(month.year in 1900..2100) { "Invalid snapshot month" }
        val rows = root.optJSONArray("holdings") ?: JSONArray()
        val flows = root.optJSONArray("recurringSips") ?: JSONArray()
        require(rows.length() + flows.length() > 0) { "Empty snapshot" }
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            require(row.getString("name").isNotBlank() && row.getString("categoryId").isNotBlank())
            val value = row.getDouble("currentValue")
            val cost = row.optDouble("investedAmount", value)
            for (key in listOf("contributions", "withdrawals", "investedAmount")) {
                if (row.has(key)) require(row.getDouble(key).let { it.isFinite() && it >= 0 })
            }
            require(value >= 0 && cost >= 0 && value.isFinite() && cost.isFinite()) { "Invalid holding amount" }
        }
        for (i in 0 until flows.length()) {
            val row = flows.getJSONObject(i)
            val amount = row.getDouble("monthlyAmount")
            require(row.getString("name").isNotBlank() && amount >= 0 && amount.isFinite())
        }
        return month.toString()
    }

    /** Latest month defines live holdings and schedules. Older statements supply balances only. */
    private fun statements(file: JSONObject): List<JSONObject> {
        if (!file.has("portfolioMonths")) return listOf(file.also { validate(it) })
        val months = file.getJSONArray("portfolioMonths")
        require(months.length() in 1..1200) { "Check the number of statements." }
        val rows = (0 until months.length()).map { months.getJSONObject(it) }
            .sortedBy { it.getString("snapshotId") }
        require(rows.map { it.getString("snapshotId") }.distinct().size == rows.size) { "Repeated month." }
        rows.forEachIndexed { index, row ->
            validate(row)
            require(row.getJSONArray("holdings").length() > 0)
            require(index == rows.lastIndex || !row.has("recurringSips")) { "Put schedules on the latest statement." }
            row.put("addMissingOnly", true)
        }
        return rows
    }

    private fun profileNames(file: JSONObject): Map<String, String> {
        if (!file.has("profiles")) return emptyMap()
        val rows = file.getJSONArray("profiles")
        val names = mutableMapOf<String, String>()
        for (i in 0 until rows.length()) {
            val profile = rows.getJSONObject(i)
            val id = profile.getString("id")
            val name = profile.getString("name").trim()
            require(id.isNotBlank() && name.isNotEmpty() && name.length <= 100 &&
                names.put(id, name) == null) { "Invalid or repeated profile." }
        }
        return names
    }

    /** Keep device IDs. A unique matching name can reconnect an export after reinstallation. */
    private suspend fun resolveProfiles(
        repository: PortfolioRepository, names: Map<String, String>, destination: String?
    ): Map<String, String> {
        if (names.isEmpty()) return emptyMap()
        val people = repository.portfolioDao.investors().first()
        val resolved = names.mapValues { (id, name) ->
            val existing = people.singleOrNull { it.id == id }
            val matches = people.filter { it.name.trim().equals(name, ignoreCase = true) }
            require(matches.size <= 1 && (existing == null || matches.isEmpty() || matches.single().id == id)) {
                "Conflicting profiles for $name. Check the household names."
            }
            val target = existing?.id ?: matches.singleOrNull()?.id ?: id
            require(destination == null || destination == target) { "Switch to Household to import multiple profiles." }
            if (existing != null && (existing == Investor() || existing.name.matches(Regex("Imported profile [0-9]+")))) {
                repository.portfolioDao.saveInvestor(existing.copy(name = name))
            }
            target
        }
        require(resolved.values.toSet().size == resolved.size) { "Two profiles would be combined." }
        return resolved
    }

    private fun assetsInFile(root: JSONObject): Double {
        val rows = root.optJSONArray("holdings") ?: return 0.0
        return (0 until rows.length()).sumOf { index ->
            val row = rows.getJSONObject(index)
            val value = row.getDouble("currentValue")
            if (row.getString("categoryId") == "money_lent" && row.optString("status", "ACTIVE") == "ACTIVE")
                row.optDouble("investedAmount", value) else value
        }
    }

    fun parsePreview(jsonString: String): ImportPreview? {
        return try {
            val file = JSONObject(jsonString.trim())
            val statements = statements(file)
            val root = statements.last()
            val snapshotId = root.getString("snapshotId")
            val snapshotLabel = root.optString("snapshotLabel", snapshotId)
            val totalValue = assetsInFile(root)

            val holdingsArray = root.optJSONArray("holdings") ?: JSONArray()
            val sipsArray = root.optJSONArray("recurringSips") ?: JSONArray()

            val samples = mutableListOf<String>()
            for (i in 0 until minOf(5, holdingsArray.length())) {
                val h = holdingsArray.getJSONObject(i)
                val name = h.optString("name", "Holding")
                val curVal = h.optDouble("currentValue", 0.0)
                samples.add("$name (${com.example.ui.components.CurrencyFormatter.formatInr(curVal)})")
            }

            ImportPreview(
                snapshotId = snapshotId,
                snapshotLabel = snapshotLabel,
                totalValue = totalValue,
                holdingsCount = statements.sumOf { it.optJSONArray("holdings")?.length() ?: 0 },
                sipsCount = sipsArray.length(),
                sampleHoldings = samples,
                profileNames = profileNames(file).values.toList(),
                profileCount = (statements.mapNotNull { it.optJSONArray("holdings") } + sipsArray).flatMap { array ->
                    (0 until array.length()).map { ownerFor(array.getJSONObject(it), null) }
                }.distinct().size,
                addMissingOnly = root.optBoolean("addMissingOnly"),
                months = statements.map { it.getString("snapshotId") }
            )
        } catch (e: Exception) {
            null
        }
    }

    suspend fun importSnapshotJson(
        repository: PortfolioRepository,
        jsonString: String,
        destination: String? = null
    ): ImportResult {
        return try {
            val file = JSONObject(jsonString.trim())
            val months = statements(file)
            val names = profileNames(file)
            if (names.isNotEmpty()) {
                val referenced = months.flatMap { statement ->
                    listOfNotNull(statement.optJSONArray("holdings"), statement.optJSONArray("recurringSips")).flatMap { array ->
                        (0 until array.length()).map { ownerFor(array.getJSONObject(it), destination = null) }
                    }
                }.toSet()
                require(referenced == names.keys) { "Check profiles against holding and schedule owners." }
            }
            repository.transaction {
                com.example.data.local.DatabaseInitializer.ensureDefaultCategoriesExist(repository.db)
                val profiles = resolveProfiles(repository, names, destination)
                val results = months.asReversed().map { root ->
                    importMonth(repository, root, destination, file.has("portfolioMonths"), names, profiles)
                }
                val latest = results.first()
                val count = results.sumOf { it.holdingsCount }
                val period = if (months.size == 1) latest.snapshotId else "${results.last().snapshotId} – ${latest.snapshotId}"
                latest.copy(holdingsCount = count,
                    message = "Imported $count balances and ${latest.sipsCount} recurring items for $period.")
            }
        } catch (e: Exception) {
            ImportResult(
                success = false,
                message = "Failed to parse and import JSON: ${e.localizedMessage ?: "Invalid JSON format"}"
            )
        }
    }

    private suspend fun importMonth(
        repository: PortfolioRepository, root: JSONObject, destination: String?, history: Boolean,
        suppliedNames: Map<String, String>, profiles: Map<String, String>
    ): ImportResult {
        val snapshotId = root.getString("snapshotId")
        val snapshotLabel = root.optString("snapshotLabel", snapshotId)
        val totalPortfolioValue = assetsInFile(root)

        // Parse year and month
        val period = YearMonth.parse(snapshotId)

        // 1. Ensure snapshot entity exists
        val existingSnap = repository.getSnapshotById(snapshotId)
        if (existingSnap == null) {
            repository.saveSnapshot(
                MonthlySnapshotEntity(
                    id = snapshotId,
                    year = period.year,
                    month = period.monthValue,
                    notes = "Imported from JSON on ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date())}",
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

        // Ensure standard categories exist
        val addOnly = root.optBoolean("addMissingOnly")
        val existingCategories = repository.getAllCategoriesList().associateBy { it.id }.toMutableMap()

        // 2. Process Holdings
        val holdingsArray = root.optJSONArray("holdings") ?: JSONArray()
        val existingAssets = repository.getAllAssetsList().toMutableList()
        val people = repository.portfolioDao.investors().first()
        val owners = people.map { it.id }.toMutableSet()
        val names = people.map { it.name }.toMutableSet()
        var nextProfile = 1
        suspend fun importOwner(row: JSONObject): String {
            val original = ownerFor(row, if (profiles.isEmpty()) destination else null)
            val id = profiles[original] ?: original
            if (id !in owners) {
                require(destination == null && id.length == 36 &&
                    runCatching { java.util.UUID.fromString(id).toString() == id }.getOrDefault(false)) {
                    "Unknown profile. Import a household snapshot or restore the full backup."
                }
                while ("Imported profile $nextProfile" in names) nextProfile++
                val label = suppliedNames[original] ?: "Imported profile ${nextProfile++}"
                require(names.none { it.equals(label, true) }) { "Repeated profile name." }
                repository.portfolioDao.saveInvestor(Investor(id, label))
                names.add(label)
                owners.add(id)
            }
            return id
        }
        val sourceIds = mutableMapOf<Pair<String, Long>, Long>()
        val previous = repository.getValuesBySnapshotList(snapshotId).associateBy { it.assetId }
        val seen = mutableSetOf<Long>()
        val valuesToSave = mutableListOf<AssetMonthlyValueEntity>()
        var importedHoldingsCount = 0

        for (i in 0 until holdingsArray.length()) {
            val h = holdingsArray.getJSONObject(i)
            val rawCatId = h.optString("categoryId", "other").trim().lowercase()
            val name = h.optString("name", "").trim()
            if (name.isEmpty()) continue

            val investedAmount = h.optDouble("investedAmount", h.getDouble("currentValue"))
            val currentValue = h.optDouble("currentValue", investedAmount)
            val status = h.optString("status", "ACTIVE")
            val investmentDate = h.optString("investmentDate", "")

            // Map or create category if not exists
            val categoryId = if (existingCategories.containsKey(rawCatId)) {
                rawCatId
            } else {
                // Create dynamic category
                val newCat = CategoryEntity(
                    id = rawCatId,
                    name = rawCatId.replace("_", " ").replaceFirstChar { it.uppercase() },
                    colorHex = "#3B82F6",
                    iconName = "account_balance_wallet",
                    groupType = "INVESTMENT",
                    orderIndex = existingCategories.size + 1
                )
                repository.saveCategory(newCat)
                existingCategories[rawCatId] = newCat
                rawCatId
            }

            val owner = importOwner(h)
            val candidates = existingAssets.filter {
                it.ownerId == owner && it.categoryId == categoryId && it.name.trim().equals(name, true)
            }
            val match = candidates.find { it.id == h.optLong("assetId", -1L) } ?: candidates.singleOrNull()
            require(match != null || candidates.isEmpty()) { "Multiple holdings named $name. Check their IDs." }
            val id = if (match == null) {
                val asset = AssetEntity(ownerId = owner, name = name, categoryId = categoryId, status = status,
                    initialInvestedAmount = investedAmount, investmentDate = investmentDate)
                val newId = repository.saveAsset(asset)
                existingAssets.add(asset.copy(id = newId))
                newId
            } else match.id
            require(seen.add(id)) { "Repeated holding $name. No changes applied." }
            if (h.optLong("assetId", 0L) > 0L) {
                val key = owner to h.getLong("assetId")
                require(sourceIds.put(key, id) == null) { "Repeated asset ID in snapshot." }
            }
            if (addOnly && id in previous) continue
            val current = previous[id] ?: AssetMonthlyValueEntity(id, snapshotId, 0.0, match?.initialInvestedAmount ?: investedAmount)
            val supplied = if (categoryId == "mutual_funds" && !h.isNull("xirrPercent")) {
                h.getString("xirrPercent").trim().removeSuffix("%").toDouble().also {
                    require(it.isFinite() && it >= -100) { "Check XIRR for $name." }
                }
            } else null
            valuesToSave += current.copy(value = currentValue,
                statementXirr = supplied ?: current.statementXirr,
                statementAsOf = if (supplied == null) current.statementAsOf else
                    com.example.domain.finance.statementClose(snapshotId, h.optString("statementAsOf")).toString(),
                investedAmount = h.optDouble("investedAmount", current.investedAmount),
                contributions = h.optDouble("contributions", current.contributions),
                withdrawals = h.optDouble("withdrawals", current.withdrawals),
                notes = current.notes.replace(Regex("""Auto-copied from \d{4}-\d{2}"""), "").trim())
            importedHoldingsCount++
        }

        if (history) {
            // Don't layer a regrouped statement over the same accounts under older names.
            val includedOwners = existingAssets.filter { it.id in seen }.map { it.ownerId }.toSet()
            require(existingAssets.none { it.ownerId in includedOwners && it.id !in seen &&
                (previous[it.id]?.value ?: 0.0) > 0 }) {
                "Existing $snapshotId holdings have different names. No changes applied. Check for overlapping accounts."
            }
        }
        if (valuesToSave.isNotEmpty()) {
            repository.saveAssetValues(valuesToSave)
        }

        // 3. Process Recurring Cash Flows (SIPs, Salary, Meal Coupon)
        val sipsArray = root.optJSONArray("recurringSips") ?: JSONArray()
        val existingFlows = repository.getAllRecurringCashFlowsList()
        val seenFlows = mutableSetOf<Triple<String, String, String>>()
        var importedSipsCount = 0

        for (i in 0 until sipsArray.length()) {
            val s = sipsArray.getJSONObject(i)
            val sipName = s.optString("name", "").trim()
            if (sipName.isEmpty()) continue

            val type = s.optString("type", "SIP")
            val monthlyAmount = s.optDouble("monthlyAmount", 0.0)
            val startMonth = s.optString("startMonth", snapshotId)
            val endMonth = if (s.has("endMonth") && !s.isNull("endMonth")) s.optString("endMonth") else null
            val isActive = s.optBoolean("isActive", true)

            val owner = importOwner(s)
            require(seenFlows.add(Triple(owner, type, sipName.lowercase()))) { "Repeated recurring item $sipName" }
            val matches = existingFlows.filter { it.ownerId == owner && it.type == type && it.name.trim().equals(sipName, true) }
            require(matches.size <= 1) { "Multiple recurring items named $sipName" }
            if (addOnly && matches.isNotEmpty()) continue
            val old = matches.singleOrNull() ?: RecurringCashFlowEntity(ownerId = owner, name = sipName, type = type, startMonth = startMonth)
            if (old.notes.startsWith("Payroll/")) continue
            val linked = if (s.isNull("assetId")) old.assetId else
                requireNotNull(sourceIds[owner to s.getLong("assetId")]) { "Missing holding for $sipName." }
            val interval = s.optString("frequency", old.frequency)
            val amount = s.optDouble("installmentAmount", old.installmentAmount)
            require(amount.isFinite() && amount >= 0) { "Invalid instalment for $sipName." }
            repository.saveRecurringCashFlow(old.copy(monthlyAmount = monthlyAmount,
                categoryId = s.optString("categoryId", old.categoryId), assetId = linked,
                frequency = interval, installmentAmount = amount,
                startMonth = startMonth, endMonth = endMonth, isActive = isActive))
            importedSipsCount++
        }

        return ImportResult(true, "", snapshotId, snapshotLabel, importedHoldingsCount,
            importedSipsCount, totalPortfolioValue)
    }
}
