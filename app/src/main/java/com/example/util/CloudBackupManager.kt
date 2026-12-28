package com.example.util

import com.example.data.local.entity.*
import com.example.data.repository.PortfolioRepository
import com.example.data.repository.UserProfile
import com.example.data.repository.UserProfileRepository
import com.example.data.repository.FireSettingsRepository
import com.example.domain.model.FireSettings
import kotlinx.coroutines.flow.first
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CloudBackupManager {
    private val moshi by lazy { Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build() }

    private inline fun <reified T> JSONObject.decode(key: String): List<T> {
        val rows = optJSONArray(key) ?: return emptyList()
        val adapter = moshi.adapter(T::class.java)
        return List(rows.length()) { requireNotNull(adapter.fromJson(rows.getJSONObject(it).toString())) }
    }


    suspend fun createFullBackupJson(
        repository: PortfolioRepository,
        userProfile: UserProfile? = null,
        fireSettings: FireSettings? = null,
        context: android.content.Context? = null
    ): String = PortableLedger.export(repository, userProfile, fireSettings, context)

    suspend fun restoreFullBackupJson(
        repository: PortfolioRepository,
        jsonString: String,
        profileRepository: UserProfileRepository? = null,
        fireSettingsRepository: FireSettingsRepository? = null
    ): ImportResult {
        val trimmed = jsonString.trim()
        if (trimmed.isEmpty()) {
            return ImportResult(success = false, message = "Backup content is empty")
        }

        return try {
            val root = JSONObject(trimmed)
            if (root.optInt("version") >= 4 || root.has("payload"))
                return PortableLedger.restore(root, repository, profileRepository, fireSettingsRepository)
            if (root.has("portfolioMonths")) return SnapshotImporter.importSnapshotJson(repository, trimmed)
            require(root.has("snapshots") || root.has("snapshotId") || root.has("holdings")) { "Unknown backup format" }

            // Check if this is a Single-Month Snapshot JSON instead of a Full Multi-Month backup
            if (!root.has("snapshots") && (root.has("snapshotId") || root.has("holdings"))) {
                return SnapshotImporter.importSnapshotJson(repository, trimmed)
            }

            // Restore User Profile if present
            val profileObj = root.optJSONObject("userProfile")
            if (profileObj != null && profileRepository != null) {
                try {
                    val pName = profileObj.optString("name", "Me")
                    val pEmail = profileObj.optString("email", "")
                    val pTagline = profileObj.optString("tagline", "Wealth Builder")
                    val pGoal = profileObj.optDouble("targetNetWorth", 5000000.0)
                    val pColor = profileObj.optInt("colorIndex", 0)
                    val pDob = profileObj.optString("dateOfBirth", "")
                    profileRepository.updateProfile(pName, pEmail, pTagline, pGoal, pColor, pDob)
                } catch (_: Exception) {}
            }

            // Restore Fire Settings if present
            val fireObj = root.optJSONObject("fireSettings")
            if (fireObj != null && fireSettingsRepository != null) {
                try {
                    val s = FireSettings(
                        expectedReturnRate = fireObj.optDouble("expectedReturnRate", 12.0),
                        inflationRate = fireObj.optDouble("inflationRate", 6.0),
                        currentAge = fireObj.optInt("currentAge", 28),
                        targetFireAge = fireObj.optInt("targetFireAge", 45),
                        monthlyExpenses = fireObj.optDouble("monthlyExpenses", 50000.0),
                        monthlyInvestment = fireObj.optDouble("monthlyInvestment", 50000.0),
                        swrRate = fireObj.optDouble("swrRate", 3.5),
                        annualStepUpRate = fireObj.optDouble("annualStepUpRate", 8.0)
                    )
                    fireSettingsRepository.updateFireSettings(s)
                } catch (_: Exception) {}
            }

            // Ensure baseline defaults exist
            repository.ensureDefaults()

            // 1. Restore Snapshots
            val snapshotsArr = root.optJSONArray("snapshots") ?: JSONArray()
            val snapList = mutableListOf<MonthlySnapshotEntity>()
            for (i in 0 until snapshotsArr.length()) {
                val s = snapshotsArr.optJSONObject(i) ?: continue
                val id = s.optString("id", "").ifEmpty {
                    val y = s.optInt("year", 2026)
                    val m = s.optInt("month", 1)
                    String.format(Locale.US, "%04d-%02d", y, m)
                }
                val year = s.optInt("year", id.split("-").getOrNull(0)?.toIntOrNull() ?: 2026)
                val month = s.optInt("month", id.split("-").getOrNull(1)?.toIntOrNull() ?: 1)
                snapList.add(
                    MonthlySnapshotEntity(
                        id = id,
                        year = year,
                        month = month,
                        notes = s.optString("notes", ""),
                        updatedAt = s.optLong("updatedAt", System.currentTimeMillis())
                    )
                )
            }
            if (snapList.isNotEmpty()) {
                repository.insertSnapshots(snapList)
            }

            // 2. Restore Categories
            val catsArr = root.optJSONArray("categories") ?: JSONArray()
            val catList = mutableListOf<CategoryEntity>()
            for (i in 0 until catsArr.length()) {
                val c = catsArr.optJSONObject(i) ?: continue
                val id = c.optString("id", "").ifEmpty { "cat_${System.currentTimeMillis()}_$i" }
                val name = c.optString("name", "Category $i")
                catList.add(
                    CategoryEntity(
                        id = id,
                        name = name,
                        groupType = c.optString("groupType", "INVESTMENT"),
                        iconName = c.optString("iconName", "account_balance_wallet"),
                        colorHex = c.optString("colorHex", "#3B82F6"),
                        isDefault = c.optBoolean("isDefault", false),
                        orderIndex = c.optInt("orderIndex", i),
                        description = c.optString("description", "")
                    )
                )
            }
            if (catList.isNotEmpty()) {
                repository.insertCategories(catList)
            }

            // 3. Restore Assets
            val assetsArr = root.optJSONArray("assets") ?: JSONArray()
            val assetList = mutableListOf<AssetEntity>()
            for (i in 0 until assetsArr.length()) {
                val a = assetsArr.optJSONObject(i) ?: continue
                val name = a.optString("name", "").trim()
                if (name.isEmpty()) continue

                assetList.add(
                    AssetEntity(
                        id = a.optLong("id", 0L),
                        categoryId = a.optString("categoryId", "mutual_funds"),
                        name = name,
                        notes = a.optString("notes", ""),
                        status = a.optString("status", "ACTIVE"),
                        initialInvestedAmount = a.optDouble("initialInvestedAmount", 0.0),
                        investmentDate = a.optString("investmentDate", ""),
                        createdAt = a.optLong("createdAt", System.currentTimeMillis()),
                        ownerId = a.optString("ownerId", "self"),
                        faceValue = a.optDouble("faceValue", 0.0),
                        firstCouponDate = a.optString("firstCouponDate", ""),
                        tdsPercent = a.optDouble("tdsPercent", 0.0),
                        dayCount = a.optString("dayCount", "PERIODIC"),
                        interestRate = a.optDouble("interestRate", 0.0),
                        payoutFrequency = a.optString("payoutFrequency", "NONE"),
                        payoutType = a.optString("payoutType", "CUMULATIVE"),
                        principalPayoutPercent = a.optDouble("principalPayoutPercent", 0.0),
                        principalPayoutFrequency = a.optString("principalPayoutFrequency", "QUARTERLY"),
                        maturityDate = a.optString("maturityDate", ""),
                        compoundingFrequency = a.optString("compoundingFrequency", "QUARTERLY"),
                        installmentAmount = a.optDouble("installmentAmount", 0.0),
                        installmentFrequency = a.optString("installmentFrequency", "MONTHLY"),
                        tenureMonths = a.optInt("tenureMonths", 0)
                    )
                )
            }
            if (assetList.isNotEmpty()) {
                repository.insertAssets(assetList)
            }

            val ledger = repository.portfolioDao
            root.decode<Investor>("investors").forEach { ledger.saveInvestor(it) }
            root.decode<IncomeReceipt>("receipts").forEach { ledger.saveReceipt(it) }
            root.decode<SalarySlip>("salarySlips").forEach { ledger.saveSlip(it) }
            root.decode<TaxPlan>("taxPlans").forEach { ledger.savePlan(it) }

            // 4. Restore Asset Values
            val valsArr = root.optJSONArray("assetValues") ?: JSONArray()
            val valList = mutableListOf<AssetMonthlyValueEntity>()
            for (i in 0 until valsArr.length()) {
                val v = valsArr.optJSONObject(i) ?: continue
                val assetId = v.optLong("assetId", 0L)
                val snapshotId = v.optString("snapshotId", "")
                if (assetId != 0L && snapshotId.isNotEmpty()) {
                    valList.add(
                        AssetMonthlyValueEntity(
                            assetId = assetId,
                            snapshotId = snapshotId,
                            value = v.optDouble("value", 0.0),
                            investedAmount = v.optDouble("investedAmount", 0.0),
                            contributions = v.optDouble("contributions", 0.0),
                            withdrawals = v.optDouble("withdrawals", 0.0),
                            notes = v.optString("notes", "")
                        )
                    )
                }
            }
            if (valList.isNotEmpty()) {
                repository.saveAssetValues(valList)
            }

            // 5. Restore Recurring Flows
            val flowsArr = root.optJSONArray("recurringCashFlows") ?: JSONArray()
            val flowList = mutableListOf<RecurringCashFlowEntity>()
            for (i in 0 until flowsArr.length()) {
                val f = flowsArr.optJSONObject(i) ?: continue
                val name = f.optString("name", "").trim()
                if (name.isEmpty()) continue

                val assetId = if (f.has("assetId") && !f.isNull("assetId")) f.optLong("assetId") else null
                val endMonth = if (f.has("endMonth") && !f.isNull("endMonth")) f.optString("endMonth").ifEmpty { null } else null

                flowList.add(
                    RecurringCashFlowEntity(
                        id = f.optLong("id", 0L),
                        ownerId = f.optString("ownerId", "self"),
                        name = name,
                        type = f.optString("type", "SIP"),
                        categoryId = f.optString("categoryId", "mutual_funds"),
                        assetId = assetId,
                        monthlyAmount = f.optDouble("monthlyAmount", 0.0),
                        startMonth = f.optString("startMonth", "2026-01"),
                        endMonth = endMonth,
                        dayOfMonth = f.optInt("dayOfMonth", 5),
                        isActive = f.optBoolean("isActive", true),
                        notes = f.optString("notes", ""),
                        frequency = f.optString("frequency", "MONTHLY"),
                        installmentAmount = f.optDouble("installmentAmount", 0.0),
                        interestRate = f.optDouble("interestRate", 0.0),
                        principalPayoutPercent = f.optDouble("principalPayoutPercent", 0.0)
                    )
                )
            }
            if (flowList.isNotEmpty()) {
                repository.insertRecurringCashFlows(flowList)
            }

            // 6. Restore Portfolio Views
            val viewsArr = root.optJSONArray("portfolioViews") ?: JSONArray()
            val viewList = mutableListOf<PortfolioViewEntity>()
            for (i in 0 until viewsArr.length()) {
                val vw = viewsArr.optJSONObject(i) ?: continue
                val id = vw.optString("id", "")
                val name = vw.optString("name", "")
                if (id.isEmpty() || name.isEmpty()) continue
                viewList.add(
                    PortfolioViewEntity(
                        id = id,
                        name = name,
                        isDefault = vw.optBoolean("isDefault", false),
                        includedCategoryIds = vw.optString("includedCategoryIds", "*")
                    )
                )
            }
            if (viewList.isNotEmpty()) {
                repository.insertPortfolioViews(viewList)
            }

            // 7. Restore Expense Categories
            val expCatArr = root.optJSONArray("expenseCategories") ?: JSONArray()
            val expCatList = mutableListOf<ExpenseCategoryEntity>()
            for (i in 0 until expCatArr.length()) {
                val ec = expCatArr.optJSONObject(i) ?: continue
                val id = ec.optString("id", "").ifEmpty { "exp_cat_$i" }
                val name = ec.optString("name", "Expense Category $i")
                expCatList.add(
                    ExpenseCategoryEntity(
                        id = id,
                        name = name,
                        iconName = ec.optString("iconName", "shopping_bag"),
                        colorHex = ec.optString("colorHex", "#EF4444"),
                        isDefault = ec.optBoolean("isDefault", false),
                        orderIndex = ec.optInt("orderIndex", i)
                    )
                )
            }
            if (expCatList.isNotEmpty()) {
                repository.insertExpenseCategories(expCatList)
            }

            // 7. Restore Expenses
            val expArr = root.optJSONArray("expenses") ?: JSONArray()
            val expList = mutableListOf<ExpenseEntity>()
            for (i in 0 until expArr.length()) {
                val exp = expArr.optJSONObject(i) ?: continue
                val snapId = exp.optString("snapshotId", "")
                val catId = exp.optString("expenseCategoryId", "")
                if (snapId.isNotEmpty() && catId.isNotEmpty()) {
                    expList.add(
                        ExpenseEntity(
                            id = exp.optLong("id", 0L),
                            ownerId = exp.optString("ownerId", "self"),
                            snapshotId = snapId,
                            expenseCategoryId = catId,
                            amount = exp.optDouble("amount", 0.0),
                            title = exp.optString("title", "Expense"),
                            dateMillis = exp.optLong("dateMillis", System.currentTimeMillis()),
                            notes = exp.optString("notes", "")
                        )
                    )
                }
            }
            if (expList.isNotEmpty()) {
                repository.insertExpenses(expList)
            }

            // 8. Restore Loans
            val loansArr = root.optJSONArray("loans") ?: JSONArray()
            val loanList = mutableListOf<LoanEntity>()
            for (i in 0 until loansArr.length()) {
                val ln = loansArr.optJSONObject(i) ?: continue
                val name = ln.optString("name", "").trim()
                if (name.isEmpty()) continue
                loanList.add(
                    LoanEntity(
                        id = ln.optLong("id", 0L),
                        ownerId = ln.optString("ownerId", "self"),
                        name = name,
                        loanType = ln.optString("loanType", "PERSONAL_LOAN"),
                        lenderBank = ln.optString("lenderBank", ""),
                        accountNumber = ln.optString("accountNumber", ""),
                        originalPrincipal = ln.optDouble("originalPrincipal", 0.0),
                        currentOutstanding = ln.optDouble("currentOutstanding", 0.0),
                        annualInterestRate = ln.optDouble("annualInterestRate", 0.0),
                        totalTenureMonths = ln.optInt("totalTenureMonths", 12),
                        remainingTenureMonths = ln.optInt("remainingTenureMonths", 12),
                        monthlyEmi = ln.optDouble("monthlyEmi", 0.0),
                        emiDebitDay = ln.optInt("emiDebitDay", 5),
                        startDate = ln.optString("startDate", ""),
                        notes = ln.optString("notes", ""),
                        isActive = ln.optBoolean("isActive", true)
                    )
                )
            }
            if (loanList.isNotEmpty()) {
                repository.insertLoans(loanList)
            }

            // 9. Restore Insurance Policies
            val insArr = root.optJSONArray("insurancePolicies") ?: JSONArray()
            val insList = mutableListOf<InsuranceEntity>()
            for (i in 0 until insArr.length()) {
                val ip = insArr.optJSONObject(i) ?: continue
                val pName = ip.optString("policyName", "").trim()
                if (pName.isEmpty()) continue
                insList.add(
                    InsuranceEntity(
                        id = ip.optLong("id", 0L),
                        ownerId = ip.optString("ownerId", "self"),
                        policyName = pName,
                        insuranceType = ip.optString("insuranceType", "TERM_LIFE"),
                        providerName = ip.optString("providerName", ""),
                        policyNumber = ip.optString("policyNumber", ""),
                        sumInsured = ip.optDouble("sumInsured", 0.0),
                        annualPremium = ip.optDouble("annualPremium", 0.0),
                        premiumFrequency = ip.optString("premiumFrequency", "ANNUAL"),
                        renewalDate = ip.optString("renewalDate", ""),
                        nomineeName = ip.optString("nomineeName", ""),
                        insuredPerson = ip.optString("insuredPerson", ""),
                        notes = ip.optString("notes", ""),
                        isActive = ip.optBoolean("isActive", true)
                    )
                )
            }
            if (insList.isNotEmpty()) {
                repository.insertInsurancePolicies(insList)
            }

            // 10. Restore Credit Cards
            val ccArr = root.optJSONArray("creditCards") ?: JSONArray()
            val ccList = mutableListOf<CreditCardEntity>()
            for (i in 0 until ccArr.length()) {
                val cc = ccArr.optJSONObject(i) ?: continue
                val bName = cc.optString("bankName", "").trim()
                val cName = cc.optString("cardName", "").trim()
                if (bName.isEmpty() && cName.isEmpty()) continue

                ccList.add(
                    CreditCardEntity(
                        id = cc.optLong("id", 0L),
                        ownerId = cc.optString("ownerId", "self"),
                        bankName = bName,
                        cardName = cName,
                        cardType = cc.optString("cardType", "Cashback"),
                        last4Digits = cc.optString("last4Digits", "0000"),
                        creditLimit = cc.optDouble("creditLimit", 100000.0),
                        availableLimit = cc.optDouble("availableLimit", 100000.0),
                        totalDue = cc.optDouble("totalDue", 0.0),
                        minDue = cc.optDouble("minDue", 0.0),
                        dueDate = cc.optString("dueDate", ""),
                        statementDate = cc.optString("statementDate", ""),
                        billingCycleDay = cc.optInt("billingCycleDay", 15),
                        paymentDueDays = cc.optInt("paymentDueDays", 20),
                        savedPassword = cc.optString("savedPassword", ""),
                        cardNetwork = cc.optString("cardNetwork", "VISA"),
                        colorHex = cc.optString("colorHex", "#1E293B"),
                        isActive = cc.optBoolean("isActive", true),
                        notes = cc.optString("notes", "")
                    )
                )
            }
            if (ccList.isNotEmpty()) {
                repository.insertCreditCards(ccList)
            }

            // 11. Restore Credit Card Statements
            val stmtsArr = root.optJSONArray("creditCardStatements") ?: JSONArray()
            val stmtList = mutableListOf<CreditCardStatementEntity>()
            for (i in 0 until stmtsArr.length()) {
                val s = stmtsArr.optJSONObject(i) ?: continue
                val cardId = s.optLong("cardId", 0L)
                if (cardId == 0L) continue

                stmtList.add(
                    CreditCardStatementEntity(
                        id = s.optLong("id", 0L),
                        cardId = cardId,
                        statementDate = s.optString("statementDate", ""),
                        dueDate = s.optString("dueDate", ""),
                        totalDue = s.optDouble("totalDue", 0.0),
                        minDue = s.optDouble("minDue", 0.0),
                        spends = s.optDouble("spends", 0.0),
                        payments = s.optDouble("payments", 0.0),
                        cashbackEarned = s.optDouble("cashbackEarned", 0.0),
                        rewardPoints = s.optInt("rewardPoints", 0),
                        availableLimit = s.optDouble("availableLimit", 0.0),
                        totalCreditLimit = s.optDouble("totalCreditLimit", 0.0),
                        fileName = s.optString("fileName", ""),
                        isPaid = s.optBoolean("isPaid", false),
                        paidDate = if (s.has("paidDate")) s.optString("paidDate") else null,
                        paidAmount = if (s.has("paidAmount")) s.optDouble("paidAmount") else null,
                        notes = s.optString("notes", "")
                    )
                )
            }
            if (stmtList.isNotEmpty()) {
                repository.insertCreditCardStatements(stmtList)
            }

            // 12. Restore Cashback & Refunds
            val cbArr = root.optJSONArray("cashbackRefunds") ?: JSONArray()
            val cbList = mutableListOf<CashbackRefundEntity>()
            for (i in 0 until cbArr.length()) {
                val cb = cbArr.optJSONObject(i) ?: continue
                val title = cb.optString("title", "").trim()
                if (title.isEmpty()) continue

                cbList.add(
                    CashbackRefundEntity(
                        id = cb.optLong("id", 0L),
                        ownerId = cb.optString("ownerId", "self"),
                        type = cb.optString("type", "CASHBACK"),
                        title = title,
                        amount = cb.optDouble("amount", 0.0),
                        source = cb.optString("source", ""),
                        cardId = if (cb.has("cardId") && !cb.isNull("cardId")) cb.optLong("cardId") else null,
                        status = "RECEIVED",
                        expectedDate = cb.optString("expectedDate", ""),
                        receivedDate = if (cb.has("receivedDate") && !cb.isNull("receivedDate")) cb.optString("receivedDate") else null,
                        referenceNumber = cb.optString("referenceNumber", ""),
                        category = cb.optString("category", "Shopping"),
                        notes = cb.optString("notes", ""),
                        createdAt = cb.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
            if (cbList.isNotEmpty()) {
                repository.insertCashbackRefunds(cbList)
            }

            val extras = mutableListOf<String>()
            if (loanList.isNotEmpty()) extras.add("${loanList.size} Loans")
            if (insList.isNotEmpty()) extras.add("${insList.size} Insurance Policies")
            if (ccList.isNotEmpty()) extras.add("${ccList.size} Credit Cards")
            if (cbList.isNotEmpty()) extras.add("${cbList.size} Cashback & Refunds")
            if (viewList.isNotEmpty()) extras.add("${viewList.size} Custom Views")
            val extraSuffix = if (extras.isNotEmpty()) ", ${extras.joinToString(", ")}" else ""

            ImportResult(
                success = true,
                message = "Backup Restored Successfully: ${snapList.size} Monthly Snapshots, ${assetList.size} Assets, ${valList.size} Valuations, ${flowList.size} Recurring Flows, ${expList.size} Expenses$extraSuffix restored.",
                holdingsCount = assetList.size,
                sipsCount = flowList.size
            )
        } catch (e: Exception) {
            ImportResult(
                success = false,
                message = "Failed to restore backup: ${e.localizedMessage ?: "Invalid or corrupted JSON file"}"
            )
        }
    }
}

