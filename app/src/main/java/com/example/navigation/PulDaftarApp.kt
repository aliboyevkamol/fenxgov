package com.example.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.example.core.security.AppLockManager
import com.example.core.common.LocalAppLanguage
import com.example.core.common.LocalAppStrings
import com.example.core.common.stringsFor
import com.example.feature.auth.*
import com.example.feature.business.*
import com.example.feature.contacts.*
import com.example.feature.inventory.*
import com.example.feature.operations.*
import com.example.feature.personalfinance.*
import com.example.feature.pos.*
import com.example.feature.reports.*
import com.example.feature.team.*
import com.example.ui.MainViewModel
import com.example.ui.theme.PrimaryBlue
import com.example.ui.theme.PulDaftarTheme
import com.example.ui.theme.SecondarySurface
import com.example.ui.theme.SecondaryText

private data class NavTab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

@Composable
fun PulDaftarApp(vm: MainViewModel) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val pos by vm.posState.collectAsStateWithLifecycle()
    val filter by vm.filterState.collectAsStateWithLifecycle()
    val authFlow by vm.authFlow.collectAsStateWithLifecycle()
    val lastCode by vm.lastScannedCode.collectAsStateWithLifecycle()
    val toastMsg by vm.toastMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastMsg) {
        if (!toastMsg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(toastMsg!!)
            vm.consumeToast()
        }
    }

    val localized = remember(state.prefs.language) { stringsFor(state.prefs.language) }

    CompositionLocalProvider(
        LocalAppStrings provides localized,
        LocalAppLanguage provides state.prefs.language
    ) {
        PulDaftarTheme(darkTheme = state.prefs.darkTheme) {
            if (!state.isReady) {
                Box(modifier = Modifier.fillMaxSize())
                return@PulDaftarTheme
            }

            val navController = rememberNavController()
            val navBackStack by navController.currentBackStackEntryAsState()
            val currentRoute = navBackStack?.destination?.route

            val pinConfigured = state.prefs.pinEnabled && state.prefs.pinHash.isNotBlank() && state.prefs.pinSalt.isNotBlank()
            var isAppLocked by remember { mutableStateOf(false) }
            var coldLockChecked by remember { mutableStateOf(false) }
            var backgroundedAt by remember { mutableLongStateOf(0L) }

            LaunchedEffect(state.isReady, state.isAuthenticated, pinConfigured) {
                if (!coldLockChecked && state.isReady) {
                    coldLockChecked = true
                    if (state.isAuthenticated && pinConfigured) {
                        isAppLocked = true
                    }
                } else if (!state.isAuthenticated || !pinConfigured) {
                    isAppLocked = false
                }
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            val latestAuthenticated by rememberUpdatedState(state.isAuthenticated)
            val latestPinConfigured by rememberUpdatedState(pinConfigured)
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            backgroundedAt = System.currentTimeMillis()
                        }
                        Lifecycle.Event.ON_START -> {
                            val elapsed = System.currentTimeMillis() - backgroundedAt
                            if (latestAuthenticated && latestPinConfigured && backgroundedAt > 0L &&
                                elapsed >= AppLockManager.BACKGROUND_LOCK_THRESHOLD_MILLIS
                            ) {
                                isAppLocked = true
                            }
                            backgroundedAt = 0L
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(state.currentUser?.id) {
                if (state.isAuthenticated && state.recurringTransactions.isNotEmpty()) {
                    vm.runDueRecurringNow()
                }
            }

            val startDest = remember(state.isAuthenticated, state.prefs.activeMode, state.hasBusiness) {
                if (!state.isAuthenticated) Routes.WELCOME
                else if (state.prefs.activeMode == "BUSINESS" && state.hasBusiness) Routes.BIZ_DASHBOARD
                else Routes.PERSONAL_HOME
            }

            val personalTabs = listOf(
                NavTab(Routes.PERSONAL_HOME, localized.navHome, Icons.Outlined.Home, Icons.Filled.Home),
                NavTab(Routes.PERSONAL_TRANSACTIONS, localized.navTransactions, Icons.Outlined.ReceiptLong, Icons.Filled.ReceiptLong),
                NavTab(Routes.REPORTS_DASHBOARD, localized.navReports, Icons.Outlined.Assessment, Icons.Filled.Assessment),
                NavTab(Routes.PERSONAL_WALLETS, localized.navWallets, Icons.Outlined.AccountBalanceWallet, Icons.Filled.AccountBalanceWallet),
                NavTab(Routes.PROFILE, localized.navProfile, Icons.Outlined.Person, Icons.Filled.Person)
            )
            val biz = state.activeBusiness
            val businessTabs = buildList {
                add(NavTab(Routes.BIZ_DASHBOARD, localized.navDashboard, Icons.Outlined.Dashboard, Icons.Filled.Dashboard))
                if (biz?.posEnabled != false) {
                    add(NavTab(Routes.POS_MAIN, localized.navPos, Icons.Outlined.PointOfSale, Icons.Filled.PointOfSale))
                } else if (biz.servicesEnabled) {
                    add(NavTab(Routes.SERVICES_LIST, "Xizmatlar", Icons.Outlined.DesignServices, Icons.Filled.DesignServices))
                }
                if (biz?.inventoryEnabled != false) {
                    add(NavTab(Routes.INV_DASHBOARD, localized.navInventory, Icons.Outlined.Inventory2, Icons.Filled.Inventory2))
                }
                add(NavTab(Routes.OPS_DASHBOARD, localized.navOperations, Icons.Outlined.SwapVert, Icons.Filled.SwapVert))
                if (size < 5) {
                    add(NavTab(Routes.REPORTS_DASHBOARD, localized.navReports, Icons.Outlined.Assessment, Icons.Filled.Assessment))
                }
                add(NavTab(Routes.BIZ_MORE, localized.navMore, Icons.Outlined.GridView, Icons.Filled.GridView))
            }.take(5)
            val activeTabs = if (state.prefs.activeMode == "BUSINESS" && state.hasBusiness) businessTabs else personalTabs
            val showBottomBar = state.isAuthenticated && currentRoute in activeTabs.map { it.route }

            val go: (String) -> Unit = { route ->
                navController.navigate(route) { launchSingleTop = true }
            }
            val goRoot: (String) -> Unit = { route ->
                navController.navigate(route) {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }
            val back: () -> Unit = { navController.popBackStack() }

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (showBottomBar) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp
                        ) {
                            activeTabs.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(tab.route) {
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            if (selected) tab.selectedIcon else tab.icon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label, maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = PrimaryBlue,
                                        selectedTextColor = PrimaryBlue,
                                        indicatorColor = SecondarySurface,
                                        unselectedIconColor = SecondaryText,
                                        unselectedTextColor = SecondaryText
                                    )
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = startDest,
                    modifier = Modifier.fillMaxSize().padding(innerPadding)
                ) {
                    // SECTION 01 — Auth (9)
                    composable(Routes.WELCOME) { WelcomeScreen(vm = vm, onNavigate = go, onLoggedIn = { goRoot(Routes.PERSONAL_HOME) }) }
                    composable(Routes.SIGNUP_PHONE) {
                        SignUpPhoneScreen(
                            vm = vm,
                            onBack = back,
                            onRegistered = { goRoot(Routes.PERSONAL_HOME) },
                            onOtpRequired = { go(Routes.OTP_VERIFY) },
                            onSwitchEmail = { go(Routes.SIGNUP_EMAIL) }
                        )
                    }
                    composable(Routes.SIGNUP_EMAIL) {
                        SignUpEmailScreen(vm, back, { goRoot(Routes.PERSONAL_HOME) }, { go(Routes.SIGNUP_PHONE) })
                    }
                    composable(Routes.LOGIN) {
                        LoginScreen(
                            vm = vm,
                            onBack = back,
                            onLoggedIn = { goRoot(Routes.PERSONAL_HOME) },
                            onOtpRequired = { go(Routes.OTP_VERIFY) },
                            onForgotPassword = { go(Routes.FORGOT_METHOD) },
                            onGoSignUp = { go(Routes.SIGNUP_PHONE) }
                        )
                    }
                    composable(Routes.FORGOT_METHOD) {
                        ForgotPasswordMethodScreen(back) { go(Routes.FORGOT_CONTACT) }
                    }
                    composable(Routes.FORGOT_CONTACT) {
                        ForgotPasswordContactScreen(vm, back) { go(Routes.OTP_VERIFY) }
                    }
                    composable(Routes.OTP_VERIFY) {
                        OtpVerificationScreen(vm, authFlow, back) {
                            when (authFlow.pendingPurpose.uppercase()) {
                                "REGISTER", "SIGNUP", "LOGIN" -> goRoot(Routes.PERSONAL_HOME)
                                else -> go(Routes.NEW_PASSWORD)
                            }
                        }
                    }
                    composable(Routes.NEW_PASSWORD) {
                        NewPasswordScreen(vm, back) { go(Routes.PASSWORD_SUCCESS) }
                    }
                    composable(Routes.PASSWORD_SUCCESS) {
                        PasswordSuccessScreen { goRoot(Routes.LOGIN) }
                    }

                    // SECTION 02 — Personal Finance (8 + Wallets)
                    composable(Routes.PERSONAL_HOME) { PersonalHomeScreen(state, vm, go) }
                    composable(Routes.PERSONAL_TRANSACTIONS) {
                        PersonalTransactionListScreen(localized.navTransactions, null, state, filter, null, { go(Routes.FILTERS) }, { go(Routes.PERSONAL_ADD_EXPENSE) }) { go(Routes.opDetails(it)) }
                    }
                    composable(Routes.PERSONAL_INCOME_LIST) {
                        PersonalTransactionListScreen("Kirimlar", "INCOME", state, filter, back, { go(Routes.FILTERS) }, { go(Routes.PERSONAL_ADD_INCOME) }) { go(Routes.opDetails(it)) }
                    }
                    composable(Routes.PERSONAL_EXPENSE_LIST) {
                        PersonalTransactionListScreen("Chiqimlar", "EXPENSE", state, filter, back, { go(Routes.FILTERS) }, { go(Routes.PERSONAL_ADD_EXPENSE) }) { go(Routes.opDetails(it)) }
                    }
                    composable(Routes.PERSONAL_ADD_INCOME) { AddTransactionScreen("Kirim qo‘shish", "PERSONAL", "INCOME", state, vm, back) }
                    composable(Routes.PERSONAL_ADD_EXPENSE) { AddTransactionScreen("Chiqim qo‘shish", "PERSONAL", "EXPENSE", state, vm, back) }
                    composable(Routes.OPERATION_DETAILS, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        OperationDetailsScreen(it.arguments?.getString("id") ?: "", state, vm, back)
                    }
                    composable(Routes.PERSONAL_ANALYTICS) { PersonalAnalyticsScreen(state, back) }
                    composable(Routes.FILTERS) { FiltersScreen(filter, state, vm, back) }
                    composable(Routes.PERSONAL_WALLETS) { PersonalWalletsScreen(state, vm) }
                    composable(Routes.PERSONAL_BUDGETS) { PersonalBudgetsScreen(state, vm, back) }
                    composable(Routes.PERSONAL_SAVINGS) { PersonalSavingsScreen(state, vm, back) }
                    composable(Routes.PERSONAL_RECURRING) { PersonalRecurringScreen(state, vm, back) }
                    composable(Routes.PERSONAL_CATEGORIES) { PersonalCategoriesScreen(state, vm, back) }

                    // SECTION 03 — Business Dashboard & Modes
                    composable(Routes.BIZ_DASHBOARD) {
                        if (state.hasBusiness) BusinessDashboardScreen(state, vm, go)
                        else CreateBusinessScreen(vm, back) { goRoot(Routes.BIZ_DASHBOARD) }
                    }
                    composable(Routes.BIZ_CREATE) {
                        CreateBusinessScreen(vm, back) { goRoot(Routes.BIZ_DASHBOARD) }
                    }
                    composable(Routes.BIZ_SWITCHER) {
                        BusinessSwitcherScreen(
                            state = state,
                            vm = vm,
                            onBack = back,
                            onOpenPersonal = { goRoot(Routes.PERSONAL_HOME) },
                            onOpenBusiness = { goRoot(Routes.BIZ_DASHBOARD) },
                            onCreateBusiness = { go(Routes.BIZ_CREATE) }
                        )
                    }
                    composable(Routes.SERVICES_LIST) {
                        ServicesCatalogScreen(state, vm, back)
                    }
                    composable(Routes.BIZ_ANALYTICS) { BusinessAnalyticsScreen(state, back) }
                    composable(Routes.BIZ_SALES_DYNAMICS) { SalesDynamicsScreen(state, back) }
                    composable(Routes.BIZ_ACTIVITY) { BusinessActivityScreen(state, back) }
                    composable(Routes.BIZ_QUICK_ACTIONS) { QuickActionsScreen(back, go) }
                    composable(Routes.BIZ_REMINDERS) { RemindersScreen(state, back, go) }
                    composable(Routes.BIZ_BRANCH_STATUS) { BranchStatusScreen(state, back, go) }
                    composable(Routes.NOTIFICATIONS) { NotificationsScreen(state, vm, back) }
                    composable(Routes.BIZ_MORE) { BusinessMoreScreen(state, go) }

                    // SECTION 04 — POS & Sales (9)
                    composable(Routes.POS_MAIN) { PosMainScreen(state, pos, vm, go) }
                    composable(Routes.POS_SEARCH) { PosProductSearchScreen(state, vm, back) }
                    composable(Routes.POS_SCANNER) {
                        BarcodeScannerScreen("POS Skaner", state, vm, back, { id ->
                            state.products.firstOrNull { it.id == id }?.let { vm.addToCart(it); vm.showToast("${it.name} savatga qo‘shildi") }
                            back()
                        }, { _ -> go(Routes.PRODUCT_ADD) })
                    }
                    composable(Routes.POS_CART) { PosCartScreen(pos, vm, back, go) }
                    composable(Routes.POS_ORDER_SETTINGS) { PosOrderSettingsScreen(state, pos, vm, back) }
                    composable(Routes.POS_PAYMENT) { PosPaymentScreen(state, pos, vm, back) { saleId -> go(Routes.posReceipt(saleId)) } }
                    composable(Routes.POS_RECEIPT, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        PosReceiptScreen(it.arguments?.getString("id") ?: "", state, vm) {
                            navController.popBackStack(Routes.POS_MAIN, false)
                        }
                    }
                    composable(Routes.SALES_HISTORY) { SalesHistoryScreen(state, back) { go(Routes.saleDetails(it)) } }
                    composable(Routes.SALE_DETAILS, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        SaleDetailsScreen(it.arguments?.getString("id") ?: "", state, vm, back)
                    }

                    // SECTION 05 — Inventory & Products (9)
                    composable(Routes.INV_DASHBOARD) { InventoryDashboardScreen(state, go) }
                    composable(Routes.PRODUCT_LIST) { ProductListScreen(state, back, go) }
                    composable(Routes.PRODUCT_ADD) { ProductFormScreen(null, lastCode, state, vm, back) }
                    composable(Routes.PRODUCT_DETAILS, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        ProductDetailsScreen(it.arguments?.getString("id") ?: "", state, vm, back, go)
                    }
                    composable(Routes.PRODUCT_EDIT, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        ProductFormScreen(it.arguments?.getString("id"), "", state, vm, back)
                    }
                    composable(Routes.INV_SCANNER) {
                        BarcodeScannerScreen("Ombor Skaner", state, vm, back, { id -> go(Routes.productDetails(id)) }, { _ -> go(Routes.PRODUCT_ADD) })
                    }
                    composable(Routes.STOCK_IN) { StockMovementFormScreen(true, state, vm, back) }
                    composable(Routes.STOCK_OUT) { StockMovementFormScreen(false, state, vm, back) }
                    composable(Routes.STOCK_MOVEMENTS) { StockMovementsHistoryScreen(state, back) }

                    // SECTION 06 — Operations & Purchases (9)
                    composable(Routes.OPS_DASHBOARD) { OperationsDashboardScreen(state, go) }
                    composable(Routes.OPS_ALL) { AllOperationsScreen(state, back, go) }
                    composable(Routes.BIZ_ADD_INCOME) { AddTransactionScreen("Biznes kirim", "BUSINESS", "INCOME", state, vm, back) }
                    composable(Routes.BIZ_ADD_EXPENSE) { AddTransactionScreen("Biznes chiqim", "BUSINESS", "EXPENSE", state, vm, back) }
                    composable(Routes.PURCHASE_NEW) { NewPurchaseScreen(state, vm, back) }
                    composable(Routes.PURCHASE_HISTORY) { PurchaseHistoryScreen(state, back) { go(Routes.purchaseDetails(it)) } }
                    composable(Routes.PURCHASE_DETAILS, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        PurchaseDetailsScreen(it.arguments?.getString("id") ?: "", state, vm, back)
                    }
                    composable(Routes.SUPPLIER_PAYMENT) { SupplierPaymentScreen(state, back, go) }
                    composable(Routes.OPS_DETAILS, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        OperationDetailsScreen(it.arguments?.getString("id") ?: "", state, vm, back)
                    }

                    // SECTION 07 — Customers & Suppliers (9)
                    composable(Routes.CUSTOMERS_DASHBOARD) { ContactsDashboardScreen(true, state, back, go) }
                    composable(Routes.CUSTOMER_LIST) { ContactListScreen(true, state, back, go) }
                    composable(Routes.CUSTOMER_ADD) { AddContactScreen(true, vm, back) }
                    composable(Routes.CUSTOMER_PROFILE, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        ContactProfileScreen(it.arguments?.getString("id") ?: "", true, state, back, go)
                    }
                    composable(Routes.CUSTOMER_PURCHASES, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        CustomerPurchasesScreen(it.arguments?.getString("id") ?: "", state, back, go)
                    }
                    composable(Routes.SUPPLIERS_DASHBOARD) { ContactsDashboardScreen(false, state, back, go) }
                    composable(Routes.SUPPLIER_LIST) { ContactListScreen(false, state, back, go) }
                    composable(Routes.SUPPLIER_ADD) { AddContactScreen(false, vm, back) }
                    composable(Routes.SUPPLIER_PROFILE, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        ContactProfileScreen(it.arguments?.getString("id") ?: "", false, state, back, go)
                    }

                    // SECTION 08 — Debts & Payments (9)
                    composable(Routes.DEBTS_DASHBOARD) { DebtsDashboardScreen(state, back, go) }
                    composable(Routes.DEBTS_RECEIVABLE) { DebtTypeListScreen("RECEIVABLE", state, back, go) }
                    composable(Routes.DEBTS_PAYABLE) { DebtTypeListScreen("PAYABLE", state, back, go) }
                    composable(Routes.DEBT_ADD) { AddDebtScreen(state, vm, back) }
                    composable(Routes.DEBT_DETAILS, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        DebtDetailsScreen(it.arguments?.getString("id") ?: "", state, back, go)
                    }
                    composable(Routes.DEBT_REPAY, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        RecordRepaymentScreen(it.arguments?.getString("id") ?: "", state, vm, back)
                    }
                    composable(Routes.REPAYMENT_HISTORY) { RepaymentHistoryScreen(state, back, go) }
                    composable(Routes.DEBT_REMINDERS) { DebtRemindersScreen(state, back, go) }
                    composable(Routes.REPAYMENT_DETAILS, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        RepaymentDetailsScreen(it.arguments?.getString("id") ?: "", state, back)
                    }

                    // SECTION 09 — Employees & Roles (9)
                    composable(Routes.EMP_DASHBOARD) { EmployeesDashboardScreen(state, back, go) }
                    composable(Routes.EMP_LIST) { EmployeeListScreen(state, back, go) }
                    composable(Routes.EMP_INVITE) { InviteEmployeeScreen(state, vm, back) }
                    composable(Routes.EMP_PROFILE, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        EmployeeProfileScreen(it.arguments?.getString("id") ?: "", state, vm, back)
                    }
                    composable(Routes.ROLES_MANAGE) { RolesManagementScreen(state, back, go) }
                    composable(Routes.PERMISSIONS_MANAGE) { PermissionsManagementScreen(back) }
                    composable(Routes.ROLE_EDIT, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        RoleEditScreen(it.arguments?.getString("id") ?: "", state, vm, back)
                    }
                    composable(Routes.EMP_ACTIVITY) { EmployeeActivityScreen(state, back) }
                    composable(Routes.INV_MANAGE) { InvitationsManageScreen(state, back, go) }

                    // SECTION 10 — Branches & Business Settings (9)
                    composable(Routes.BRANCHES_DASHBOARD) { BranchesDashboardScreen(state, back, go) }
                    composable(Routes.BRANCH_LIST) { BranchListScreen(state, back, go) }
                    composable(Routes.BRANCH_ADD) { BranchFormScreen(null, state, vm, back) }
                    composable(Routes.BRANCH_DETAILS, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        BranchDetailsScreen(it.arguments?.getString("id") ?: "", state, vm, back, go)
                    }
                    composable(Routes.BRANCH_EDIT, arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                        BranchFormScreen(it.arguments?.getString("id"), state, vm, back)
                    }
                    composable(Routes.BRANCH_SWITCHER) { BranchSwitcherScreen(state, vm, back) }
                    composable(Routes.BIZ_PROFILE) { BusinessProfileScreen(state, vm, back) }
                    composable(Routes.BIZ_SETTINGS) { BusinessSettingsScreen("Biznes sozlamalari", state, vm, back) }
                    composable(Routes.BRANCH_SETTINGS) { BusinessSettingsScreen("Filial sozlamalari va kirish", state, vm, back) }

                    // SECTION 11 — Reports & Analytics (9)
                    composable(Routes.REPORTS_DASHBOARD) {
                        ReportsDashboardScreen(state, if (state.prefs.activeMode == "PERSONAL") null else back, go)
                    }
                    composable(Routes.REPORT_FINANCIAL) { FinancialReportScreen(state, back) }
                    composable(Routes.REPORT_SALES) { SalesReportScreen(state, back) }
                    composable(Routes.REPORT_PRODUCTS) { ProductPerformanceReportScreen(state, back) }
                    composable(Routes.REPORT_PNL) { PnlReportScreen(state, back) }
                    composable(Routes.REPORT_EXPENSE) { ExpenseReportScreen(state, back) }
                    composable(Routes.REPORT_DEBT) { DebtReportScreen(state, back) }
                    composable(Routes.REPORT_BRANCH) { BranchPerformanceReportScreen(state, back) }
                    composable(Routes.REPORT_EXPORT) { ReportExportScreen(state, vm, back) }

                    // SECTION 12 — Profile & General Settings (10)
                    composable(Routes.PROFILE) {
                        ProfileScreen(state, vm, if (state.prefs.activeMode == "PERSONAL") null else back, go) { goRoot(Routes.WELCOME) }
                    }
                    composable(Routes.PERSONAL_INFO) { PersonalInfoScreen(state, vm, back) }
                    composable(Routes.SECURITY_SETTINGS) { SecuritySettingsScreen(state, vm, back) }
                    composable(Routes.LANGUAGE_SETTINGS) { LanguageSettingsScreen(state, vm, back) }
                    composable(Routes.NOTIF_SETTINGS) { NotificationSettingsScreen(state, vm, back) }
                    composable(Routes.BACKUP_RESTORE) { BackupRestoreScreen(state, vm, back) }
                    composable(Routes.DATA_MANAGE) { DataManagementScreen(state, vm, back) }
                    composable(Routes.APP_PREFS) { AppPrefsScreen(state, vm, back) }
                    composable(Routes.HELP_SUPPORT) { HelpSupportScreen(back) }
                    composable(Routes.ABOUT) { AboutScreen(back) }
                }
            }

            if (state.isAuthenticated && pinConfigured && isAppLocked) {
                BackHandler(enabled = true) { /* Block back button while app is locked */ }
                AppLockScreen(
                    biometricEnabled = state.prefs.biometricEnabled,
                    failedAttempts = state.prefs.pinFailedAttempts,
                    lockedUntilMillis = state.prefs.pinLockedUntil,
                    onSubmitPin = { vm.verifyAppPin(it) },
                    onUnlocked = { isAppLocked = false }
                )
            }
        }
    }
}
