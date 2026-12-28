package com.example.util

import android.content.Context
import android.util.Base64
import com.example.data.local.AppDatabase
import com.example.data.local.entity.*
import com.example.data.repository.*
import com.example.domain.model.FireSettings
import com.example.ui.theme.Accent
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

// Required lists prevent a truncated or incomplete export being treated as an empty portfolio.
internal data class PortableLedger(
    val snapshots: List<MonthlySnapshotEntity>, val assets: List<AssetEntity>,
    val categories: List<CategoryEntity>, val values: List<AssetMonthlyValueEntity>,
    val trades: List<InvestmentTrade>, val flows: List<RecurringCashFlowEntity>,
    val views: List<PortfolioViewEntity>, val expenses: List<ExpenseEntity>,
    val expenseCategories: List<ExpenseCategoryEntity>, val loans: List<LoanEntity>,
    val policies: List<InsuranceEntity>, val cards: List<CreditCardEntity>,
    val statements: List<CreditCardStatementEntity>, val rewards: List<CashbackRefundEntity>,
    val people: List<Investor>, val receipts: List<IncomeReceipt>, val slips: List<SalarySlip>,
    val plans: List<TaxPlan>, val documents: List<DocumentPart>,
    val profile: UserProfile?, val avatar: String?, val fire: FireSettings?,
    val targets: Map<String, Double>, val sources: List<String>, val accent: String? = null
) {
    companion object {
        private val adapter by lazy {
            Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build().adapter(PortableLedger::class.java)
        }

        private fun digest(data: String) = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(data.toByteArray()), Base64.NO_WRAP)

        suspend fun export(repository: PortfolioRepository, user: UserProfile?, fire: FireSettings?, context: Context?) =
            withContext(Dispatchers.IO) {
                // Never export just the selected member.
                val all = PortfolioRepository(repository.db)
                val dao = all.portfolioDao
                val avatar = user?.profileImagePath?.let { Base64.encodeToString(File(it).readBytes(), Base64.NO_WRAP) }
                val targets = context?.getSharedPreferences("rebalance_targets_prefs", 0)?.all.orEmpty()
                    .mapValues { (it.value as Number).toDouble() }
                val sources = context?.getSharedPreferences("cashback_custom_sources_prefs", 0)
                    ?.getStringSet("saved_sources", emptySet()).orEmpty().toList()
                val ledger = all.transaction {
                    PortableLedger(all.getAllSnapshotsList(), all.getAllAssetsList(), dao.getAllCategoriesList(),
                        all.getAllAssetValuesList(), dao.tradeList(), all.getAllRecurringCashFlowsList(),
                        all.getAllPortfolioViewsList(), all.getAllExpensesList(), all.getAllExpenseCategoriesList(),
                        all.getAllLoansList(), all.getAllInsurancePoliciesList(), all.getAllCreditCardsList().map { it.copy(savedPassword = "") },
                        all.getAllCreditCardStatementsList(), all.getAllCashbackRefundsList(),
                        dao.investors().first(), dao.receipts(), dao.slips().first(), dao.plans().first(),
                        dao.documents().first().flatMap { dao.document(it) },
                        user?.copy(profileImagePath = null), avatar, fire, targets, sources, Accent.current.name)
                }
                val payload = adapter.toJson(ledger)
                JSONObject().put("version", 4).put("backupType", "FULL_MASTER_BACKUP")
                    .put("sha256", digest(payload)).put("payload", payload).toString()
            }

        suspend fun restore(root: JSONObject, repo: PortfolioRepository, profile: UserProfileRepository?,
                            fireRepo: FireSettingsRepository?) = withContext(Dispatchers.IO) {
            require(root.getString("backupType") == "FULL_MASTER_BACKUP" && root.getInt("version") == 4)
            val data = root.getString("payload")
            require(digest(data) == root.getString("sha256")) { "Backup integrity check failed" }
            val ledger = requireNotNull(adapter.fromJson(data))
            ledger.applyTo(repo, profile, fireRepo)
        }
    }

    private suspend fun applyTo(repo: PortfolioRepository, user: UserProfileRepository?, settings: FireSettingsRepository?): ImportResult {
        require(values.distinctBy { it.assetId to it.snapshotId }.size == values.size)
        require(slips.distinctBy { it.ownerId to it.month }.size == slips.size)
        require(plans.distinctBy { it.ownerId to it.year }.size == plans.size)
        require(people.distinctBy { it.id }.size == people.size)
        require(categories.distinctBy { it.id }.size == categories.size)
        require(trades.distinctBy { it.id }.size == trades.size)
        val ids = assets.map { it.id }.toSet()
        val months = snapshots.map { it.id }.toSet()
        require(ids.size == assets.size && months.size == snapshots.size)
        require(snapshots.all { java.time.YearMonth.of(it.year, it.month).toString() == it.id })
        require(values.all { it.assetId in ids && it.snapshotId in months })
        require(trades.all { it.assetId in ids && java.time.LocalDate.parse(it.date).toString() == it.date })
        require(statements.all { row -> cards.any { it.id == row.cardId } })
        documents.groupBy { it.record }.values.forEach { parts ->
            parts.forEachIndexed { i, p -> require(p.part == i && Base64.decode(p.content, Base64.NO_WRAP).isNotEmpty()) }
        }
        val ctx = user?.context
        // Keep a private recovery point even if the user picked the wrong full archive.
        if (ctx != null) {
            val before = export(repo, user.userProfile.value, settings?.fireSettings?.value, ctx)
            val folder = File(ctx.filesDir, AutoBackupManager.FOLDER_NAME)
            check(folder.isDirectory || folder.mkdirs()) { "Cannot save recovery backup" }
            val temporary = File.createTempFile("recovery", ".tmp", folder)
            temporary.writeText(before)
            check(temporary.renameTo(File(folder, "before_restore_${System.currentTimeMillis()}.json"))) {
                "Recovery backup could not be saved. Restore stopped."
            }
        }
        val image = if (ctx != null && avatar != null) {
            val bytes = Base64.decode(avatar, Base64.NO_WRAP)
            File.createTempFile("profile_avatar_", ".jpg", ctx.filesDir).apply { writeBytes(bytes) }
        } else null
        repo.transaction {
            // The table names are fixed locally. Child records are removed before parents.
            val sql = repo.db.openHelper.writableDatabase
            for (table in listOf("documents","investment_trades","credit_card_statements","cashback_refunds",
                "credit_cards","insurance_policies","loans","asset_monthly_values","expenses","expense_categories",
                "recurring_cash_flows","income_receipts","salary_slips","tax_plans","assets","categories",
                "monthly_snapshots","portfolio_views","investors")) sql.execSQL("DELETE FROM " + table)
            val dao = repo.portfolioDao
            people.forEach { dao.saveInvestor(it) }
            repo.insertCategories(categories)
            repo.insertSnapshots(snapshots)
            repo.insertAssets(assets)
            repo.saveAssetValues(values)
            dao.insertTrades(trades)
            repo.insertRecurringCashFlows(flows)
            repo.insertPortfolioViews(views)
            repo.insertExpenseCategories(expenseCategories)
            repo.insertExpenses(expenses)
            repo.insertLoans(loans)
            repo.insertInsurancePolicies(policies)
            repo.insertCreditCards(cards)
            repo.insertCreditCardStatements(statements)
            repo.insertCashbackRefunds(rewards)
            receipts.forEach { dao.saveReceipt(it) }
            slips.forEach { dao.saveSlip(it) }
            plans.forEach { dao.savePlan(it) }
            documents.forEach { dao.insertPart(it) }
        }
        if (ctx != null && profile != null) {
            ctx.getSharedPreferences("user_profile_prefs", 0).edit().putString("profile_image_path", image?.absolutePath).apply()
            user.updateProfile(profile.name, profile.email, profile.tagline, profile.targetNetWorth, profile.colorIndex, profile.dateOfBirth)
            user.reload()
            ctx.getSharedPreferences("rebalance_targets_prefs", 0).edit().clear().apply {
                targets.forEach { (key, value) -> putFloat(key, value.toFloat()) }
            }.apply()
            ctx.getSharedPreferences("cashback_custom_sources_prefs", 0).edit().putStringSet("saved_sources", sources.toSet()).apply()
        }
        if (ctx != null && accent != null) Accent.select(ctx, accent)
        fire?.let { settings?.updateFireSettings(it) }
        return ImportResult(true, "Restored ${snapshots.size} months, ${assets.size} assets and ${documents.distinctBy { it.record }.size} documents.", holdingsCount = assets.size, sipsCount = flows.size)
    }
}

suspend fun AppDatabase.storeDocument(context: Context, uri: android.net.Uri, key: String) = withContext(Dispatchers.IO) {
    storeDocument(key, requireNotNull(context.contentResolver.openInputStream(uri)))
}

suspend fun AppDatabase.storeDocument(key: String, source: java.io.InputStream) = withContext(Dispatchers.IO) {
    val dao = portfolioDao()
    source.use { input ->
        PortfolioRepository(this@storeDocument).transaction {
            dao.removeDocument(key)
            val buffer = ByteArray(96 * 1024)
            var part = 0
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (n > 0) dao.insertPart(DocumentPart(key, part++, Base64.encodeToString(buffer, 0, n, Base64.NO_WRAP)))
            }
            require(part > 0)
        }
    }
}
