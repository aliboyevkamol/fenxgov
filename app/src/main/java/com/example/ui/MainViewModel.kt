package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.common.AppLanguage
import com.example.core.common.FinancialRules
import com.example.core.common.PeriodFilter
import com.example.core.common.SecurityUtils
import com.example.core.database.*
import com.example.core.domain.CartLine
import com.example.core.domain.PulDaftarRepository
import com.example.core.domain.PurchaseLineInput
import com.example.core.domain.RepoResult
import com.example.core.network.IdentityInfoDto
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

data class AuthFlowContext(
    val pendingTarget: String = "",
    val pendingPurpose: String = "REGISTER",
    val devPreviewOtp: String? = null,
    val isServerFlow: Boolean = false,
    val pendingFullName: String = "",
    val pendingPassword: String = "",
    val pendingOtpCode: String = "",
    val cooldownSeconds: Int = 60,
    val expiresInSeconds: Int = 300,
    val lastOtpIdempotencyKey: String = ""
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
    val type: String = "ALL",
    val walletId: String? = null,
    val period: PeriodFilter = PeriodFilter.THIS_MONTH
)

data class AppUiState(
    val prefs: UserSessionPrefs = UserSessionPrefs(),
    val currentUser: UserEntity? = null,
    val allBusinessesRaw: List<BusinessEntity> = emptyList(),
    val allBranchesRaw: List<BranchEntity> = emptyList(),
    val allWalletsRaw: List<WalletEntity> = emptyList(),
    val allTransactionsRaw: List<TransactionEntity> = emptyList(),
    val allBudgetsRaw: List<BudgetEntity> = emptyList(),
    val allSavingsGoalsRaw: List<SavingsGoalEntity> = emptyList(),
    val allSavingsContribRaw: List<SavingsContributionEntity> = emptyList(),
    val allRecurringRaw: List<RecurringTransactionEntity> = emptyList(),
    val allCategoriesRaw: List<CustomCategoryEntity> = emptyList(),
    val allServicesRaw: List<ServiceItemEntity> = emptyList(),
    val allProductsRaw: List<ProductEntity> = emptyList(),
    val allBatchesRaw: List<StockBatchEntity> = emptyList(),
    val allMovementsRaw: List<StockMovementEntity> = emptyList(),
    val allSalesRaw: List<SaleEntity> = emptyList(),
    val saleItems: List<SaleItemEntity> = emptyList(),
    val allPurchasesRaw: List<PurchaseEntity> = emptyList(),
    val allContactsRaw: List<ContactEntity> = emptyList(),
    val allDebtsRaw: List<DebtEntity> = emptyList(),
    val repayments: List<DebtRepaymentEntity> = emptyList(),
    val allRolesRaw: List<RoleEntity> = emptyList(),
    val allEmployeesRaw: List<EmployeeEntity> = emptyList(),
    val allNotificationsRaw: List<NotificationEntity> = emptyList(),
    val allAuditLogsRaw: List<AuditLogEntity> = emptyList(),
    val syncQueue: List<SyncQueueEntity> = emptyList(),
    val pendingSyncCount: Int = 0,
    val allServiceOrdersRaw: List<ServiceOrderEntity> = emptyList(),
    val syncConflicts: List<SyncConflictEntity> = emptyList(),
    val personalPeriod: PeriodFilter = PeriodFilter.THIS_MONTH,
    val isReady: Boolean = false
) {
    val isAuthenticated: Boolean get() = !prefs.userId.isNullOrBlank()
    private val uid: String? get() = prefs.userId

    // ==================== STRICT USER-LEVEL & BUSINESS-LEVEL DATA ISOLATION ====================
    val businesses: List<BusinessEntity>
        get() = allBusinessesRaw.filter { it.ownerId == uid && it.isActive }

    val activeBusiness: BusinessEntity?
        get() = businesses.firstOrNull { it.id == prefs.activeBusinessId } ?: businesses.firstOrNull()

    private val bid: String? get() = activeBusiness?.id

    val hasBusiness: Boolean get() = businesses.isNotEmpty()

    val branches: List<BranchEntity>
        get() = if (bid == null) emptyList() else allBranchesRaw.filter { it.businessId == bid }

    val activeBranch: BranchEntity?
        get() = branches.firstOrNull { it.id == prefs.activeBranchId } ?: branches.firstOrNull()

    val personalWallets: List<WalletEntity>
        get() = allWalletsRaw.filter { it.scope == "PERSONAL" && it.ownerId == uid && !it.isArchived }

    val businessWallets: List<WalletEntity>
        get() = if (bid == null) emptyList() else allWalletsRaw.filter { it.scope == "BUSINESS" && it.businessId == bid && !it.isArchived }

    val wallets: List<WalletEntity> get() = personalWallets + businessWallets

    val personalTransactions: List<TransactionEntity>
        get() = allTransactionsRaw.filter { it.scope == "PERSONAL" && (it.createdBy == uid || personalWallets.any { w -> w.id == it.walletId }) }

    val businessTransactions: List<TransactionEntity>
        get() = if (bid == null) emptyList() else allTransactionsRaw.filter { it.scope == "BUSINESS" && it.businessId == bid }

    val transactions: List<TransactionEntity>
        get() = if (prefs.activeMode == "PERSONAL") personalTransactions else businessTransactions

    val budgets: List<BudgetEntity>
        get() = allBudgetsRaw.filter { it.ownerId == uid }

    val savingsGoals: List<SavingsGoalEntity>
        get() = allSavingsGoalsRaw.filter { it.ownerId == uid }

    val recurringTransactions: List<RecurringTransactionEntity>
        get() = allRecurringRaw.filter { it.ownerId == uid && it.scope == "PERSONAL" }

    val customCategories: List<CustomCategoryEntity>
        get() = allCategoriesRaw.filter { it.ownerId == uid && it.scope == "PERSONAL" }

    val services: List<ServiceItemEntity>
        get() = if (bid == null) emptyList() else allServicesRaw.filter { it.businessId == bid }

    val serviceOrders: List<ServiceOrderEntity>
        get() = if (bid == null) emptyList() else allServiceOrdersRaw.filter { it.businessId == bid }

    val products: List<ProductEntity>
        get() = if (bid == null) emptyList() else allProductsRaw.filter { it.businessId == bid }

    val batches: List<StockBatchEntity>
        get() = if (bid == null) emptyList() else allBatchesRaw.filter { it.businessId == bid }

    val movements: List<StockMovementEntity>
        get() = if (bid == null) emptyList() else allMovementsRaw.filter { it.businessId == bid }

    val sales: List<SaleEntity>
        get() = if (bid == null) emptyList() else allSalesRaw.filter { it.businessId == bid }

    val purchases: List<PurchaseEntity>
        get() = if (bid == null) emptyList() else allPurchasesRaw.filter { it.businessId == bid }

    val contacts: List<ContactEntity>
        get() = if (bid == null) emptyList() else allContactsRaw.filter { it.businessId == bid }

    val customers: List<ContactEntity> get() = contacts.filter { it.type == "CUSTOMER" }
    val suppliers: List<ContactEntity> get() = contacts.filter { it.type == "SUPPLIER" }

    val debts: List<DebtEntity>
        get() = if (bid == null) emptyList() else allDebtsRaw.filter { it.businessId == bid }

    val roles: List<RoleEntity>
        get() = if (bid == null) emptyList() else allRolesRaw.filter { it.businessId == bid }

    val employees: List<EmployeeEntity>
        get() = if (bid == null) emptyList() else allEmployeesRaw.filter { it.businessId == bid }

    val notifications: List<NotificationEntity>
        get() = allNotificationsRaw.filter { it.businessId == null || it.businessId == bid }

    val auditLogs: List<AuditLogEntity>
        get() = allAuditLogsRaw.filter { it.businessId == null || it.businessId == bid }

    // ==================== DETERMINISTIC LEDGER CALCULATIONS ====================
    fun walletBalance(wallet: WalletEntity): Long {
        val incoming = allTransactionsRaw.filter {
            (it.walletId == wallet.id && (it.type == "INCOME" || it.type == "OPENING_BALANCE")) ||
                (it.targetWalletId == wallet.id && it.type == "TRANSFER")
        }.sumOf { it.amount }
        val outgoing = allTransactionsRaw.filter {
            it.walletId == wallet.id && (it.type == "EXPENSE" || it.type == "REFUND" || it.type == "TRANSFER")
        }.sumOf { it.amount }
        return FinancialRules.computeWalletBalance(wallet.openingBalance, incoming, outgoing)
    }

    val personalPeriodBounds get() = FinancialRules.boundsFor(personalPeriod)

    val personalPeriodTransactions: List<TransactionEntity>
        get() = personalTransactions.filter { it.occurredAt in personalPeriodBounds.startMillis..personalPeriodBounds.endMillis }

    val personalTotalBalance: Long get() = personalWallets.sumOf { walletBalance(it) }
    val personalIncome: Long get() = personalPeriodTransactions.filter { it.type == "INCOME" && it.refType != "SAVINGS" }.sumOf { it.amount }
    val personalExpense: Long get() = personalPeriodTransactions.filter { it.type == "EXPENSE" && it.refType != "SAVINGS" }.sumOf { it.amount }

    fun savingsGoalBalance(goalId: String): Long {
        val contribs = allSavingsContribRaw.filter { it.goalId == goalId && it.ownerId == uid }
        val dep = contribs.filter { it.type == "DEPOSIT" }.sumOf { it.amount }
        val wd = contribs.filter { it.type == "WITHDRAW" }.sumOf { it.amount }
        return FinancialRules.computeSavingsBalance(dep, wd)
    }

    val totalSavingsBalance: Long get() = savingsGoals.sumOf { savingsGoalBalance(it.id) }

    fun budgetProgress(budget: BudgetEntity): FinancialRules.BudgetProgress {
        val spent = personalTransactions.filter { tx ->
            tx.type == "EXPENSE" && tx.refType != "SAVINGS" &&
                FinancialRules.monthKeyOf(tx.occurredAt) == budget.periodMonth &&
                (budget.categoryName == null || tx.category.equals(budget.categoryName, ignoreCase = true))
        }.sumOf { it.amount }
        return FinancialRules.computeBudgetProgress(budget.limitAmount, spent)
    }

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
        FinancialRules.computeDebtRemaining(debt.originalAmount, debtPaid(debt.id))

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

    private val _authLoading = MutableStateFlow(false)
    val authLoading: StateFlow<Boolean> = _authLoading.asStateFlow()

    private val _googleAuthError = MutableStateFlow<String?>(null)
    val googleAuthError: StateFlow<String?> = _googleAuthError.asStateFlow()

    private val _linkedIdentities = MutableStateFlow<List<IdentityInfoDto>>(emptyList())
    val linkedIdentities: StateFlow<List<IdentityInfoDto>> = _linkedIdentities.asStateFlow()

    private val _hasServerPassword = MutableStateFlow(true)
    val hasServerPassword: StateFlow<Boolean> = _hasServerPassword.asStateFlow()

    private val _identitiesLoading = MutableStateFlow(false)
    val identitiesLoading: StateFlow<Boolean> = _identitiesLoading.asStateFlow()

    private val _personalPeriod = MutableStateFlow(PeriodFilter.THIS_MONTH)

    private val userFlow: Flow<UserEntity?> = repo.sessionPrefs
        .map { it.userId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id != null) repo.observeUser(id) else flowOf(null) }

    private val personalExtrasFlow = combine(
        repo.allBudgets, repo.allSavingsGoals, repo.allSavingsContributions, repo.allRecurring, repo.allCustomCategories
    ) { b, sg, sc, r, cc -> listOf(b, sg, sc, r, cc) }

    private val extrasFlow = combine(
        personalExtrasFlow, repo.allServices, repo.allServiceOrders, repo.openSyncConflicts, repo.pendingSyncCount
    ) { px, srv, so, cnf, sc -> listOf(px, srv, so, cnf, sc) }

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
        combine(extrasFlow, _personalPeriod) { ex, per ->
            listOf(ex, per)
        }
    ) { g1, g2, g3, g4, g5 ->
        @Suppress("UNCHECKED_CAST")
        val ex = g5[0] as List<Any>
        @Suppress("UNCHECKED_CAST")
        val px = ex[0] as List<Any>
        @Suppress("UNCHECKED_CAST")
        AppUiState(
            prefs = g1[0] as UserSessionPrefs,
            currentUser = g1[1] as UserEntity?,
            allBusinessesRaw = g1[2] as List<BusinessEntity>,
            allBranchesRaw = g1[3] as List<BranchEntity>,
            allWalletsRaw = g1[4] as List<WalletEntity>,
            allTransactionsRaw = g2[0] as List<TransactionEntity>,
            allProductsRaw = g2[1] as List<ProductEntity>,
            allBatchesRaw = g2[2] as List<StockBatchEntity>,
            allMovementsRaw = g2[3] as List<StockMovementEntity>,
            allSalesRaw = g2[4] as List<SaleEntity>,
            saleItems = g3[0] as List<SaleItemEntity>,
            allPurchasesRaw = g3[1] as List<PurchaseEntity>,
            allContactsRaw = g3[2] as List<ContactEntity>,
            allDebtsRaw = g3[3] as List<DebtEntity>,
            repayments = g3[4] as List<DebtRepaymentEntity>,
            allRolesRaw = g4[0] as List<RoleEntity>,
            allEmployeesRaw = g4[1] as List<EmployeeEntity>,
            allNotificationsRaw = g4[2] as List<NotificationEntity>,
            allAuditLogsRaw = g4[3] as List<AuditLogEntity>,
            syncQueue = g4[4] as List<SyncQueueEntity>,
            allBudgetsRaw = px[0] as List<BudgetEntity>,
            allSavingsGoalsRaw = px[1] as List<SavingsGoalEntity>,
            allSavingsContribRaw = px[2] as List<SavingsContributionEntity>,
            allRecurringRaw = px[3] as List<RecurringTransactionEntity>,
            allCategoriesRaw = px[4] as List<CustomCategoryEntity>,
            allServicesRaw = ex[1] as List<ServiceItemEntity>,
            allServiceOrdersRaw = ex[2] as List<ServiceOrderEntity>,
            syncConflicts = ex[3] as List<SyncConflictEntity>,
            pendingSyncCount = ex[4] as Int,
            personalPeriod = g5[1] as PeriodFilter,
            isReady = true
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppUiState())

    fun showToast(msg: String) { _toastMessage.value = msg }
    fun consumeToast() { _toastMessage.value = null }
    fun setPersonalPeriod(period: PeriodFilter) { _personalPeriod.value = period }
    fun setLastScannedCode(code: String) {
        _lastScannedCode.value = code
        _posState.update { it.copy(lastScannedBarcode = code) }
    }
    fun updateFilter(transform: (FilterState) -> FilterState) { _filterState.update(transform) }

    // ==================== AUTH ====================
    fun startOtp(target: String, purpose: String, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val code = repo.createOtpChallenge(target, purpose)
            _authFlow.value = AuthFlowContext(
                pendingTarget = target,
                pendingPurpose = purpose,
                devPreviewOtp = code,
                isServerFlow = false
            )
            onDone(code)
        }
    }

    fun requestOtpOnline(
        phone: String,
        purpose: String,
        fullName: String = "",
        password: String = "",
        reuseKey: Boolean = false,
        onResult: (Boolean, String?) -> Unit
    ) {
        if (_authLoading.value) return
        val baseUrl = uiState.value.prefs.backendBaseUrl
        val prev = _authFlow.value
        val idemKey = if (reuseKey && prev.lastOtpIdempotencyKey.isNotBlank() && prev.pendingTarget == phone && prev.pendingPurpose == purpose) {
            prev.lastOtpIdempotencyKey
        } else {
            SecurityUtils.generateIdempotencyKey()
        }
        viewModelScope.launch {
            _authLoading.value = true
            try {
                when (val r = repo.requestServerOtp(baseUrl, phone, purpose, idemKey)) {
                    is RepoResult.Ok -> {
                        _authFlow.value = AuthFlowContext(
                            pendingTarget = SecurityUtils.normalizePhone(phone),
                            pendingPurpose = purpose.uppercase(),
                            devPreviewOtp = null,
                            isServerFlow = true,
                            pendingFullName = fullName.ifBlank { prev.pendingFullName },
                            pendingPassword = password.ifBlank { prev.pendingPassword },
                            cooldownSeconds = r.data.cooldownSeconds.coerceAtLeast(1),
                            expiresInSeconds = r.data.expiresInSeconds.coerceAtLeast(60),
                            lastOtpIdempotencyKey = idemKey
                        )
                        onResult(true, null)
                    }
                    is RepoResult.Err -> onResult(false, r.message)
                }
            } finally {
                _authLoading.value = false
            }
        }
    }

    fun verifyOtp(code: String, onResult: (Boolean, String?) -> Unit) {
        val ctx = _authFlow.value
        if (ctx.isServerFlow) {
            completeServerOtpStep(code, onResult)
            return
        }
        viewModelScope.launch {
            when (val r = repo.verifyOtpChallenge(ctx.pendingTarget, ctx.pendingPurpose, code)) {
                is RepoResult.Ok -> onResult(true, null)
                is RepoResult.Err -> onResult(false, r.message)
            }
        }
    }

    private fun completeServerOtpStep(code: String, onResult: (Boolean, String?) -> Unit) {
        if (_authLoading.value) return
        val ctx = _authFlow.value
        val baseUrl = uiState.value.prefs.backendBaseUrl
        viewModelScope.launch {
            _authLoading.value = true
            try {
                when (ctx.pendingPurpose.uppercase()) {
                    "REGISTER", "SIGNUP" -> {
                        when (val r = repo.registerWithServerOtp(baseUrl, ctx.pendingFullName, ctx.pendingTarget, ctx.pendingPassword, code)) {
                            is RepoResult.Ok -> {
                                _authFlow.value = AuthFlowContext()
                                onResult(true, null)
                            }
                            is RepoResult.Err -> onResult(false, r.message)
                        }
                    }
                    "LOGIN" -> {
                        when (val r = repo.loginWithServerOtp(baseUrl, ctx.pendingTarget, code)) {
                            is RepoResult.Ok -> {
                                _authFlow.value = AuthFlowContext()
                                onResult(true, null)
                            }
                            is RepoResult.Err -> onResult(false, r.message)
                        }
                    }
                    else -> {
                        when (val r = repo.verifyServerOtp(baseUrl, ctx.pendingTarget, ctx.pendingPurpose, code)) {
                            is RepoResult.Ok -> {
                                _authFlow.value = ctx.copy(pendingOtpCode = code.trim())
                                onResult(true, null)
                            }
                            is RepoResult.Err -> onResult(false, r.message)
                        }
                    }
                }
            } finally {
                _authLoading.value = false
            }
        }
    }

    fun register(fullName: String, phone: String, email: String, password: String, optionalBusinessName: String = "", onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            when (val r = repo.registerUser(fullName, phone, email, password, optionalBusinessName)) {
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
        val ctx = _authFlow.value
        if (ctx.isServerFlow) {
            val baseUrl = uiState.value.prefs.backendBaseUrl
            viewModelScope.launch {
                _authLoading.value = true
                try {
                    when (val r = repo.resetPasswordWithServerOtp(baseUrl, ctx.pendingTarget, ctx.pendingOtpCode, newPassword)) {
                        is RepoResult.Ok -> {
                            _authFlow.value = AuthFlowContext()
                            onResult(true, null)
                        }
                        is RepoResult.Err -> onResult(false, r.message)
                    }
                } finally {
                    _authLoading.value = false
                }
            }
            return
        }
        viewModelScope.launch {
            when (val r = repo.resetPassword(ctx.pendingTarget, newPassword)) {
                is RepoResult.Ok -> onResult(true, null)
                is RepoResult.Err -> onResult(false, r.message)
            }
        }
    }

    fun clearGoogleAuthError() { _googleAuthError.value = null }

    fun loginOnline(contact: String, password: String, onResult: (Boolean, String?) -> Unit) {
        if (_authLoading.value) return
        val baseUrl = uiState.value.prefs.backendBaseUrl
        viewModelScope.launch {
            _authLoading.value = true
            try {
                when (val r = repo.loginOnline(baseUrl, contact, password)) {
                    is RepoResult.Ok -> {
                        _googleAuthError.value = null
                        onResult(true, null)
                    }
                    is RepoResult.Err -> onResult(false, r.message)
                }
            } finally {
                _authLoading.value = false
            }
        }
    }

    fun registerOnline(fullName: String, phone: String, email: String, password: String, onResult: (Boolean, String?) -> Unit) {
        if (_authLoading.value) return
        val baseUrl = uiState.value.prefs.backendBaseUrl
        viewModelScope.launch {
            _authLoading.value = true
            try {
                when (val r = repo.registerOnline(baseUrl, fullName, phone, email, password)) {
                    is RepoResult.Ok -> {
                        _googleAuthError.value = null
                        onResult(true, null)
                    }
                    is RepoResult.Err -> onResult(false, r.message)
                }
            } finally {
                _authLoading.value = false
            }
        }
    }

    fun signInWithGoogle(idToken: String, nonce: String, onResult: (Boolean, String?) -> Unit) {
        if (_authLoading.value) return
        val baseUrl = uiState.value.prefs.backendBaseUrl
        viewModelScope.launch {
            _authLoading.value = true
            _googleAuthError.value = null
            try {
                when (val r = repo.authenticateWithGoogle(baseUrl, idToken, nonce)) {
                    is RepoResult.Ok -> {
                        _hasServerPassword.value = r.data.hasPassword
                        onResult(true, null)
                    }
                    is RepoResult.Err -> {
                        _googleAuthError.value = r.message
                        onResult(false, r.message)
                    }
                }
            } finally {
                _authLoading.value = false
            }
        }
    }

    fun refreshLinkedIdentities() {
        val p = uiState.value.prefs
        if (!p.isServerAuthenticated || p.sessionToken.isNullOrBlank()) {
            _linkedIdentities.value = emptyList()
            _hasServerPassword.value = uiState.value.currentUser?.hasPassword ?: true
            return
        }
        viewModelScope.launch {
            _identitiesLoading.value = true
            try {
                when (val r = repo.fetchLinkedIdentities(p.backendBaseUrl, p.sessionToken)) {
                    is RepoResult.Ok -> {
                        _linkedIdentities.value = r.data.identities
                        _hasServerPassword.value = r.data.hasPassword
                    }
                    is RepoResult.Err -> Unit
                }
            } finally {
                _identitiesLoading.value = false
            }
        }
    }

    fun linkGoogle(idToken: String, nonce: String, onResult: (Boolean, String?) -> Unit) {
        val p = uiState.value.prefs
        if (!p.isServerAuthenticated || p.sessionToken.isNullOrBlank()) {
            onResult(false, "Google hisobini ulash uchun avval serverga kiring.")
            return
        }
        if (_authLoading.value) return
        viewModelScope.launch {
            _authLoading.value = true
            try {
                when (val r = repo.linkGoogleAccount(p.backendBaseUrl, p.sessionToken, idToken, nonce)) {
                    is RepoResult.Ok -> {
                        refreshLinkedIdentities()
                        showToast("Google hisobi muvaffaqiyatli ulandi")
                        onResult(true, null)
                    }
                    is RepoResult.Err -> {
                        showToast(r.message)
                        onResult(false, r.message)
                    }
                }
            } finally {
                _authLoading.value = false
            }
        }
    }

    fun unlinkGoogle(onResult: (Boolean, String?) -> Unit) {
        val p = uiState.value.prefs
        if (!p.isServerAuthenticated || p.sessionToken.isNullOrBlank()) {
            onResult(false, "Server sessiyasi faol emas.")
            return
        }
        if (!_hasServerPassword.value) {
            onResult(false, "Parol o‘rnatilmagan yagona kirish usulini uzib bo‘lmaydi.")
            return
        }
        if (_authLoading.value) return
        viewModelScope.launch {
            _authLoading.value = true
            try {
                when (val r = repo.unlinkGoogleAccount(p.backendBaseUrl, p.sessionToken)) {
                    is RepoResult.Ok -> {
                        refreshLinkedIdentities()
                        showToast("Google hisobi uzildi")
                        onResult(true, null)
                    }
                    is RepoResult.Err -> {
                        showToast(r.message)
                        onResult(false, r.message)
                    }
                }
            } finally {
                _authLoading.value = false
            }
        }
    }

    fun logout() { viewModelScope.launch { repo.logout(); _linkedIdentities.value = emptyList() } }

    fun logoutServer(onDone: () -> Unit = {}) {
        val p = uiState.value.prefs
        viewModelScope.launch {
            if (p.isServerAuthenticated) {
                repo.logoutFromServer(p.backendBaseUrl, p.sessionToken)
            } else {
                repo.logout()
            }
            _linkedIdentities.value = emptyList()
            _googleAuthError.value = null
            onDone()
        }
    }

    // ==================== MODE, MULTI-BUSINESS, BRANCH, SYNC ====================
    fun setMode(mode: String) { viewModelScope.launch { prefs.setActiveMode(mode) } }
    fun setLanguage(lang: AppLanguage) { viewModelScope.launch { prefs.setLanguage(lang) } }
    fun setDarkTheme(enabled: Boolean) { viewModelScope.launch { prefs.setDarkTheme(enabled) } }
    fun setActiveBranch(branchId: String) {
        viewModelScope.launch { prefs.setActiveBranch(branchId); showToast("Filial almashtirildi") }
    }
    fun switchBusiness(business: BusinessEntity) {
        viewModelScope.launch {
            val mainBranch = uiState.value.allBranchesRaw.firstOrNull { it.businessId == business.id }?.id
            prefs.setActiveBusiness(business.id, mainBranch)
            prefs.setActiveMode("BUSINESS")
            showToast("${business.name} tanlandi")
        }
    }
    fun createBusiness(
        name: String,
        businessType: String,
        operatingMode: String,
        posEnabled: Boolean,
        inventoryEnabled: Boolean,
        servicesEnabled: Boolean,
        debtsEnabled: Boolean,
        employeesEnabled: Boolean,
        onDone: (Boolean, String?) -> Unit
    ) {
        val user = uiState.value.currentUser ?: return onDone(false, "Foydalanuvchi topilmadi")
        viewModelScope.launch {
            when (val r = repo.createBusiness(user, name, businessType, operatingMode, posEnabled, inventoryEnabled, servicesEnabled, debtsEnabled, employeesEnabled)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun setNotificationPrefs(lowStock: Boolean, expiry: Boolean, debtDue: Boolean) {
        viewModelScope.launch { prefs.updateNotificationPrefs(lowStock, expiry, debtDue) }
    }
    fun setSecurityPrefs(biometric: Boolean, pin: Boolean) {
        viewModelScope.launch { prefs.updateSecurityPrefs(biometric, pin) }
    }
    fun saveAppPin(pin: String): Boolean {
        if (!com.example.core.security.AppLockManager.isValidPinFormat(pin)) return false
        val (hash, salt) = com.example.core.security.AppLockManager.hashPin(pin)
        viewModelScope.launch { prefs.saveAppPin(hash, salt) }
        return true
    }
    fun removeAppPin() {
        viewModelScope.launch { prefs.clearAppPin() }
    }
    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val current = uiState.value.prefs
            prefs.updateSecurityPrefs(enabled, current.pinEnabled)
        }
    }
    fun verifyAppPin(pin: String): Boolean {
        val p = uiState.value.prefs
        val now = System.currentTimeMillis()
        if (com.example.core.security.AppLockManager.isLockedOut(p.pinLockedUntil, now)) {
            return false
        }
        val ok = com.example.core.security.AppLockManager.verifyPin(pin, p.pinSalt, p.pinHash)
        viewModelScope.launch {
            if (ok) {
                prefs.resetPinFailures()
            } else {
                val (attempts, lockedUntil) = com.example.core.security.AppLockManager.computeFailureState(p.pinFailedAttempts, now)
                prefs.recordPinFailure(attempts, lockedUntil)
            }
        }
        return ok
    }
    fun setBackendUrl(url: String) {
        viewModelScope.launch { prefs.setBackendUrl(url); showToast("Server manzili saqlandi") }
    }
    fun runManualSync() {
        val s = uiState.value
        val p = s.prefs
        viewModelScope.launch {
            when (val r = repo.attemptServerSync(p.backendBaseUrl, p.sessionToken, s.activeBusiness?.id, p.isServerAuthenticated)) {
                is RepoResult.Ok -> showToast(r.data)
                is RepoResult.Err -> showToast(r.message)
            }
        }
    }
    fun resolveSyncConflict(id: String, resolution: String) {
        viewModelScope.launch {
            repo.resolveSyncConflict(id, resolution)
            showToast("Ziddiyat holati yangilandi")
        }
    }
    fun loadSampleData() {
        val s = uiState.value
        val bizId = s.activeBusiness?.id ?: return showToast("Avval biznes yarating")
        val brId = s.activeBranch?.id ?: return
        val user = s.currentUser ?: return
        viewModelScope.launch {
            repo.loadSampleStoreData(bizId, brId, user.id, user.fullName)
            showToast("Namuna ma’lumotlar yuklandi")
        }
    }

    // ==================== PERSONAL BUDGETS, SAVINGS, RECURRING, CATEGORIES ====================
    fun saveBudget(name: String, categoryName: String?, limitAmount: Long, onDone: (Boolean, String?) -> Unit) {
        val uid = uiState.value.currentUser?.id ?: return
        val monthKey = FinancialRules.monthKeyOf(System.currentTimeMillis())
        viewModelScope.launch {
            when (val r = repo.saveBudget(uid, name, categoryName, limitAmount, monthKey)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun deleteBudget(id: String) { viewModelScope.launch { repo.deleteBudget(id) } }

    fun createSavingsGoal(name: String, targetAmount: Long, targetDate: Long?, notes: String, onDone: (Boolean, String?) -> Unit) {
        val uid = uiState.value.currentUser?.id ?: return
        viewModelScope.launch {
            when (val r = repo.createSavingsGoal(uid, name, targetAmount, targetDate, notes)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun contributeSavings(goal: SavingsGoalEntity, walletId: String, amount: Long, isDeposit: Boolean, note: String, onDone: (Boolean, String?) -> Unit) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.contributeToSavings(user.id, user.fullName, goal, walletId, amount, isDeposit, note)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun saveRecurring(walletId: String, type: String, category: String, amount: Long, desc: String, freq: String, intervalDays: Int = 30, onDone: (Boolean, String?) -> Unit) {
        val uid = uiState.value.currentUser?.id ?: return
        viewModelScope.launch {
            when (val r = repo.saveRecurringRule(uid, walletId, type, category, amount, desc, freq, System.currentTimeMillis(), intervalDays)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun toggleRecurringPaused(id: String, paused: Boolean) {
        viewModelScope.launch {
            repo.toggleRecurringPaused(id, paused)
            showToast(if (paused) "Takroriy amal vaqtincha to‘xtatildi" else "Takroriy amal davom ettirildi")
        }
    }
    fun deleteRecurring(id: String) { viewModelScope.launch { repo.deleteRecurring(id) } }
    fun runDueRecurringNow() {
        val rules = uiState.value.recurringTransactions
        viewModelScope.launch {
            val count = repo.processDueRecurringTransactions(rules)
            showToast(if (count > 0) "$count ta takroriy amal bajarildi" else "Bajariladigan takroriy amal yo‘q")
        }
    }

    fun addCustomCategory(type: String, name: String, onDone: (Boolean, String?) -> Unit) {
        val uid = uiState.value.currentUser?.id ?: return
        viewModelScope.launch {
            when (val r = repo.addCustomCategory(uid, "PERSONAL", null, type, name)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun saveServiceItem(name: String, category: String, price: Long, durationMin: Int, desc: String, onDone: (Boolean, String?) -> Unit) {
        val bid = uiState.value.activeBusiness?.id ?: return
        viewModelScope.launch {
            when (val r = repo.saveService(bid, name, category, price, durationMin, desc)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun createServiceOrder(service: ServiceItemEntity?, serviceName: String, customerName: String, amount: Long, note: String, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value
        val biz = s.activeBusiness ?: return onDone(false, "Biznes topilmadi")
        val br = s.activeBranch ?: return onDone(false, "Filial topilmadi")
        val user = s.currentUser ?: return onDone(false, "Foydalanuvchi topilmadi")
        viewModelScope.launch {
            when (val r = repo.createServiceOrder(biz.id, br.id, service, serviceName, customerName, amount, note, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    fun completeServiceOrder(orderId: String, onDone: (String) -> Unit) {
        val s = uiState.value
        val wallet = s.businessWallets.firstOrNull() ?: return onDone("Biznes hamyoni topilmadi")
        val user = s.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.completeServiceOrder(orderId, wallet.id, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone("Buyurtma yakunlandi va tushum yozildi")
                is RepoResult.Err -> onDone(r.message)
            }
        }
    }

    // ==================== WALLETS & TRANSACTIONS ====================
    fun addOrEditWallet(existing: WalletEntity?, scope: String, name: String, type: String, currency: String, opening: Long, description: String = "", onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value
        val userId = s.currentUser?.id ?: return
        viewModelScope.launch {
            when (val r = repo.addOrUpdateWallet(existing, scope, userId, if (scope == "BUSINESS") s.activeBusiness?.id else null, if (scope == "BUSINESS") s.activeBranch?.id else null, name, type, currency, opening, description)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun addWallet(scope: String, name: String, type: String, currency: String, opening: Long, onDone: (Boolean, String?) -> Unit) =
        addOrEditWallet(null, scope, name, type, currency, opening, "", onDone)

    fun archiveWallet(walletId: String) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch { repo.archiveWallet(walletId, user.id, user.fullName); showToast("Hamyon arxivlandi") }
    }

    fun addTransaction(scope: String, walletId: String, category: String, type: String, amount: Long, description: String, targetWalletId: String? = null, partyName: String? = null, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value
        val user = s.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.recordTransaction(scope, if (scope == "BUSINESS") s.activeBusiness?.id else null, if (scope == "BUSINESS") s.activeBranch?.id else null, walletId, category, type, amount, description, user.id, user.fullName, targetWalletId, partyName)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun voidTransaction(txId: String) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch { repo.voidTransaction(txId, user.id, user.fullName); showToast("Amal bekor qilindi (audit tarixida saqlandi)") }
    }

    // ==================== POS, INVENTORY, PURCHASES ====================
    fun addToCart(product: ProductEntity) {
        _posState.update { st ->
            val idx = st.cart.indexOfFirst { it.product.id == product.id }
            val updated = if (idx >= 0) st.cart.toMutableList().also { it[idx] = it[idx].copy(quantity = it[idx].quantity + 1) } else st.cart + CartLine(product, 1L)
            st.copy(cart = updated)
        }
    }
    fun updateCartQty(productId: String, delta: Long) {
        _posState.update { st ->
            st.copy(cart = st.cart.mapNotNull { line ->
                if (line.product.id == productId) {
                    val nq = line.quantity + delta
                    if (nq <= 0L) null else line.copy(quantity = nq)
                } else line
            })
        }
    }
    fun removeFromCart(productId: String) { _posState.update { st -> st.copy(cart = st.cart.filterNot { it.product.id == productId }) } }
    fun updateOrderSettings(discount: Long, taxPercent: Int, customerId: String?, customerName: String?, notes: String) {
        _posState.update { it.copy(orderDiscount = discount.coerceAtLeast(0L), taxPercent = taxPercent.coerceIn(0, 100), selectedCustomerId = customerId, selectedCustomerName = customerName, notes = notes) }
    }
    fun clearCart() { _posState.value = PosState() }

    fun checkout(paymentMethod: String, paidAmount: Long, onSuccess: (SaleEntity) -> Unit, onError: (String) -> Unit) {
        val s = uiState.value; val pos = _posState.value
        val biz = s.activeBusiness ?: return onError("Biznes topilmadi")
        val br = s.activeBranch ?: return onError("Filial topilmadi")
        val wallet = s.businessWallets.firstOrNull { if (paymentMethod == "CARD") it.type == "CARD" else it.type == "CASH" } ?: s.businessWallets.firstOrNull() ?: return onError("Kassa hamyoni topilmadi")
        val user = s.currentUser ?: return onError("Foydalanuvchi topilmadi")
        viewModelScope.launch {
            when (val r = repo.completeSale(biz.id, br.id, wallet.id, user.id, user.fullName, pos.cart, pos.orderDiscount, pos.taxAmount, paymentMethod, paidAmount, pos.selectedCustomerId, pos.selectedCustomerName, pos.notes, pos.currentIdempotencyKey)) {
                is RepoResult.Ok -> { _posState.value = PosState(); onSuccess(r.data) }
                is RepoResult.Err -> onError(r.message)
            }
        }
    }
    fun refundSale(saleId: String, onDone: (String) -> Unit) {
        val s = uiState.value; val wallet = s.businessWallets.firstOrNull() ?: return; val user = s.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.refundSale(saleId, wallet.id, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone("Chek qaytarildi va omborga tiklandi")
                is RepoResult.Err -> onDone(r.message)
            }
        }
    }

    fun saveProduct(existingId: String?, name: String, sku: String, barcode: String, category: String, description: String, purchasePrice: Long, sellingPrice: Long, unit: String, minStock: Long, trackExpiry: Boolean, initialStock: Long, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value; val biz = s.activeBusiness ?: return onDone(false, "Biznes topilmadi"); val user = s.currentUser ?: return
        val product = ProductEntity(existingId ?: "p_${UUID.randomUUID().toString().take(10)}", biz.id, name.trim(), sku.trim(), barcode.trim(), category.trim().ifBlank { "Umumiy" }, description.trim(), purchasePrice, sellingPrice, unit.ifBlank { "dona" }, minStock, true, trackExpiry)
        viewModelScope.launch {
            when (val r = repo.saveProduct(product, if (existingId == null) initialStock else 0L, s.activeBranch?.id, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null)
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun archiveProduct(productId: String) {
        val s = uiState.value; val biz = s.activeBusiness ?: return; val user = s.currentUser ?: return
        viewModelScope.launch { repo.archiveProduct(productId, biz.id, user.id, user.fullName); showToast("Mahsulot arxivlandi") }
    }
    fun stockIn(product: ProductEntity, qty: Long, unitCost: Long, expiryDate: Long?, supplier: String, note: String, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value; val biz = s.activeBusiness ?: return; val br = s.activeBranch ?: return; val user = s.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.stockIn(biz.id, br.id, product, qty, unitCost, expiryDate, supplier, note, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null); is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun stockOut(product: ProductEntity, qty: Long, note: String, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value; val biz = s.activeBusiness ?: return; val br = s.activeBranch ?: return; val user = s.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.stockOutFefo(biz.id, br.id, product, qty, note, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null); is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun createPurchase(supplierId: String?, supplierName: String, lines: List<PurchaseLineInput>, discount: Long, paidAmount: Long, notes: String, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value; val biz = s.activeBusiness ?: return; val br = s.activeBranch ?: return; val wallet = s.businessWallets.firstOrNull() ?: return onDone(false, "Hamyon topilmadi"); val user = s.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.createPurchase(biz.id, br.id, wallet.id, supplierId, supplierName, lines, discount, paidAmount, notes, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null); is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }

    // ==================== CONTACTS, DEBTS, TEAM, BRANCHES ====================
    fun saveContact(type: String, name: String, phone: String, email: String, address: String, notes: String, openingBalance: Long = 0L, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value; val biz = s.activeBusiness ?: return; val user = s.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.saveContact(ContactEntity("cnt_${UUID.randomUUID().toString().take(10)}", biz.id, type, name.trim(), phone.trim(), email.trim(), address.trim(), notes.trim(), openingBalance), user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null); is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun createDebt(partyType: String, partyId: String?, partyName: String, debtType: String, amount: Long, description: String, dueDate: Long, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value; val biz = s.activeBusiness ?: return; val br = s.activeBranch ?: return; val user = s.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.createDebt(DebtEntity("dbt_${UUID.randomUUID().toString().take(10)}", biz.id, br.id, partyType, partyId, partyName.trim(), debtType, amount, "UZS", description.trim(), null, null, dueDate), user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null); is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun recordRepayment(debtId: String, amount: Long, walletId: String?, method: String, note: String, onDone: (Boolean, String?) -> Unit) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.recordRepayment(debtId, amount, walletId, method, note, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null); is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun inviteEmployee(fullName: String, phone: String, email: String, roleKey: String, roleName: String, branchId: String?, employeeCode: String = "", onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value; val biz = s.activeBusiness ?: return; val user = s.currentUser ?: return
        val code = "PD-${(1000..9999).random()}"
        viewModelScope.launch {
            val emp = EmployeeEntity("emp_${UUID.randomUUID().toString().take(10)}", biz.id, branchId, fullName.trim(), phone.trim(), email.trim(), roleKey, roleName, "INVITED", code, employeeCode.trim(), branchId ?: "")
            when (val r = repo.saveEmployee(emp, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, "Taklif yaratildi (SMS provayder ulanmagan). Lokal kod: $code")
                is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun updateEmployeeStatus(emp: EmployeeEntity, status: String) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch { repo.saveEmployee(emp.copy(status = status), user.id, user.fullName); showToast("Xodim holati yangilandi") }
    }
    fun saveRole(existingId: String?, name: String, roleKey: String, description: String, branchScope: String, dataVisibility: String, approvalLimit: Long, perms: Set<String>, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value; val biz = s.activeBusiness ?: return; val user = s.currentUser ?: return
        viewModelScope.launch {
            val role = RoleEntity(existingId ?: "role_${UUID.randomUUID().toString().take(10)}", biz.id, roleKey.ifBlank { name.uppercase().replace(" ", "_").take(14) }, name.trim(), perms.joinToString(","), false, description.trim(), branchScope, dataVisibility, approvalLimit, true)
            when (val r = repo.saveRole(role, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null); is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun saveBranch(existingId: String?, name: String, address: String, phone: String, isMain: Boolean, onDone: (Boolean, String?) -> Unit) {
        val s = uiState.value; val biz = s.activeBusiness ?: return; val user = s.currentUser ?: return
        viewModelScope.launch {
            val branch = BranchEntity(existingId ?: "br_${UUID.randomUUID().toString().take(10)}", biz.id, name.trim(), address.trim(), phone.trim(), isMain)
            when (val r = repo.saveBranch(branch, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null); is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun saveBusiness(business: BusinessEntity, onDone: (Boolean, String?) -> Unit) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.saveBusiness(business, user.id, user.fullName)) {
                is RepoResult.Ok -> onDone(true, null); is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun updateProfile(fullName: String, phone: String, email: String, onDone: (Boolean, String?) -> Unit) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.updateProfile(user.id, fullName, phone, email)) {
                is RepoResult.Ok -> onDone(true, null); is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun changePassword(oldPass: String, newPass: String, onDone: (Boolean, String?) -> Unit) {
        val user = uiState.value.currentUser ?: return
        viewModelScope.launch {
            when (val r = repo.changePassword(user.id, oldPass, newPass)) {
                is RepoResult.Ok -> onDone(true, null); is RepoResult.Err -> onDone(false, r.message)
            }
        }
    }
    fun markNotificationRead(id: String) { viewModelScope.launch { repo.markNotificationRead(id) } }
    fun markAllNotificationsRead() { viewModelScope.launch { repo.markAllNotificationsRead() } }

    class Factory(private val repo: PulDaftarRepository, private val prefs: SessionPreferences) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(repo, prefs) as T
    }
}
