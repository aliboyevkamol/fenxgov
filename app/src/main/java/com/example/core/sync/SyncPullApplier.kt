package com.example.core.sync

import com.example.core.database.*
import com.example.core.network.SyncChangeDto
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class PullApplySummary(
    val appliedCount: Int = 0,
    val skippedEchoCount: Int = 0,
    val conflictCount: Int = 0,
    val rejectedCount: Int = 0,
    val maxSeqSeen: Long = 0L
)

/**
 * Applies incremental server changes (`GET /api/v1/sync/changes`) directly into Room.
 * CRITICAL GUARANTEES:
 * 1. NEVER calls `dao.enqueueSync(...)` — zero echo loop back to the upload queue!
 * 2. Preserves unsynced local edits (`PENDING`/`PROCESSING`/`FAILED`/`CONFLICT`): records an explicit
 *    `SyncConflictEntity` with both client and server JSON payloads instead of overwriting.
 * 3. Validates every change payload (scope, entityType, non-negative integer UZS amounts) before writing.
 */
object SyncPullApplier {

    suspend fun applyChanges(
        dao: PulDaftarDao,
        currentUserId: String,
        changes: List<SyncChangeDto>
    ): PullApplySummary {
        var applied = 0
        var skippedEcho = 0
        var conflicts = 0
        var rejected = 0
        var maxSeq = 0L

        for (change in changes.sortedBy { it.seq }) {
            if (change.seq > maxSeq) maxSeq = change.seq

            // Skip echoing back an operation this exact device already synced cleanly.
            val localByKey = dao.getSyncQueueByKey(change.idempotencyKey)
            if (localByKey != null && localByKey.status == "SYNCED") {
                skippedEcho++
                continue
            }

            val entityType = change.entityType.trim().uppercase(Locale.US)
            val operation = change.operation.trim().uppercase(Locale.US)
            val scope = change.scope.trim().uppercase(Locale.US)
            if (entityType.isBlank() || change.entityId.isBlank() || (scope != "PERSONAL" && scope != "BUSINESS")) {
                rejected++
                continue
            }

            // Preserve unsynced local mutations and record an explicit conflict for user review.
            val pendingLocal = dao.getPendingSyncForEntity(entityType, change.entityId)
            if (pendingLocal != null) {
                dao.insertSyncConflict(
                    SyncConflictEntity(
                        id = "cnf_${UUID.randomUUID().toString().take(12)}",
                        idempotencyKey = change.idempotencyKey,
                        entityType = entityType,
                        entityId = change.entityId,
                        message = "Serverdan yangi o‘zgarish keldi (v${change.clientVersion}), lekin lokal tahrir hali yuborilmagan.",
                        clientPayloadJson = pendingLocal.payloadJson,
                        serverPayloadJson = change.payloadJson,
                        resolutionStatus = "OPEN"
                    )
                )
                conflicts++
                continue
            }

            val json = try {
                JSONObject(change.payloadJson.ifBlank { "{}" })
            } catch (_: Exception) {
                rejected++
                continue
            }

            val ok = applySingle(dao, currentUserId, scope, change, entityType, operation, json)
            if (ok) applied++ else rejected++
        }

        return PullApplySummary(
            appliedCount = applied,
            skippedEchoCount = skippedEcho,
            conflictCount = conflicts,
            rejectedCount = rejected,
            maxSeqSeen = maxSeq
        )
    }

    private suspend fun applySingle(
        dao: PulDaftarDao,
        currentUserId: String,
        scope: String,
        change: SyncChangeDto,
        entityType: String,
        operation: String,
        j: JSONObject
    ): Boolean {
        val bizId = change.businessId ?: j.optStringOrNull("businessId")
        val id = change.entityId

        return when (entityType) {
            "WALLET", "PERSONAL_WALLET", "BUSINESS_WALLET" -> {
                val effectiveScope = if (entityType == "BUSINESS_WALLET" || scope == "BUSINESS") "BUSINESS" else "PERSONAL"
                val existing = dao.getWalletById(id)
                if (operation == "DELETE" || operation == "ARCHIVE") {
                    if (existing != null) dao.archiveWallet(id)
                    true
                } else {
                    val name = j.optString("name", existing?.name ?: "Hamyon").trim()
                    if (name.isBlank()) return false
                    dao.upsertWallet(
                        WalletEntity(
                            id = id,
                            scope = effectiveScope,
                            ownerId = currentUserId,
                            businessId = bizId ?: existing?.businessId,
                            branchId = j.optStringOrNull("branchId") ?: existing?.branchId,
                            name = name,
                            type = j.optString("walletType", existing?.type ?: "CASH"),
                            currency = j.optString("currency", existing?.currency ?: "UZS"),
                            openingBalance = j.optLong("openingBalance", existing?.openingBalance ?: 0L),
                            description = j.optString("description", existing?.description ?: ""),
                            isActive = !j.optBoolean("isArchived", existing?.isArchived ?: false),
                            isArchived = j.optBoolean("isArchived", existing?.isArchived ?: false),
                            createdAt = existing?.createdAt ?: parseTimestamp(change.processedAt)
                        )
                    )
                    true
                }
            }

            "TRANSACTION", "PERSONAL_TRANSACTION", "BUSINESS_TRANSACTION" -> {
                if (operation == "VOID" || operation == "DELETE") {
                    dao.voidTransaction(id)
                    return true
                }
                val amount = j.optLong("amount", -1L)
                val walletId = j.optStringOrNull("walletId") ?: return false
                if (amount <= 0L) return false
                val txEntity = TransactionEntity(
                    id = id,
                    idempotencyKey = j.optString("idempotencyKey", change.idempotencyKey),
                    scope = scope,
                    businessId = bizId,
                    branchId = j.optStringOrNull("branchId"),
                    walletId = walletId,
                    targetWalletId = j.optStringOrNull("targetWalletId"),
                    category = j.optString("category", "Boshqa"),
                    type = j.optString("txType", "EXPENSE"),
                    amount = amount,
                    currency = j.optString("currency", "UZS"),
                    description = j.optString("description", ""),
                    partyName = j.optStringOrNull("partyName"),
                    status = j.optString("status", "COMPLETED"),
                    occurredAt = parseTimestamp(j.optString("occurredAt", change.processedAt)),
                    createdAt = parseTimestamp(change.processedAt),
                    createdBy = currentUserId,
                    syncState = "SYNCED"
                )
                dao.insertTransaction(txEntity)
                true
            }

            "PRODUCT" -> {
                if (operation == "DELETE" || operation == "ARCHIVE") {
                    dao.archiveProduct(id)
                    return true
                }
                val resolvedBiz = bizId ?: return false
                val name = j.optString("name", "").trim()
                if (name.isBlank()) return false
                dao.upsertProduct(
                    ProductEntity(
                        id = id,
                        businessId = resolvedBiz,
                        name = name,
                        sku = j.optString("sku", ""),
                        barcode = j.optString("barcode", ""),
                        category = j.optString("category", "Umumiy"),
                        description = j.optString("description", ""),
                        purchasePrice = j.optLong("purchasePrice", 0L).coerceAtLeast(0L),
                        sellingPrice = j.optLong("sellingPrice", 0L).coerceAtLeast(0L),
                        unit = j.optString("unit", "dona"),
                        minStock = j.optLong("minStock", 5L).coerceAtLeast(0L),
                        active = j.optBoolean("isActive", true),
                        trackExpiry = j.optBoolean("trackExpiry", false),
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            "STOCK_BATCH" -> {
                val resolvedBiz = bizId ?: return false
                val branchId = j.optStringOrNull("branchId") ?: return false
                val productId = j.optStringOrNull("productId") ?: return false
                dao.upsertBatch(
                    StockBatchEntity(
                        id = id,
                        businessId = resolvedBiz,
                        branchId = branchId,
                        productId = productId,
                        batchCode = j.optString("batchCode", "B-$id"),
                        qtyInitial = j.optLong("qtyInitial", 0L).coerceAtLeast(0L),
                        qtyRemaining = j.optLong("qtyRemaining", 0L).coerceAtLeast(0L),
                        purchaseCost = j.optLong("purchaseCost", 0L).coerceAtLeast(0L),
                        manufactureDate = j.optStringOrNull("manufactureDate")?.let(::parseDateOnly),
                        expiryDate = j.optStringOrNull("expiryDate")?.let(::parseDateOnly),
                        supplierName = j.optString("supplierName", ""),
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            "STOCK_MOVEMENT" -> {
                val resolvedBiz = bizId ?: return false
                val branchId = j.optStringOrNull("branchId") ?: return false
                val productId = j.optStringOrNull("productId") ?: return false
                dao.insertStockMovement(
                    StockMovementEntity(
                        id = id,
                        idempotencyKey = j.optString("idempotencyKey", change.idempotencyKey),
                        businessId = resolvedBiz,
                        branchId = branchId,
                        productId = productId,
                        productName = j.optString("productName", ""),
                        batchId = j.optStringOrNull("batchId"),
                        type = j.optString("movementType", "ADJUST"),
                        quantity = j.optLong("quantity", 0L),
                        unitCost = j.optLong("unitCost", 0L).coerceAtLeast(0L),
                        refType = j.optStringOrNull("refType"),
                        note = j.optString("note", ""),
                        createdBy = currentUserId,
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            "CONTACT", "CUSTOMER", "SUPPLIER" -> {
                val resolvedBiz = bizId ?: return false
                val name = j.optString("name", "").trim()
                if (name.isBlank()) return false
                val contactType = when {
                    entityType == "CUSTOMER" -> "CUSTOMER"
                    entityType == "SUPPLIER" -> "SUPPLIER"
                    else -> j.optString("contactType", "CUSTOMER")
                }
                dao.upsertContact(
                    ContactEntity(
                        id = id,
                        businessId = resolvedBiz,
                        type = contactType,
                        name = name,
                        phone = j.optString("phone", ""),
                        email = j.optString("email", ""),
                        address = j.optString("address", ""),
                        notes = j.optString("notes", ""),
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            "DEBT" -> {
                val resolvedBiz = bizId ?: return false
                val branchId = j.optStringOrNull("branchId") ?: return false
                val originalAmount = j.optLong("originalAmount", -1L)
                if (originalAmount < 0L) return false
                dao.upsertDebt(
                    DebtEntity(
                        id = id,
                        businessId = resolvedBiz,
                        branchId = branchId,
                        partyType = j.optString("partyType", "CUSTOMER"),
                        partyId = j.optStringOrNull("partyId"),
                        partyName = j.optString("partyName", ""),
                        debtType = j.optString("debtType", "RECEIVABLE"),
                        originalAmount = originalAmount,
                        currency = j.optString("currency", "UZS"),
                        description = j.optString("description", ""),
                        refType = j.optStringOrNull("refType"),
                        dueDate = j.optStringOrNull("dueDate")?.let(::parseDateOnly) ?: parseTimestamp(change.processedAt),
                        status = j.optString("status", "OPEN"),
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            "DEBT_REPAYMENT" -> {
                val debtId = j.optStringOrNull("debtId") ?: return false
                val amount = j.optLong("amount", -1L)
                if (amount <= 0L) return false
                dao.insertRepayment(
                    DebtRepaymentEntity(
                        id = id,
                        idempotencyKey = j.optString("idempotencyKey", change.idempotencyKey),
                        debtId = debtId,
                        amount = amount,
                        paymentMethod = j.optString("paymentMethod", "CASH"),
                        paidAt = parseTimestamp(j.optString("paidAt", change.processedAt)),
                        createdBy = currentUserId
                    )
                )
                true
            }

            "SALE" -> {
                val resolvedBiz = bizId ?: return false
                val branchId = j.optStringOrNull("branchId") ?: return false
                val totalAmount = j.optLong("totalAmount", -1L)
                if (totalAmount < 0L) return false
                if (operation == "REFUND") {
                    dao.markSaleRefunded(id)
                    return true
                }
                dao.insertSale(
                    SaleEntity(
                        id = id,
                        idempotencyKey = j.optString("idempotencyKey", change.idempotencyKey),
                        receiptNo = j.optString("receiptNo", id.takeLast(6)),
                        businessId = resolvedBiz,
                        branchId = branchId,
                        customerId = j.optStringOrNull("customerId"),
                        customerName = j.optStringOrNull("customerName"),
                        cashierId = j.optString("cashierId", currentUserId),
                        cashierName = j.optString("cashierName", ""),
                        subtotal = j.optLong("subtotal", totalAmount).coerceAtLeast(0L),
                        discountAmount = j.optLong("discountAmount", 0L).coerceAtLeast(0L),
                        taxAmount = j.optLong("taxAmount", 0L).coerceAtLeast(0L),
                        totalAmount = totalAmount,
                        paidAmount = j.optLong("paidAmount", 0L).coerceAtLeast(0L),
                        remainingDebt = j.optLong("remainingDebt", 0L).coerceAtLeast(0L),
                        paymentMethod = j.optString("paymentMethod", "CASH"),
                        status = j.optString("status", "COMPLETED"),
                        notes = j.optString("notes", ""),
                        createdAt = parseTimestamp(change.processedAt),
                        syncState = "SYNCED"
                    )
                )
                true
            }

            "SALE_ITEM" -> {
                val saleId = j.optStringOrNull("saleId") ?: return false
                val productId = j.optStringOrNull("productId") ?: return false
                dao.insertSaleItems(
                    listOf(
                        SaleItemEntity(
                            id = id,
                            saleId = saleId,
                            productId = productId,
                            productName = j.optString("productName", ""),
                            quantity = j.optLong("quantity", 0L).coerceAtLeast(0L),
                            unitPrice = j.optLong("unitPrice", 0L).coerceAtLeast(0L),
                            purchaseCost = j.optLong("purchaseCost", 0L).coerceAtLeast(0L),
                            lineTotal = j.optLong("lineTotal", 0L).coerceAtLeast(0L)
                        )
                    )
                )
                true
            }

            "PURCHASE" -> {
                val resolvedBiz = bizId ?: return false
                val branchId = j.optStringOrNull("branchId") ?: return false
                val totalAmount = j.optLong("totalAmount", -1L)
                if (totalAmount < 0L) return false
                dao.insertPurchase(
                    PurchaseEntity(
                        id = id,
                        idempotencyKey = j.optString("idempotencyKey", change.idempotencyKey),
                        businessId = resolvedBiz,
                        branchId = branchId,
                        supplierId = j.optStringOrNull("supplierId"),
                        supplierName = j.optString("supplierName", ""),
                        subtotal = j.optLong("subtotal", totalAmount).coerceAtLeast(0L),
                        discountAmount = j.optLong("discountAmount", 0L).coerceAtLeast(0L),
                        totalAmount = totalAmount,
                        paidAmount = j.optLong("paidAmount", 0L).coerceAtLeast(0L),
                        remainingPayable = j.optLong("payableAmount", j.optLong("remainingPayable", 0L)).coerceAtLeast(0L),
                        status = j.optString("status", "COMPLETED"),
                        notes = j.optString("notes", ""),
                        createdAt = parseTimestamp(change.processedAt),
                        syncState = "SYNCED"
                    )
                )
                true
            }

            "PURCHASE_ITEM" -> {
                val purchaseId = j.optStringOrNull("purchaseId") ?: return false
                val productId = j.optStringOrNull("productId") ?: return false
                dao.insertPurchaseItems(
                    listOf(
                        PurchaseItemEntity(
                            id = id,
                            purchaseId = purchaseId,
                            productId = productId,
                            productName = j.optString("productName", ""),
                            quantity = j.optLong("quantity", 0L).coerceAtLeast(0L),
                            unitCost = j.optLong("unitCost", 0L).coerceAtLeast(0L),
                            expiryDate = j.optStringOrNull("expiryDate")?.let(::parseDateOnly),
                            lineTotal = j.optLong("lineTotal", 0L).coerceAtLeast(0L)
                        )
                    )
                )
                true
            }

            "SERVICE_ITEM" -> {
                val resolvedBiz = bizId ?: return false
                if (operation == "DELETE" || operation == "ARCHIVE") {
                    dao.archiveService(id)
                    return true
                }
                val name = j.optString("name", "").trim()
                if (name.isBlank()) return false
                dao.upsertService(
                    ServiceItemEntity(
                        id = id,
                        businessId = resolvedBiz,
                        name = name,
                        category = j.optString("category", "Xizmatlar"),
                        price = j.optLong("price", 0L).coerceAtLeast(0L),
                        durationMinutes = j.optInt("durationMinutes", 30).coerceAtLeast(1),
                        description = j.optString("description", ""),
                        isActive = j.optBoolean("isActive", true),
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            "SERVICE_ORDER" -> {
                val resolvedBiz = bizId ?: return false
                val branchId = j.optStringOrNull("branchId") ?: return false
                val amount = j.optLong("totalAmount", j.optLong("amount", -1L))
                if (amount < 0L) return false
                val existing = dao.getServiceOrderById(id)
                if (existing != null) {
                    dao.updateServiceOrderStatus(
                        id,
                        j.optString("status", existing.status),
                        j.optLong("paidAmount", existing.paidAmount).coerceAtLeast(0L)
                    )
                } else {
                    dao.insertServiceOrder(
                        ServiceOrderEntity(
                            id = id,
                            idempotencyKey = j.optString("idempotencyKey", change.idempotencyKey),
                            businessId = resolvedBiz,
                            branchId = branchId,
                            serviceId = j.optStringOrNull("serviceId"),
                            serviceName = j.optString("serviceName", "Xizmat"),
                            customerName = j.optString("customerName", ""),
                            amount = amount,
                            paidAmount = j.optLong("paidAmount", 0L).coerceAtLeast(0L),
                            status = j.optString("status", "OPEN"),
                            note = j.optString("notes", ""),
                            createdBy = currentUserId,
                            createdAt = parseTimestamp(change.processedAt)
                        )
                    )
                }
                true
            }

            "BRANCH" -> {
                val resolvedBiz = bizId ?: return false
                val name = j.optString("name", "").trim()
                if (name.isBlank()) return false
                dao.upsertBranch(
                    BranchEntity(
                        id = id,
                        businessId = resolvedBiz,
                        name = name,
                        address = j.optString("address", ""),
                        phone = j.optString("phone", ""),
                        isMain = j.optBoolean("isMain", false),
                        isActive = j.optBoolean("isActive", true),
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            "BUSINESS" -> {
                val name = j.optString("name", "").trim()
                if (name.isBlank()) return false
                dao.upsertBusiness(
                    BusinessEntity(
                        id = id,
                        ownerId = currentUserId,
                        name = name,
                        businessType = j.optString("businessType", "RETAIL"),
                        operatingMode = j.optString("operatingMode", "RETAIL_POS"),
                        posEnabled = j.optBoolean("posEnabled", true),
                        inventoryEnabled = j.optBoolean("inventoryEnabled", true),
                        servicesEnabled = j.optBoolean("servicesEnabled", false),
                        debtsEnabled = j.optBoolean("debtsEnabled", true),
                        employeesEnabled = j.optBoolean("employeesEnabled", true),
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            "EMPLOYEE" -> {
                val resolvedBiz = bizId ?: return false
                val name = j.optString("fullName", "").trim()
                if (name.isBlank()) return false
                dao.upsertEmployee(
                    EmployeeEntity(
                        id = id,
                        businessId = resolvedBiz,
                        branchId = j.optStringOrNull("branchId"),
                        fullName = name,
                        phone = j.optString("phone", ""),
                        email = j.optString("email", ""),
                        roleKey = j.optString("roleKey", "CASHIER"),
                        roleName = j.optString("roleName", "Kassir"),
                        status = j.optString("status", "ACTIVE"),
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            "BUDGET" -> {
                if (operation == "DELETE" || operation == "VOID") {
                    dao.deactivateBudget(id)
                    return true
                }
                val name = j.optString("name", "").trim()
                val limitAmount = j.optLong("limitAmount", -1L)
                val periodMonth = j.optString("periodMonth", "").trim()
                if (name.isBlank() || limitAmount <= 0L || periodMonth.length != 7) return false
                dao.upsertBudget(
                    BudgetEntity(
                        id = id,
                        ownerId = currentUserId,
                        name = name,
                        categoryName = j.optStringOrNull("categoryName"),
                        limitAmount = limitAmount,
                        periodMonth = periodMonth,
                        currency = j.optString("currency", "UZS"),
                        isActive = j.optBoolean("isActive", true),
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            "SAVINGS_GOAL" -> {
                val name = j.optString("name", "").trim()
                val targetAmount = j.optLong("targetAmount", -1L)
                if (name.isBlank() || targetAmount <= 0L) return false
                dao.upsertSavingsGoal(
                    SavingsGoalEntity(
                        id = id,
                        ownerId = currentUserId,
                        name = name,
                        targetAmount = targetAmount,
                        targetDate = j.optStringOrNull("targetDate")?.let(::parseTimestamp),
                        currency = j.optString("currency", "UZS"),
                        status = if (operation == "DELETE" || operation == "VOID") "ARCHIVED" else j.optString("status", "ACTIVE"),
                        notes = j.optString("notes", ""),
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            "SAVINGS_CONTRIBUTION" -> {
                val goalId = j.optStringOrNull("goalId") ?: return false
                val walletId = j.optStringOrNull("walletId") ?: return false
                val amount = j.optLong("amount", -1L)
                if (amount <= 0L) return false
                val cType = j.optString("contributionType", "DEPOSIT").uppercase(Locale.US)
                if (cType != "DEPOSIT" && cType != "WITHDRAW") return false
                dao.insertSavingsContribution(
                    SavingsContributionEntity(
                        id = id,
                        idempotencyKey = j.optString("idempotencyKey", change.idempotencyKey),
                        ownerId = currentUserId,
                        goalId = goalId,
                        walletId = walletId,
                        type = cType,
                        amount = amount,
                        note = j.optString("note", ""),
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            "RECURRING_TRANSACTION" -> {
                if (operation == "DELETE" || operation == "VOID") {
                    dao.deactivateRecurring(id)
                    return true
                }
                val walletId = j.optStringOrNull("walletId") ?: return false
                val amount = j.optLong("amount", -1L)
                if (amount <= 0L) return false
                dao.upsertRecurring(
                    RecurringTransactionEntity(
                        id = id,
                        ownerId = currentUserId,
                        scope = j.optString("scope", scope),
                        businessId = bizId,
                        walletId = walletId,
                        type = j.optString("txType", "EXPENSE"),
                        category = j.optString("category", "Boshqa"),
                        amount = amount,
                        description = j.optString("description", ""),
                        frequency = j.optString("frequency", "MONTHLY"),
                        intervalDays = j.optInt("intervalDays", 30).coerceAtLeast(1),
                        nextRunAt = parseTimestamp(j.optString("nextRunAt", change.processedAt)),
                        lastRunPeriodKey = j.optStringOrNull("lastRunPeriodKey"),
                        isPaused = j.optBoolean("isPaused", false),
                        isActive = j.optBoolean("isActive", true),
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            "CUSTOM_CATEGORY" -> {
                if (operation == "DELETE" || operation == "VOID") {
                    dao.deactivateCustomCategory(id)
                    return true
                }
                val name = j.optString("name", "").trim()
                if (name.isBlank()) return false
                dao.upsertCustomCategory(
                    CustomCategoryEntity(
                        id = id,
                        ownerId = currentUserId,
                        scope = j.optString("scope", scope),
                        businessId = bizId,
                        type = j.optString("categoryType", "EXPENSE"),
                        name = name,
                        iconKey = j.optString("iconKey", "category"),
                        isActive = j.optBoolean("isActive", true),
                        createdAt = parseTimestamp(change.processedAt)
                    )
                )
                true
            }

            else -> false
        }
    }

    private fun JSONObject.optStringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).trim().takeIf { it.isNotEmpty() }
    }

    private fun parseDateOnly(raw: String): Long? = try {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        sdf.parse(raw.trim())?.time
    } catch (_: Exception) {
        null
    }

    private fun parseTimestamp(raw: String): Long {
        if (raw.isBlank()) return System.currentTimeMillis()
        val formats = arrayOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd"
        )
        for (fmt in formats) {
            try {
                val sdf = SimpleDateFormat(fmt, Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                val parsed = sdf.parse(raw.trim())
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // try next format
            }
        }
        return System.currentTimeMillis()
    }
}
