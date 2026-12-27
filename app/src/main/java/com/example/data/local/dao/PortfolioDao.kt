package com.example.data.local.dao

import androidx.room.*
import com.example.data.local.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PortfolioDao {
    @Query("SELECT * FROM investment_trades ORDER BY date, id")
    fun trades(): Flow<List<InvestmentTrade>>
    @Query("SELECT * FROM investment_trades ORDER BY date, id")
    suspend fun tradeList(): List<InvestmentTrade>
    @Insert suspend fun insertTrades(rows: List<InvestmentTrade>)
    @Query("DELETE FROM investment_trades WHERE assetId=:asset AND substr(date,1,7)=:month")
    suspend fun removeTrades(asset: Long, month: String)
    @Query("DELETE FROM investment_trades WHERE assetId=:id")
    suspend fun clearAssetTrades(id: Long)
    @Query("DELETE FROM investment_trades WHERE substr(date,1,7)=:month")
    suspend fun clearMonthTrades(month: String)
    @Query("DELETE FROM investment_trades")
    suspend fun clearTrades()
    @Query("DELETE FROM documents")
    suspend fun clearDocuments()
    @Query("SELECT DISTINCT record FROM documents ORDER BY record")
    fun documents(): Flow<List<String>>
    @Query("DELETE FROM documents WHERE record=:record")
    suspend fun removeDocument(record: String)
    @Query("SELECT * FROM documents WHERE record=:record ORDER BY part")
    suspend fun document(record: String): List<DocumentPart>
    @Insert suspend fun insertPart(part: DocumentPart)

    @Query("SELECT * FROM income_receipts ORDER BY receivedDate DESC, id")
    fun observeReceipts(): Flow<List<IncomeReceipt>>

    @Query("SELECT * FROM income_receipts")
    suspend fun receipts(): List<IncomeReceipt>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveReceipt(receipt: IncomeReceipt)

    @Delete
    suspend fun deleteReceipt(receipt: IncomeReceipt)

    @Query("DELETE FROM income_receipts WHERE assetId = :assetId")
    suspend fun deleteReceipts(assetId: Long)

    @Query("DELETE FROM income_receipts")
    suspend fun clearReceipts()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun ensureSelf(investor: Investor)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveInvestor(investor: Investor)

    @Query("SELECT * FROM investors ORDER BY id = 'self' DESC, name")
    fun investors(): Flow<List<Investor>>

    @Query("UPDATE assets SET ownerId = :ownerId WHERE id = :assetId")
    suspend fun assignAsset(assetId: Long, ownerId: String)

    @Query("UPDATE recurring_cash_flows SET ownerId = :ownerId WHERE assetId = :assetId")
    suspend fun assignFlows(assetId: Long, ownerId: String)

    @Transaction
    suspend fun assign(assetId: Long, ownerId: String) {
        assignAsset(assetId, ownerId)
        assignFlows(assetId, ownerId)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSlip(slip: SalarySlip)

    @Delete
    suspend fun deleteSlip(slip: SalarySlip)

    @Query("SELECT * FROM salary_slips ORDER BY month DESC")
    fun slips(): Flow<List<SalarySlip>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePlan(plan: TaxPlan)

    @Query("SELECT * FROM tax_plans")
    fun plans(): Flow<List<TaxPlan>>

    @Query("DELETE FROM investors")
    suspend fun clearInvestors()

    @Query("DELETE FROM salary_slips")
    suspend fun clearSlips()

    @Query("DELETE FROM tax_plans")
    suspend fun clearPlans()

    // Categories
    @Query("SELECT * FROM categories ORDER BY orderIndex ASC, name ASC")
    fun getAllCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY orderIndex ASC, name ASC")
    suspend fun getAllCategoriesList(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getCategoryById(id: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: CategoryEntity)

    @Update
    suspend fun updateCategory(category: CategoryEntity)

    @Delete
    suspend fun deleteCategory(category: CategoryEntity)

    // Assets
    @Query("SELECT * FROM assets ORDER BY id ASC")
    fun getAllAssets(): Flow<List<AssetEntity>>

    @Query("SELECT * FROM assets WHERE status = 'ACTIVE' ORDER BY id ASC")
    fun getActiveAssets(): Flow<List<AssetEntity>>

    @Query("SELECT * FROM assets WHERE categoryId = :categoryId ORDER BY id ASC")
    fun getAssetsByCategory(categoryId: String): Flow<List<AssetEntity>>

    @Query("SELECT * FROM assets")
    suspend fun getAllAssetsList(): List<AssetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAsset(asset: AssetEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAssets(assets: List<AssetEntity>)

    @Update
    suspend fun updateAsset(asset: AssetEntity)

    @Delete
    suspend fun deleteAsset(asset: AssetEntity)

    @Query("DELETE FROM assets WHERE id = :assetId")
    suspend fun deleteAssetById(assetId: Long)

    // Snapshots
    @Query("SELECT * FROM monthly_snapshots ORDER BY year ASC, month ASC")
    fun getAllSnapshots(): Flow<List<MonthlySnapshotEntity>>

    @Query("SELECT * FROM monthly_snapshots ORDER BY year ASC, month ASC")
    suspend fun getAllSnapshotsList(): List<MonthlySnapshotEntity>

    @Query("SELECT * FROM monthly_snapshots WHERE id = :id")
    suspend fun getSnapshotById(id: String): MonthlySnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSnapshot(snapshot: MonthlySnapshotEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSnapshots(snapshots: List<MonthlySnapshotEntity>)

    @Delete
    suspend fun deleteSnapshot(snapshot: MonthlySnapshotEntity)

    @Query("DELETE FROM monthly_snapshots WHERE id = :snapshotId")
    suspend fun deleteSnapshotById(snapshotId: String)

    @Query("UPDATE monthly_snapshots SET isReviewed = 1, updatedAt = :updatedAt WHERE id = :snapshotId")
    suspend fun markSnapshotReviewed(snapshotId: String, updatedAt: Long = System.currentTimeMillis())

    // Asset Monthly Values
    @Query("SELECT * FROM asset_monthly_values WHERE snapshotId = :snapshotId")
    fun getValuesBySnapshot(snapshotId: String): Flow<List<AssetMonthlyValueEntity>>

    @Query("SELECT * FROM asset_monthly_values WHERE snapshotId = :snapshotId")
    suspend fun getValuesBySnapshotList(snapshotId: String): List<AssetMonthlyValueEntity>

    @Query("SELECT * FROM asset_monthly_values WHERE assetId = :assetId ORDER BY snapshotId ASC")
    fun getValuesByAsset(assetId: Long): Flow<List<AssetMonthlyValueEntity>>

    @Query("SELECT * FROM asset_monthly_values")
    fun getAllValues(): Flow<List<AssetMonthlyValueEntity>>

    @Query("SELECT * FROM asset_monthly_values")
    suspend fun getAllValuesList(): List<AssetMonthlyValueEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAssetValue(value: AssetMonthlyValueEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAssetValues(values: List<AssetMonthlyValueEntity>)

    @Query("DELETE FROM asset_monthly_values WHERE snapshotId = :snapshotId")
    suspend fun deleteValuesBySnapshot(snapshotId: String)

    @Query("DELETE FROM asset_monthly_values WHERE assetId = :assetId")
    suspend fun deleteValuesByAsset(assetId: Long)

    @Query("DELETE FROM asset_monthly_values WHERE assetId = :assetId AND snapshotId = :snapshotId")
    suspend fun deleteAssetMonthlyValue(assetId: Long, snapshotId: String)

    @Query("DELETE FROM asset_monthly_values")
    suspend fun clearAllAssetMonthlyValues()

    @Query("DELETE FROM monthly_snapshots")
    suspend fun clearAllSnapshots()

    @Query("DELETE FROM assets")
    suspend fun clearAllAssets()

    @Query("DELETE FROM recurring_cash_flows")
    suspend fun clearAllRecurringCashFlows()

    // Portfolio Views
    @Query("SELECT * FROM portfolio_views ORDER BY name ASC")
    fun getAllPortfolioViews(): Flow<List<PortfolioViewEntity>>

    @Query("SELECT * FROM portfolio_views")
    suspend fun getAllPortfolioViewsList(): List<PortfolioViewEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPortfolioView(view: PortfolioViewEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPortfolioViews(views: List<PortfolioViewEntity>)

    @Delete
    suspend fun deletePortfolioView(view: PortfolioViewEntity)

    // Recurring Cash Flows & SIPs
    @Query("SELECT * FROM recurring_cash_flows ORDER BY isActive DESC, type ASC, name ASC")
    fun getAllRecurringCashFlows(): Flow<List<RecurringCashFlowEntity>>

    @Query("SELECT * FROM recurring_cash_flows ORDER BY isActive DESC, type ASC, name ASC")
    suspend fun getAllRecurringCashFlowsList(): List<RecurringCashFlowEntity>

    @Query("SELECT * FROM recurring_cash_flows WHERE assetId = :assetId")
    suspend fun getRecurringFlowsByAsset(assetId: Long): List<RecurringCashFlowEntity>

    @Query("SELECT * FROM recurring_cash_flows WHERE categoryId = :categoryId")
    suspend fun getRecurringFlowsByCategory(categoryId: String): List<RecurringCashFlowEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecurringCashFlow(flow: RecurringCashFlowEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecurringCashFlows(flows: List<RecurringCashFlowEntity>)

    @Update
    suspend fun updateRecurringCashFlow(flow: RecurringCashFlowEntity)

    @Delete
    suspend fun deleteRecurringCashFlow(flow: RecurringCashFlowEntity)
}
