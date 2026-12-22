package com.example.navigation

/**
 * All 107 PulDaftar 2.0 screen destinations grouped across 12 modules.
 */
object Routes {
    // SECTION 01 — Authentication (9)
    const val WELCOME = "auth/welcome"                      // 1
    const val SIGNUP_PHONE = "auth/signup_phone"            // 2
    const val SIGNUP_EMAIL = "auth/signup_email"            // 3
    const val LOGIN = "auth/login"                          // 4
    const val FORGOT_METHOD = "auth/forgot_method"          // 5
    const val FORGOT_CONTACT = "auth/forgot_contact"        // 6
    const val OTP_VERIFY = "auth/otp_verify"                // 7
    const val NEW_PASSWORD = "auth/new_password"            // 8
    const val PASSWORD_SUCCESS = "auth/password_success"    // 9

    // SECTION 02 — Personal Finance (8)
    const val PERSONAL_HOME = "personal/home"               // 10
    const val PERSONAL_INCOME_LIST = "personal/income_list" // 11
    const val PERSONAL_EXPENSE_LIST = "personal/expense_list" // 12
    const val PERSONAL_ADD_INCOME = "personal/add_income"   // 13
    const val PERSONAL_ADD_EXPENSE = "personal/add_expense" // 14
    const val OPERATION_DETAILS = "personal/op_details/{id}" // 15
    const val PERSONAL_ANALYTICS = "personal/analytics"     // 16
    const val FILTERS = "personal/filters"                  // 17
    const val PERSONAL_WALLETS = "personal/wallets"         // Wallets hub (nav tab)

    // SECTION 03 — Business Dashboard (8)
    const val BIZ_DASHBOARD = "biz/dashboard"               // 18
    const val BIZ_ANALYTICS = "biz/analytics"               // 19
    const val BIZ_SALES_DYNAMICS = "biz/sales_dynamics"     // 20
    const val BIZ_ACTIVITY = "biz/activity"                 // 21
    const val BIZ_QUICK_ACTIONS = "biz/quick_actions"       // 22
    const val BIZ_REMINDERS = "biz/reminders"               // 23
    const val BIZ_BRANCH_STATUS = "biz/branch_status"       // 24
    const val NOTIFICATIONS = "biz/notifications"           // 25

    // SECTION 04 — POS & Sales (9)
    const val POS_MAIN = "pos/main"                         // 26
    const val POS_SEARCH = "pos/search"                     // 27
    const val POS_SCANNER = "pos/scanner"                   // 28
    const val POS_CART = "pos/cart"                         // 29
    const val POS_ORDER_SETTINGS = "pos/order_settings"     // 30
    const val POS_PAYMENT = "pos/payment"                   // 31
    const val POS_RECEIPT = "pos/receipt/{id}"              // 32
    const val SALES_HISTORY = "pos/sales_history"           // 33
    const val SALE_DETAILS = "pos/sale_details/{id}"        // 34

    // SECTION 05 — Inventory & Products (9)
    const val INV_DASHBOARD = "inv/dashboard"               // 35
    const val PRODUCT_LIST = "inv/products"                 // 36
    const val PRODUCT_ADD = "inv/product_add"               // 37
    const val PRODUCT_DETAILS = "inv/product/{id}"          // 38
    const val PRODUCT_EDIT = "inv/product_edit/{id}"        // 39
    const val INV_SCANNER = "inv/scanner"                   // 40
    const val STOCK_IN = "inv/stock_in"                     // 41
    const val STOCK_OUT = "inv/stock_out"                   // 42
    const val STOCK_MOVEMENTS = "inv/movements"             // 43

    // SECTION 06 — Operations & Purchases (9)
    const val OPS_DASHBOARD = "ops/dashboard"               // 44
    const val OPS_ALL = "ops/all"                           // 45
    const val BIZ_ADD_INCOME = "ops/add_income"             // 46
    const val BIZ_ADD_EXPENSE = "ops/add_expense"           // 47
    const val PURCHASE_NEW = "ops/purchase_new"             // 48
    const val PURCHASE_HISTORY = "ops/purchases"            // 49
    const val PURCHASE_DETAILS = "ops/purchase/{id}"        // 50
    const val SUPPLIER_PAYMENT = "ops/supplier_payment"     // 51
    const val OPS_DETAILS = "ops/details/{id}"              // 52

    // SECTION 07 — Customers & Suppliers (9)
    const val CUSTOMERS_DASHBOARD = "contacts/cust_dash"    // 53
    const val CUSTOMER_LIST = "contacts/customers"          // 54
    const val CUSTOMER_ADD = "contacts/customer_add"        // 55
    const val CUSTOMER_PROFILE = "contacts/customer/{id}"   // 56
    const val CUSTOMER_PURCHASES = "contacts/cust_pur/{id}" // 57
    const val SUPPLIERS_DASHBOARD = "contacts/sup_dash"     // 58
    const val SUPPLIER_LIST = "contacts/suppliers"          // 59
    const val SUPPLIER_ADD = "contacts/supplier_add"        // 60
    const val SUPPLIER_PROFILE = "contacts/supplier/{id}"   // 61

    // SECTION 08 — Debts & Payments (9)
    const val DEBTS_DASHBOARD = "debts/dashboard"           // 62
    const val DEBTS_RECEIVABLE = "debts/receivable"         // 63
    const val DEBTS_PAYABLE = "debts/payable"               // 64
    const val DEBT_ADD = "debts/add"                        // 65
    const val DEBT_DETAILS = "debts/details/{id}"           // 66
    const val DEBT_REPAY = "debts/repay/{id}"               // 67
    const val REPAYMENT_HISTORY = "debts/repayments"        // 68
    const val DEBT_REMINDERS = "debts/reminders"            // 69
    const val REPAYMENT_DETAILS = "debts/repayment/{id}"    // 70

    // SECTION 09 — Employees & Roles (9)
    const val EMP_DASHBOARD = "emp/dashboard"               // 71
    const val EMP_LIST = "emp/list"                         // 72
    const val EMP_INVITE = "emp/invite"                     // 73
    const val EMP_PROFILE = "emp/profile/{id}"              // 74
    const val ROLES_MANAGE = "emp/roles"                    // 75
    const val PERMISSIONS_MANAGE = "emp/permissions"        // 76
    const val ROLE_EDIT = "emp/role_edit/{id}"              // 77
    const val EMP_ACTIVITY = "emp/activity"                 // 78
    const val INV_MANAGE = "emp/invitations"                // 79

    // SECTION 10 — Branches & Business Settings (9)
    const val BRANCHES_DASHBOARD = "branch/dashboard"       // 80
    const val BRANCH_LIST = "branch/list"                   // 81
    const val BRANCH_ADD = "branch/add"                     // 82
    const val BRANCH_DETAILS = "branch/details/{id}"        // 83
    const val BRANCH_EDIT = "branch/edit/{id}"              // 84
    const val BRANCH_SWITCHER = "branch/switcher"           // 85
    const val BIZ_PROFILE = "branch/biz_profile"            // 86
    const val BIZ_SETTINGS = "branch/biz_settings"          // 87
    const val BRANCH_SETTINGS = "branch/settings"           // 88

    // SECTION 11 — Reports & Analytics (9)
    const val REPORTS_DASHBOARD = "reports/dashboard"       // 89
    const val REPORT_FINANCIAL = "reports/financial"        // 90
    const val REPORT_SALES = "reports/sales"                // 91
    const val REPORT_PRODUCTS = "reports/products"          // 92
    const val REPORT_PNL = "reports/pnl"                    // 93
    const val REPORT_EXPENSE = "reports/expense"            // 94
    const val REPORT_DEBT = "reports/debt"                  // 95
    const val REPORT_BRANCH = "reports/branch"              // 96
    const val REPORT_EXPORT = "reports/export"              // 97

    // SECTION 12 — Profile & General Settings (10)
    const val PROFILE = "settings/profile"                  // 98
    const val PERSONAL_INFO = "settings/personal_info"      // 99
    const val SECURITY_SETTINGS = "settings/security"       // 100
    const val LANGUAGE_SETTINGS = "settings/language"       // 101
    const val NOTIF_SETTINGS = "settings/notifications"     // 102
    const val BACKUP_RESTORE = "settings/backup"            // 103
    const val DATA_MANAGE = "settings/data"                 // 104
    const val APP_PREFS = "settings/prefs"                  // 105
    const val HELP_SUPPORT = "settings/help"                // 106
    const val ABOUT = "settings/about"                      // 107

    const val BIZ_MORE = "biz/more"
    const val PERSONAL_TRANSACTIONS = "personal/transactions"
    const val PERSONAL_BUDGETS = "personal/budgets"
    const val PERSONAL_SAVINGS = "personal/savings"
    const val PERSONAL_RECURRING = "personal/recurring"
    const val PERSONAL_CATEGORIES = "personal/categories"
    const val BIZ_CREATE = "biz/create"
    const val BIZ_SWITCHER = "biz/switcher"
    const val SERVICES_LIST = "biz/services"

    fun opDetails(id: String) = "personal/op_details/$id"
    fun opsDetails(id: String) = "ops/details/$id"
    fun posReceipt(id: String) = "pos/receipt/$id"
    fun saleDetails(id: String) = "pos/sale_details/$id"
    fun productDetails(id: String) = "inv/product/$id"
    fun productEdit(id: String) = "inv/product_edit/$id"
    fun purchaseDetails(id: String) = "ops/purchase/$id"
    fun customerProfile(id: String) = "contacts/customer/$id"
    fun customerPurchases(id: String) = "contacts/cust_pur/$id"
    fun supplierProfile(id: String) = "contacts/supplier/$id"
    fun debtDetails(id: String) = "debts/details/$id"
    fun debtRepay(id: String) = "debts/repay/$id"
    fun repaymentDetails(id: String) = "debts/repayment/$id"
    fun empProfile(id: String) = "emp/profile/$id"
    fun roleEdit(id: String) = "emp/role_edit/$id"
    fun branchDetails(id: String) = "branch/details/$id"
    fun branchEdit(id: String) = "branch/edit/$id"
}
