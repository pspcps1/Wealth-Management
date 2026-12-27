package com.example.data.local

import androidx.room.withTransaction
import com.example.data.local.entity.*
import com.example.domain.finance.IncomeSchedule
import com.example.domain.finance.amountDue
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

object DatabaseInitializer {

    fun getDefaultCategories(): List<CategoryEntity> {
        return listOf(
            // Cash & Banking
            CategoryEntity("bank_balance", "Bank Balance", "CASH", "account_balance", "#3B82F6", true, 10, "Primary salary and checking accounts"),
            CategoryEntity("savings_account", "Savings Account", "CASH", "savings", "#2563EB", true, 11, "Emergency savings and high-yield deposits"),
            CategoryEntity("cash", "Cash in Hand", "CASH", "payments", "#0EA5E9", true, 12, "Physical cash"),
            CategoryEntity("current_account", "Current Account", "CASH", "account_balance_wallet", "#1D4ED8", true, 13, "Business or current account"),
            CategoryEntity("other_cash", "Other Cash Reserves", "CASH", "wallet", "#60A5FA", true, 14, "Other liquid cash reserves"),

            // Investments
            CategoryEntity("mutual_funds", "Mutual Funds (MF)", "INVESTMENT", "pie_chart", "#8B5CF6", true, 20, "SIP & Lump-sum equity/debt mutual funds"),
            CategoryEntity("indian_stocks", "Indian Stocks", "INVESTMENT", "trending_up", "#10B981", true, 21, "Direct equities NSE/BSE"),
            CategoryEntity("us_stocks", "US Stocks & Global", "INVESTMENT", "public", "#06B6D4", true, 22, "US equity, S&P 500 & global ETFs"),
            CategoryEntity("digital_gold", "Digital Gold / SGB", "INVESTMENT", "monetization_on", "#F59E0B", true, 23, "24K Digital Gold / Sovereign Gold Bonds"),
            CategoryEntity("physical_gold", "Physical Gold & Silver", "INVESTMENT", "diamond", "#D97706", true, 24, "Gold coins, bars & jewelry value"),
            CategoryEntity("fixed_deposits", "Fixed Deposits (FD)", "INVESTMENT", "lock", "#EC4899", true, 25, "Bank & corporate term deposits"),
            CategoryEntity("recurring_deposits", "Recurring Deposits (RD)", "INVESTMENT", "repeat", "#DB2777", true, 26, "Monthly RD accounts"),
            CategoryEntity("bonds", "Bonds & G-Sec", "INVESTMENT", "receipt_long", "#6366F1", true, 27, "Corporate bonds, SDL & Govt securities"),
            CategoryEntity("real_estate", "Real Estate & Property", "INVESTMENT", "home", "#0D9488", true, 28, "Residential / commercial real estate"),
            CategoryEntity("crypto", "Crypto & Web3", "INVESTMENT", "currency_bitcoin", "#F59E0B", true, 29, "Bitcoin, Ethereum & crypto holdings"),
            CategoryEntity("digital_property", "Digital Property", "INVESTMENT", "language", "#6366F1", true, 30, "Websites, domains, SaaS, channels, digital IP & online assets"),
            CategoryEntity("other_investments", "Other Investments / REITs", "INVESTMENT", "account_tree", "#A855F7", true, 31, "REITs, InvITs, commodities & angel funds"),
            CategoryEntity("money_lent", "Money Given / Lent", "INVESTMENT", "handshake", "#0891B2", true, 32, "Money given to friends, family or others (with or without interest & tenure)"),

            // Retirement / Long-Term
            CategoryEntity("epf", "EPF & VPF", "RETIREMENT", "assured_workload", "#14B8A6", true, 40, "Employees' Provident Fund & Voluntary PF"),
            CategoryEntity("nps", "NPS (National Pension)", "RETIREMENT", "security", "#059669", true, 41, "National Pension System Tier 1 & 2"),
            CategoryEntity("ppf", "PPF", "RETIREMENT", "shield", "#0D9488", true, 42, "Public Provident Fund (15-yr lock-in)"),
            CategoryEntity("child_plan", "Child Plan / Sukanya", "RETIREMENT", "child_care", "#F43F5E", true, 43, "Child education, SSY & marriage fund"),
            CategoryEntity("retirement_plans", "Retirement Annuity", "RETIREMENT", "elderly", "#047857", true, 44, "Pension & superannuation annuity"),
            CategoryEntity("other_retirement", "Other Retirement Lock-ins", "RETIREMENT", "umbrella", "#0F766E", true, 45, "Other long-term retirement plans"),

            // Benefits / Stored Value
            CategoryEntity("meal_card", "Meal Card / Sodexo / Pluxee", "BENEFIT", "restaurant", "#FB923C", true, 50, "Pluxee / Sodexo food allowance balance"),
            CategoryEntity("wallet_balance", "Wallets & Stored Balance", "BENEFIT", "credit_card", "#F97316", true, 51, "Amazon Pay, Paytm, Fastag wallets"),
            CategoryEntity("other_stored_value", "Other Vouchers & Credits", "BENEFIT", "card_giftcard", "#EA580C", true, 52, "Store credits, gift cards & travel points")
        )
    }

    fun getDefaultPortfolioViews(): List<PortfolioViewEntity> {
        return listOf(
            PortfolioViewEntity(
                id = "view_complete",
                name = "Complete Portfolio",
                isDefault = true,
                includedCategoryIds = "*" // Everything
            ),
            PortfolioViewEntity(
                id = "view_bank_bonds_fd",
                name = "Bank + Bonds + FD",
                isDefault = true,
                includedCategoryIds = "bank_balance,savings_account,bonds,fixed_deposits,recurring_deposits"
            ),
            PortfolioViewEntity(
                id = "view_liquid",
                name = "Liquid Assets",
                isDefault = true,
                includedCategoryIds = "bank_balance,savings_account,cash,wallet_balance,meal_card,fixed_deposits"
            ),
            PortfolioViewEntity(
                id = "view_equity_growth",
                name = "Equity & Stocks",
                isDefault = true,
                includedCategoryIds = "mutual_funds,indian_stocks,us_stocks,crypto,digital_property,other_investments"
            ),
            PortfolioViewEntity(
                id = "view_inv_epf",
                name = "Investment + EPF",
                isDefault = true,
                includedCategoryIds = "mutual_funds,indian_stocks,us_stocks,digital_gold,physical_gold,bonds,fixed_deposits,recurring_deposits,digital_property,other_investments,money_lent,epf"
            ),
            PortfolioViewEntity(
                id = "view_inv_only",
                name = "Investment Only",
                isDefault = true,
                includedCategoryIds = "mutual_funds,indian_stocks,us_stocks,digital_gold,physical_gold,bonds,fixed_deposits,recurring_deposits,real_estate,crypto,digital_property,other_investments,money_lent"
            ),
            PortfolioViewEntity(
                id = "view_retirement",
                name = "Retirement & Long-term",
                isDefault = true,
                includedCategoryIds = "epf,ppf,nps,child_plan,retirement_plans,other_retirement,digital_gold,physical_gold"
            )
        )
    }

    fun getDefaultExpenseCategories(): List<ExpenseCategoryEntity> {
        return listOf(
            ExpenseCategoryEntity("groceries", "Groceries & Supermarket", "shopping_cart", "#16A34A", true, 1),
            ExpenseCategoryEntity("food", "Food & Dining", "restaurant", "#F97316", true, 2),
            ExpenseCategoryEntity("rent", "Rent & Housing", "home", "#3B82F6", true, 3),
            ExpenseCategoryEntity("utilities", "Utilities & Bills", "bolt", "#EAB308", true, 4),
            ExpenseCategoryEntity("shopping", "Shopping", "shopping_bag", "#EC4899", true, 5),
            ExpenseCategoryEntity("travel", "Travel & Holidays", "flight", "#06B6D4", true, 6),
            ExpenseCategoryEntity("transport", "Transport & Fuel", "directions_car", "#6366F1", true, 7),
            ExpenseCategoryEntity("education", "Education & Courses", "school", "#8B5CF6", true, 8),
            ExpenseCategoryEntity("medical", "Medical & Healthcare", "local_hospital", "#EF4444", true, 9),
            ExpenseCategoryEntity("insurance", "Insurance Premiums", "health_and_safety", "#10B981", true, 10),
            ExpenseCategoryEntity("entertainment", "Entertainment & Leisure", "movie", "#F43F5E", true, 11),
            ExpenseCategoryEntity("family", "Family & Child", "family_restroom", "#14B8A6", true, 12),
            ExpenseCategoryEntity("subscriptions", "Subscriptions & Software", "subscriptions", "#A855F7", true, 13),
            ExpenseCategoryEntity("miscellaneous", "Miscellaneous", "more_horiz", "#64748B", true, 14)
        )
    }

    fun getDefaultRecurringCashFlows(): List<RecurringCashFlowEntity> {
        return listOf(
            RecurringCashFlowEntity(
                id = 1,
                name = "Parag Parikh Flexi Cap SIP",
                type = "SIP",
                categoryId = "mutual_funds",
                assetId = 3,
                monthlyAmount = 15000.0,
                startMonth = "2025-01",
                endMonth = null,
                dayOfMonth = 5,
                isActive = true,
                notes = "Core monthly wealth SIP"
            ),
            RecurringCashFlowEntity(
                id = 2,
                name = "HDFC Flexi Cap SIP",
                type = "SIP",
                categoryId = "mutual_funds",
                assetId = 4,
                monthlyAmount = 10000.0,
                startMonth = "2025-01",
                endMonth = null,
                dayOfMonth = 10,
                isActive = true,
                notes = "Large & Mid Cap equity SIP"
            ),
            RecurringCashFlowEntity(
                id = 3,
                name = "SBI Small Cap SIP",
                type = "SIP",
                categoryId = "mutual_funds",
                assetId = 5,
                monthlyAmount = 5000.0,
                startMonth = "2025-06",
                endMonth = null,
                dayOfMonth = 15,
                isActive = true,
                notes = "Small cap alpha SIP"
            ),
            RecurringCashFlowEntity(
                id = 4,
                name = "Tech Corporate Monthly Salary",
                type = "SALARY",
                categoryId = "bank_balance",
                assetId = 1,
                monthlyAmount = 165000.0,
                startMonth = "2024-01",
                endMonth = null,
                dayOfMonth = 1,
                isActive = true,
                notes = "Monthly net take-home salary credit"
            ),
            RecurringCashFlowEntity(
                id = 5,
                name = "Pluxee / Sodexo Meal Allowance",
                type = "MEAL_COUPON",
                categoryId = "meal_card",
                assetId = 17,
                monthlyAmount = 3000.0,
                startMonth = "2024-01",
                endMonth = null,
                dayOfMonth = 1,
                isActive = true,
                notes = "Monthly corporate tax-exempt meal coupon credit"
            ),
            RecurringCashFlowEntity(
                id = 6,
                name = "NPS Tier-1 Monthly Contribution",
                type = "PPF_EPF_CONTRIBUTION",
                categoryId = "nps",
                assetId = 15,
                monthlyAmount = 5000.0,
                startMonth = "2025-01",
                endMonth = null,
                dayOfMonth = 20,
                isActive = true,
                notes = "Tax saving 80CCD(1B) pension SIP"
            ),
            // Recurring Fixed Monthly Expenses (Rent, Bills, Wifi)
            RecurringCashFlowEntity(
                id = 7,
                name = "House Rent",
                type = "FIXED_EXPENSE",
                categoryId = "rent",
                assetId = null,
                monthlyAmount = 25000.0,
                startMonth = "2024-01",
                endMonth = null,
                dayOfMonth = 1,
                isActive = true,
                notes = "Fixed apartment monthly rent"
            ),
            RecurringCashFlowEntity(
                id = 8,
                name = "Airtel Fiber Broadband & Wifi",
                type = "FIXED_EXPENSE",
                categoryId = "utilities",
                assetId = null,
                monthlyAmount = 1199.0,
                startMonth = "2024-01",
                endMonth = null,
                dayOfMonth = 5,
                isActive = true,
                notes = "High-speed home fiber connection"
            ),
            RecurringCashFlowEntity(
                id = 9,
                name = "Society Maintenance & Parking",
                type = "FIXED_EXPENSE",
                categoryId = "rent",
                assetId = null,
                monthlyAmount = 3500.0,
                startMonth = "2024-01",
                endMonth = null,
                dayOfMonth = 3,
                isActive = true,
                notes = "Residential society quarterly/monthly maintenance"
            ),
            RecurringCashFlowEntity(
                id = 10,
                name = "OTT & Cloud Subscriptions",
                type = "FIXED_EXPENSE",
                categoryId = "subscriptions",
                assetId = null,
                monthlyAmount = 1499.0,
                startMonth = "2024-01",
                endMonth = null,
                dayOfMonth = 10,
                isActive = true,
                notes = "Netflix, Prime & iCloud subscriptions"
            ),
            RecurringCashFlowEntity(
                id = 11,
                name = "Electricity & Piped Gas Bill",
                type = "FIXED_EXPENSE",
                categoryId = "utilities",
                assetId = null,
                monthlyAmount = 2800.0,
                startMonth = "2024-01",
                endMonth = null,
                dayOfMonth = 15,
                isActive = true,
                notes = "Power utility and domestic piped gas"
            )
        )
    }

    suspend fun ensureDefaultCategoriesExist(db: AppDatabase) {
        db.portfolioDao().ensureSelf(Investor())
        val existingCategories = db.portfolioDao().getAllCategoriesList()
        val existingCategoryIds = existingCategories.map { it.id }.toSet()
        val defaultCategories = getDefaultCategories()
        val missingCategories = defaultCategories.filter { !existingCategoryIds.contains(it.id) }
        if (missingCategories.isNotEmpty()) {
            db.portfolioDao().insertCategories(missingCategories)
        }

        val existingViews = db.portfolioDao().getAllPortfolioViewsList()
        val defaultViews = getDefaultPortfolioViews()
        val existingViewIds = existingViews.map { it.id }.toSet()
        val missingViews = defaultViews.filter { !existingViewIds.contains(it.id) }
        if (missingViews.isNotEmpty()) {
            db.portfolioDao().insertPortfolioViews(missingViews)
        }

        val existingExpenseCategories = db.expenseDao().getAllExpenseCategoriesList()
        val defaultExpenseCategories = getDefaultExpenseCategories()
        val existingExpenseCatIds = existingExpenseCategories.map { it.id }.toSet()
        val missingExpenseCats = defaultExpenseCategories.filter { !existingExpenseCatIds.contains(it.id) }
        if (missingExpenseCats.isNotEmpty()) {
            db.expenseDao().insertExpenseCategories(missingExpenseCats)
        }

    }

    suspend fun populateInitialData(db: AppDatabase) {
        // Only initialize default standard categories and views.
        // Do NOT automatically populate sample data so users start with a clean portfolio.
        ensureDefaultCategoriesExist(db)
    }

    // Demo data belongs to a fresh, temporary database. Never replace a user's ledger.
    internal suspend fun seedSampleData(db: AppDatabase, through: YearMonth = YearMonth.now()) = db.withTransaction {
        check(db.portfolioDao().getAllAssetsList().isEmpty() && db.portfolioDao().getAllSnapshotsList().isEmpty())
        ensureDefaultCategoriesExist(db)
        val months = (7L downTo 0L).map { through.minusMonths(it) }
        val shift = YearMonth.of(2026, 9).until(through, ChronoUnit.MONTHS)
        fun shifted(date: String) = if (date.isBlank()) date else LocalDate.parse(date).plusMonths(shift).toString()

        // Create sample assets with initial invested amounts
        val assets = listOf(
            AssetEntity(id = 1, categoryId = "bank_balance", name = "HDFC Salary Account", notes = "Primary account", initialInvestedAmount = 140000.0, investmentDate = "2024-01-01"),
            AssetEntity(id = 2, categoryId = "bank_balance", name = "ICICI Savings", notes = "Emergency fund cash", initialInvestedAmount = 60000.0, investmentDate = "2024-01-01"),
            AssetEntity(id = 3, categoryId = "mutual_funds", name = "Parag Parikh Flexi Cap", notes = "Core equity SIP ₹15k", initialInvestedAmount = 240000.0, investmentDate = "2024-01-15"),
            AssetEntity(id = 4, categoryId = "mutual_funds", name = "HDFC Flexi Cap", notes = "SIP ₹10k", initialInvestedAmount = 190000.0, investmentDate = "2024-03-10"),
            AssetEntity(id = 5, categoryId = "mutual_funds", name = "SBI Small Cap", notes = "Small cap alpha SIP ₹5k", initialInvestedAmount = 130000.0, investmentDate = "2024-04-05"),
            AssetEntity(id = 6, categoryId = "indian_stocks", name = "Reliance Industries", notes = "100 shares", initialInvestedAmount = 135000.0, investmentDate = "2023-11-20"),
            AssetEntity(id = 7, categoryId = "indian_stocks", name = "TCS & Infosys", notes = "IT basket", initialInvestedAmount = 120000.0, investmentDate = "2023-12-15"),
            AssetEntity(id = 8, categoryId = "indian_stocks", name = "HDFC Bank", notes = "Private banking", initialInvestedAmount = 125000.0, investmentDate = "2024-02-10"),
            AssetEntity(id = 9, categoryId = "us_stocks", name = "Apple (AAPL)", notes = "Tech holdings", initialInvestedAmount = 95000.0, investmentDate = "2023-09-18"),
            AssetEntity(id = 10, categoryId = "us_stocks", name = "Vanguard S&P 500 (VOO)", notes = "US Index", initialInvestedAmount = 115000.0, investmentDate = "2024-01-20"),
            AssetEntity(id = 11, categoryId = "digital_gold", name = "Sovereign Gold Bonds (SGB)", notes = "RBI SGB tranches", initialInvestedAmount = 70000.0, investmentDate = "2023-10-12"),
            AssetEntity(id = 12, categoryId = "bonds", name = "Govt 10-Yr G-Sec Bonds", notes = "Yield 7.2%", initialInvestedAmount = 175000.0, investmentDate = "2024-01-05"),
            AssetEntity(id = 13, categoryId = "fixed_deposits", name = "HDFC 1-Year FD", notes = "Interest reinvestment", initialInvestedAmount = 360000.0, investmentDate = "2025-01-01"),
            AssetEntity(id = 14, categoryId = "epf", name = "EPF & VPF Accumulation", notes = "Employer & Employee", initialInvestedAmount = 560000.0, investmentDate = "2022-04-01"),
            AssetEntity(id = 15, categoryId = "nps", name = "NPS Tier-1 (Active Choice 75% Equity)", notes = "Tier 1 PRAN", initialInvestedAmount = 200000.0, investmentDate = "2023-05-15"),
            AssetEntity(id = 16, categoryId = "child_plan", name = "Sukanya / Child Education Fund", notes = "Long term compound", initialInvestedAmount = 145000.0, investmentDate = "2023-08-10"),
            AssetEntity(id = 17, categoryId = "meal_card", name = "Pluxee / Sodexo Meal Card", notes = "Monthly corporate credit", initialInvestedAmount = 18000.0, investmentDate = "2024-01-01")
        ).map { asset ->
            val owner = when (asset.id) {
                4L, 8L, 16L -> "partner"
                5L, 13L -> "parent"
                else -> "self"
            }
            val dated = asset.copy(investmentDate = shifted(asset.investmentDate), ownerId = owner,
                notes = if (asset.id == 16L) "[GOAL:CHILD_EDU] Education fund" else asset.notes)
            if (asset.categoryId == "bonds") dated.copy(interestRate = 7.2, payoutFrequency = "QUARTERLY",
                firstCouponDate = months[1].atDay(5).toString(), tdsPercent = 10.0) else dated
        } + listOf(
            AssetEntity(18, "real_estate", "Family home", "[GOAL:HOME]", initialInvestedAmount = 5500000.0,
                investmentDate = through.minusYears(6).atDay(1).toString()),
            AssetEntity(19, "money_lent", "Education advance", initialInvestedAmount = 30000.0,
                investmentDate = through.minusMonths(9).atDay(1).toString()),
            AssetEntity(20, "ppf", "Public provident fund", ownerId = "partner", initialInvestedAmount = 100000.0,
                investmentDate = through.minusYears(3).atDay(1).toString()),
            AssetEntity(21, "recurring_deposits", "Bank RD", ownerId = "parent", initialInvestedAmount = 50000.0,
                investmentDate = through.minusYears(1).atDay(1).toString()),
            AssetEntity(22, "bonds", "Monthly income bond", ownerId = "parent", initialInvestedAmount = 100000.0,
                interestRate = 9.6, payoutFrequency = "MONTHLY", tdsPercent = 10.0,
                investmentDate = through.minusMonths(8).atDay(1).toString(), firstCouponDate = months.first().atDay(1).toString())
        )
        val dao = db.portfolioDao()
        listOf(Investor(), Investor("partner", "Partner"), Investor("parent", "Parent")).forEach { dao.saveInvestor(it) }
        dao.insertAssets(assets)
        val plans = getDefaultRecurringCashFlows().map { flow ->
            flow.copy(startMonth = months.first().toString(), ownerId = assets.find { it.id == flow.assetId }?.ownerId ?: "self",
                notes = when (flow.type) {
                    "SALARY" -> "Payroll/self/SALARY"
                    "MEAL_COUPON" -> "Payroll/self/MEAL"
                    else -> flow.notes
                })
        } + listOf(
            RecurringCashFlowEntity(12, "Payroll PF", "PPF_EPF_CONTRIBUTION", "epf", 14, 6000.0,
                months.first().toString(), dayOfMonth = 1, notes = "Payroll/self/PF"),
            RecurringCashFlowEntity(13, "RD • next six months", "RD", "recurring_deposits", 21, 2500.0,
                through.plusMonths(1).toString(), endMonth = through.plusMonths(6).toString(), ownerId = "parent"),
            RecurringCashFlowEntity(14, "Quarterly PPF", "RECURRING_INVESTMENT", "ppf", 20, 2000.0,
                through.plusMonths(3).toString(), frequency = "QUARTERLY", installmentAmount = 6000.0, ownerId = "partner")
        )
        dao.insertRecurringCashFlows(plans)
        dao.insertSnapshots(months.map { MonthlySnapshotEntity(it.toString(), it.year, it.monthValue, notes = "Sample") })
        val bond = assets.single { it.id == 12L }
        IncomeSchedule.payouts(assets.single { it.id == 22L }, months.first(), through).forEach { dao.saveReceipt(it.draft()) }
        months.forEach { month ->
            dao.saveSlip(SalarySlip("self", month.toString(), 200000.0, 28800.0, 6000.0, 200.0, 165000.0, 3000.0))
            dao.savePlan(TaxPlan("self", if (month.monthValue >= 4) month.year else month.year - 1,
                extra80C = 35000.0, health = 20000.0, nps = 50000.0, age = 34))
        }
        IncomeSchedule.payouts(bond, months.first(), through).forEach { dao.saveReceipt(it.draft()) }

        // Realistic values growth per month
        val baseValues = mapOf(
            1L to (140000.0 to 140000.0), // (Current, Invested)
            2L to (60000.0 to 60000.0),
            3L to (320000.0 to 240000.0),
            4L to (240000.0 to 190000.0),
            5L to (180000.0 to 130000.0),
            6L to (170000.0 to 135000.0),
            7L to (150000.0 to 120000.0),
            8L to (140000.0 to 125000.0),
            9L to (130000.0 to 95000.0),
            10L to (150000.0 to 115000.0),
            11L to (95000.0 to 70000.0),
            12L to (180000.0 to 175000.0),
            13L to (380000.0 to 360000.0),
            14L to (680000.0 to 560000.0),
            15L to (260000.0 to 200000.0),
            16L to (180000.0 to 145000.0),
            18L to (6200000.0 to 5500000.0),
            19L to (30000.0 to 30000.0),
            20L to (100000.0 to 100000.0),
            21L to (50000.0 to 50000.0),
            22L to (100000.0 to 100000.0),
            17L to (18000.0 to 18000.0)
        )

        // The opening statement already contains its first instalment. Subsequent deposits
        // increase both value and cost. Cash and stored benefits never earn a market return.
        val market = listOf(1.0, 1.015, 1.032, 1.018, 1.065, 1.082, 1.074, 1.128)
        val cashIds = assets.filter { it.categoryId in setOf("bank_balance", "meal_card") }.map { it.id }
        val assetValues = months.flatMapIndexed { index, month ->
            val id = month.toString()
            baseValues.map { (assetId, pair) ->
                val (opening, cost) = pair
                val contribution = plans.filter { it.assetId == assetId && it.type in setOf("SIP", "PPF_EPF_CONTRIBUTION") }
                    .sumOf { it.amountDue(id) }
                val deposited = index * contribution
                val factor = when (assetId) {
                    in cashIds, in 18L..22L -> 1.0
                    12L -> 1.0 + (market[index] - 1.0) * 0.1
                    13L, 14L -> 1.0 + 0.006 * index
                    else -> market[index]
                }
                val value = Math.round(opening * factor / 100.0) * 100.0 + deposited
                val sold = assetId == 8L && index >= 5
                AssetMonthlyValueEntity(assetId, id, value - if (sold) 20000 else 0,
                    if (assetId in cashIds) value else cost + deposited - if (sold) 15000 else 0,
                    contributions = contribution, withdrawals = if (sold && index == 5) 20000.0 else 0.0)
            }
        }
        dao.insertAssetValues(assetValues)
        // The initial purchase precedes the first statement's contribution.
        assets.forEach { asset ->
            val paid = assetValues.first { it.assetId == asset.id }.contributions
            if (paid > 0) dao.updateAsset(asset.copy(initialInvestedAmount = asset.initialInvestedAmount - paid))
        }
        dao.insertTrades(assetValues.filter { it.contributions > 0 || it.withdrawals > 0 }.map {
            InvestmentTrade(assetId = it.assetId, date = "${it.snapshotId}-01", amount = it.contributions - it.withdrawals)
        })

        // Seed sample expenses
        val sampleExpenses = mutableListOf<ExpenseEntity>()
        val expenseBases = mapOf(
            "rent" to (25000.0 to "House Rent"),
            "food" to (15000.0 to "Groceries & Dining"),
            "utilities" to (7500.0 to "Electricity, Wifi & Gas"),
            "shopping" to (12000.0 to "Apparel & Electronics"),
            "travel" to (8000.0 to "Weekend Getaway"),
            "transport" to (6000.0 to "Fuel & Metro"),
            "subscriptions" to (3500.0 to "Cloud & Streaming"),
            "miscellaneous" to (5500.0 to "Household supplies")
        )

        months.forEachIndexed { index, month ->
            val snapshotId = month.toString()
            val expenseFactor = 1.0 + (index * 0.02)
            expenseBases.forEach { (catId, pair) ->
                val (amt, title) = pair
                val roundedAmt = Math.round(amt * expenseFactor / 100.0) * 100.0
                sampleExpenses.add(
                    ExpenseEntity(
                        snapshotId = snapshotId,
                        expenseCategoryId = catId,
                        amount = roundedAmt,
                        title = title,
                        dateMillis = month.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    )
                )
            }
        }
        db.expenseDao().insertExpenses(sampleExpenses)
        
        db.loanDao().insertLoans(getDefaultSampleLoans().map {
            it.copy(startDate = YearMonth.parse(it.startDate.take(7)).plusMonths(shift).toString())
        })
        db.insuranceDao().insertInsurances(getDefaultSampleInsurances().map { it.copy(renewalDate = shifted(it.renewalDate)) })
        db.creditCardDao().insertCards(getDefaultUserCreditCards().map {
            it.copy(statementDate = shifted(it.statementDate), dueDate = shifted(it.dueDate))
        })
        val card = getDefaultUserCreditCards().first { it.totalDue > 0 }
        db.creditCardDao().insertStatements(months.map { m ->
            CreditCardStatementEntity(cardId = card.id, statementDate = m.atDay(1).toString(),
                dueDate = m.atDay(20).toString(), totalDue = card.totalDue, spends = card.totalDue,
                isPaid = m < through, paidAmount = if (m < through) card.totalDue else null)
        })
        db.cashbackRefundDao().insertItems(getDefaultCashbackRefunds().map {
            it.copy(expectedDate = shifted(it.expectedDate), receivedDate = it.receivedDate?.let(::shifted))
        })
    }

    fun getDefaultSampleLoans(): List<LoanEntity> {
        return listOf(
            LoanEntity(
                id = 1,
                name = "HDFC Home Loan - 3BHK",
                loanType = "HOME_LOAN",
                lenderBank = "HDFC Bank",
                accountNumber = "HL-908234",
                originalPrincipal = 5500000.0,
                currentOutstanding = 4120000.0,
                annualInterestRate = 8.5,
                totalTenureMonths = 240,
                remainingTenureMonths = 168,
                monthlyEmi = 47750.0,
                emiDebitDay = 5,
                startDate = "2020-04",
                notes = "Primary residence flat home loan. Eligible for Sec 24 & 80C tax deduction.",
                isActive = true
            ),
            LoanEntity(
                id = 2,
                name = "SBI Car Loan - Hyundai Creta",
                loanType = "CAR_LOAN",
                lenderBank = "State Bank of India",
                accountNumber = "SBI-AUTO-7712",
                originalPrincipal = 1100000.0,
                currentOutstanding = 480000.0,
                annualInterestRate = 8.9,
                totalTenureMonths = 60,
                remainingTenureMonths = 24,
                monthlyEmi = 22750.0,
                emiDebitDay = 10,
                startDate = "2023-01",
                notes = "Vehicle finance for family car.",
                isActive = true
            ),
            LoanEntity(
                id = 3,
                name = "Axis Bank Education Loan",
                loanType = "EDUCATION_LOAN",
                lenderBank = "Axis Bank",
                accountNumber = "AX-EDU-3310",
                originalPrincipal = 1500000.0,
                currentOutstanding = 210000.0,
                annualInterestRate = 9.25,
                totalTenureMonths = 84,
                remainingTenureMonths = 12,
                monthlyEmi = 19200.0,
                emiDebitDay = 7,
                startDate = "2020-08",
                notes = "Higher education loan with full interest tax deduction under Section 80E.",
                isActive = true
            )
        )
    }

    fun getDefaultSampleInsurances(): List<InsuranceEntity> {
        return listOf(
            InsuranceEntity(
                id = 1,
                policyName = "HDFC Life Click 2 Protect 3D Plus",
                insuranceType = "TERM_LIFE",
                providerName = "HDFC Life",
                policyNumber = "HDFC-TL-9021882",
                sumInsured = 15000000.0, // 1.5 Crore
                annualPremium = 18500.0,
                premiumFrequency = "ANNUAL",
                renewalDate = "2026-11-20",
                nomineeName = "Spouse",
                insuredPerson = "Self",
                notes = "Pure Term life protection with ₹1.5 Cr sum assured & terminal illness waiver.",
                isActive = true
            ),
            InsuranceEntity(
                id = 2,
                policyName = "Niva Bupa ReAssure 2.0 Family Floater",
                insuranceType = "HEALTH",
                providerName = "Niva Bupa Health Insurance",
                policyNumber = "NB-HLTH-663812",
                sumInsured = 2500000.0, // 25 Lakhs
                annualPremium = 24600.0,
                premiumFrequency = "ANNUAL",
                renewalDate = "2026-09-28",
                nomineeName = "Spouse",
                insuredPerson = "Self + Spouse + 1 Child",
                notes = "Comprehensive cashless family floater with unlimited restore & Lock the Clock age lock. Contact: 1860-500-8888",
                isActive = true
            ),
            InsuranceEntity(
                id = 3,
                policyName = "ICICI Lombard Comprehensive Car Policy",
                insuranceType = "MOTOR",
                providerName = "ICICI Lombard",
                policyNumber = "ICICI-MOT-449102",
                sumInsured = 980000.0,
                annualPremium = 14200.0,
                premiumFrequency = "ANNUAL",
                renewalDate = "2027-01-15",
                nomineeName = "Self",
                insuredPerson = "Creta SX (KA-01-MF-7890)",
                notes = "Zero depreciation bumper-to-bumper car policy with engine protect & NCB protection.",
                isActive = true
            ),
            InsuranceEntity(
                id = 4,
                policyName = "Care Health Shield Personal Accident",
                insuranceType = "CRITICAL_ILLNESS",
                providerName = "Care Health Insurance",
                policyNumber = "CARE-PA-882190",
                sumInsured = 5000000.0, // 50 Lakhs
                annualPremium = 6200.0,
                premiumFrequency = "ANNUAL",
                renewalDate = "2026-12-10",
                nomineeName = "Spouse",
                insuredPerson = "Self",
                notes = "Accidental death, permanent disability and child education support. Contact: 1800-102-4455",
                isActive = true
            )
        )
    }

    suspend fun restoreAllDefaultCategories(db: AppDatabase) {
        db.portfolioDao().insertCategories(getDefaultCategories())
        db.portfolioDao().insertPortfolioViews(getDefaultPortfolioViews())
        db.expenseDao().insertExpenseCategories(getDefaultExpenseCategories())
    }

    suspend fun clearAllUserData(db: AppDatabase) {
        db.portfolioDao().clearTrades()
        db.portfolioDao().clearDocuments()
        db.portfolioDao().clearInvestors()
        db.portfolioDao().clearSlips()
        db.portfolioDao().clearPlans()
        db.portfolioDao().clearAllAssetMonthlyValues()
        db.portfolioDao().clearAllSnapshots()
        db.portfolioDao().clearReceipts()
        db.portfolioDao().clearAllAssets()
        db.expenseDao().clearAllExpenses()
        db.portfolioDao().clearAllRecurringCashFlows()
        db.loanDao().clearAllLoans()
        db.insuranceDao().clearAllInsurances()
        // Keep categories and views intact
        ensureDefaultCategoriesExist(db)
    }

    fun getDefaultUserCreditCards(): List<CreditCardEntity> {
        return listOf(
            // 1. ICICI Bank - Amazon Pay
            CreditCardEntity(
                id = 1,
                bankName = "ICICI Bank",
                cardName = "Amazon Pay",
                cardType = "Cashback",
                last4Digits = "6016",
                creditLimit = 140393.0,
                availableLimit = 132341.71,
                totalDue = 0.0,
                minDue = 0.0,
                dueDate = "2026-09-20",
                statementDate = "2026-09-02",
                billingCycleDay = 2,
                paymentDueDays = 18,
                savedPassword = "",
                cardNetwork = "VISA",
                colorHex = "#9A3412",
                isActive = true,
                notes = "Unlimited 5% cashback on Amazon. Statement has -₹1,646.84 CR credit balance"
            ),
            // 2. ICICI Bank - MakeMyTrip
            CreditCardEntity(
                id = 2,
                bankName = "ICICI Bank",
                cardName = "MakeMyTrip",
                cardType = "Travel",
                last4Digits = "8832",
                creditLimit = 150000.0,
                availableLimit = 150000.0,
                totalDue = 0.0,
                minDue = 0.0,
                dueDate = "2026-10-10",
                statementDate = "2026-09-20",
                billingCycleDay = 20,
                paymentDueDays = 20,
                savedPassword = "",
                cardNetwork = "Mastercard",
                colorHex = "#EA580C",
                isActive = true,
                notes = "MMT My Cash rewards on hotel & flight bookings"
            ),
            // 3. HDFC Bank - Swiggy
            CreditCardEntity(
                id = 3,
                bankName = "HDFC Bank",
                cardName = "Swiggy",
                cardType = "Cashback",
                last4Digits = "1449",
                creditLimit = 121000.0,
                availableLimit = 119260.0,
                totalDue = 1740.0,
                minDue = 200.0,
                dueDate = "2026-10-02",
                statementDate = "2026-09-12",
                billingCycleDay = 12,
                paymentDueDays = 20,
                savedPassword = "",
                cardNetwork = "Mastercard",
                colorHex = "#F97316",
                isActive = true,
                notes = "10% cashback on Swiggy food, Instamart & Dineout"
            ),
            // 4. HDFC Bank - Tata Neu
            CreditCardEntity(
                id = 4,
                bankName = "HDFC Bank",
                cardName = "Tata Neu",
                cardType = "UPI RuPay",
                last4Digits = "6472",
                creditLimit = 200000.0,
                availableLimit = 191800.0,
                totalDue = 8200.0,
                minDue = 500.0,
                dueDate = "2026-10-08",
                statementDate = "2026-09-18",
                billingCycleDay = 18,
                paymentDueDays = 20,
                savedPassword = "",
                cardNetwork = "RuPay",
                colorHex = "#4F46E5",
                isActive = true,
                notes = "5% NeuCoins on Tata Neu & linked UPI spends"
            ),
            // 5. HDFC Bank - MoneyBack+
            CreditCardEntity(
                id = 5,
                bankName = "HDFC Bank",
                cardName = "MoneyBack+",
                cardType = "Rewards",
                last4Digits = "5091",
                creditLimit = 100000.0,
                availableLimit = 100000.0,
                totalDue = 0.0,
                minDue = 0.0,
                dueDate = "2026-10-12",
                statementDate = "2026-09-22",
                billingCycleDay = 22,
                paymentDueDays = 20,
                savedPassword = "",
                cardNetwork = "VISA",
                colorHex = "#1E40AF",
                isActive = true,
                notes = "10X CashPoints on Amazon, Flipkart, Swiggy, BigBasket"
            ),
            // 6. Axis Bank - Flipkart
            CreditCardEntity(
                id = 6,
                bankName = "Axis Bank",
                cardName = "Flipkart",
                cardType = "Cashback",
                last4Digits = "3319",
                creditLimit = 200000.0,
                availableLimit = 189100.0,
                totalDue = 10900.0,
                minDue = 600.0,
                dueDate = "2026-10-04",
                statementDate = "2026-09-14",
                billingCycleDay = 14,
                paymentDueDays = 20,
                savedPassword = "",
                cardNetwork = "VISA",
                colorHex = "#991B1B",
                isActive = true,
                notes = "5% unlimited cashback on Flipkart & Cleartrip"
            ),
            // 7. Axis Bank - My Zone
            CreditCardEntity(
                id = 7,
                bankName = "Axis Bank",
                cardName = "My Zone",
                cardType = "Entertainment",
                last4Digits = "7720",
                creditLimit = 120000.0,
                availableLimit = 120000.0,
                totalDue = 0.0,
                minDue = 0.0,
                dueDate = "2026-10-18",
                statementDate = "2026-09-28",
                billingCycleDay = 28,
                paymentDueDays = 20,
                savedPassword = "",
                cardNetwork = "VISA",
                colorHex = "#BE185D",
                isActive = true,
                notes = "Buy 1 Get 1 free on Paytm Movies & complimentary SonyLIV"
            ),
            // 8. Axis Bank - Neo
            CreditCardEntity(
                id = 8,
                bankName = "Axis Bank",
                cardName = "Neo",
                cardType = "Shopping",
                last4Digits = "2539",
                creditLimit = 120000.0,
                availableLimit = 119714.08,
                totalDue = 285.92,
                minDue = 100.0,
                dueDate = "2026-09-30",
                statementDate = "2026-09-10",
                billingCycleDay = 10,
                paymentDueDays = 20,
                savedPassword = "",
                cardNetwork = "Mastercard",
                colorHex = "#831843",
                isActive = true,
                notes = "Discounts on Amazon Pay utility recharges & Zomato"
            ),
            // 9. City Union Bank - SalarySe Level UP
            CreditCardEntity(
                id = 9,
                bankName = "City Union Bank",
                cardName = "SalarySe Level UP",
                cardType = "Cashback",
                last4Digits = "0867",
                creditLimit = 250000.0,
                availableLimit = 242113.63,
                totalDue = 7886.37,
                minDue = 394.31,
                dueDate = "2026-09-05",
                statementDate = "2026-08-18",
                billingCycleDay = 18,
                paymentDueDays = 18,
                savedPassword = "",
                cardNetwork = "RuPay",
                colorHex = "#0369A1",
                isActive = true,
                notes = "CUB SalarySe Level UP RuPay credit card"
            ),
            // 10. IndusInd Bank - Legend
            CreditCardEntity(
                id = 10,
                bankName = "IndusInd Bank",
                cardName = "Legend",
                cardType = "Lifestyle",
                last4Digits = "2717",
                creditLimit = 133000.0,
                availableLimit = 132788.0,
                totalDue = 212.0,
                minDue = 100.0,
                dueDate = "2026-10-05",
                statementDate = "2026-09-15",
                billingCycleDay = 15,
                paymentDueDays = 20,
                savedPassword = "",
                cardNetwork = "Mastercard",
                colorHex = "#854D0E",
                isActive = true,
                notes = "Complimentary airport lounge access and golf privileges"
            ),
            // 11. Kotak Mahindra Bank - Lounge
            CreditCardEntity(
                id = 11,
                bankName = "Kotak Mahindra Bank",
                cardName = "Lounge",
                cardType = "Travel",
                last4Digits = "4401",
                creditLimit = 150000.0,
                availableLimit = 150000.0,
                totalDue = 0.0,
                minDue = 0.0,
                dueDate = "2026-10-14",
                statementDate = "2026-09-24",
                billingCycleDay = 24,
                paymentDueDays = 20,
                savedPassword = "",
                cardNetwork = "VISA",
                colorHex = "#DC2626",
                isActive = true,
                notes = "Kotak League Platinum with domestic lounge access"
            ),
            // 12. IDFC FIRST Bank - Millennia
            CreditCardEntity(
                id = 12,
                bankName = "IDFC FIRST Bank",
                cardName = "Millennia",
                cardType = "Rewards",
                last4Digits = "3028",
                creditLimit = 175000.0,
                availableLimit = 175000.0,
                totalDue = 0.0,
                minDue = 0.0,
                dueDate = "2026-10-20",
                statementDate = "2026-09-30",
                billingCycleDay = 30,
                paymentDueDays = 20,
                savedPassword = "",
                cardNetwork = "VISA",
                colorHex = "#991B1B",
                isActive = true,
                notes = "Lifetime free card with 10X reward points on birthday spends"
            ),
            // 13. AU Small Finance Bank - InstaPay
            CreditCardEntity(
                id = 13,
                bankName = "AU Small Finance Bank",
                cardName = "InstaPay",
                cardType = "UPI RuPay",
                last4Digits = "8494",
                creditLimit = 45000.0,
                availableLimit = 29281.85,
                totalDue = 15718.15,
                minDue = 790.0,
                dueDate = "2026-10-05",
                statementDate = "2026-09-15",
                billingCycleDay = 15,
                paymentDueDays = 20,
                savedPassword = "",
                cardNetwork = "RuPay",
                colorHex = "#047857",
                isActive = true,
                notes = "AU InstaPay Virtual RuPay credit card for UPI payments"
            ),
            // 14. AU Small Finance Bank - LIT
            CreditCardEntity(
                id = 14,
                bankName = "AU Small Finance Bank",
                cardName = "LIT",
                cardType = "Cashback",
                last4Digits = "6230",
                creditLimit = 100000.0,
                availableLimit = 100000.0,
                totalDue = 0.0,
                minDue = 0.0,
                dueDate = "2026-10-16",
                statementDate = "2026-09-26",
                billingCycleDay = 26,
                paymentDueDays = 20,
                savedPassword = "",
                cardNetwork = "VISA",
                colorHex = "#0D9488",
                isActive = true,
                notes = "Customizable features with 5% cashback on apparel and travel"
            )
        )
    }

    fun getDefaultCashbackRefunds(): List<CashbackRefundEntity> {
        return listOf(
            CashbackRefundEntity(
                id = 1,
                type = "CASHBACK",
                title = "Amazon",
                amount = 1450.0,
                source = "Amazon",
                cardId = null,
                status = "RECEIVED",
                expectedDate = "2026-09-10",
                receivedDate = "2026-09-10",
                referenceNumber = "",
                category = "Shopping",
                notes = ""
            ),
            CashbackRefundEntity(
                id = 2,
                type = "CASHBACK",
                title = "Swiggy",
                amount = 340.0,
                source = "Swiggy",
                cardId = null,
                status = "RECEIVED",
                expectedDate = "2026-09-15",
                receivedDate = "2026-09-15",
                referenceNumber = "",
                category = "Dining",
                notes = ""
            ),
            CashbackRefundEntity(
                id = 3,
                type = "CASHBACK",
                title = "Flipkart",
                amount = 680.0,
                source = "Flipkart",
                cardId = null,
                status = "RECEIVED",
                expectedDate = "2026-09-18",
                receivedDate = "2026-09-18",
                referenceNumber = "",
                category = "Shopping",
                notes = ""
            ),
            CashbackRefundEntity(
                id = 4,
                type = "CASHBACK",
                title = "Google Pay",
                amount = 410.0,
                source = "Google Pay",
                cardId = null,
                status = "RECEIVED",
                expectedDate = "2026-08-25",
                receivedDate = "2026-08-25",
                referenceNumber = "",
                category = "Groceries",
                notes = ""
            ),
            CashbackRefundEntity(
                id = 5,
                type = "REFUND",
                title = "MakeMyTrip",
                amount = 4850.0,
                source = "MakeMyTrip",
                cardId = null,
                status = "RECEIVED",
                expectedDate = "2026-09-20",
                receivedDate = "2026-09-20",
                referenceNumber = "",
                category = "Travel",
                notes = ""
            ),
            CashbackRefundEntity(
                id = 6,
                type = "REFUND",
                title = "Zomato",
                amount = 420.0,
                source = "Zomato",
                cardId = null,
                status = "RECEIVED",
                expectedDate = "2026-09-14",
                receivedDate = "2026-09-14",
                referenceNumber = "",
                category = "Dining",
                notes = ""
            ),
            CashbackRefundEntity(
                id = 7,
                type = "REFUND",
                title = "Amazon",
                amount = 2299.0,
                source = "Amazon",
                cardId = null,
                status = "RECEIVED",
                expectedDate = "2026-08-10",
                receivedDate = "2026-08-10",
                referenceNumber = "",
                category = "Shopping",
                notes = ""
            )
        )
    }
}
