package com.example.core.sync

import com.example.core.database.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Produces deterministic, exact JSON payloads (integer UZS minor units — zero Double/Float)
 * for every entity pushed through the PulDaftar 2.0 offline-first sync engine.
 */
object SyncPayloadBuilder {

    private fun isoDate(millis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(millis))
    }

    private fun isoTimestamp(millis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(millis))
    }

    fun wallet(w: WalletEntity): String = JSONObject().apply {
        put("id", w.id)
        put("scope", w.scope)
        w.businessId?.let { put("businessId", it) }
        w.branchId?.let { put("branchId", it) }
        put("name", w.name)
        put("walletType", w.type)
        put("currency", w.currency)
        put("openingBalance", w.openingBalance)
        put("description", w.description)
        put("isArchived", w.isArchived)
    }.toString()

    fun transaction(t: TransactionEntity): String = JSONObject().apply {
        put("id", t.id)
        put("idempotencyKey", t.idempotencyKey)
        put("scope", t.scope)
        t.businessId?.let { put("businessId", it) }
        t.branchId?.let { put("branchId", it) }
        put("walletId", t.walletId)
        t.targetWalletId?.let { put("targetWalletId", it) }
        put("txType", t.type)
        put("category", t.category)
        put("amount", t.amount)
        put("currency", t.currency)
        put("description", t.description)
        t.partyName?.let { put("partyName", it) }
        put("status", t.status)
        put("occurredAt", isoTimestamp(t.occurredAt))
    }.toString()

    fun product(p: ProductEntity): String = JSONObject().apply {
        put("id", p.id)
        put("businessId", p.businessId)
        put("name", p.name)
        put("sku", p.sku)
        put("barcode", p.barcode)
        put("category", p.category)
        put("description", p.description)
        put("purchasePrice", p.purchasePrice)
        put("sellingPrice", p.sellingPrice)
        put("unit", p.unit)
        put("minStock", p.minStock)
        put("trackExpiry", p.trackExpiry)
        put("isActive", p.active)
    }.toString()

    fun stockBatch(b: StockBatchEntity): String = JSONObject().apply {
        put("id", b.id)
        put("businessId", b.businessId)
        put("branchId", b.branchId)
        put("productId", b.productId)
        put("batchCode", b.batchCode)
        put("qtyInitial", b.qtyInitial)
        put("qtyRemaining", b.qtyRemaining)
        put("purchaseCost", b.purchaseCost)
        put("supplierName", b.supplierName)
        b.manufactureDate?.let { put("manufactureDate", isoDate(it)) }
        b.expiryDate?.let { put("expiryDate", isoDate(it)) }
    }.toString()

    fun stockMovement(m: StockMovementEntity): String = JSONObject().apply {
        put("id", m.id)
        put("idempotencyKey", m.idempotencyKey)
        put("businessId", m.businessId)
        put("branchId", m.branchId)
        put("productId", m.productId)
        m.batchId?.let { put("batchId", it) }
        put("movementType", m.type)
        put("quantity", m.quantity)
        put("unitCost", m.unitCost)
        m.refType?.let { put("refType", it) }
        put("note", m.note)
    }.toString()

    fun sale(s: SaleEntity): String = JSONObject().apply {
        put("id", s.id)
        put("idempotencyKey", s.idempotencyKey)
        put("receiptNo", s.receiptNo)
        put("businessId", s.businessId)
        put("branchId", s.branchId)
        s.customerId?.let { put("customerId", it) }
        s.customerName?.let { put("customerName", it) }
        put("subtotal", s.subtotal)
        put("discountAmount", s.discountAmount)
        put("taxAmount", s.taxAmount)
        put("totalAmount", s.totalAmount)
        put("paidAmount", s.paidAmount)
        put("remainingDebt", s.remainingDebt)
        put("paymentMethod", s.paymentMethod)
        put("status", s.status)
        put("notes", s.notes)
    }.toString()

    fun saleItem(i: SaleItemEntity): String = JSONObject().apply {
        put("id", i.id)
        put("saleId", i.saleId)
        put("productId", i.productId)
        put("quantity", i.quantity)
        put("unitPrice", i.unitPrice)
        put("purchaseCost", i.purchaseCost)
        put("lineTotal", i.lineTotal)
    }.toString()

    fun purchase(p: PurchaseEntity): String = JSONObject().apply {
        put("id", p.id)
        put("idempotencyKey", p.idempotencyKey)
        put("businessId", p.businessId)
        put("branchId", p.branchId)
        p.supplierId?.let { put("supplierId", it) }
        put("supplierName", p.supplierName)
        put("subtotal", p.subtotal)
        put("discountAmount", p.discountAmount)
        put("totalAmount", p.totalAmount)
        put("paidAmount", p.paidAmount)
        put("payableAmount", p.remainingPayable)
        put("status", p.status)
        put("notes", p.notes)
    }.toString()

    fun purchaseItem(i: PurchaseItemEntity): String = JSONObject().apply {
        put("id", i.id)
        put("purchaseId", i.purchaseId)
        put("productId", i.productId)
        put("productName", i.productName)
        put("quantity", i.quantity)
        put("unitCost", i.unitCost)
        i.expiryDate?.let { put("expiryDate", isoDate(it)) }
        put("lineTotal", i.lineTotal)
    }.toString()

    fun contact(c: ContactEntity): String = JSONObject().apply {
        put("id", c.id)
        put("businessId", c.businessId)
        put("contactType", c.type)
        put("name", c.name)
        put("phone", c.phone)
        put("email", c.email)
        put("address", c.address)
        put("notes", c.notes)
    }.toString()

    fun debt(d: DebtEntity): String = JSONObject().apply {
        put("id", d.id)
        put("businessId", d.businessId)
        put("branchId", d.branchId)
        put("partyType", d.partyType)
        d.partyId?.let { put("partyId", it) }
        put("partyName", d.partyName)
        put("debtType", d.debtType)
        put("originalAmount", d.originalAmount)
        put("currency", d.currency)
        put("description", d.description)
        d.refType?.let { put("refType", it) }
        put("dueDate", isoDate(d.dueDate))
        put("status", d.status)
    }.toString()

    fun debtRepayment(r: DebtRepaymentEntity): String = JSONObject().apply {
        put("id", r.id)
        put("idempotencyKey", r.idempotencyKey)
        put("debtId", r.debtId)
        put("amount", r.amount)
        put("paymentMethod", r.paymentMethod)
        put("paidAt", isoTimestamp(r.paidAt))
    }.toString()

    fun serviceItem(s: ServiceItemEntity): String = JSONObject().apply {
        put("id", s.id)
        put("businessId", s.businessId)
        put("name", s.name)
        put("category", s.category)
        put("price", s.price)
        put("durationMinutes", s.durationMinutes)
        put("description", s.description)
        put("isActive", s.isActive)
    }.toString()

    fun serviceOrder(o: ServiceOrderEntity): String = JSONObject().apply {
        put("id", o.id)
        put("idempotencyKey", o.idempotencyKey)
        put("businessId", o.businessId)
        put("branchId", o.branchId)
        o.serviceId?.let { put("serviceId", it) }
        put("serviceName", o.serviceName)
        put("customerName", o.customerName)
        put("totalAmount", o.amount)
        put("paidAmount", o.paidAmount)
        put("status", o.status)
        put("notes", o.note)
    }.toString()

    fun employee(e: EmployeeEntity): String = JSONObject().apply {
        put("id", e.id)
        put("businessId", e.businessId)
        put("fullName", e.fullName)
        put("phone", e.phone)
        put("email", e.email)
        put("status", e.status)
    }.toString()

    fun branch(b: BranchEntity): String = JSONObject().apply {
        put("id", b.id)
        put("businessId", b.businessId)
        put("name", b.name)
        put("address", b.address)
        put("phone", b.phone)
        put("isMain", b.isMain)
        put("isActive", b.isActive)
    }.toString()

    fun business(b: BusinessEntity): String = JSONObject().apply {
        put("id", b.id)
        put("name", b.name)
        put("operatingMode", b.operatingMode)
        put("posEnabled", b.posEnabled)
        put("inventoryEnabled", b.inventoryEnabled)
        put("servicesEnabled", b.servicesEnabled)
        put("debtsEnabled", b.debtsEnabled)
        put("employeesEnabled", b.employeesEnabled)
    }.toString()

    fun budget(b: BudgetEntity): String = JSONObject().apply {
        put("id", b.id)
        put("name", b.name)
        b.categoryName?.let { put("categoryName", it) }
        put("limitAmount", b.limitAmount)
        put("periodMonth", b.periodMonth)
        put("currency", b.currency)
        put("isActive", b.isActive)
    }.toString()

    fun savingsGoal(g: SavingsGoalEntity): String = JSONObject().apply {
        put("id", g.id)
        put("name", g.name)
        put("targetAmount", g.targetAmount)
        g.targetDate?.let { put("targetDate", isoTimestamp(it)) }
        put("currency", g.currency)
        put("status", g.status)
        put("notes", g.notes)
    }.toString()

    fun savingsContribution(c: SavingsContributionEntity): String = JSONObject().apply {
        put("id", c.id)
        put("idempotencyKey", c.idempotencyKey)
        put("goalId", c.goalId)
        put("walletId", c.walletId)
        put("contributionType", c.type)
        put("amount", c.amount)
        put("note", c.note)
    }.toString()

    fun recurringTransaction(r: RecurringTransactionEntity): String = JSONObject().apply {
        put("id", r.id)
        put("scope", r.scope)
        r.businessId?.let { put("businessId", it) }
        put("walletId", r.walletId)
        put("txType", r.type)
        put("category", r.category)
        put("amount", r.amount)
        put("description", r.description)
        put("frequency", r.frequency)
        put("intervalDays", r.intervalDays)
        put("nextRunAt", isoTimestamp(r.nextRunAt))
        r.lastRunPeriodKey?.let { put("lastRunPeriodKey", it) }
        put("isPaused", r.isPaused)
        put("isActive", r.isActive)
    }.toString()

    fun customCategory(c: CustomCategoryEntity): String = JSONObject().apply {
        put("id", c.id)
        put("scope", c.scope)
        c.businessId?.let { put("businessId", it) }
        put("categoryType", c.type)
        put("name", c.name)
        put("iconKey", c.iconKey)
        put("isActive", c.isActive)
    }.toString()
}
