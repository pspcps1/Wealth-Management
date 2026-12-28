package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.CashbackRefundDao
import com.example.data.local.dao.CreditCardDao
import com.example.data.local.dao.ExpenseDao
import com.example.data.local.dao.InsuranceDao
import com.example.data.local.dao.LoanDao
import com.example.data.local.dao.PortfolioDao
import com.example.data.local.entity.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        InvestmentTrade::class, DocumentPart::class,
        CategoryEntity::class,
        IncomeReceipt::class,
        Investor::class,
        SalarySlip::class,
        TaxPlan::class,
        AssetEntity::class,
        MonthlySnapshotEntity::class,
        AssetMonthlyValueEntity::class,
        ExpenseCategoryEntity::class,
        ExpenseEntity::class,
        PortfolioViewEntity::class,
        RecurringCashFlowEntity::class,
        LoanEntity::class,
        InsuranceEntity::class,
        CreditCardEntity::class,
        CreditCardStatementEntity::class,
        CashbackRefundEntity::class
    ],
    version = 13,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun portfolioDao(): PortfolioDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun loanDao(): LoanDao
    abstract fun insuranceDao(): InsuranceDao
    abstract fun creditCardDao(): CreditCardDao
    abstract fun cashbackRefundDao(): CashbackRefundDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE assets ADD COLUMN interestRate REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE assets ADD COLUMN payoutFrequency TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("ALTER TABLE assets ADD COLUMN payoutType TEXT NOT NULL DEFAULT 'CUMULATIVE'")
                db.execSQL("ALTER TABLE assets ADD COLUMN principalPayoutPercent REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE assets ADD COLUMN principalPayoutFrequency TEXT NOT NULL DEFAULT 'QUARTERLY'")
                db.execSQL("ALTER TABLE assets ADD COLUMN maturityDate TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE assets ADD COLUMN compoundingFrequency TEXT NOT NULL DEFAULT 'QUARTERLY'")
                db.execSQL("ALTER TABLE assets ADD COLUMN installmentAmount REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE assets ADD COLUMN installmentFrequency TEXT NOT NULL DEFAULT 'MONTHLY'")
                db.execSQL("ALTER TABLE assets ADD COLUMN tenureMonths INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE recurring_cash_flows ADD COLUMN frequency TEXT NOT NULL DEFAULT 'MONTHLY'")
                db.execSQL("ALTER TABLE recurring_cash_flows ADD COLUMN installmentAmount REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE recurring_cash_flows ADD COLUMN interestRate REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE recurring_cash_flows ADD COLUMN principalPayoutPercent REAL NOT NULL DEFAULT 0.0")
            }
        }

        private val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS credit_cards (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        bankName TEXT NOT NULL,
                        cardName TEXT NOT NULL,
                        cardType TEXT NOT NULL,
                        last4Digits TEXT NOT NULL,
                        creditLimit REAL NOT NULL,
                        availableLimit REAL NOT NULL,
                        totalDue REAL NOT NULL,
                        minDue REAL NOT NULL,
                        dueDate TEXT NOT NULL,
                        statementDate TEXT NOT NULL,
                        billingCycleDay INTEGER NOT NULL,
                        paymentDueDays INTEGER NOT NULL,
                        savedPassword TEXT NOT NULL,
                        cardNetwork TEXT NOT NULL,
                        colorHex TEXT NOT NULL,
                        isActive INTEGER NOT NULL,
                        notes TEXT NOT NULL
                    )
                """.trimIndent())

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS credit_card_statements (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        cardId INTEGER NOT NULL,
                        statementDate TEXT NOT NULL,
                        dueDate TEXT NOT NULL,
                        totalDue REAL NOT NULL,
                        minDue REAL NOT NULL,
                        spends REAL NOT NULL,
                        payments REAL NOT NULL,
                        cashbackEarned REAL NOT NULL,
                        rewardPoints INTEGER NOT NULL,
                        availableLimit REAL NOT NULL,
                        totalCreditLimit REAL NOT NULL,
                        fileName TEXT NOT NULL,
                        isPaid INTEGER NOT NULL,
                        paidDate TEXT,
                        paidAmount REAL,
                        notes TEXT NOT NULL,
                        FOREIGN KEY(cardId) REFERENCES credit_cards(id) ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_credit_card_statements_cardId ON credit_card_statements(cardId)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS cashback_refunds (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        type TEXT NOT NULL,
                        title TEXT NOT NULL,
                        amount REAL NOT NULL,
                        source TEXT NOT NULL,
                        cardId INTEGER,
                        status TEXT NOT NULL,
                        expectedDate TEXT NOT NULL,
                        receivedDate TEXT,
                        referenceNumber TEXT NOT NULL,
                        category TEXT NOT NULL,
                        notes TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }

        private val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE monthly_snapshots ADD COLUMN isReviewed INTEGER NOT NULL DEFAULT 1")
            }
        }

        internal val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE assets ADD COLUMN ownerId TEXT NOT NULL DEFAULT 'self'")
                db.execSQL("CREATE TABLE investors (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL)")
                db.execSQL("""CREATE TABLE salary_slips (ownerId TEXT NOT NULL, month TEXT NOT NULL,
                    gross REAL NOT NULL, tds REAL NOT NULL, employeePf REAL NOT NULL, PRIMARY KEY(ownerId, month))""")
                db.execSQL("""CREATE TABLE tax_plans (ownerId TEXT NOT NULL, year INTEGER NOT NULL,
                    annualSalary REAL NOT NULL, extra80C REAL NOT NULL, nps REAL NOT NULL,
                    health REAL NOT NULL, hra REAL NOT NULL, homeInterest REAL NOT NULL,
                    otherIncome REAL NOT NULL, otherTaxPaid REAL NOT NULL, age INTEGER NOT NULL,
                    PRIMARY KEY(ownerId, year))""")
                db.execSQL("ALTER TABLE assets ADD COLUMN faceValue REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE assets ADD COLUMN firstCouponDate TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE assets ADD COLUMN tdsPercent REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE assets ADD COLUMN dayCount TEXT NOT NULL DEFAULT 'PERIODIC'")
                db.execSQL("""CREATE TABLE income_receipts (
                    id TEXT NOT NULL PRIMARY KEY, assetId INTEGER NOT NULL, dueDate TEXT NOT NULL,
                    receivedDate TEXT NOT NULL, kind TEXT NOT NULL, gross REAL NOT NULL,
                    tds REAL NOT NULL, principal REAL NOT NULL)""")
            }
        }

        internal val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE salary_slips ADD COLUMN professionalTax REAL")
                db.execSQL("ALTER TABLE salary_slips ADD COLUMN takeHome REAL")
                db.execSQL("ALTER TABLE salary_slips ADD COLUMN meal REAL")
            }
        }

        internal val MIGRATION_11_12 = object : androidx.room.migration.Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE investment_trades (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, assetId INTEGER NOT NULL, date TEXT NOT NULL, amount REAL NOT NULL)")
                db.execSQL("CREATE TABLE documents (record TEXT NOT NULL, part INTEGER NOT NULL, content TEXT NOT NULL, PRIMARY KEY(record, part))")
            }
        }

        internal val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("expenses", "loans", "credit_cards", "insurance_policies", "cashback_refunds",
                    "recurring_cash_flows").forEach { table ->
                    db.execSQL("ALTER TABLE $table ADD COLUMN ownerId TEXT NOT NULL DEFAULT 'self'")
                }
                db.execSQL("""UPDATE recurring_cash_flows SET ownerId =
                    COALESCE((SELECT ownerId FROM assets WHERE assets.id = recurring_cash_flows.assetId), 'self')""")
            }
        }

        internal val MIGRATION_12_13 = object : androidx.room.migration.Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE asset_monthly_values ADD COLUMN statementXirr REAL")
                db.execSQL("ALTER TABLE asset_monthly_values ADD COLUMN statementAsOf TEXT")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE?.let { return@synchronized it }
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "wealth_portfolio_tracker.db"
                )
                    .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13)
                    .build()
                INSTANCE = instance
                
                instance
            }
        }
    }
}
