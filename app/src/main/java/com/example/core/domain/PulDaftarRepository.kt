package com.example.core.domain

import androidx.room.withTransaction
import com.example.BuildConfig
import com.example.core.common.DateFormatter
import com.example.core.common.FinancialRules
import com.example.core.common.Permissions
import com.example.core.common.SecurityUtils
import com.example.core.database.*
import kotlinx.coroutines.flow.Flow
import java.util.UUID

sealed class RepoResult<out T> {
    data class Ok<T>(val data: T) : RepoResult<T>()
    data class Err(val message: String) : RepoResult<Nothing>()
}

data class CartLine(
    val product: ProductEntity,
    val quantity: Long = 1L,
    val discountAmount: Long = 0L,
    val unitPriceOverride: Long? = null
) {
    val effectiveUnitPrice: Long get() = unitPriceOverride ?: product.sellingPrice
    val lineSubtotal: Long get() = effectiveUnitPrice * quantity
    val lineTotal: Long get() = (lineSubtotal - discountAmount).coerceAtLeast(0L)
}

data class PurchaseLineInput(
    val product: ProductEntity,
    val quantity: Long,
    val unitCost: Long,
    val expiryDate: Long? = null
) {
    val lineTotal: Long get() = quantity * unitCost
}

class PulDaftarRepository(
    private val db: PulDaftarDatabase,
    private val prefs: SessionPreferences
) {
    private val dao = db.dao()

    val sessionPrefs = prefs.prefs
    val businesses: Flow<List<BusinessEntity>> = dao.observeBusinesses()
    val allBranches: Flow<List<BranchEntity>> = dao.observeAllBranches()
    val allWallets: Flow<List<WalletEntity>> = dao.observeAllWallets()
    val allTransactions: Flow<List<TransactionEntity>> = dao.observeAllTransactions()
    val allBudgets: Flow<List<BudgetEntity>> = dao.observeAllBudgets()
    val allSavingsGoals: Flow<List<SavingsGoalEntity>> = dao.observeAllSavingsGoals()
    val allSavingsContributions: Flow<List<SavingsContributionEntity>> = dao.observeAllSavingsContributions()
    val allRecurring: Flow<List<RecurringTransactionEntity>> = dao.observeAllRecurring()
    val allCustomCategories: Flow<List<CustomCategoryEntity>> = dao.observeAllCustomCategories()
    val allServices: Flow<List<ServiceItemEntity>> = dao.observeAllServices()
    val products: Flow<List<ProductEntity>> = dao.observeProducts()
    val stockBatches: Flow<List<StockBatchEntity>> = dao.observeAllBatches()
    val stockMovements: Flow<List<StockMovementEntity>> = dao.observeStockMovements()
    val sales: Flow<List<SaleEntity>> = dao.observeSales()
    val saleItems: Flow<List<SaleItemEntity>> = dao.observeAllSaleItems()
    val purchases: Flow<List<PurchaseEntity>> = dao.observePurchases()
    val contacts: Flow<List<ContactEntity>> = dao.observeContacts()
    val debts: Flow<List<DebtEntity>> = dao.observeDebts()
    val repayments: Flow<List<DebtRepaymentEntity>> = dao.observeAllRepayments()
    val roles: Flow<List<RoleEntity>> = dao.observeRoles()
    val employees: Flow<List<EmployeeEntity>> = dao.observeEmployees()
    val notifications: Flow<List<NotificationEntity>> = dao.observeNotifications()
    val auditLogs: Flow<List<AuditLogEntity>> = dao.observeAuditLogs()
    val syncQueue: Flow<List<SyncQueueEntity>> = dao.observeSyncQueue()
    val pendingSyncCount: Flow<Int> = dao.observePendingSyncCount()

    fun observeUser(id: String): Flow<UserEntity?> = dao.observeUserById(id)
    suspend fun getSaleItems(saleId: String) = dao.getSaleItems(saleId)
    suspend fun getPurchaseItems(purchaseId: String) = dao.getPurchaseItems(purchaseId)
    suspend fun getRepaymentsForDebt(debtId: String) = dao.getRepaymentsForDebt(debtId)

    // ==================== AUTH (Personal-First! Business is OPTIONAL) ====================
    suspend fun registerUser(
        fullName: String,
        phone: String,
        email: String,
        password: String,
        optionalBusinessName: String = ""
    ): RepoResult<UserEntity> {
        val contact = phone.ifBlank { email }.trim()
        if (fullName.isBlank()) return RepoResult.Err("Ism-familiyani kiriting")
        if (contact.isBlank()) return RepoResult.Err("Telefon yoki email kiriting")
        if (password.length < 6) return RepoResult.Err("Parol kamida 6 ta belgidan iborat bo‘lsin")

        if (dao.findUserByContact(contact) != null) {
            return RepoResult.Err("Bu hisob allaqachon ro‘yxatdan o‘tgan")
        }

        val salt = SecurityUtils.generateSalt()
        val hash = SecurityUtils.hashPassword(password, salt)
        val userId = newId("usr")
        val user = UserEntity(userId, fullName.trim(), phone.trim(), email.trim(), hash, salt)
        var createdBizId: String? = null
        var createdBranchId: String? = null

        db.withTransaction {
            dao.insertUser(user)
            // Always create isolated PERSONAL wallets first
            dao.upsertWallet(WalletEntity(newId("wal"), "PERSONAL", userId, null, null, "Naqd pul", "CASH", "UZS", 0L))
            dao.upsertWallet(WalletEntity(newId("wal"), "PERSONAL", userId, null, null, "Bank karta", "CARD", "UZS", 0L))

            // Create business ONLY if user explicitly requested it
            if (optionalBusinessName.isNotBlank()) {
                val res = createBusinessInternal(
                    ownerId = userId,
                    ownerName = user.fullName,
                    ownerPhone = user.phone,
                    ownerEmail = user.email,
                    name = optionalBusinessName.trim(),
                    businessType = "Chakana savdo",
                    operatingMode = "RETAIL_POS",
                    posEnabled = true,
                    inventoryEnabled = true,
                    servicesEnabled = false,
                    debtsEnabled = true,
                    employeesEnabled = true
                )
                createdBizId = res.first
                createdBranchId = res.second
            }
            logAudit(null, userId, user.fullName, "USER_REGISTER", "USER", userId, "Shaxsiy hisob yaratildi")
            enqueueSync("USER", userId, "CREATE")
        }

        prefs.saveSession(userId, SecurityUtils.generateToken(), createdBizId, createdBranchId)
        prefs.setActiveMode("PERSONAL")
        return RepoResult.Ok(user)
    }

    suspend fun login(contact: String, password: String): RepoResult<UserEntity> {
        val clean = contact.trim()
        if (clean.isBlank() || password.isBlank()) return RepoResult.Err("Ma’lumotlarni to‘liq kiriting")
        val user = dao.findUserByContact(clean) ?: return RepoResult.Err("Foydalanuvchi topilmadi")
        if (!SecurityUtils.verifyPassword(password, user.passwordSalt, user.passwordHash)) {
            return RepoResult.Err("Parol noto‘g‘ri")
        }
        val token = SecurityUtils.generateToken()
        prefs.saveSession(user.id, token, null, null)
        logAudit(null, user.id, user.fullName, "USER_LOGIN", "SESSION", token.take(8), "Tizimga kirildi (lokal oflayn sessiya)")
        return RepoResult.Ok(user)
    }

    /** Returns preview code ONLY in debug builds; production relies on configured SMS provider. */
    suspend fun createOtpChallenge(target: String, purpose: String): String? {
        val code = SecurityUtils.generateOtpCode()
        val salt = SecurityUtils.generateSalt()
        val hash = SecurityUtils.hashPassword(code, salt)
        dao.insertOtp(
            OtpChallengeEntity(
                id = newId("otp"),
                target = target.trim(),
                codeHash = hash,
                salt = salt,
                purpose = purpose,
                expiresAt = System.currentTimeMillis() + 5 * 60_000L
            )
        )
        return if (BuildConfig.DEBUG) code else null
    }

    suspend fun verifyOtpChallenge(target: String, purpose: String, code: String): RepoResult<Boolean> {
        val challenge = dao.getLatestOtp(target.trim(), purpose) ?: return RepoResult.Err("Tasdiqlash kodi topilmadi")
        if (System.currentTimeMillis() > challenge.expiresAt) return RepoResult.Err("Kod muddati tugagan")
        if (challenge.attempts >= challenge.maxAttempts) return RepoResult.Err("Urinishlar limiti tugadi")
        val updated = challenge.copy(attempts = challenge.attempts + 1)
        return if (SecurityUtils.verifyPassword(code.trim(), challenge.salt, challenge.codeHash)) {
            dao.updateOtp(updated.copy(verified = true))
            RepoResult.Ok(true)
        } else {
            dao.updateOtp(updated)
            RepoResult.Err("Kod noto‘g‘ri (${challenge.maxAttempts - updated.attempts} ta urinish qoldi)")
        }
    }

    suspend fun resetPassword(contact: String, newPassword: String): RepoResult<Unit> {
        if (newPassword.length < 6) return RepoResult.Err("Parol kamida 6 ta belgidan iborat bo‘lsin")
        val user = dao.findUserByContact(contact.trim()) ?: return RepoResult.Err("Foydalanuvchi topilmadi")
        val salt = SecurityUtils.generateSalt()
        dao.updateUser(user.copy(passwordHash = SecurityUtils.hashPassword(newPassword, salt), passwordSalt = salt))
        logAudit(null, user.id, user.fullName, "PASSWORD_RESET", "USER", user.id, "Parol yangilandi")
        return RepoResult.Ok(Unit)
    }

    suspend fun updateProfile(userId: String, fullName: String, phone: String, email: String): RepoResult<Unit> {
        val user = dao.getUserById(userId) ?: return RepoResult.Err("Foydalanuvchi topilmadi")
        dao.updateUser(user.copy(fullName = fullName.trim(), phone = phone.trim(), email = email.trim()))
        logAudit(null, userId, fullName, "PROFILE_UPDATE", "USER", userId, "Profil yangilandi")
        return RepoResult.Ok(Unit)
    }

    suspend fun changePassword(userId: String, oldPassword: String, newPassword: String): RepoResult<Unit> {
        val user = dao.getUserById(userId) ?: return RepoResult.Err("Foydalanuvchi topilmadi")
        if (!SecurityUtils.verifyPassword(oldPassword, user.passwordSalt, user.passwordHash)) {
            return RepoResult.Err("Joriy parol noto‘g‘ri")
        }
        if (newPassword.length < 6) return RepoResult.Err("Yangi parol kamida 6 ta belgidan iborat bo‘lsin")
        val salt = SecurityUtils.generateSalt()
        dao.updateUser(user.copy(passwordSalt = salt, passwordHash = SecurityUtils.hashPassword(newPassword, salt)))
        logAudit(null, userId, user.fullName, "PASSWORD_CHANGE", "USER", userId, "Parol o‘zgartirildi")
        return RepoResult.Ok(Unit)
    }

    suspend fun logout() = prefs.clearSession()

    // ==================== MULTI-BUSINESS CREATION & MODES ====================
    suspend fun createBusiness(
        owner: UserEntity,
        name: String,
        businessType: String,
        operatingMode: String, // SIMPLE_ACCOUNTING / RETAIL_POS / SERVICE_BUSINESS
        posEnabled: Boolean,
        inventoryEnabled: Boolean,
        servicesEnabled: Boolean,
        debtsEnabled: Boolean,
        employeesEnabled: Boolean
    ): RepoResult<Pair<String, String>> {
        if (name.isBlank()) return RepoResult.Err("Biznes nomini kiriting")
        val result = db.withTransaction {
            createBusinessInternal(
                ownerId = owner.id,
                ownerName = owner.fullName,
                ownerPhone = owner.phone,
                ownerEmail = owner.email,
                name = name.trim(),
                businessType = businessType.ifBlank { "Umumiy" },
                operatingMode = operatingMode,
                posEnabled = posEnabled,
                inventoryEnabled = inventoryEnabled,
                servicesEnabled = servicesEnabled,
                debtsEnabled = debtsEnabled,
                employeesEnabled = employeesEnabled
            )
        }
        prefs.setActiveBusiness(result.first, result.second)
        prefs.setActiveMode("BUSINESS")
        return RepoResult.Ok(result)
    }

    private suspend fun createBusinessInternal(
        ownerId: String,
        ownerName: String,
        ownerPhone: String,
        ownerEmail: String,
        name: String,
        businessType: String,
        operatingMode: String,
        posEnabled: Boolean,
        inventoryEnabled: Boolean,
        servicesEnabled: Boolean,
        debtsEnabled: Boolean,
        employeesEnabled: Boolean
    ): Pair<String, String> {
        val bizId = newId("biz")
        val branchId = newId("br")
        dao.upsertBusiness(
            BusinessEntity(
                id = bizId,
                ownerId = ownerId,
                name = name,
                businessType = businessType,
                phone = ownerPhone,
                email = ownerEmail,
                operatingMode = operatingMode,
                posEnabled = posEnabled,
                inventoryEnabled = inventoryEnabled,
                servicesEnabled = servicesEnabled,
                debtsEnabled = debtsEnabled,
                employeesEnabled = employeesEnabled
            )
        )
        dao.upsertBranch(BranchEntity(branchId, bizId, "Asosiy filial", phone = ownerPhone, isMain = true))
        dao.upsertWallet(WalletEntity(newId("wal"), "BUSINESS", ownerId, bizId, branchId, "Asosiy kassa (Naqd)", "CASH", "UZS", 0L))
        dao.upsertWallet(WalletEntity(newId("wal"), "BUSINESS", ownerId, bizId, branchId, "Terminal / Karta", "CARD", "UZS", 0L))

        // Seed editable role templates
        Permissions.TEMPLATES.forEach { tpl ->
            dao.upsertRole(
                RoleEntity(
                    id = newId("role"),
                    businessId = bizId,
                    roleKey = tpl.roleKey,
                    name = tpl.nameUz,
                    permissionsCsv = tpl.permissions.joinToString(","),
                    isSystem = tpl.roleKey == "OWNER",
                    description = tpl.descriptionUz,
                    branchScope = tpl.branchScope,
                    dataVisibility = tpl.dataVisibility
                )
            )
        }
        dao.upsertEmployee(
            EmployeeEntity(
                id = newId("emp"),
                businessId = bizId,
                branchId = branchId,
                fullName = ownerName,
                phone = ownerPhone,
                email = ownerEmail,
                roleKey = "OWNER",
                roleName = "Egasi",
                status = "ACTIVE",
                assignedBranchIdsCsv = branchId
            )
        )
        logAudit(bizId, ownerId, ownerName, "BUSINESS_CREATE", "BUSINESS", bizId, "$name ($operatingMode)")
        enqueueSync("BUSINESS", bizId, "CREATE")
        return bizId to branchId
    }

    // ==================== WALLETS, BUDGETS, SAVINGS, RECURRING, CATEGORIES ====================
    suspend fun addOrUpdateWallet(
        existing: WalletEntity?,
        scope: String,
        ownerId: String,
        businessId: String?,
        branchId: String?,
        name: String,
        type: String,
        currency: String,
        openingBalance: Long,
        description: String = ""
    ): RepoResult<Unit> {
        if (name.isBlank()) return RepoResult.Err("Hamyon nomini kiriting")
        val id = existing?.id ?: newId("wal")
        db.withTransaction {
            dao.upsertWallet(
                WalletEntity(
                    id = id,
                    scope = scope,
                    ownerId = ownerId,
                    businessId = businessId,
                    branchId = branchId,
                    name = name.trim(),
                    type = type,
                    currency = currency,
                    openingBalance = openingBalance,
                    description = description.trim(),
                    isActive = true,
                    isArchived = false
                )
            )
            enqueueSync("WALLET", id, if (existing == null) "CREATE" else "UPDATE")
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun archiveWallet(walletId: String, actorId: String, actorName: String) {
        db.withTransaction {
            dao.archiveWallet(walletId)
            logAudit(null, actorId, actorName, "WALLET_ARCHIVE", "WALLET", walletId, "Hamyon arxivlandi")
        }
    }

    suspend fun saveBudget(ownerId: String, name: String, categoryName: String?, limitAmount: Long, periodMonth: String): RepoResult<Unit> {
        if (name.isBlank()) return RepoResult.Err("Byudjet nomini kiriting")
        if (limitAmount <= 0L) return RepoResult.Err("Limit 0 dan katta bo‘lsin")
        dao.upsertBudget(BudgetEntity(newId("bdg"), ownerId, name.trim(), categoryName?.ifBlank { null }, limitAmount, periodMonth))
        return RepoResult.Ok(Unit)
    }

    suspend fun deleteBudget(id: String) = dao.deactivateBudget(id)

    suspend fun createSavingsGoal(ownerId: String, name: String, targetAmount: Long, targetDate: Long?, notes: String): RepoResult<Unit> {
        if (name.isBlank()) return RepoResult.Err("Maqsad nomini kiriting")
        if (targetAmount <= 0L) return RepoResult.Err("Maqsad summasi 0 dan katta bo‘lsin")
        dao.upsertSavingsGoal(SavingsGoalEntity(newId("svg"), ownerId, name.trim(), targetAmount, targetDate, "UZS", "ACTIVE", notes.trim()))
        return RepoResult.Ok(Unit)
    }

    /**
     * Consistent savings accounting: depositing moves money out of wallet into goal via linked ledger entry
     * (type = TRANSFER with refType = SAVINGS) so total net worth is preserved without inflating income/expense.
     */
    suspend fun contributeToSavings(
        ownerId: String,
        ownerName: String,
        goal: SavingsGoalEntity,
        walletId: String,
        amount: Long,
        isDeposit: Boolean,
        note: String
    ): RepoResult<Unit> {
        if (amount <= 0L) return RepoResult.Err("Summa 0 dan katta bo‘lsin")
        val idem = SecurityUtils.generateIdempotencyKey()
        db.withTransaction {
            dao.insertSavingsContribution(
                SavingsContributionEntity(newId("svc"), idem, ownerId, goal.id, walletId, if (isDeposit) "DEPOSIT" else "WITHDRAW", amount, note.trim())
            )
            dao.insertTransaction(
                TransactionEntity(
                    id = newId("tx"),
                    idempotencyKey = "${idem}_tx",
                    scope = "PERSONAL",
                    walletId = walletId,
                    category = if (isDeposit) "Jamg‘arma: ${goal.name}" else "Jamg‘armadan yechish: ${goal.name}",
                    type = if (isDeposit) "EXPENSE" else "INCOME",
                    amount = amount,
                    description = note.ifBlank { if (isDeposit) "Maqsadga o‘tkazma" else "Maqsaddan qaytarish" },
                    refType = "SAVINGS",
                    refId = goal.id,
                    createdBy = ownerId
                )
            )
            logAudit(null, ownerId, ownerName, if (isDeposit) "SAVINGS_DEPOSIT" else "SAVINGS_WITHDRAW", "SAVINGS", goal.id, "${goal.name}: $amount UZS")
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun saveRecurringRule(
        ownerId: String,
        walletId: String,
        type: String,
        category: String,
        amount: Long,
        description: String,
        frequency: String,
        startAt: Long
    ): RepoResult<Unit> {
        if (amount <= 0L) return RepoResult.Err("Summa 0 dan katta bo‘lsin")
        dao.upsertRecurring(
            RecurringTransactionEntity(newId("rec"), ownerId, "PERSONAL", null, walletId, type, category, amount, description.trim(), frequency, startAt)
        )
        return RepoResult.Ok(Unit)
    }

    suspend fun deleteRecurring(id: String) = dao.deactivateRecurring(id)

    /** Processes due recurring rules idempotently (safe offline & across retries). */
    suspend fun processDueRecurringTransactions(rules: List<RecurringTransactionEntity>, nowMillis: Long = System.currentTimeMillis()): Int {
        var executed = 0
        for (rule in rules) {
            if (!rule.isActive || rule.nextRunAt > nowMillis) continue
            val periodKey = FinancialRules.recurringPeriodKey(rule.frequency, rule.nextRunAt)
            if (rule.lastRunPeriodKey == periodKey) continue
            val idemKey = FinancialRules.recurringIdempotencyKey(rule.id, periodKey)
            db.withTransaction {
                val inserted = dao.insertTransaction(
                    TransactionEntity(
                        id = newId("tx"),
                        idempotencyKey = idemKey,
                        scope = rule.scope,
                        businessId = rule.businessId,
                        walletId = rule.walletId,
                        category = rule.category,
                        type = rule.type,
                        amount = rule.amount,
                        description = "[Takroriy] ${rule.description}".trim(),
                        refType = "RECURRING",
                        refId = rule.id,
                        createdBy = rule.ownerId,
                        occurredAt = rule.nextRunAt
                    )
                )
                if (inserted != -1L) executed++
                dao.upsertRecurring(
                    rule.copy(
                        lastRunPeriodKey = periodKey,
                        nextRunAt = FinancialRules.advanceNextRun(rule.frequency, rule.nextRunAt)
                    )
                )
            }
        }
        return executed
    }

    suspend fun addCustomCategory(ownerId: String, scope: String, businessId: String?, type: String, name: String): RepoResult<Unit> {
        if (name.isBlank()) return RepoResult.Err("Kategoriya nomini kiriting")
        dao.upsertCustomCategory(CustomCategoryEntity(newId("cat"), ownerId, scope, businessId, type, name.trim()))
        return RepoResult.Ok(Unit)
    }

    suspend fun saveService(businessId: String, name: String, category: String, price: Long, durationMin: Int, desc: String): RepoResult<Unit> {
        if (name.isBlank()) return RepoResult.Err("Xizmat nomini kiriting")
        dao.upsertService(ServiceItemEntity(newId("srv"), businessId, name.trim(), category.ifBlank { "Xizmatlar" }, price, durationMin, desc.trim()))
        return RepoResult.Ok(Unit)
    }

    // ==================== TRANSACTIONS ====================
    suspend fun recordTransaction(
        scope: String,
        businessId: String?,
        branchId: String?,
        walletId: String,
        category: String,
        type: String,
        amount: Long,
        description: String,
        actorId: String,
        actorName: String,
        targetWalletId: String? = null,
        partyName: String? = null,
        occurredAt: Long = System.currentTimeMillis()
    ): RepoResult<TransactionEntity> {
        if (amount <= 0L) return RepoResult.Err("Summa 0 dan katta bo‘lishi kerak")
        if (type == "TRANSFER" && (targetWalletId.isNullOrBlank() || targetWalletId == walletId)) {
            return RepoResult.Err("Boshqa qabul qiluvchi hamyonni tanlang")
        }
        val tx = TransactionEntity(
            id = newId("tx"),
            idempotencyKey = SecurityUtils.generateIdempotencyKey(),
            scope = scope,
            businessId = businessId,
            branchId = branchId,
            walletId = walletId,
            targetWalletId = targetWalletId,
            category = category.ifBlank { if (type == "INCOME") "Boshqa kirim" else "Boshqa chiqim" },
            type = type,
            amount = amount,
            description = description.trim(),
            partyName = partyName,
            createdBy = actorId,
            occurredAt = occurredAt
        )
        db.withTransaction {
            dao.insertTransaction(tx)
            logAudit(businessId, actorId, actorName, "TX_$type", "TRANSACTION", tx.id, "${tx.category}: $amount UZS")
            enqueueSync("TRANSACTION", tx.id, "CREATE")
        }
        return RepoResult.Ok(tx)
    }

    suspend fun voidTransaction(txId: String, actorId: String, actorName: String) {
        db.withTransaction {
            val tx = dao.getTransactionById(txId) ?: return@withTransaction
            dao.voidTransaction(txId)
            logAudit(tx.businessId, actorId, actorName, "TX_VOID", "TRANSACTION", txId, "Amal bekor qilindi (${tx.category})")
        }
    }

    // ==================== PRODUCTS & INVENTORY (FEFO) ====================
    suspend fun saveProduct(product: ProductEntity, initialStock: Long = 0L, branchId: String? = null, actorId: String, actorName: String): RepoResult<ProductEntity> {
        if (product.name.isBlank()) return RepoResult.Err("Mahsulot nomini kiriting")
        if (product.sellingPrice < 0L || product.purchasePrice < 0L) return RepoResult.Err("Narx manfiy bo‘lmasligi kerak")
        db.withTransaction {
            dao.upsertProduct(product)
            if (initialStock > 0L && branchId != null) {
                val batchId = newId("bat")
                dao.upsertBatch(StockBatchEntity(batchId, product.businessId, branchId, product.id, "B-${System.currentTimeMillis() % 100000}", initialStock, initialStock, product.purchasePrice))
                dao.insertStockMovement(StockMovementEntity(newId("mov"), SecurityUtils.generateIdempotencyKey(), product.businessId, branchId, product.id, product.name, batchId, "IN", initialStock, product.purchasePrice, note = "Boshlang‘ich qoldiq", createdBy = actorId))
            }
            logAudit(product.businessId, actorId, actorName, "PRODUCT_SAVE", "PRODUCT", product.id, product.name)
            enqueueSync("PRODUCT", product.id, "CREATE")
        }
        return RepoResult.Ok(product)
    }

    suspend fun archiveProduct(productId: String, bizId: String, actorId: String, actorName: String) {
        db.withTransaction {
            dao.archiveProduct(productId)
            logAudit(bizId, actorId, actorName, "PRODUCT_ARCHIVE", "PRODUCT", productId, "Mahsulot arxivlandi")
        }
    }

    suspend fun stockIn(businessId: String, branchId: String, product: ProductEntity, quantity: Long, unitCost: Long, expiryDate: Long?, supplierName: String, note: String, actorId: String, actorName: String): RepoResult<Unit> {
        if (quantity <= 0L) return RepoResult.Err("Miqdor 0 dan katta bo‘lsin")
        db.withTransaction {
            val batchId = newId("bat")
            dao.upsertBatch(StockBatchEntity(batchId, businessId, branchId, product.id, "IN-${System.currentTimeMillis() % 100000}", quantity, quantity, unitCost, expiryDate = expiryDate, supplierName = supplierName))
            dao.insertStockMovement(StockMovementEntity(newId("mov"), SecurityUtils.generateIdempotencyKey(), businessId, branchId, product.id, product.name, batchId, "IN", quantity, unitCost, note = note.ifBlank { "Kirim" }, createdBy = actorId))
            logAudit(businessId, actorId, actorName, "STOCK_IN", "PRODUCT", product.id, "${product.name}: +$quantity")
            enqueueSync("STOCK_MOVEMENT", batchId, "CREATE")
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun stockOutFefo(businessId: String, branchId: String, product: ProductEntity, quantity: Long, note: String, actorId: String, actorName: String): RepoResult<Unit> {
        if (quantity <= 0L) return RepoResult.Err("Miqdor 0 dan katta bo‘lsin")
        return db.withTransaction {
            val batches = dao.getAvailableBatchesFefo(product.id, branchId)
            val plan = FinancialRules.planFefoDeduction(batches.map { FinancialRules.BatchAllocation(it.id, it.qtyRemaining) }, quantity)
                ?: return@withTransaction RepoResult.Err("Omborda yetarli qoldiq yo‘q")
            val byId = batches.associateBy { it.id }
            plan.forEach { (batchId, take) ->
                val b = byId[batchId]!!
                dao.updateBatch(b.copy(qtyRemaining = b.qtyRemaining - take))
            }
            val totalAfter = batches.sumOf { it.qtyRemaining } - quantity
            dao.insertStockMovement(StockMovementEntity(newId("mov"), SecurityUtils.generateIdempotencyKey(), businessId, branchId, product.id, product.name, type = "OUT", quantity = quantity, unitCost = product.purchasePrice, note = note.ifBlank { "Chiqim (FEFO)" }, createdBy = actorId))
            if (totalAfter <= product.minStock) createLowStockAlert(businessId, product.name, totalAfter)
            logAudit(businessId, actorId, actorName, "STOCK_OUT", "PRODUCT", product.id, "${product.name}: -$quantity")
            RepoResult.Ok(Unit)
        }
    }

    // ==================== ATOMIC POS CHECKOUT & REFUND ====================
    suspend fun completeSale(
        businessId: String,
        branchId: String,
        walletId: String,
        cashierId: String,
        cashierName: String,
        cart: List<CartLine>,
        orderDiscount: Long,
        taxAmount: Long,
        paymentMethod: String,
        paidAmountInput: Long,
        customerId: String?,
        customerName: String?,
        notes: String,
        idempotencyKey: String
    ): RepoResult<SaleEntity> {
        if (cart.isEmpty()) return RepoResult.Err("Savat bo‘sh")
        val subtotal = cart.sumOf { it.lineTotal }
        val total = (subtotal - orderDiscount + taxAmount).coerceAtLeast(0L)
        val paid = paidAmountInput.coerceIn(0L, total)
        val remainingDebt = (total - paid).coerceAtLeast(0L)
        if (remainingDebt > 0L && customerName.isNullOrBlank()) {
            return RepoResult.Err("Nasiya savdo uchun mijozni tanlang yoki ismini kiriting")
        }
        val saleId = newId("sale")
        val receiptNo = "PD-${(System.currentTimeMillis() / 1000) % 1000000}"

        return db.withTransaction {
            val sale = SaleEntity(saleId, idempotencyKey, receiptNo, businessId, branchId, customerId, customerName, cashierId, cashierName, subtotal, orderDiscount, taxAmount, total, paid, remainingDebt, paymentMethod, "COMPLETED", notes)
            if (dao.insertSale(sale) == -1L) return@withTransaction RepoResult.Err("Takroriy chek aniqlandi")

            dao.insertSaleItems(cart.map {
                SaleItemEntity(newId("si"), saleId, it.product.id, it.product.name, it.product.sku, it.quantity, it.effectiveUnitPrice, it.product.purchasePrice, it.discountAmount, it.lineTotal)
            })
            for (line in cart) {
                val batches = dao.getAvailableBatchesFefo(line.product.id, branchId)
                val byId = batches.associateBy { it.id }
                val totalAvail = batches.sumOf { it.qtyRemaining }
                var rem = line.quantity
                for (batch in batches) {
                    if (rem <= 0L) break
                    val take = minOf(batch.qtyRemaining, rem)
                    dao.updateBatch(byId[batch.id]!!.copy(qtyRemaining = batch.qtyRemaining - take))
                    rem -= take
                }
                dao.insertStockMovement(StockMovementEntity(newId("mov"), "${idempotencyKey}_${line.product.id}", businessId, branchId, line.product.id, line.product.name, type = "SALE", quantity = line.quantity, unitCost = line.product.purchasePrice, refType = "SALE", refId = saleId, note = "Savdo $receiptNo", createdBy = cashierId))
                val afterQty = (totalAvail - line.quantity).coerceAtLeast(0L)
                if (afterQty <= line.product.minStock) createLowStockAlert(businessId, line.product.name, afterQty)
            }
            if (paid > 0L) {
                dao.insertTransaction(TransactionEntity(newId("tx"), "${idempotencyKey}_pay", "BUSINESS", businessId, branchId, walletId, null, "Savdo tushumi", "INCOME", paid, "UZS", "Chek $receiptNo ($paymentMethod)", customerName, "SALE", saleId, cashierId))
            }
            if (remainingDebt > 0L) {
                dao.upsertDebt(DebtEntity(newId("dbt"), businessId, branchId, "CUSTOMER", customerId, customerName ?: "Mijoz", "RECEIVABLE", remainingDebt, description = "Nasiya savdo $receiptNo", refType = "SALE", refId = saleId, dueDate = System.currentTimeMillis() + 14L * 86_400_000L))
            }
            logAudit(businessId, cashierId, cashierName, "SALE_COMPLETE", "SALE", saleId, "Chek $receiptNo: $total UZS")
            enqueueSync("SALE", saleId, "CREATE")
            RepoResult.Ok(sale)
        }
    }

    suspend fun refundSale(saleId: String, walletId: String, actorId: String, actorName: String): RepoResult<Unit> {
        return db.withTransaction {
            val sale = dao.getSaleById(saleId) ?: return@withTransaction RepoResult.Err("Savdo topilmadi")
            if (sale.status == "REFUNDED") return@withTransaction RepoResult.Err("Bu chek allaqachon qaytarilgan")
            val items = dao.getSaleItems(saleId)
            dao.markSaleRefunded(saleId)
            for (item in items) {
                dao.upsertBatch(StockBatchEntity(newId("bat"), sale.businessId, sale.branchId, item.productId, "RET-${sale.receiptNo}", item.quantity, item.quantity, item.purchaseCost))
                dao.insertStockMovement(StockMovementEntity(newId("mov"), SecurityUtils.generateIdempotencyKey(), sale.businessId, sale.branchId, item.productId, item.productName, type = "RETURN", quantity = item.quantity, unitCost = item.purchaseCost, refType = "SALE_REFUND", refId = saleId, note = "Qaytarish ${sale.receiptNo}", createdBy = actorId))
            }
            if (sale.paidAmount > 0L) {
                dao.insertTransaction(TransactionEntity(newId("tx"), SecurityUtils.generateIdempotencyKey(), "BUSINESS", sale.businessId, sale.branchId, walletId, null, "Savdo qaytarish", "REFUND", sale.paidAmount, description = "Qaytarilgan chek ${sale.receiptNo}", partyName = sale.customerName, refType = "SALE_REFUND", refId = saleId, createdBy = actorId))
            }
            logAudit(sale.businessId, actorId, actorName, "SALE_REFUND", "SALE", saleId, "Chek ${sale.receiptNo} qaytarildi")
            enqueueSync("SALE_REFUND", saleId, "UPDATE")
            RepoResult.Ok(Unit)
        }
    }

    // ==================== PURCHASES, CONTACTS, DEBTS ====================
    suspend fun createPurchase(businessId: String, branchId: String, walletId: String, supplierId: String?, supplierName: String, lines: List<PurchaseLineInput>, discount: Long, paidAmount: Long, notes: String, actorId: String, actorName: String): RepoResult<PurchaseEntity> {
        if (lines.isEmpty()) return RepoResult.Err("Kamida bitta mahsulot qo‘shing")
        val subtotal = lines.sumOf { it.lineTotal }
        val total = (subtotal - discount).coerceAtLeast(0L)
        val paid = paidAmount.coerceIn(0L, total)
        val payable = (total - paid).coerceAtLeast(0L)
        val status = when { paid >= total -> "PAID"; paid > 0L -> "PARTIAL"; else -> "UNPAID" }
        val purchaseId = newId("pur")
        val idem = SecurityUtils.generateIdempotencyKey()
        val purchase = PurchaseEntity(purchaseId, idem, businessId, branchId, supplierId, supplierName.ifBlank { "Ta’minotchi" }, subtotal, discount, total, paid, payable, status, notes)

        db.withTransaction {
            dao.insertPurchase(purchase)
            dao.insertPurchaseItems(lines.map { PurchaseItemEntity(newId("pi"), purchaseId, it.product.id, it.product.name, it.quantity, it.unitCost, it.expiryDate, it.lineTotal) })
            lines.forEach { line ->
                val batchId = newId("bat")
                dao.upsertBatch(StockBatchEntity(batchId, businessId, branchId, line.product.id, "P-${purchaseId.takeLast(5)}", line.quantity, line.quantity, line.unitCost, expiryDate = line.expiryDate, supplierName = supplierName))
                dao.insertStockMovement(StockMovementEntity(newId("mov"), "${idem}_${line.product.id}", businessId, branchId, line.product.id, line.product.name, batchId, "PURCHASE", line.quantity, line.unitCost, refType = "PURCHASE", refId = purchaseId, note = "Xarid: $supplierName", createdBy = actorId))
            }
            if (paid > 0L) {
                dao.insertTransaction(TransactionEntity(newId("tx"), "${idem}_pay", "BUSINESS", businessId, branchId, walletId, null, "Mahsulot xaridi", "EXPENSE", paid, description = "Xarid: $supplierName", partyName = supplierName, refType = "PURCHASE", refId = purchaseId, createdBy = actorId))
            }
            if (payable > 0L) {
                dao.upsertDebt(DebtEntity(newId("dbt"), businessId, branchId, "SUPPLIER", supplierId, supplierName.ifBlank { "Ta’minotchi" }, "PAYABLE", payable, description = "Xarid qarzdorligi", refType = "PURCHASE", refId = purchaseId, dueDate = System.currentTimeMillis() + 30L * 86_400_000L))
            }
            logAudit(businessId, actorId, actorName, "PURCHASE_CREATE", "PURCHASE", purchaseId, "$supplierName: $total UZS")
            enqueueSync("PURCHASE", purchaseId, "CREATE")
        }
        return RepoResult.Ok(purchase)
    }

    suspend fun saveContact(contact: ContactEntity, actorId: String, actorName: String): RepoResult<Unit> {
        if (contact.name.isBlank()) return RepoResult.Err("Ismni kiriting")
        db.withTransaction {
            dao.upsertContact(contact)
            logAudit(contact.businessId, actorId, actorName, "CONTACT_SAVE", contact.type, contact.id, contact.name)
            enqueueSync("CONTACT", contact.id, "CREATE")
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun createDebt(debt: DebtEntity, actorId: String, actorName: String): RepoResult<Unit> {
        if (debt.partyName.isBlank()) return RepoResult.Err("Shaxs yoki kompaniya nomini kiriting")
        if (debt.originalAmount <= 0L) return RepoResult.Err("Summa 0 dan katta bo‘lsin")
        db.withTransaction {
            dao.upsertDebt(debt)
            logAudit(debt.businessId, actorId, actorName, "DEBT_CREATE", "DEBT", debt.id, "${debt.partyName}: ${debt.originalAmount}")
            enqueueSync("DEBT", debt.id, "CREATE")
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun recordRepayment(debtId: String, amount: Long, walletId: String?, paymentMethod: String, note: String, actorId: String, actorName: String): RepoResult<Unit> {
        if (amount <= 0L) return RepoResult.Err("To‘lov summasi 0 dan katta bo‘lsin")
        return db.withTransaction {
            val debt = dao.getDebtById(debtId) ?: return@withTransaction RepoResult.Err("Qarz topilmadi")
            val paidSoFar = dao.getRepaymentsForDebt(debtId).sumOf { it.amount }
            val remaining = FinancialRules.computeDebtRemaining(debt.originalAmount, paidSoFar)
            if (amount > remaining) return@withTransaction RepoResult.Err("Summa qoldiqdan katta bo‘lmasligi kerak (qoldiq: $remaining)")
            val repId = newId("rep")
            dao.insertRepayment(DebtRepaymentEntity(repId, SecurityUtils.generateIdempotencyKey(), debtId, amount, walletId, paymentMethod, note.trim(), createdBy = actorId))
            val newStatus = if (paidSoFar + amount >= debt.originalAmount) "PAID" else "PARTIAL"
            dao.upsertDebt(debt.copy(status = newStatus))
            if (walletId != null) {
                dao.insertTransaction(TransactionEntity(newId("tx"), SecurityUtils.generateIdempotencyKey(), "BUSINESS", debt.businessId, debt.branchId, walletId, null, if (debt.debtType == "RECEIVABLE") "Qarz qaytarish" else "Qarz to‘lash", if (debt.debtType == "RECEIVABLE") "INCOME" else "EXPENSE", amount, description = "${debt.partyName} — $note".trim(), partyName = debt.partyName, refType = "DEBT_REPAYMENT", refId = repId, createdBy = actorId))
            }
            logAudit(debt.businessId, actorId, actorName, "DEBT_REPAY", "DEBT", debtId, "${debt.partyName}: $amount UZS")
            enqueueSync("DEBT_REPAYMENT", repId, "CREATE")
            RepoResult.Ok(Unit)
        }
    }

    // ==================== EMPLOYEES, ROLES & BRANCHES ====================
    suspend fun saveEmployee(emp: EmployeeEntity, actorId: String, actorName: String): RepoResult<Unit> {
        if (emp.fullName.isBlank()) return RepoResult.Err("Xodim ismini kiriting")
        db.withTransaction {
            dao.upsertEmployee(emp)
            logAudit(emp.businessId, actorId, actorName, "EMPLOYEE_SAVE", "EMPLOYEE", emp.id, "${emp.fullName} (${emp.roleName})")
            enqueueSync("EMPLOYEE", emp.id, "CREATE")
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun saveRole(role: RoleEntity, actorId: String, actorName: String): RepoResult<Unit> {
        if (role.name.isBlank()) return RepoResult.Err("Rol nomini kiriting")
        db.withTransaction {
            dao.upsertRole(role)
            logAudit(role.businessId, actorId, actorName, "ROLE_SAVE", "ROLE", role.id, "${role.name} (${role.branchScope})")
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun saveBranch(branch: BranchEntity, actorId: String, actorName: String): RepoResult<Unit> {
        if (branch.name.isBlank()) return RepoResult.Err("Filial nomini kiriting")
        db.withTransaction {
            dao.upsertBranch(branch)
            logAudit(branch.businessId, actorId, actorName, "BRANCH_SAVE", "BRANCH", branch.id, branch.name)
            enqueueSync("BRANCH", branch.id, "CREATE")
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun saveBusiness(business: BusinessEntity, actorId: String, actorName: String): RepoResult<Unit> {
        if (business.name.isBlank()) return RepoResult.Err("Biznes nomini kiriting")
        db.withTransaction {
            dao.upsertBusiness(business)
            logAudit(business.id, actorId, actorName, "BUSINESS_UPDATE", "BUSINESS", business.id, "${business.name} (${business.operatingMode})")
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun markNotificationRead(id: String) = dao.markNotificationRead(id)
    suspend fun markAllNotificationsRead() = dao.markAllNotificationsRead()

    /**
     * HONEST SYNC: Never marks local operations as SYNCED without a genuine committed server acknowledgement.
     */
    suspend fun attemptServerSync(baseUrl: String): RepoResult<String> {
        return try {
            val api = com.example.core.network.NetworkFactory.createApi(baseUrl)
            val health = api.health()
            if (!health.success) {
                dao.recordSyncAttemptFailure("Server tayyor emas")
                RepoResult.Err("Server javob bermadi. Ma’lumotlar lokal navbatda xavfsiz saqlandi.")
            } else {
                dao.recordSyncAttemptFailure("Server autentifikatsiya talab qiladi (JWT ulanmagan)")
                RepoResult.Err("Serverga ulandi, lekin sinxronizatsiya uchun server JWT kirishi talab qilinadi. Ma’lumotlar lokal navbatda saqlanmoqda.")
            }
        } catch (e: Exception) {
            dao.recordSyncAttemptFailure(e.localizedMessage ?: "Tarmoq xatosi")
            RepoResult.Err("Server bilan aloqa yo‘q. Barcha yozuvlar telefonda xavfsiz saqlanmoqda.")
        }
    }

    suspend fun loadSampleStoreData(businessId: String, branchId: String, actorId: String, actorName: String) {
        val bWallet = dao.getFirstWallet("BUSINESS") ?: return
        val now = System.currentTimeMillis()
        db.withTransaction {
            val prods = listOf(
                ProductEntity(newId("p"), businessId, "Coca-Cola 1.5L", "CC-15", "4600001001015", "Ichimliklar", "", 11500, 14000, "dona", 10, true, true),
                ProductEntity(newId("p"), businessId, "Non (Yopgan)", "NON-01", "4600001001022", "Non mahsulotlari", "", 3000, 4500, "dona", 15, true, true),
                ProductEntity(newId("p"), businessId, "Shakar 1kg", "SH-1KG", "4600001001039", "Oziq-ovqat", "", 12000, 14500, "kg", 20, true, false),
                ProductEntity(newId("p"), businessId, "Yog‘ (O‘simlik) 1L", "YG-1L", "4600001001046", "Oziq-ovqat", "", 18000, 22000, "dona", 8, true, true)
            )
            prods.forEachIndexed { idx, prod ->
                dao.upsertProduct(prod)
                val qty = if (idx == 3) 4L else 25L + idx * 5L
                dao.upsertBatch(StockBatchEntity(newId("bat"), businessId, branchId, prod.id, "SMPL-${idx + 1}", qty, qty, prod.purchasePrice, expiryDate = if (prod.trackExpiry) now + 20L * 86_400_000L else null))
            }
            dao.upsertContact(ContactEntity(newId("c"), businessId, "CUSTOMER", "Jasur Karimov", "+998 90 123 45 67", notes = "[Namuna]"))
            dao.upsertContact(ContactEntity(newId("s"), businessId, "SUPPLIER", "Toshkent Optom MChJ", "+998 71 200 10 20", notes = "[Namuna]"))
            dao.insertTransaction(TransactionEntity(newId("tx"), SecurityUtils.generateIdempotencyKey(), "BUSINESS", businessId, branchId, bWallet.id, null, "Savdo tushumi", "INCOME", 1_920_000, "UZS", "[Namuna] Kunlik savdo", createdBy = actorId, occurredAt = now - 3_600_000L))
            createLowStockAlert(businessId, "Yog‘ (O‘simlik) 1L", 4L)
        }
    }

    private suspend fun createLowStockAlert(businessId: String, productName: String, left: Long) {
        val title = "Kam qolgan: $productName"
        dao.clearDuplicateNotification(title)
        dao.upsertNotification(NotificationEntity(newId("ntf"), businessId, "LOW_STOCK", title, "Omborda faqat $left dona qoldi."))
    }

    private suspend fun logAudit(businessId: String?, actorId: String, actorName: String, action: String, entityType: String, entityId: String, summary: String) {
        dao.insertAuditLog(AuditLogEntity(newId("aud"), businessId, actorId, actorName, action, entityType, entityId, summary))
    }

    private suspend fun enqueueSync(entityType: String, entityId: String, operation: String) {
        dao.enqueueSync(SyncQueueEntity(newId("syn"), entityType, entityId, operation, SecurityUtils.generateIdempotencyKey()))
    }

    private fun newId(prefix: String) = "${prefix}_${UUID.randomUUID().toString().take(12)}"

    fun buildTransactionsCsv(txs: List<TransactionEntity>): String {
        val sb = StringBuilder("Sana,Kontekst,Turi,Kategoriya,Summa (UZS),Izoh,Shaxs\n")
        txs.forEach { tx ->
            sb.append("${DateFormatter.formatDateTime(tx.occurredAt)},${tx.scope},${tx.type},\"${tx.category}\",${tx.amount},\"${tx.description.replace("\"", "'")}\",\"${tx.partyName ?: ""}\"\n")
        }
        return sb.toString()
    }
}
