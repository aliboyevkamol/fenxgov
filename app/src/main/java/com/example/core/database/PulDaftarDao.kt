package com.example.core.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PulDaftarDao {
    // Users & Auth
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUser(user: UserEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUser(user: UserEntity)

    @Update
    suspend fun updateUser(user: UserEntity)

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun getUserById(id: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    fun observeUserById(id: String): Flow<UserEntity?>

    @Query("SELECT * FROM users WHERE phone = :contact OR lower(email) = lower(:contact) LIMIT 1")
    suspend fun findUserByContact(contact: String): UserEntity?

    @Query("SELECT * FROM users")
    suspend fun getAllUsersForLookup(): List<UserEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOtp(otp: OtpChallengeEntity)

    @Query("SELECT * FROM otp_challenges WHERE target = :target AND purpose = :purpose ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLatestOtp(target: String, purpose: String): OtpChallengeEntity?

    @Update
    suspend fun updateOtp(otp: OtpChallengeEntity)

    // Businesses & Branches
    @Query("SELECT * FROM businesses ORDER BY createdAt ASC")
    fun observeBusinesses(): Flow<List<BusinessEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBusiness(business: BusinessEntity)

    @Query("SELECT * FROM branches WHERE businessId = :businessId ORDER BY isMain DESC, name ASC")
    fun observeBranches(businessId: String): Flow<List<BranchEntity>>

    @Query("SELECT * FROM branches ORDER BY isMain DESC, name ASC")
    fun observeAllBranches(): Flow<List<BranchEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBranch(branch: BranchEntity)

    // Wallets
    @Query("SELECT * FROM wallets WHERE scope = :scope ORDER BY createdAt ASC")
    fun observeWalletsByScope(scope: String): Flow<List<WalletEntity>>

    @Query("SELECT * FROM wallets ORDER BY scope ASC, createdAt ASC")
    fun observeAllWallets(): Flow<List<WalletEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWallet(wallet: WalletEntity)

    @Query("SELECT * FROM wallets WHERE scope = :scope LIMIT 1")
    suspend fun getFirstWallet(scope: String): WalletEntity?

    @Query("SELECT * FROM wallets WHERE scope = 'BUSINESS' AND businessId = :businessId AND isArchived = 0 ORDER BY createdAt ASC LIMIT 1")
    suspend fun getFirstWalletForBusiness(businessId: String): WalletEntity?

    @Query("SELECT * FROM wallets WHERE id = :id LIMIT 1")
    suspend fun getWalletById(id: String): WalletEntity?

    // Transactions
    @Query("SELECT * FROM financial_transactions WHERE scope = :scope AND status = 'COMPLETED' ORDER BY occurredAt DESC")
    fun observeTransactionsByScope(scope: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM financial_transactions WHERE status = 'COMPLETED' ORDER BY occurredAt DESC")
    fun observeAllTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM financial_transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: String): TransactionEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTransaction(tx: TransactionEntity): Long

    @Query("UPDATE financial_transactions SET status = 'VOIDED' WHERE id = :id")
    suspend fun voidTransaction(id: String)

    // Products
    @Query("SELECT * FROM products WHERE active = 1 ORDER BY name ASC")
    fun observeProducts(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
    suspend fun getProductById(id: String): ProductEntity?

    @Query("SELECT * FROM products WHERE barcode = :barcode AND barcode != '' LIMIT 1")
    suspend fun findProductByBarcode(barcode: String): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProduct(product: ProductEntity)

    @Query("UPDATE products SET active = 0 WHERE id = :id")
    suspend fun archiveProduct(id: String)

    // Stock Batches & Movements
    @Query("SELECT * FROM stock_batches ORDER BY CASE WHEN expiryDate IS NULL THEN 1 ELSE 0 END, expiryDate ASC, createdAt ASC")
    fun observeAllBatches(): Flow<List<StockBatchEntity>>

    @Query("SELECT * FROM stock_batches WHERE productId = :productId AND branchId = :branchId AND qtyRemaining > 0 ORDER BY CASE WHEN expiryDate IS NULL THEN 1 ELSE 0 END, expiryDate ASC, createdAt ASC")
    suspend fun getAvailableBatchesFefo(productId: String, branchId: String): List<StockBatchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBatch(batch: StockBatchEntity)

    @Update
    suspend fun updateBatch(batch: StockBatchEntity)

    @Query("SELECT * FROM stock_movements ORDER BY createdAt DESC LIMIT 250")
    fun observeStockMovements(): Flow<List<StockMovementEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStockMovement(movement: StockMovementEntity): Long

    // Sales
    @Query("SELECT * FROM sales ORDER BY createdAt DESC")
    fun observeSales(): Flow<List<SaleEntity>>

    @Query("SELECT * FROM sales WHERE id = :id LIMIT 1")
    suspend fun getSaleById(id: String): SaleEntity?

    @Query("SELECT * FROM sale_items WHERE saleId = :saleId")
    suspend fun getSaleItems(saleId: String): List<SaleItemEntity>

    @Query("SELECT * FROM sale_items")
    fun observeAllSaleItems(): Flow<List<SaleItemEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSale(sale: SaleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSaleItems(items: List<SaleItemEntity>)

    @Query("UPDATE sales SET status = 'REFUNDED' WHERE id = :saleId")
    suspend fun markSaleRefunded(saleId: String)

    // Purchases
    @Query("SELECT * FROM purchases ORDER BY createdAt DESC")
    fun observePurchases(): Flow<List<PurchaseEntity>>

    @Query("SELECT * FROM purchase_items WHERE purchaseId = :purchaseId")
    suspend fun getPurchaseItems(purchaseId: String): List<PurchaseItemEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPurchase(purchase: PurchaseEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPurchaseItems(items: List<PurchaseItemEntity>)

    // Contacts
    @Query("SELECT * FROM contacts ORDER BY name ASC")
    fun observeContacts(): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE id = :id LIMIT 1")
    suspend fun getContactById(id: String): ContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContact(contact: ContactEntity)

    // Debts & Repayments
    @Query("SELECT * FROM debts ORDER BY createdAt DESC")
    fun observeDebts(): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts WHERE id = :id LIMIT 1")
    suspend fun getDebtById(id: String): DebtEntity?

    @Query("SELECT * FROM debts WHERE refType = :refType AND refId = :refId")
    suspend fun getDebtsByRef(refType: String, refId: String): List<DebtEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDebt(debt: DebtEntity)

    @Query("SELECT * FROM debt_repayments ORDER BY paidAt DESC")
    fun observeAllRepayments(): Flow<List<DebtRepaymentEntity>>

    @Query("SELECT * FROM debt_repayments WHERE debtId = :debtId ORDER BY paidAt DESC")
    suspend fun getRepaymentsForDebt(debtId: String): List<DebtRepaymentEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRepayment(repayment: DebtRepaymentEntity): Long

    // Roles & Employees
    @Query("SELECT * FROM roles ORDER BY isSystem DESC, name ASC")
    fun observeRoles(): Flow<List<RoleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRole(role: RoleEntity)

    @Query("SELECT * FROM employees ORDER BY createdAt DESC")
    fun observeEmployees(): Flow<List<EmployeeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEmployee(employee: EmployeeEntity)

    // Notifications, Audit, Sync
    @Query("SELECT * FROM app_notifications ORDER BY createdAt DESC")
    fun observeNotifications(): Flow<List<NotificationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotification(notification: NotificationEntity)

    @Query("UPDATE app_notifications SET isRead = 1 WHERE id = :id")
    suspend fun markNotificationRead(id: String)

    @Query("UPDATE app_notifications SET isRead = 1")
    suspend fun markAllNotificationsRead()

    @Query("SELECT * FROM audit_logs ORDER BY createdAt DESC LIMIT 200")
    fun observeAuditLogs(): Flow<List<AuditLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLog(log: AuditLogEntity)

    @Query("SELECT * FROM sync_queue ORDER BY createdAt DESC")
    fun observeSyncQueue(): Flow<List<SyncQueueEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueSync(item: SyncQueueEntity)

    @Query("UPDATE sync_queue SET status = 'SYNCED' WHERE status = 'PENDING'")
    suspend fun markAllPendingSynced()

    @Query("SELECT COUNT(*) FROM sync_queue WHERE status = 'PENDING'")
    fun observePendingSyncCount(): Flow<Int>

    @Query("DELETE FROM app_notifications WHERE type = 'LOW_STOCK' AND title = :title AND isRead = 0")
    suspend fun clearDuplicateNotification(title: String)

    // Clear all local cache tables if requested
    @Query("SELECT COUNT(*) FROM users")
    suspend fun countUsers(): Int

    // ==================== PHASE 1 — PERSONAL FINANCE (Budgets, Savings, Recurring, Categories) ====================
    @Query("SELECT * FROM personal_budgets WHERE ownerId = :ownerId AND isActive = 1 ORDER BY createdAt DESC")
    fun observeBudgets(ownerId: String): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM personal_budgets WHERE isActive = 1 ORDER BY createdAt DESC")
    fun observeAllBudgets(): Flow<List<BudgetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBudget(budget: BudgetEntity)

    @Query("SELECT * FROM personal_budgets WHERE id = :id LIMIT 1")
    suspend fun getBudgetById(id: String): BudgetEntity?

    @Query("UPDATE personal_budgets SET isActive = 0 WHERE id = :id")
    suspend fun deactivateBudget(id: String)

    @Query("SELECT * FROM savings_goals WHERE id = :id LIMIT 1")
    suspend fun getSavingsGoalById(id: String): SavingsGoalEntity?

    @Query("SELECT * FROM savings_goals WHERE status != 'ARCHIVED' ORDER BY createdAt DESC")
    fun observeAllSavingsGoals(): Flow<List<SavingsGoalEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSavingsGoal(goal: SavingsGoalEntity)

    @Query("SELECT * FROM savings_contributions ORDER BY createdAt DESC")
    fun observeAllSavingsContributions(): Flow<List<SavingsContributionEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSavingsContribution(contribution: SavingsContributionEntity): Long

    @Query("SELECT * FROM recurring_transactions WHERE id = :id LIMIT 1")
    suspend fun getRecurringById(id: String): RecurringTransactionEntity?

    @Query("SELECT * FROM recurring_transactions WHERE isActive = 1 ORDER BY nextRunAt ASC")
    fun observeAllRecurring(): Flow<List<RecurringTransactionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecurring(item: RecurringTransactionEntity)

    @Query("UPDATE recurring_transactions SET isActive = 0 WHERE id = :id")
    suspend fun deactivateRecurring(id: String)

    @Query("SELECT * FROM custom_categories WHERE isActive = 1 ORDER BY name ASC")
    fun observeAllCustomCategories(): Flow<List<CustomCategoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomCategory(category: CustomCategoryEntity)

    @Query("UPDATE custom_categories SET isActive = 0 WHERE id = :id")
    suspend fun deactivateCustomCategory(id: String)

    // ==================== PHASE 2 — SERVICE BUSINESS ====================
    @Query("SELECT * FROM service_items WHERE isActive = 1 ORDER BY name ASC")
    fun observeAllServices(): Flow<List<ServiceItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertService(service: ServiceItemEntity)

    @Query("UPDATE service_items SET isActive = 0 WHERE id = :id")
    suspend fun archiveService(id: String)

    @Query("UPDATE wallets SET isArchived = 1, isActive = 0 WHERE id = :id")
    suspend fun archiveWallet(id: String)

    @Query("UPDATE recurring_transactions SET isPaused = :paused WHERE id = :id")
    suspend fun setRecurringPaused(id: String, paused: Boolean)

    @Query("UPDATE sync_queue SET attempts = attempts + 1, lastError = :error WHERE status = 'PENDING'")
    suspend fun recordSyncAttemptFailure(error: String)

    @Query("SELECT * FROM sync_queue WHERE status IN ('PENDING', 'FAILED') AND ownerUserId = :ownerUserId ORDER BY createdAt ASC LIMIT :limit")
    suspend fun getPendingSyncItems(ownerUserId: String, limit: Int = 100): List<SyncQueueEntity>

    @Query("SELECT * FROM sync_queue WHERE idempotencyKey = :key LIMIT 1")
    suspend fun getSyncQueueByKey(key: String): SyncQueueEntity?

    @Query("SELECT * FROM sync_queue WHERE entityType = :entityType AND entityId = :entityId AND status IN ('PENDING', 'PROCESSING', 'FAILED', 'CONFLICT') ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getPendingSyncForEntity(entityType: String, entityId: String): SyncQueueEntity?

    @Query("UPDATE sync_queue SET status = 'PROCESSING', updatedAt = :now WHERE idempotencyKey IN (:keys)")
    suspend fun markProcessingByKeys(keys: List<String>, now: Long = System.currentTimeMillis())

    @Query("UPDATE sync_queue SET status = 'PENDING', updatedAt = :now WHERE status = 'PROCESSING'")
    suspend fun resetStuckProcessing(now: Long = System.currentTimeMillis())

    @Query("UPDATE sync_queue SET status = 'SYNCED', lastError = NULL, updatedAt = :now WHERE idempotencyKey IN (:keys)")
    suspend fun markSyncedByKeys(keys: List<String>, now: Long = System.currentTimeMillis())

    @Query("UPDATE sync_queue SET status = 'CONFLICT', lastError = :message, updatedAt = :now WHERE idempotencyKey IN (:keys)")
    suspend fun markConflictByKeys(keys: List<String>, message: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE sync_queue SET status = 'FAILED', attempts = attempts + 1, lastError = :error, updatedAt = :now WHERE idempotencyKey IN (:keys)")
    suspend fun recordSyncFailureByKeys(keys: List<String>, error: String, now: Long = System.currentTimeMillis())

    @Query("SELECT * FROM service_orders ORDER BY createdAt DESC")
    fun observeAllServiceOrders(): Flow<List<ServiceOrderEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertServiceOrder(order: ServiceOrderEntity): Long

    @Query("UPDATE service_orders SET status = :status, paidAmount = :paidAmount WHERE id = :orderId")
    suspend fun updateServiceOrderStatus(orderId: String, status: String, paidAmount: Long)

    @Query("SELECT * FROM service_orders WHERE id = :orderId LIMIT 1")
    suspend fun getServiceOrderById(orderId: String): ServiceOrderEntity?

    @Query("SELECT * FROM sync_conflicts WHERE resolutionStatus = 'OPEN' ORDER BY createdAt DESC")
    fun observeOpenSyncConflicts(): Flow<List<SyncConflictEntity>>

    @Query("SELECT * FROM sync_conflicts ORDER BY createdAt DESC")
    fun observeAllSyncConflicts(): Flow<List<SyncConflictEntity>>

    @Query("SELECT * FROM sync_conflicts WHERE id = :id LIMIT 1")
    suspend fun getSyncConflictById(id: String): SyncConflictEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSyncConflict(conflict: SyncConflictEntity): Long

    @Query("UPDATE sync_conflicts SET resolutionStatus = :status WHERE id = :id")
    suspend fun resolveSyncConflict(id: String, status: String)
}
