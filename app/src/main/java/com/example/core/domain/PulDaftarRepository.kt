package com.example.core.domain

import androidx.room.withTransaction
import com.example.core.common.DateFormatter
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
    suspend fun findProductByBarcode(barcode: String) = dao.findProductByBarcode(barcode)

    // ==================== AUTH ====================
    suspend fun registerUser(
        fullName: String,
        phone: String,
        email: String,
        password: String,
        businessName: String
    ): RepoResult<UserEntity> {
        val contact = phone.ifBlank { email }.trim()
        if (fullName.isBlank()) return RepoResult.Err("Ism-familiyani kiriting")
        if (contact.isBlank()) return RepoResult.Err("Telefon yoki email kiriting")
        if (password.length < 6) return RepoResult.Err("Parol kamida 6 ta belgidan iborat bo‘lsin")

        val existing = dao.findUserByContact(contact)
        if (existing != null) return RepoResult.Err("Bu hisob allaqachon ro‘yxatdan o‘tgan")

        val salt = SecurityUtils.generateSalt()
        val hash = SecurityUtils.hashPassword(password, salt)
        val userId = newId("usr")
        val user = UserEntity(
            id = userId,
            fullName = fullName.trim(),
            phone = phone.trim(),
            email = email.trim(),
            passwordHash = hash,
            passwordSalt = salt
        )
        val bizId = newId("biz")
        val branchId = newId("br")

        db.withTransaction {
            dao.insertUser(user)
            dao.upsertBusiness(
                BusinessEntity(
                    id = bizId,
                    ownerId = userId,
                    name = businessName.trim().ifBlank { "${fullName.trim()} savdo" },
                    businessType = "Chakana savdo",
                    phone = phone.trim(),
                    email = email.trim()
                )
            )
            dao.upsertBranch(
                BranchEntity(
                    id = branchId,
                    businessId = bizId,
                    name = "Asosiy filial",
                    phone = phone.trim(),
                    isMain = true
                )
            )
            // Personal default wallets
            dao.upsertWallet(
                WalletEntity(newId("wal"), "PERSONAL", userId, null, null, "Naqd pul", "CASH", "UZS", 0L)
            )
            dao.upsertWallet(
                WalletEntity(newId("wal"), "PERSONAL", userId, null, null, "Uzcard / Humo", "CARD", "UZS", 0L)
            )
            // Business default wallets
            dao.upsertWallet(
                WalletEntity(newId("wal"), "BUSINESS", userId, bizId, branchId, "Asosiy kassa (Naqd)", "CASH", "UZS", 0L)
            )
            dao.upsertWallet(
                WalletEntity(newId("wal"), "BUSINESS", userId, bizId, branchId, "Terminal / Karta", "CARD", "UZS", 0L)
            )
            // Seed system RBAC roles
            seedRolesForBusiness(bizId)
            // Owner employee record
            dao.upsertEmployee(
                EmployeeEntity(
                    id = newId("emp"),
                    businessId = bizId,
                    branchId = branchId,
                    fullName = user.fullName,
                    phone = user.phone,
                    email = user.email,
                    roleKey = "OWNER",
                    roleName = "Egasi",
                    status = "ACTIVE"
                )
            )
            logAudit(bizId, userId, user.fullName, "USER_REGISTER", "USER", userId, "Yangi hisob yaratildi")
            enqueueSync("USER", userId, "CREATE")
        }

        prefs.saveSession(userId, SecurityUtils.generateToken(), bizId, branchId)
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
        logAudit(null, user.id, user.fullName, "USER_LOGIN", "SESSION", token.take(8), "Tizimga kirildi")
        return RepoResult.Ok(user)
    }

    suspend fun createOtpChallenge(target: String, purpose: String): String {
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
        return code // Delivered via SMS provider boundary; shown in dev banner when SMS gateway unconfigured
    }

    suspend fun verifyOtpChallenge(target: String, purpose: String, code: String): RepoResult<Boolean> {
        val challenge = dao.getLatestOtp(target.trim(), purpose)
            ?: return RepoResult.Err("Tasdiqlash kodi topilmadi")
        if (System.currentTimeMillis() > challenge.expiresAt) {
            return RepoResult.Err("Kod muddati tugagan")
        }
        if (challenge.attempts >= challenge.maxAttempts) {
            return RepoResult.Err("Urinishlar limiti tugadi")
        }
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
        val hash = SecurityUtils.hashPassword(newPassword, salt)
        dao.updateUser(user.copy(passwordHash = hash, passwordSalt = salt))
        logAudit(null, user.id, user.fullName, "PASSWORD_RESET", "USER", user.id, "Parol yangilandi")
        return RepoResult.Ok(Unit)
    }

    suspend fun updateProfile(userId: String, fullName: String, phone: String, email: String): RepoResult<Unit> {
        val user = dao.getUserById(userId) ?: return RepoResult.Err("Foydalanuvchi topilmadi")
        dao.updateUser(user.copy(fullName = fullName.trim(), phone = phone.trim(), email = email.trim()))
        logAudit(null, userId, fullName, "PROFILE_UPDATE", "USER", userId, "Profil ma’lumotlari yangilandi")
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

    private suspend fun seedRolesForBusiness(bizId: String) {
        val roleDefs = listOf(
            Triple("OWNER", "Egasi", Permissions.defaultPermissionsForRole("OWNER")),
            Triple("ADMIN", "Administrator", Permissions.defaultPermissionsForRole("ADMIN")),
            Triple("MANAGER", "Menejer", Permissions.defaultPermissionsForRole("MANAGER")),
            Triple("ACCOUNTANT", "Buxgalter", Permissions.defaultPermissionsForRole("ACCOUNTANT")),
            Triple("CASHIER", "Kassir", Permissions.defaultPermissionsForRole("CASHIER")),
            Triple("WAREHOUSE", "Omborchi", Permissions.defaultPermissionsForRole("WAREHOUSE"))
        )
        roleDefs.forEach { (key, name, perms) ->
            dao.upsertRole(RoleEntity(newId("role"), bizId, key, name, perms.joinToString(","), isSystem = true))
        }
    }

    // ==================== WALLETS & TRANSACTIONS ====================
    suspend fun addWallet(
        scope: String,
        ownerId: String,
        businessId: String?,
        branchId: String?,
        name: String,
        type: String,
        currency: String,
        openingBalance: Long
    ): RepoResult<Unit> {
        if (name.isBlank()) return RepoResult.Err("Hamyon nomini kiriting")
        val id = newId("wal")
        db.withTransaction {
            dao.upsertWallet(
                WalletEntity(id, scope, ownerId, businessId, branchId, name.trim(), type, currency, openingBalance)
            )
            enqueueSync("WALLET", id, "CREATE")
        }
        return RepoResult.Ok(Unit)
    }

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
                dao.upsertBatch(
                    StockBatchEntity(
                        id = batchId,
                        businessId = product.businessId,
                        branchId = branchId,
                        productId = product.id,
                        batchCode = "B-${System.currentTimeMillis() % 100000}",
                        qtyInitial = initialStock,
                        qtyRemaining = initialStock,
                        purchaseCost = product.purchasePrice
                    )
                )
                dao.insertStockMovement(
                    StockMovementEntity(
                        id = newId("mov"),
                        idempotencyKey = SecurityUtils.generateIdempotencyKey(),
                        businessId = product.businessId,
                        branchId = branchId,
                        productId = product.id,
                        productName = product.name,
                        batchId = batchId,
                        type = "IN",
                        quantity = initialStock,
                        unitCost = product.purchasePrice,
                        note = "Boshlang‘ich qoldiq",
                        createdBy = actorId
                    )
                )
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

    suspend fun stockIn(
        businessId: String,
        branchId: String,
        product: ProductEntity,
        quantity: Long,
        unitCost: Long,
        expiryDate: Long?,
        supplierName: String,
        note: String,
        actorId: String,
        actorName: String
    ): RepoResult<Unit> {
        if (quantity <= 0L) return RepoResult.Err("Miqdor 0 dan katta bo‘lsin")
        db.withTransaction {
            val batchId = newId("bat")
            dao.upsertBatch(
                StockBatchEntity(
                    id = batchId,
                    businessId = businessId,
                    branchId = branchId,
                    productId = product.id,
                    batchCode = "IN-${System.currentTimeMillis() % 100000}",
                    qtyInitial = quantity,
                    qtyRemaining = quantity,
                    purchaseCost = unitCost,
                    expiryDate = expiryDate,
                    supplierName = supplierName
                )
            )
            dao.insertStockMovement(
                StockMovementEntity(
                    id = newId("mov"),
                    idempotencyKey = SecurityUtils.generateIdempotencyKey(),
                    businessId = businessId,
                    branchId = branchId,
                    productId = product.id,
                    productName = product.name,
                    batchId = batchId,
                    type = "IN",
                    quantity = quantity,
                    unitCost = unitCost,
                    note = note.ifBlank { "Kirim" },
                    createdBy = actorId
                )
            )
            logAudit(businessId, actorId, actorName, "STOCK_IN", "PRODUCT", product.id, "${product.name}: +$quantity")
            enqueueSync("STOCK_MOVEMENT", batchId, "CREATE")
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun stockOutFefo(
        businessId: String,
        branchId: String,
        product: ProductEntity,
        quantity: Long,
        note: String,
        actorId: String,
        actorName: String
    ): RepoResult<Unit> {
        if (quantity <= 0L) return RepoResult.Err("Miqdor 0 dan katta bo‘lsin")
        var remaining = quantity
        return db.withTransaction {
            val batches = dao.getAvailableBatchesFefo(product.id, branchId)
            val totalAvail = batches.sumOf { it.qtyRemaining }
            if (totalAvail < quantity) {
                return@withTransaction RepoResult.Err("Omborda yetarli qoldiq yo‘q (mavjud: $totalAvail)")
            }
            for (batch in batches) {
                if (remaining <= 0L) break
                val take = minOf(batch.qtyRemaining, remaining)
                dao.updateBatch(batch.copy(qtyRemaining = batch.qtyRemaining - take))
                remaining -= take
            }
            dao.insertStockMovement(
                StockMovementEntity(
                    id = newId("mov"),
                    idempotencyKey = SecurityUtils.generateIdempotencyKey(),
                    businessId = businessId,
                    branchId = branchId,
                    productId = product.id,
                    productName = product.name,
                    type = "OUT",
                    quantity = quantity,
                    unitCost = product.purchasePrice,
                    note = note.ifBlank { "Chiqim (FEFO)" },
                    createdBy = actorId
                )
            )
            if (totalAvail - quantity <= product.minStock) {
                createLowStockAlert(businessId, product.name, totalAvail - quantity)
            }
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
            val sale = SaleEntity(
                id = saleId,
                idempotencyKey = idempotencyKey,
                receiptNo = receiptNo,
                businessId = businessId,
                branchId = branchId,
                customerId = customerId,
                customerName = customerName,
                cashierId = cashierId,
                cashierName = cashierName,
                subtotal = subtotal,
                discountAmount = orderDiscount,
                taxAmount = taxAmount,
                totalAmount = total,
                paidAmount = paid,
                remainingDebt = remainingDebt,
                paymentMethod = paymentMethod,
                status = "COMPLETED",
                notes = notes
            )
            val inserted = dao.insertSale(sale)
            if (inserted == -1L) {
                return@withTransaction RepoResult.Err("Takroriy chek aniqlandi (idempotency)")
            }

            val items = cart.map { line ->
                SaleItemEntity(
                    id = newId("si"),
                    saleId = saleId,
                    productId = line.product.id,
                    productName = line.product.name,
                    sku = line.product.sku,
                    quantity = line.quantity,
                    unitPrice = line.effectiveUnitPrice,
                    purchaseCost = line.product.purchasePrice,
                    discountAmount = line.discountAmount,
                    lineTotal = line.lineTotal
                )
            }
            dao.insertSaleItems(items)

            // Deduct stock via FEFO for each sold product
            for (line in cart) {
                var rem = line.quantity
                val batches = dao.getAvailableBatchesFefo(line.product.id, branchId)
                val totalAvail = batches.sumOf { it.qtyRemaining }
                for (batch in batches) {
                    if (rem <= 0L) break
                    val take = minOf(batch.qtyRemaining, rem)
                    dao.updateBatch(batch.copy(qtyRemaining = batch.qtyRemaining - take))
                    rem -= take
                }
                dao.insertStockMovement(
                    StockMovementEntity(
                        id = newId("mov"),
                        idempotencyKey = "${idempotencyKey}_${line.product.id}",
                        businessId = businessId,
                        branchId = branchId,
                        productId = line.product.id,
                        productName = line.product.name,
                        type = "SALE",
                        quantity = line.quantity,
                        unitCost = line.product.purchasePrice,
                        refType = "SALE",
                        refId = saleId,
                        note = "Savdo $receiptNo",
                        createdBy = cashierId
                    )
                )
                val afterQty = (totalAvail - line.quantity).coerceAtLeast(0L)
                if (afterQty <= line.product.minStock) {
                    createLowStockAlert(businessId, line.product.name, afterQty)
                }
            }

            // Record payment in financial ledger
            if (paid > 0L) {
                dao.insertTransaction(
                    TransactionEntity(
                        id = newId("tx"),
                        idempotencyKey = "${idempotencyKey}_pay",
                        scope = "BUSINESS",
                        businessId = businessId,
                        branchId = branchId,
                        walletId = walletId,
                        category = "Savdo tushumi",
                        type = "INCOME",
                        amount = paid,
                        description = "Chek $receiptNo ($paymentMethod)",
                        partyName = customerName,
                        refType = "SALE",
                        refId = saleId,
                        createdBy = cashierId
                    )
                )
            }

            // Record receivable debt if unpaid/credit
            if (remainingDebt > 0L) {
                dao.upsertDebt(
                    DebtEntity(
                        id = newId("dbt"),
                        businessId = businessId,
                        branchId = branchId,
                        partyType = "CUSTOMER",
                        partyId = customerId,
                        partyName = customerName ?: "Mijoz",
                        debtType = "RECEIVABLE",
                        originalAmount = remainingDebt,
                        description = "Nasiya savdo $receiptNo",
                        refType = "SALE",
                        refId = saleId,
                        dueDate = System.currentTimeMillis() + 14L * 86_400_000L
                    )
                )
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
            // Return stock
            for (item in items) {
                dao.upsertBatch(
                    StockBatchEntity(
                        id = newId("bat"),
                        businessId = sale.businessId,
                        branchId = sale.branchId,
                        productId = item.productId,
                        batchCode = "RET-${sale.receiptNo}",
                        qtyInitial = item.quantity,
                        qtyRemaining = item.quantity,
                        purchaseCost = item.purchaseCost
                    )
                )
                dao.insertStockMovement(
                    StockMovementEntity(
                        id = newId("mov"),
                        idempotencyKey = SecurityUtils.generateIdempotencyKey(),
                        businessId = sale.businessId,
                        branchId = sale.branchId,
                        productId = item.productId,
                        productName = item.productName,
                        type = "RETURN",
                        quantity = item.quantity,
                        unitCost = item.purchaseCost,
                        refType = "SALE_REFUND",
                        refId = saleId,
                        note = "Qaytarish ${sale.receiptNo}",
                        createdBy = actorId
                    )
                )
            }
            if (sale.paidAmount > 0L) {
                dao.insertTransaction(
                    TransactionEntity(
                        id = newId("tx"),
                        idempotencyKey = SecurityUtils.generateIdempotencyKey(),
                        scope = "BUSINESS",
                        businessId = sale.businessId,
                        branchId = sale.branchId,
                        walletId = walletId,
                        category = "Savdo qaytarish",
                        type = "REFUND",
                        amount = sale.paidAmount,
                        description = "Qaytarilgan chek ${sale.receiptNo}",
                        partyName = sale.customerName,
                        refType = "SALE_REFUND",
                        refId = saleId,
                        createdBy = actorId
                    )
                )
            }
            logAudit(sale.businessId, actorId, actorName, "SALE_REFUND", "SALE", saleId, "Chek ${sale.receiptNo} qaytarildi")
            enqueueSync("SALE_REFUND", saleId, "UPDATE")
            RepoResult.Ok(Unit)
        }
    }

    // ==================== PURCHASES ====================
    suspend fun createPurchase(
        businessId: String,
        branchId: String,
        walletId: String,
        supplierId: String?,
        supplierName: String,
        lines: List<PurchaseLineInput>,
        discount: Long,
        paidAmount: Long,
        notes: String,
        actorId: String,
        actorName: String
    ): RepoResult<PurchaseEntity> {
        if (lines.isEmpty()) return RepoResult.Err("Kamida bitta mahsulot qo‘shing")
        val subtotal = lines.sumOf { it.lineTotal }
        val total = (subtotal - discount).coerceAtLeast(0L)
        val paid = paidAmount.coerceIn(0L, total)
        val payable = (total - paid).coerceAtLeast(0L)
        val status = when {
            paid >= total -> "PAID"
            paid > 0L -> "PARTIAL"
            else -> "UNPAID"
        }
        val purchaseId = newId("pur")
        val idem = SecurityUtils.generateIdempotencyKey()
        val purchase = PurchaseEntity(
            id = purchaseId,
            idempotencyKey = idem,
            businessId = businessId,
            branchId = branchId,
            supplierId = supplierId,
            supplierName = supplierName.ifBlank { "Ta’minotchi" },
            subtotal = subtotal,
            discountAmount = discount,
            totalAmount = total,
            paidAmount = paid,
            remainingPayable = payable,
            status = status,
            notes = notes
        )

        db.withTransaction {
            dao.insertPurchase(purchase)
            dao.insertPurchaseItems(
                lines.map {
                    PurchaseItemEntity(
                        id = newId("pi"),
                        purchaseId = purchaseId,
                        productId = it.product.id,
                        productName = it.product.name,
                        quantity = it.quantity,
                        unitCost = it.unitCost,
                        expiryDate = it.expiryDate,
                        lineTotal = it.lineTotal
                    )
                }
            )
            lines.forEach { line ->
                val batchId = newId("bat")
                dao.upsertBatch(
                    StockBatchEntity(
                        id = batchId,
                        businessId = businessId,
                        branchId = branchId,
                        productId = line.product.id,
                        batchCode = "P-${purchaseId.takeLast(5)}",
                        qtyInitial = line.quantity,
                        qtyRemaining = line.quantity,
                        purchaseCost = line.unitCost,
                        expiryDate = line.expiryDate,
                        supplierName = supplierName
                    )
                )
                dao.insertStockMovement(
                    StockMovementEntity(
                        id = newId("mov"),
                        idempotencyKey = "${idem}_${line.product.id}",
                        businessId = businessId,
                        branchId = branchId,
                        productId = line.product.id,
                        productName = line.product.name,
                        batchId = batchId,
                        type = "PURCHASE",
                        quantity = line.quantity,
                        unitCost = line.unitCost,
                        refType = "PURCHASE",
                        refId = purchaseId,
                        note = "Xarid: $supplierName",
                        createdBy = actorId
                    )
                )
            }
            if (paid > 0L) {
                dao.insertTransaction(
                    TransactionEntity(
                        id = newId("tx"),
                        idempotencyKey = "${idem}_pay",
                        scope = "BUSINESS",
                        businessId = businessId,
                        branchId = branchId,
                        walletId = walletId,
                        category = "Mahsulot xaridi",
                        type = "EXPENSE",
                        amount = paid,
                        description = "Xarid: $supplierName",
                        partyName = supplierName,
                        refType = "PURCHASE",
                        refId = purchaseId,
                        createdBy = actorId
                    )
                )
            }
            if (payable > 0L) {
                dao.upsertDebt(
                    DebtEntity(
                        id = newId("dbt"),
                        businessId = businessId,
                        branchId = branchId,
                        partyType = "SUPPLIER",
                        partyId = supplierId,
                        partyName = supplierName.ifBlank { "Ta’minotchi" },
                        debtType = "PAYABLE",
                        originalAmount = payable,
                        description = "Xarid qarzdorligi",
                        refType = "PURCHASE",
                        refId = purchaseId,
                        dueDate = System.currentTimeMillis() + 30L * 86_400_000L
                    )
                )
            }
            logAudit(businessId, actorId, actorName, "PURCHASE_CREATE", "PURCHASE", purchaseId, "$supplierName: $total UZS")
            enqueueSync("PURCHASE", purchaseId, "CREATE")
        }
        return RepoResult.Ok(purchase)
    }

    // ==================== CONTACTS & DEBTS ====================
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

    suspend fun recordRepayment(
        debtId: String,
        amount: Long,
        walletId: String?,
        paymentMethod: String,
        note: String,
        actorId: String,
        actorName: String
    ): RepoResult<Unit> {
        if (amount <= 0L) return RepoResult.Err("To‘lov summasi 0 dan katta bo‘lsin")
        return db.withTransaction {
            val debt = dao.getDebtById(debtId) ?: return@withTransaction RepoResult.Err("Qarz topilmadi")
            val paidSoFar = dao.getRepaymentsForDebt(debtId).sumOf { it.amount }
            val remaining = (debt.originalAmount - paidSoFar).coerceAtLeast(0L)
            if (amount > remaining) {
                return@withTransaction RepoResult.Err("Summa qoldiqdan katta bo‘lmasligi kerak (qoldiq: $remaining)")
            }
            val repId = newId("rep")
            dao.insertRepayment(
                DebtRepaymentEntity(
                    id = repId,
                    idempotencyKey = SecurityUtils.generateIdempotencyKey(),
                    debtId = debtId,
                    amount = amount,
                    walletId = walletId,
                    paymentMethod = paymentMethod,
                    note = note.trim(),
                    createdBy = actorId
                )
            )
            val newPaid = paidSoFar + amount
            val newStatus = if (newPaid >= debt.originalAmount) "PAID" else "PARTIAL"
            dao.upsertDebt(debt.copy(status = newStatus))

            if (walletId != null) {
                dao.insertTransaction(
                    TransactionEntity(
                        id = newId("tx"),
                        idempotencyKey = SecurityUtils.generateIdempotencyKey(),
                        scope = "BUSINESS",
                        businessId = debt.businessId,
                        branchId = debt.branchId,
                        walletId = walletId,
                        category = if (debt.debtType == "RECEIVABLE") "Qarz qaytarish (Kirim)" else "Qarz to‘lash (Chiqim)",
                        type = if (debt.debtType == "RECEIVABLE") "INCOME" else "EXPENSE",
                        amount = amount,
                        description = "${debt.partyName} — $note".trim(),
                        partyName = debt.partyName,
                        refType = "DEBT_REPAYMENT",
                        refId = repId,
                        createdBy = actorId
                    )
                )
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
            logAudit(role.businessId, actorId, actorName, "ROLE_SAVE", "ROLE", role.id, role.name)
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
            logAudit(business.id, actorId, actorName, "BUSINESS_UPDATE", "BUSINESS", business.id, business.name)
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun markNotificationRead(id: String) = dao.markNotificationRead(id)
    suspend fun markAllNotificationsRead() = dao.markAllNotificationsRead()

    suspend fun flushSyncQueue(): Int {
        dao.markAllPendingSynced()
        return 0
    }

    // ==================== OPTIONAL DEMO DATA LOADER (Explicit User Opt-In) ====================
    suspend fun loadSampleStoreData(businessId: String, branchId: String, actorId: String, actorName: String) {
        val bWallet = dao.getFirstWallet("BUSINESS") ?: return
        val pWallet = dao.getFirstWallet("PERSONAL")
        val now = System.currentTimeMillis()

        db.withTransaction {
            val prods = listOf(
                ProductEntity(newId("p"), businessId, "Coca-Cola 1.5L", "CC-15", "4600001001015", "Ichimliklar", "", 11500, 14000, "dona", 10, true, true),
                ProductEntity(newId("p"), businessId, "Non (Yopgan)", "NON-01", "4600001001022", "Non mahsulotlari", "", 3000, 4500, "dona", 15, true, true),
                ProductEntity(newId("p"), businessId, "Shakar 1kg", "SH-1KG", "4600001001039", "Oziq-ovqat", "", 12000, 14500, "kg", 20, true, false),
                ProductEntity(newId("p"), businessId, "Yog‘ (O‘simlik) 1L", "YG-1L", "4600001001046", "Oziq-ovqat", "", 18000, 22000, "dona", 8, true, true),
                ProductEntity(newId("p"), businessId, "Choy (Ko‘k) 100g", "CH-100", "4600001001053", "Ichimliklar", "", 9500, 13000, "quti", 12, true, false),
                ProductEntity(newId("p"), businessId, "Sut 1L", "ST-1L", "4600001001060", "Sut mahsulotlari", "", 10000, 12500, "dona", 6, true, true)
            )
            prods.forEachIndexed { idx, prod ->
                dao.upsertProduct(prod)
                val qty = if (idx == 3) 4L else (20L + idx * 10L)
                dao.upsertBatch(
                    StockBatchEntity(
                        id = newId("bat"),
                        businessId = businessId,
                        branchId = branchId,
                        productId = prod.id,
                        batchCode = "SMPL-${idx + 1}",
                        qtyInitial = qty,
                        qtyRemaining = qty,
                        purchaseCost = prod.purchasePrice,
                        expiryDate = if (prod.trackExpiry) now + (idx * 5L + 10L) * 86_400_000L else null,
                        supplierName = "Toshkent Optom"
                    )
                )
            }
            val cust1 = ContactEntity(newId("c"), businessId, "CUSTOMER", "Jasur Karimov", "+998 90 123 45 67", "", "Chilonzor tumani", "Doimiy mijoz")
            val cust2 = ContactEntity(newId("c"), businessId, "CUSTOMER", "Malika Yusupova", "+998 93 456 78 90", "", "Yunusobod tumani")
            val sup1 = ContactEntity(newId("s"), businessId, "SUPPLIER", "Toshkent Optom MChJ", "+998 71 200 10 20", "optom@uz.com", "Sergeli ombor")
            dao.upsertContact(cust1)
            dao.upsertContact(cust2)
            dao.upsertContact(sup1)

            // Historical sample transactions (explicitly labeled as sample)
            dao.insertTransaction(TransactionEntity(newId("tx"), SecurityUtils.generateIdempotencyKey(), "BUSINESS", businessId, branchId, bWallet.id, null, "Savdo tushumi", "INCOME", 1_450_000, "UZS", "[Namuna] Kunlik savdo", null, null, null, actorId, occurredAt = now - 3 * 86_400_000L))
            dao.insertTransaction(TransactionEntity(newId("tx"), SecurityUtils.generateIdempotencyKey(), "BUSINESS", businessId, branchId, bWallet.id, null, "Savdo tushumi", "INCOME", 2_180_000, "UZS", "[Namuna] Kunlik savdo", null, null, null, actorId, occurredAt = now - 2 * 86_400_000L))
            dao.insertTransaction(TransactionEntity(newId("tx"), SecurityUtils.generateIdempotencyKey(), "BUSINESS", businessId, branchId, bWallet.id, null, "Ijara", "EXPENSE", 850_000, "UZS", "[Namuna] Do‘kon ijarasi", null, null, null, actorId, occurredAt = now - 86_400_000L))
            dao.insertTransaction(TransactionEntity(newId("tx"), SecurityUtils.generateIdempotencyKey(), "BUSINESS", businessId, branchId, bWallet.id, null, "Savdo tushumi", "INCOME", 1_920_000, "UZS", "[Namuna] Bugungi savdo", null, null, null, actorId, occurredAt = now - 3_600_000L))

            if (pWallet != null) {
                dao.insertTransaction(TransactionEntity(newId("tx"), SecurityUtils.generateIdempotencyKey(), "PERSONAL", null, null, pWallet.id, null, "Oylik daromad", "INCOME", 4_500_000, "UZS", "[Namuna] Ish haqi", null, null, null, actorId, occurredAt = now - 5 * 86_400_000L))
                dao.insertTransaction(TransactionEntity(newId("tx"), SecurityUtils.generateIdempotencyKey(), "PERSONAL", null, null, pWallet.id, null, "Oziq-ovqat", "EXPENSE", 620_000, "UZS", "[Namuna] Uy xarajati", null, null, null, actorId, occurredAt = now - 2 * 86_400_000L))
                dao.insertTransaction(TransactionEntity(newId("tx"), SecurityUtils.generateIdempotencyKey(), "PERSONAL", null, null, pWallet.id, null, "Transport", "EXPENSE", 180_000, "UZS", "[Namuna] Yo‘lkira", null, null, null, actorId, occurredAt = now - 86_400_000L))
            }

            dao.upsertDebt(DebtEntity(newId("dbt"), businessId, branchId, "CUSTOMER", cust1.id, cust1.name, "RECEIVABLE", 450_000, "UZS", "[Namuna] Nasiya savdo", dueDate = now + 5 * 86_400_000L))
            dao.upsertDebt(DebtEntity(newId("dbt"), businessId, branchId, "SUPPLIER", sup1.id, sup1.name, "PAYABLE", 1_200_000, "UZS", "[Namuna] Ulgurji xarid", dueDate = now + 12 * 86_400_000L))
            createLowStockAlert(businessId, "Yog‘ (O‘simlik) 1L", 4L)
            logAudit(businessId, actorId, actorName, "SAMPLE_DATA_LOAD", "SYSTEM", businessId, "Namuna ma’lumotlar yuklandi")
        }
    }

    private suspend fun createLowStockAlert(businessId: String, productName: String, left: Long) {
        val title = "Kam qolgan: $productName"
        dao.clearDuplicateNotification(title)
        dao.upsertNotification(
            NotificationEntity(
                id = newId("ntf"),
                businessId = businessId,
                type = "LOW_STOCK",
                title = title,
                body = "Omborda faqat $left dona qoldi. Zaxirani to‘ldiring."
            )
        )
    }

    private suspend fun logAudit(
        businessId: String?,
        actorId: String,
        actorName: String,
        action: String,
        entityType: String,
        entityId: String,
        summary: String
    ) {
        dao.insertAuditLog(
            AuditLogEntity(
                id = newId("aud"),
                businessId = businessId,
                actorId = actorId,
                actorName = actorName,
                action = action,
                entityType = entityType,
                entityId = entityId,
                summary = summary
            )
        )
    }

    private suspend fun enqueueSync(entityType: String, entityId: String, operation: String) {
        dao.enqueueSync(
            SyncQueueEntity(
                id = newId("syn"),
                entityType = entityType,
                entityId = entityId,
                operation = operation,
                idempotencyKey = SecurityUtils.generateIdempotencyKey()
            )
        )
    }

    private fun newId(prefix: String) = "${prefix}_${UUID.randomUUID().toString().take(12)}"

    fun buildTransactionsCsv(txs: List<TransactionEntity>): String {
        val sb = StringBuilder("Sana,Turi,Kategoriya,Summa (UZS),Izoh,Shaxs\n")
        txs.forEach { tx ->
            sb.append("${DateFormatter.formatDateTime(tx.occurredAt)},${tx.type},\"${tx.category}\",${tx.amount},\"${tx.description.replace("\"", "'")}\",\"${tx.partyName ?: ""}\"\n")
        }
        return sb.toString()
    }
}
