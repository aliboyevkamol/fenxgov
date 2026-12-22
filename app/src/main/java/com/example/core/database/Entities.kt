package com.example.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val fullName: String,
    val phone: String,
    val email: String,
    val passwordHash: String,
    val passwordSalt: String,
    val status: String = "ACTIVE",
    val isServerLinked: Boolean = false,
    val hasPassword: Boolean = true,
    val authProvider: String = "LOCAL", // LOCAL / SERVER_PASSWORD / GOOGLE
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "otp_challenges")
data class OtpChallengeEntity(
    @PrimaryKey val id: String,
    val target: String,
    val codeHash: String,
    val salt: String,
    val purpose: String, // SIGNUP / LOGIN / RESET
    val attempts: Int = 0,
    val maxAttempts: Int = 5,
    val expiresAt: Long,
    val verified: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "businesses")
data class BusinessEntity(
    @PrimaryKey val id: String,
    val ownerId: String,
    val name: String,
    val businessType: String,
    val legalName: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val currency: String = "UZS",
    val timeZone: String = "Asia/Tashkent",
    val operatingMode: String = "RETAIL_POS", // SIMPLE_ACCOUNTING / RETAIL_POS / SERVICE_BUSINESS
    val posEnabled: Boolean = true,
    val inventoryEnabled: Boolean = true,
    val servicesEnabled: Boolean = false,
    val debtsEnabled: Boolean = true,
    val employeesEnabled: Boolean = true,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "branches", indices = [Index("businessId")])
data class BranchEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val name: String,
    val address: String = "",
    val phone: String = "",
    val isMain: Boolean = false,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "wallets", indices = [Index("scope"), Index("businessId")])
data class WalletEntity(
    @PrimaryKey val id: String,
    val scope: String, // PERSONAL / BUSINESS
    val ownerId: String,
    val businessId: String? = null,
    val branchId: String? = null,
    val name: String,
    val type: String, // CASH / BANK / CARD / EWALLET / OTHER
    val currency: String = "UZS",
    val openingBalance: Long = 0L,
    val description: String = "",
    val isActive: Boolean = true,
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "financial_transactions",
    indices = [Index("idempotencyKey", unique = true), Index("scope"), Index("businessId"), Index("walletId")]
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val idempotencyKey: String,
    val scope: String, // PERSONAL / BUSINESS
    val businessId: String? = null,
    val branchId: String? = null,
    val walletId: String,
    val targetWalletId: String? = null, // for TRANSFER
    val category: String,
    val type: String, // INCOME / EXPENSE / TRANSFER / ADJUSTMENT / REFUND / OPENING_BALANCE
    val amount: Long, // Always positive integer minor units (UZS)
    val currency: String = "UZS",
    val description: String = "",
    val partyName: String? = null,
    val refType: String? = null, // SALE / PURCHASE / DEBT_REPAYMENT / SAVINGS / RECURRING / SERVICE
    val refId: String? = null,
    val createdBy: String = "",
    val status: String = "COMPLETED", // COMPLETED / VOIDED
    val occurredAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val syncState: String = "PENDING"
)

// ==================== NEW PHASE 1 — PERSONAL FINANCE ENTITIES ====================

@Entity(tableName = "personal_budgets", indices = [Index("ownerId"), Index("periodMonth")])
data class BudgetEntity(
    @PrimaryKey val id: String,
    val ownerId: String,
    val name: String,
    val categoryName: String? = null, // null = overall monthly budget
    val limitAmount: Long,
    val periodMonth: String, // YYYY-MM
    val currency: String = "UZS",
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "savings_goals", indices = [Index("ownerId")])
data class SavingsGoalEntity(
    @PrimaryKey val id: String,
    val ownerId: String,
    val name: String,
    val targetAmount: Long,
    val targetDate: Long? = null,
    val currency: String = "UZS",
    val status: String = "ACTIVE", // ACTIVE / COMPLETED / ARCHIVED
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "savings_contributions",
    indices = [Index("idempotencyKey", unique = true), Index("goalId"), Index("ownerId")]
)
data class SavingsContributionEntity(
    @PrimaryKey val id: String,
    val idempotencyKey: String,
    val ownerId: String,
    val goalId: String,
    val walletId: String,
    val type: String, // DEPOSIT / WITHDRAW
    val amount: Long,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "recurring_transactions", indices = [Index("ownerId")])
data class RecurringTransactionEntity(
    @PrimaryKey val id: String,
    val ownerId: String,
    val scope: String = "PERSONAL",
    val businessId: String? = null,
    val walletId: String,
    val type: String, // INCOME / EXPENSE
    val category: String,
    val amount: Long,
    val description: String = "",
    val frequency: String = "MONTHLY", // DAILY / WEEKLY / MONTHLY / YEARLY / CUSTOM
    val intervalDays: Int = 30,
    val nextRunAt: Long,
    val lastRunPeriodKey: String? = null,
    val isPaused: Boolean = false,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_categories", indices = [Index("ownerId"), Index("scope")])
data class CustomCategoryEntity(
    @PrimaryKey val id: String,
    val ownerId: String,
    val scope: String = "PERSONAL",
    val businessId: String? = null,
    val type: String, // INCOME / EXPENSE
    val name: String,
    val iconKey: String = "category",
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

// ==================== PHASE 2 — SERVICE BUSINESS ENTITY ====================

@Entity(tableName = "service_items", indices = [Index("businessId")])
data class ServiceItemEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val name: String,
    val category: String = "Xizmatlar",
    val price: Long,
    val durationMinutes: Int = 30,
    val description: String = "",
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

// ==================== EXISTING BUSINESS ENTITIES ====================

@Entity(tableName = "products", indices = [Index("businessId"), Index("barcode")])
data class ProductEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val name: String,
    val sku: String = "",
    val barcode: String = "",
    val category: String = "Umumiy",
    val description: String = "",
    val purchasePrice: Long = 0L,
    val sellingPrice: Long = 0L,
    val unit: String = "dona",
    val minStock: Long = 5L,
    val active: Boolean = true,
    val trackExpiry: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "stock_batches", indices = [Index("businessId"), Index("branchId"), Index("productId")])
data class StockBatchEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String,
    val productId: String,
    val batchCode: String,
    val qtyInitial: Long,
    val qtyRemaining: Long,
    val purchaseCost: Long,
    val manufactureDate: Long? = null,
    val expiryDate: Long? = null,
    val supplierName: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "stock_movements",
    indices = [Index("idempotencyKey", unique = true), Index("businessId"), Index("productId")]
)
data class StockMovementEntity(
    @PrimaryKey val id: String,
    val idempotencyKey: String,
    val businessId: String,
    val branchId: String,
    val productId: String,
    val productName: String,
    val batchId: String? = null,
    val type: String, // IN / OUT / ADJUST / PURCHASE / SALE / RETURN
    val quantity: Long,
    val unitCost: Long = 0L,
    val refType: String? = null,
    val refId: String? = null,
    val note: String = "",
    val createdBy: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sales", indices = [Index("idempotencyKey", unique = true), Index("businessId"), Index("branchId")])
data class SaleEntity(
    @PrimaryKey val id: String,
    val idempotencyKey: String,
    val receiptNo: String,
    val businessId: String,
    val branchId: String,
    val customerId: String? = null,
    val customerName: String? = null,
    val cashierId: String,
    val cashierName: String,
    val subtotal: Long,
    val discountAmount: Long = 0L,
    val taxAmount: Long = 0L,
    val totalAmount: Long,
    val paidAmount: Long,
    val remainingDebt: Long = 0L,
    val paymentMethod: String,
    val status: String = "COMPLETED",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val syncState: String = "PENDING"
)

@Entity(tableName = "sale_items", indices = [Index("saleId")])
data class SaleItemEntity(
    @PrimaryKey val id: String,
    val saleId: String,
    val productId: String,
    val productName: String,
    val sku: String = "",
    val quantity: Long,
    val unitPrice: Long,
    val purchaseCost: Long = 0L,
    val discountAmount: Long = 0L,
    val lineTotal: Long
)

@Entity(tableName = "purchases", indices = [Index("idempotencyKey", unique = true), Index("businessId")])
data class PurchaseEntity(
    @PrimaryKey val id: String,
    val idempotencyKey: String,
    val businessId: String,
    val branchId: String,
    val supplierId: String? = null,
    val supplierName: String,
    val subtotal: Long,
    val discountAmount: Long = 0L,
    val totalAmount: Long,
    val paidAmount: Long,
    val remainingPayable: Long = 0L,
    val status: String,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val syncState: String = "PENDING"
)

@Entity(tableName = "purchase_items", indices = [Index("purchaseId")])
data class PurchaseItemEntity(
    @PrimaryKey val id: String,
    val purchaseId: String,
    val productId: String,
    val productName: String,
    val quantity: Long,
    val unitCost: Long,
    val expiryDate: Long? = null,
    val lineTotal: Long
)

@Entity(tableName = "contacts", indices = [Index("businessId"), Index("type")])
data class ContactEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val type: String, // CUSTOMER / SUPPLIER
    val name: String,
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val notes: String = "",
    val openingBalance: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "debts", indices = [Index("businessId"), Index("debtType")])
data class DebtEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String,
    val partyType: String,
    val partyId: String? = null,
    val partyName: String,
    val debtType: String, // RECEIVABLE / PAYABLE
    val originalAmount: Long,
    val currency: String = "UZS",
    val description: String = "",
    val refType: String? = null,
    val refId: String? = null,
    val dueDate: Long,
    val status: String = "OPEN",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "debt_repayments", indices = [Index("idempotencyKey", unique = true), Index("debtId")])
data class DebtRepaymentEntity(
    @PrimaryKey val id: String,
    val idempotencyKey: String,
    val debtId: String,
    val amount: Long,
    val walletId: String? = null,
    val paymentMethod: String = "CASH",
    val note: String = "",
    val paidAt: Long = System.currentTimeMillis(),
    val createdBy: String = ""
)

@Entity(tableName = "roles", indices = [Index("businessId")])
data class RoleEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val roleKey: String,
    val name: String,
    val permissionsCsv: String,
    val isSystem: Boolean = false,
    val description: String = "",
    val branchScope: String = "ASSIGNED", // ALL / ASSIGNED / SINGLE
    val dataVisibility: String = "OWN_BRANCH", // ALL / OWN_BRANCH / OWN_RECORDS
    val approvalLimit: Long = 0L,
    val isActive: Boolean = true
)

@Entity(tableName = "employees", indices = [Index("businessId")])
data class EmployeeEntity(
    @PrimaryKey val id: String,
    val businessId: String,
    val branchId: String? = null,
    val fullName: String,
    val phone: String = "",
    val email: String = "",
    val roleKey: String,
    val roleName: String,
    val status: String = "INVITED", // DRAFT / INVITED / ACTIVE / SUSPENDED / REMOVED
    val inviteCode: String = "",
    val employeeCode: String = "",
    val assignedBranchIdsCsv: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "app_notifications")
data class NotificationEntity(
    @PrimaryKey val id: String,
    val businessId: String? = null,
    val type: String,
    val title: String,
    val body: String,
    val isRead: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val businessId: String? = null,
    val actorId: String,
    val actorName: String,
    val action: String,
    val entityType: String,
    val entityId: String,
    val summary: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sync_queue", indices = [Index("idempotencyKey", unique = true), Index("status"), Index("ownerUserId")])
data class SyncQueueEntity(
    @PrimaryKey val id: String,
    val entityType: String,
    val entityId: String,
    val operation: String,
    val idempotencyKey: String,
    val scope: String = "PERSONAL", // PERSONAL / BUSINESS
    val businessId: String? = null,
    val ownerUserId: String = "",
    val entityVersion: Long = 1L,
    val payloadJson: String = "{}",
    val attempts: Int = 0,
    val status: String = "PENDING", // PENDING / PROCESSING / SYNCED / FAILED / CONFLICT
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "service_orders", indices = [Index("businessId"), Index("branchId")])
data class ServiceOrderEntity(
    @PrimaryKey val id: String,
    val idempotencyKey: String,
    val businessId: String,
    val branchId: String,
    val serviceId: String? = null,
    val serviceName: String,
    val customerName: String = "",
    val amount: Long,
    val paidAmount: Long = 0L,
    val status: String = "OPEN", // OPEN / COMPLETED / CANCELLED
    val note: String = "",
    val createdBy: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "sync_conflicts", indices = [Index("idempotencyKey", unique = true), Index("resolutionStatus")])
data class SyncConflictEntity(
    @PrimaryKey val id: String,
    val idempotencyKey: String,
    val entityType: String,
    val entityId: String,
    val message: String,
    val clientPayloadJson: String = "{}",
    val serverPayloadJson: String = "{}",
    val resolutionStatus: String = "OPEN", // OPEN / RESOLVED_CLIENT / RESOLVED_SERVER
    val createdAt: Long = System.currentTimeMillis()
)
