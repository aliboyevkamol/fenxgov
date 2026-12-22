package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.common.AppLanguage
import com.example.core.common.SecurityUtils
import com.example.core.database.*
import com.example.core.domain.CartLine
import com.example.core.domain.PulDaftarRepository
import com.example.core.domain.PurchaseLineInput
import com.example.core.domain.RepoResult
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

data class AuthFlowContext(
    val pendingTarget: String = "",
    val pendingPurpose: String = "SIGNUP",
    val devPreviewOtp: String? = null
)

data class PosState(
    val cart: List<CartLine> = emptyList(),
    val orderDiscount: Long = 0L,
    val taxPercent: Int = 0,
    val selectedCustomerId: String? = null,
    val selectedCustomerName: String? = null,
    val notes: String = "",
    val lastScannedBarcode: String = "",
    val currentIdempotencyKey: String = SecurityUtils.generateIdempotencyKey()
) {
    val subtotal: Long get() = cart.sumOf { it.lineTotal }
    val taxAmount: Long get() = ((subtotal - orderDiscount).coerceAtLeast(0L) * taxPercent.toLong()) / 100L
    val total: Long get() = (subtotal - orderDiscount + taxAmount).coerceAtLeast(0L)
}

data class FilterState(
    val query: String = "",
    val type: String = "ALL", // ALL / INCOME / EXPENSE / TRANSFER
    val walletId: String? = null,
    val dateRangeDays: Int = 365
)

data class AppUiState(
    val prefs: UserSessionPrefs = UserSessionPrefs(),
    val currentUser: UserEntity? = null,
    val businesses: List<BusinessEntity> = emptyList(),
    val branches: List<BranchEntity> = emptyList(),
    val wallets: List<WalletEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val products: List<ProductEntity> = emptyList(),
    val batches: List<StockBatchEntity> = emptyList(),
    val movements: List<StockMovementEntity> = emptyList(),
    val sales: List<SaleEntity> = emptyList(),
    val saleItems: List<SaleItemEntity> = emptyList(),
    val purchases: List<PurchaseEntity> = emptyList(),
    val contacts: List<ContactEntity> = emptyList(),
    val debts: List<DebtEntity> = emptyList(),
    val repayments: List<DebtRepaymentEntity> = emptyList(),
    val roles: List<RoleEntity> = emptyList(),
    val employees: List<EmployeeEntity> = emptyList(),
    val notifications: List<NotificationEntity> = emptyList(),
    val auditLogs: List<AuditLogEntity> = emptyList(),
    val syncQueue: List<SyncQueueEntity> = emptyList(),
    val pendingSyncCount: Int = 0,
    val isReady: Boolean = false
) {
    val isAuthenticated: Boolean get() = !prefs.userId.isNullOrBlank()
    val activeBusiness: BusinessEntity?
        get() = businesses.firstOrNull { it.id == prefs.activeBusinessId } ?: businesses.firstOrNull()
    val activeBranch: BranchEntity?
        get() = branches.firstOrNull { it.id == prefs.activeBranchId }
            ?: branches.firstOrNull { it.businessId == activeBusiness?.id }
            ?: branches.firstOrNull()

    val personalWallets: List<WalletEntity> get() = wallets.filter { it.scope == "PERSONAL" }
    val businessWallets: List<WalletEntity> get() = wallets.filter { it.scope == "BUSINESS" }
    val personalTransactions: List<TransactionEntity> get() = transactions.filter { it.scope == "PERSONAL" }
    val businessTransactions: List<TransactionEntity> get() = transactions.filter { it.scope == "BUSINESS" }

    val customers: List<ContactEntity> get() = contacts.filter { it.type == "CUSTOMER" }
    val suppliers: List<ContactEntity> get() = contacts.filter { it.type == "SUPPLIER" }

    // Deterministic Ledger Calculations (no cached drifting balance!)
    fun walletBalance(wallet: WalletEntity): Long {
        val incoming = transactions.filter {
            (it.walletId == wallet.id && (it.type == "INCOME" || it.type == "OPENING_BALANCE")) ||
                (it.targetWalletId == wallet.id && it.type == "TRANSFER")
        }.sumOf { it.amount }
        val outgoing = transactions.filter {
            it.walletId == wallet.id && (it.type == "EXPENSE" || it.type == "REFUND" || it.type == "TRANSFER")
        }.sumOf { it.amount }
        return wallet.openingBalance + incoming - outgoing
    }

    val personalTotalBalance: Long get() = personalWallets.sumOf { walletBalance(it) }
    val personalIncome: Long get() = personalTransactions.filter { it.type == "INCOME" }.sumOf { it.amount }
    val personalExpense: Long get() = personalTransactions.filter { it.type == "EXPENSE" }.sumOf { it.amount }

    val businessCashBalance: Long get() = businessWallets.sumOf { walletBalance(it) }
    val businessTotalIncome: Long get() = businessTransactions.filter { it.type == "INCOME" }.sumOf { it.amount }
    val businessTotalExpense: Long get() = businessTransactions.filter { it.type == "EXPENSE" || it.type == "REFUND" }.sumOf { it.amount }
    val totalSalesAmount: Long get() = sales.filter { it.status == "COMPLETED" }.sumOf { it.totalAmount }

    val totalCogs: Long get() = saleItems.filter { si ->
        sales.any { s -> s.id == si.saleId && s.status == "COMPLETED" }
    }.sumOf { it.purchaseCost * it.quantity }

    val grossProfit: Long get() = (totalSalesAmount - totalCogs).coerceAtLeast(0L)

    fun productStock(productId: String, branchId: String? = null): Long =
        batches.filter { it.productId == productId && (branchId == null || it.branchId == branchId) }
            .sumOf { it.qtyRemaining }

    val lowStockProducts: List<ProductEntity>
        get() = products.filter { productStock(it.id, activeBranch?.id) <= it.minStock }

    fun debtPaid(debtId: String): Long =
        repayments.filter { it.debtId == debtId }.sumOf { it.amount }

    fun debtRemaining(debt: DebtEntity): Long =
        (debt.originalAmount - debtPaid(debt.id)).coerceAtLeast(0L)

    val totalReceivables: Long
        get() = debts.filter { it.debtType == "RECEIVABLE" }.sumOf { debtRemaining(it) }

    val totalPayables: Long
        get() = debts.filter { it.debtType == "PAYABLE" }.sumOf { debtRemaining(it) }

    val unreadNotificationsCount: Int
        get() = notifications.count { !it.isRead }
}

class MainViewModel(
    val repo: PulDaftarRepository,
    private val prefs: SessionPreferences
) : ViewModel() {

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _authFlow = MutableStateFlow(AuthFlowContext())
    val authFlow: StateFlow<AuthFlowContext> = _authFlow.asStateFlow()

    private val _posState = MutableStateFlow(PosState())
    val posState: StateFlow<PosState> = _posState.asStateFlow()

    private val _filterState = MutableStateFlow(FilterState())
    val filterState: StateFlow<FilterState> = _filterState.asStateFlow()

    private val _lastScannedCode = MutableStateFlow("")
    val lastScannedCode: StateFlow<String> = _lastScannedCode.asStateFlow()

    private val userFlow: Flow<UserEntity?> = repo.sessionPrefs
        .map { it.userId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id != null) repo.observeUser(id) else flowOf(null) }

    val uiState: StateFlow<AppUiState> = combine(
        combine(repo.sessionPrefs, userFlow, repo.businesses, repo.allBranches, repo.allWallets) { p, u, b, br, w ->
            listOf(p, u, b, br, w)
        },
        combine(repo.allTransactions, repo.products, repo.stockBatches, repo.stockMovements, repo.sales) { t, pr, ba, m, s ->
            listOf(t, pr, ba, m, s)
        },
        combine(repo.saleItems, repo.purchases, repo.contacts, repo.debts, repo.repayments) { si, pu, c, d, r ->
            listOf(si, pu, c, d, r)
        },
        combine(repo.roles, repo.employees, repo.notifications, repo.auditLogs, repo.syncQueue) { ro, e, n, a, sq ->
            listOf(ro, e, n, a, sq)
        },
        repo.pendingSyncCount
    ) { g1, g2, g3, g4, syncCount ->
        @Suppress("UNCHECKED_CAST")
        AppUiState(
            prefs = g1[0] as UserSessionPrefs,
            currentUser = g1[1] as UserEntity?,
            businesses = g1[2] as List<BusinessEntity>,
            branches = g1[3] as List<BranchEntity>,
            wallets = g1[4] as List<WalletEntity>,
            transactions = g2[0] as List<TransactionEntity>,
            products = g2[1] as List<ProductEntity>,
            batches = g2[2] as List<StockBatchEntity>,
            movements = g2[3] as List<StockMovementEntity>,
            sales = g2[4] as List<SaleEntity>,
            saleItems = g3[0] as List<SaleItemEntity>,
            purchases = g3[1] as List<PurchaseEntity>,
            contacts = g3[2] as List<ContactEntity>,
            debts = g3[3] as List<DebtEntity>,
            repayments = g3[4] as List<DebtRepaymentEntity>,
            roles = g4[0] as List<RoleEntity>,
            employees = g4[1] as List<EmployeeEntity>,
            notifications = g4[2] as List<NotificationEntity>,
            auditLogs = g4[3] as List<AuditLogEntity>,
            syncQueue = g4[4] as List<SyncQueueEntity>,
            pendingSyncCount = syncCount,
            isReady = true
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppUiState())

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun consumeToast() {
        _toastMessage.value = null
    }

    fun setLastScannedCode(code: String) {
        _lastScannedCode.value = code
        _posState.update { it.copy(lastScannedBarcode = code) }
    }

    fun updateFilter(transform: (FilterState) -> FilterState) {
        _filterState.update(transform)
    }

    // ==================== AUTH ACTIONS ====================
    fun startOtp(target: String, purpose: String, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val code = repo.createOtpChallenge(target, purpose)
            _authFlow.value = AuthFlowContext(target, purpose, code)
            onDone(code)
        }
    }

    fun verifyOtp(code: String, onResult: (Boolean, String?) -> Unit) {
        val ctx = _authFlow.value
        viewModelScope.launch {
            when (val r = repo.verifyOtpChallenge(ctx.pendingTarget, ctx.pendingPurpose, code)) {
                is RepoResult.Ok -> onResult(true, null)
                is RepoResult.Err -> onResult(false, r.message)
            }
        }
    }

    fun register(fullName: String, phone: String, email: String, password: String, businessName: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            when (val r = repo.registerUser(fullName, phone, email, password, businessName)) {
                is RepoResult.Ok -> onResult(true, null)
                is RepoResult.Err -> onResult(false, r.message)
            }
        }
    }

    fun login(contact: String, password: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            when (val r = repo.login(contact, password)) {
                is RepoResult.Ok -> onResult(true, null)
                is RepoResult.Err -> onResult(false, r.message)
            }
        }
    }

    fun resetPassword(newPassword: String, onResult: (Boolean, String?) -> Unit) {
        val target = _authFlow.value.pendingTarget
        viewModelScope.launch {
            when (val r = repo.resetPassword(target, newPassword)) {
                is RepoResult.Ok -> onResult(true, null)
                is RepoResult.Err -> onResult(false, r.message)
            }
        }
    }

    fun logout() {
        viewModelScope.launch { repo.logout() }
    }

    // ==================== MODE, PREFS, SYNC ====================
    fun setMode(mode: String) {
        viewModelScope.launch { prefs.setActiveMode(mode) }
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch { prefs.setLanguage(lang) }
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { prefs.setDarkTheme(enabled) }
    }

    fun setActiveBranch(branchId: String) {
        viewModelScope.launch {
            prefs.setActiveBranch(branchId)
            showToast("Filial almashtirildi")
        }
    }

    fun setNotificationPrefs(lowStock: Boolean, expiry: Boolean, debtDue: Boolean) {
        viewModelScope.launch { prefs.updateNotificationPrefs(lowStock, expiry, debtDue) }
    }

    fun setSecurityPrefs(biometric: Boolean, pin: Boolean) {
        viewModelScope.launch { prefs.updateSecurityPrefs(biometric, pin) }
    }

    fun setBackendUrl(url: String) {
        viewModelScope.launch {
            prefs.setBackendUrl(url)
            showToast("Server manzili saqlandi")
        }
    }

    fun runManualSync() {
        viewModelScope.launch {
            repo.flushSyncQueue()
            showToast("Lokal navbat sinxronlashga belgilandi (server bilan ulanganda avtomatik jo‘natiladi)")
        }
    }

    fun loadSampleData() {
        val s = uiState.value
        val bizId = s.activeBusiness?.id ?: return
        val brId = s.activeBranch?.id ?: return
        val user = s.currentUser ?: return
        viewModelScope.launch {
            repo.loadSampleStoreData(bizId, brId, user.id, user.fullName)
            showToast("Namuna ma’lumotlar yuklandi")
        }
    }

    // ==================== POS CART ====================
    fun addToCart(product: ProductEntity) {
        _posState.update { st ->
            val idx = st.cart.indexOfFirst { it.product.id == product.id }
            val updated = if (idx >= 0) {
                st.cart.toMutableList().also { it[idx] = it[idx].copy(quantity = it[idx].quantity + 1) }
            } else {
                st.cart + CartLine(product, 1L)
            }
            st.copy(cart = updated)
        }
    }

    fun updateCartQty(productId: String, delta: Long) {
        _posState.update { st ->
            val updated = st.cart.mapNotNull { line ->
                if (line.product.id == productId) {
                    val newQty = line.quantity + delta
                    if (newQty <= 0L) null else line.copy(quantity = newQty)
                } else line
            }
            st.copy(cart = updated)
        }
    }

    fun removeFromCart(productId: String) {
        _posState.update { st -> st.copy(cart = st.cart.filterNot { it.product.id == productId }) }
    }

    fun updateOrderSettings(discount: Long, taxPercent: Int, customerId: String?, customerName: String?, notes: String) {
        _posState.update {
            it.copy(
                orderDiscount = discount.coerceAtLeast(0L),
                taxPercent = taxPercent.coerceIn(0, 100),
                selectedCustomerId = customerId,
                selectedCustomerName = customerName,
                notes = notes
            )
        }
    }

    fun clearCart() {
        _posState.value = PosState()
    }

    fun checkout(paymentMethod: String, paidAmount: Long, onSuccess: (SaleEntity) -> Unit, onError: (String) -> Unit) {
        val s = uiState.value
        val pos = _posState.value
        val biz = s.activeBusiness ?: return onError("Biznes topilmadi")
        val br = s.activeBranch ?: return onError("Filial topilmadi")
        val wallet = s.businessWallets.firstOrNull {
            if (paymentMethod == "CARD") it.type == "CARD" else it.type == "CASH"
        } ?: s.businessWallets.firstOrNull() ?: return onError("Kassa hamyoni topilmadi")
        val user = s.currentUser ?: return onError("Foydalanuvchi topilmadi")

        viewModelScope.launch {
            when (val r = repo.completeSale(
                businessId = biz.id,
                branchId = br.id,
                walletId = wallet.id,
                cashierId = user.id,
                cashierName = user.fullName,
                cart = pos.cart,
                orderDiscount = pos.orderDiscount,
                taxAmount = pos.taxAmount,
                paymentMethod = paymentMethod,
                paidAmountInput = paidAmount,
                customerId = pos.selectedCustomerId,
                customerName = pos.selectedCustomerName,
                notes = pos.notes,
                idempotencyKey = pos.currentIdempotencyKey
            )) {
                is RepoResult.Ok -> {
                    _posState.value = PosState()
                    onSuccess(r.data)
                }
                is RepoResult.Err -> onError(r.message)
            }
        }
    }

    fun refundSale(saleId: String, onDone: (String) -> Unit) {
        val s = uiState.value
        val wallet = s.businessWallets.firstOrNull() ?: return
        val user = s.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.refundSale(saleId, wallet.id, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone("Chek qaytarildi va omborga tiklandi")
                is RepoResult.Err -> onDone(r.message)
            }
        }
    }

    // ==================== WALLETS & TRANSACTIONS ====================
    fun addWallet(scope: String, name: String, type: String, currency: String, opening: Long, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value
        val userId = s.currentUser?.id ?: return
        viewModelScope.launch {
            when (val r = repo.addWallet(scope, userId, if (scope == "BUSINESS") s.activeBusiness?.id else null, if (scope == "BUSINESS") s.activeBranch?.id else null, name, type, currency, opening)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun addTransaction(
        scope: String,
        walletId: String,
        category: String,
        type: String,
        amount: Long,
        description: String,
        targetWalletId: String? = null,
        partyName: String? = null,
        onDone: (Boolean, String?) -> Unit
    ) {
        val s = uiState.value
        val user = s.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.recordTransaction(
                scope = scope,
                businessId = if (scope == "BUSINESS") s.activeBusiness?.id else null,
                branchId = if (scope == "BUSINESS") s.activeBranch?.id else null,
                walletId = walletId,
                category = category,
                type = type,
                amount = amount,
                description = description,
                actorId = user.id,
                actorName = user.fullName,
                targetWalletId = targetWalletId,
                partyName = partyName
            )) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun voidTransaction(txId: String) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch {
            repo.voidTransaction(txId, user.id, user.fullName)
            showToast("Amal bekor qilindi (audit tarixida saqlandi)")
        }
    }

    // ==================== PRODUCTS, STOCK & PURCHASES ====================
    fun saveProduct(
        existingId: String?,
        name: String,
        sku: String,
        barcode: String,
        category: String,
        description: String,
        purchasePrice: Long,
        sellingPrice: Long,
        unit: String,
        minStock: Long,
        trackExpiry: Boolean,
        initialStock: Long,
        onDone: (Boolean, String?) -> Unit
    ) {
        val s = uiState.value
        val biz = s.activeBusiness ?: return onDone(false, "Biznes topilmadi")
        val user = s.currentUser ?: return
        val product = ProductEntity(
            id = existingId ?: "p_${UUID.randomUUID().toString().take(10)}",
            businessId = biz.id,
            name = name.trim(),
            sku = sku.trim(),
            barcode = barcode.trim(),
            category = category.trim().ifBlank { "Umumiy" },
            description = description.trim(),
            purchasePrice = purchasePrice,
            sellingPrice = sellingPrice,
            unit = unit.ifBlank { "dona" },
            minStock = minStock,
            active = true,
            trackExpiry = trackExpiry
        )
        viewModelScope.launch {
            when (val r = repo.saveProduct(product, if (existingId == null) initialStock else 0L, s.activeBranch?.id, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun archiveProduct(productId: String) {
        val s = uiState.value
        val biz = s.activeBusiness ?: return
        val user = s.currentUser ?: return
        viewModelScope.launch {
            repo.archiveProduct(productId, biz.id, user.id, user.fullName)
            showToast("Mahsulot arxivlandi")
        }
    }

    fun stockIn(product: ProductEntity, qty: Long, unitCost: Long, expiryDate: Long?, supplier: String, note: String, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value
        val biz = s.activeBusiness ?: return
        val br = s.activeBranch ?: return
        val user = s.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.stockIn(biz.id, br.id, product, qty, unitCost, expiryDate, supplier, note, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun stockOut(product: ProductEntity, qty: Long, note: String, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value
        val biz = s.activeBusiness ?: return
        val br = s.activeBranch ?: return
        val user = s.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.stockOutFefo(biz.id, br.id, product, qty, note, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun createPurchase(
        supplierId: String?,
        supplierName: String,
        lines: List<PurchaseLineInput>,
        discount: Long,
        paidAmount: Long,
        notes: String,
        onDone: (Boolean, String?) -> Unit
    ) {
        val s = uiState.value
        val biz = s.activeBusiness ?: return
        val br = s.activeBranch ?: return
        val wallet = s.businessWallets.firstOrNull() ?: return onDone(false, "Hamyon topilmadi")
        val user = s.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.createPurchase(biz.id, br.id, wallet.id, supplierId, supplierName, lines, discount, paidAmount, notes, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    // ==================== CONTACTS & DEBTS ====================
    fun saveContact(type: String, name: String, phone: String, email: String, address: String, notes: String, openingBalance: Long = 0L, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value
        val biz = s.activeBusiness ?: return
        val user = s.currentUser ?: return
        viewModelScope.launch {
            val contact = ContactEntity("cnt_${UUID.randomUUID().toString().take(10)}", biz.id, type, name.trim(), phone.trim(), email.trim(), address.trim(), notes.trim(), openingBalance)
            when (val r = repo.saveContact(contact, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun createDebt(partyType: String, partyId: String?, partyName: String, debtType: String, amount: Long, description: String, dueDate: Long, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value
        val biz = s.activeBusiness ?: return
        val br = s.activeBranch ?: return
        val user = s.currentUser ?: return
        viewModelScope.launch {
            val debt = DebtEntity("dbt_${UUID.randomUUID().toString().take(10)}", biz.id, br.id, partyType, partyId, partyName.trim(), debtType, amount, "UZS", description.trim(), null, null, dueDate)
            when (val r = repo.createDebt(debt, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun recordRepayment(debtId: String, amount: Long, walletId: String?, method: String, note: String, onDone: (Boolean, String?) -> Unit) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.recordRepayment(debtId, amount, walletId, method, note, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    // ==================== TEAM, ROLES & BRANCHES ====================
    fun inviteEmployee(fullName: String, phone: String, email: String, roleKey: String, roleName: String, branchId: String?, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value
        val biz = s.activeBusiness ?: return
        val user = s.currentUser ?: return
        val code = "PD-${(1000..9999).random()}"
        viewModelScope.launch {
            val emp = EmployeeEntity("emp_${UUID.randomUUID().toString().take(10)}", biz.id, branchId, fullName.trim(), phone.trim(), email.trim(), roleKey, roleName, "INVITED", code)
            when (val r = repo.saveEmployee(emp, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, "Taklif kodi: $code")
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun updateEmployeeStatus(emp: EmployeeEntity, status: String) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch {
            repo.saveEmployee(emp.copy(status = status), user.id, user.fullName)
            showToast("Xodim holati yangilandi")
        }
    }

    fun saveRole(existingId: String?, name: String, roleKey: String, perms: Set<String>, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value
        val biz = s.activeBusiness ?: return
        val user = s.currentUser ?: return
        viewModelScope.launch {
            val role = RoleEntity(existingId ?: "role_${UUID.randomUUID().toString().take(10)}", biz.id, roleKey.ifBlank { name.uppercase().take(10) }, name.trim(), perms.joinToString(","), false)
            when (val r = repo.saveRole(role, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun saveBranch(existingId: String?, name: String, address: String, phone: String, isMain: Boolean, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value
        val biz = s.activeBusiness ?: return
        val user = s.currentUser ?: return
        viewModelScope.launch {
            val branch = BranchEntity(existingId ?: "br_${UUID.randomUUID().toString().take(10)}", biz.id, name.trim(), address.trim(), phone.trim(), isMain)
            when (val r = repo.saveBranch(branch, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun saveBusiness(business: BusinessEntity, onDone: (Boolean, String?) -> Unit) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.saveBusiness(business, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun updateProfile(fullName: String, phone: String, email: String, onDone: (Boolean, String?) -> Unit) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.updateProfile(user.id, fullName, phone, email)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun changePassword(oldPass: String, newPass: String, onDone: (Boolean, String?) -> Unit) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.changePassword(user.id, oldPass, newPass)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun markNotificationRead(id: String) {
        viewModelScope.launch { repo.markNotificationRead(id) }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch { repo.markAllNotificationsRead() }
    }

    class Factory(
        private val repo: PulDaftarRepository,
        private val prefs: SessionPreferences
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repo, prefs) as T
        }
    }
}
