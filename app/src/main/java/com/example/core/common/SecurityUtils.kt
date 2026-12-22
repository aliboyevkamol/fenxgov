package com.example.core.common

import android.os.Build
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Cryptographic password hashing and token utilities using PBKDF2-HMAC-SHA256.
 * Never logs or exposes plaintext passwords or raw tokens.
 */
object SecurityUtils {
    private const val ITERATIONS_SHA256 = 120_000
    private const val ITERATIONS_SHA1 = 180_000
    private const val KEY_LENGTH_BITS = 256
    private const val SHA1_PREFIX = "v1sha1:"
    private val random = SecureRandom()

    fun generateSalt(): String {
        val salt = ByteArray(16)
        random.nextBytes(salt)
        return encodeBase64(salt)
    }

    fun hashPassword(password: String, saltBase64: String): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            derivePbkdf2(password, saltBase64, "PBKDF2WithHmacSHA256", ITERATIONS_SHA256)
        } else {
            SHA1_PREFIX + derivePbkdf2(password, saltBase64, "PBKDF2WithHmacSHA1", ITERATIONS_SHA1)
        }
    }

    fun verifyPassword(password: String, saltBase64: String, expectedHash: String): Boolean {
        val actual = if (expectedHash.startsWith(SHA1_PREFIX)) {
            SHA1_PREFIX + derivePbkdf2(password, saltBase64, "PBKDF2WithHmacSHA1", ITERATIONS_SHA1)
        } else {
            derivePbkdf2(password, saltBase64, "PBKDF2WithHmacSHA256", ITERATIONS_SHA256)
        }
        return MessageDigest.isEqual(actual.toByteArray(Charsets.UTF_8), expectedHash.toByteArray(Charsets.UTF_8))
    }

    internal fun hashPasswordWithAlgorithm(password: String, saltBase64: String, sha1Fallback: Boolean): String {
        return if (sha1Fallback) {
            SHA1_PREFIX + derivePbkdf2(password, saltBase64, "PBKDF2WithHmacSHA1", ITERATIONS_SHA1)
        } else {
            derivePbkdf2(password, saltBase64, "PBKDF2WithHmacSHA256", ITERATIONS_SHA256)
        }
    }

    private fun derivePbkdf2(password: String, saltBase64: String, algorithm: String, iterations: Int): String {
        val salt = decodeBase64(saltBase64)
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_LENGTH_BITS)
        val skf = SecretKeyFactory.getInstance(algorithm)
        val hash = skf.generateSecret(spec).encoded
        spec.clearPassword()
        return encodeBase64(hash)
    }

    fun generateOtpCode(): String = (100000 + random.nextInt(900000)).toString()

    fun generateToken(bytes: Int = 32): String {
        val buf = ByteArray(bytes)
        random.nextBytes(buf)
        return encodeBase64(buf)
    }

    fun generateIdempotencyKey(): String = java.util.UUID.randomUUID().toString()

    fun normalizePhone(phone: String): String {
        val digits = phone.trim().filter { it in '0'..'9' }
        return if (digits.isEmpty()) "" else "+$digits"
    }

    fun normalizeEmail(email: String): String = email.trim().lowercase(java.util.Locale.ROOT)

    private fun encodeBase64(bytes: ByteArray): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Base64.getEncoder().encodeToString(bytes)
        } else {
            android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        }

    private fun decodeBase64(str: String): ByteArray =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Base64.getDecoder().decode(str)
        } else {
            android.util.Base64.decode(str, android.util.Base64.NO_WRAP)
        }
}

data class PermissionItem(
    val key: String,
    val titleUz: String,
    val descriptionUz: String,
    val group: String
)

data class RoleTemplate(
    val roleKey: String,
    val nameUz: String,
    val descriptionUz: String,
    val branchScope: String,
    val dataVisibility: String,
    val permissions: Set<String>
)

/**
 * Friendly grouped Uzbek permission catalog — ordinary users never see raw dot-notation codes.
 */
object Permissions {
    // Dashboard
    const val DASHBOARD_VIEW = "dashboard.view"
    const val DASHBOARD_SUMMARY = "dashboard.summary"
    const val DASHBOARD_ACTIVITY = "dashboard.activity"

    // Sales & POS
    const val SALES_VIEW = "sales.view"
    const val SALES_CREATE = "sales.create"
    const val SALES_EDIT = "sales.edit"
    const val SALES_CANCEL = "sales.cancel"
    const val SALES_REFUND = "sales.refund"
    const val SALES_RECEIPT = "sales.receipt"
    const val SALES_DISCOUNT = "sales.discount"

    // Products & Inventory
    const val PRODUCTS_VIEW = "products.view"
    const val PRODUCTS_CREATE = "products.create"
    const val PRODUCTS_EDIT = "products.edit"
    const val PRODUCTS_ARCHIVE = "products.archive"
    const val INVENTORY_VIEW = "inventory.view"
    const val INVENTORY_STOCK_IN = "inventory.stock_in"
    const val INVENTORY_STOCK_OUT = "inventory.stock_out"
    const val INVENTORY_ADJUST = "inventory.adjust"
    const val INVENTORY_EXPIRY = "inventory.expiry"

    // Purchases
    const val PURCHASES_VIEW = "purchases.view"
    const val PURCHASES_CREATE = "purchases.create"
    const val PURCHASES_PAY = "purchases.pay"

    // Finance
    const val FINANCE_INCOME_VIEW = "finance.income_view"
    const val FINANCE_EXPENSE_VIEW = "finance.expense_view"
    const val FINANCE_INCOME_CREATE = "finance.income_create"
    const val EXPENSES_CREATE = "expenses.create"
    const val FINANCE_TRANSFER = "finance.transfer"
    const val FINANCE_WALLETS_VIEW = "finance.wallets_view"
    const val FINANCE_WALLETS_MANAGE = "finance.wallets_manage"

    // Contacts
    const val CUSTOMERS_VIEW = "customers.view"
    const val CUSTOMERS_MANAGE = "customers.manage"
    const val SUPPLIERS_VIEW = "suppliers.view"
    const val SUPPLIERS_MANAGE = "suppliers.manage"

    // Debts
    const val DEBTS_VIEW = "debts.view"
    const val DEBTS_CREATE = "debts.create"
    const val DEBTS_REPAY = "debts.repay"

    // Employees & Roles
    const val EMPLOYEES_VIEW = "employees.view"
    const val EMPLOYEES_INVITE = "employees.invite"
    const val EMPLOYEES_EDIT = "employees.edit"
    const val ROLES_VIEW = "roles.view"
    const val ROLES_MANAGE = "roles.manage"

    // Branches
    const val BRANCHES_VIEW = "branches.view"
    const val BRANCHES_MANAGE = "branches.manage"
    const val BRANCHES_SWITCH = "branches.switch"

    // Reports & Settings
    const val REPORTS_VIEW = "reports.view"
    const val REPORTS_PNL = "reports.pnl"
    const val REPORTS_EXPORT = "reports.export"
    const val SETTINGS_MANAGE = "settings.manage"
    const val AUDIT_VIEW = "audit.view"

    val CATALOG: List<PermissionItem> = listOf(
        // Boshqaruv
        PermissionItem(DASHBOARD_VIEW, "Boshqaruv panelini ko‘rish", "Biznesning asosiy oynasiga kirish", "Boshqaruv"),
        PermissionItem(DASHBOARD_SUMMARY, "Moliyaviy xulosani ko‘rish", "Savdo, tushum va foyda ko‘rsatkichlari", "Boshqaruv"),
        PermissionItem(DASHBOARD_ACTIVITY, "Faoliyat tarixini ko‘rish", "Oxirgi biznes hodisalari", "Boshqaruv"),

        // Savdo va Kassa
        PermissionItem(SALES_VIEW, "Sotuvlar ro‘yxatini ko‘rish", "O‘tgan savdo va cheklarni ko‘rish", "Savdo va Kassa"),
        PermissionItem(SALES_CREATE, "Yangi savdo qilish", "Kassa (POS) orqali sotuv rasmiylashtirish", "Savdo va Kassa"),
        PermissionItem(SALES_EDIT, "Savdoni tahrirlash", "Ruxsat etilgan savdo yozuvlarini tuzatish", "Savdo va Kassa"),
        PermissionItem(SALES_CANCEL, "Savdoni bekor qilish", "Chekni izoh bilan bekor qilish", "Savdo va Kassa"),
        PermissionItem(SALES_REFUND, "Qaytarish (Refund) qilish", "Tovarni qaytarib pulni qoplash", "Savdo va Kassa"),
        PermissionItem(SALES_RECEIPT, "Chekni ko‘rish va ulashish", "Chekni nusxalash va jo‘natish", "Savdo va Kassa"),
        PermissionItem(SALES_DISCOUNT, "Chegirma berish", "Savdoda chegirma qo‘llash", "Savdo va Kassa"),

        // Mahsulot va Ombor
        PermissionItem(PRODUCTS_VIEW, "Mahsulotlarni ko‘rish", "Katalog va narxlarni ko‘rish", "Mahsulot va Ombor"),
        PermissionItem(PRODUCTS_CREATE, "Mahsulot qo‘shish", "Yangi tovar va xizmat yaratish", "Mahsulot va Ombor"),
        PermissionItem(PRODUCTS_EDIT, "Mahsulotni tahrirlash", "Nom, narx va shtrix-kodni o‘zgartirish", "Mahsulot va Ombor"),
        PermissionItem(PRODUCTS_ARCHIVE, "Mahsulotni arxivlash", "Sotuvdan olib tashlash", "Mahsulot va Ombor"),
        PermissionItem(INVENTORY_VIEW, "Ombor qoldiqlarini ko‘rish", "Partiya va qoldiq sonini ko‘rish", "Mahsulot va Ombor"),
        PermissionItem(INVENTORY_STOCK_IN, "Omborga kirim qilish", "Yangi partiya qabul qilish", "Mahsulot va Ombor"),
        PermissionItem(INVENTORY_STOCK_OUT, "Ombordan chiqim qilish", "FEFO tartibida chiqarish", "Mahsulot va Ombor"),
        PermissionItem(INVENTORY_ADJUST, "Qoldiqni tuzatish", "Inventarizatsiya farqini kiritish", "Mahsulot va Ombor"),
        PermissionItem(INVENTORY_EXPIRY, "Yaroqlilik muddatini boshqarish", "Muddati yaqin tovarlarni nazorat qilish", "Mahsulot va Ombor"),

        // Xaridlar
        PermissionItem(PURCHASES_VIEW, "Xaridlarni ko‘rish", "Ta’minotchi xaridlari ro‘yxati", "Xaridlar"),
        PermissionItem(PURCHASES_CREATE, "Yangi xarid kiritish", "Mahsulot sotib olish hujjati", "Xaridlar"),
        PermissionItem(PURCHASES_PAY, "Ta’minotchiga to‘lov", "Xarid bo‘yicha pul to‘lash", "Xaridlar"),

        // Moliya
        PermissionItem(FINANCE_INCOME_VIEW, "Kirimlarni ko‘rish", "Biznes kirim amallarini ko‘rish", "Moliya"),
        PermissionItem(FINANCE_EXPENSE_VIEW, "Xarajatlarni ko‘rish", "Biznes chiqim amallarini ko‘rish", "Moliya"),
        PermissionItem(FINANCE_INCOME_CREATE, "Kirim kiritish", "Yangi biznes daromad qo‘shish", "Moliya"),
        PermissionItem(EXPENSES_CREATE, "Xarajat kiritish", "Ijara, maosh va boshqa chiqimlar", "Moliya"),
        PermissionItem(FINANCE_TRANSFER, "Hamyonlararo o‘tkazma", "Biznes kassalari orasida o‘tkazish", "Moliya"),
        PermissionItem(FINANCE_WALLETS_VIEW, "Kassa qoldiqlarini ko‘rish", "Biznes hamyon balanslari", "Moliya"),
        PermissionItem(FINANCE_WALLETS_MANAGE, "Hamyonlarni boshqarish", "Yangi biznes hamyon yaratish", "Moliya"),

        // Mijoz va Ta’minotchi
        PermissionItem(CUSTOMERS_VIEW, "Mijozlarni ko‘rish", "Mijozlar bazasiga kirish", "Mijoz va Ta’minotchi"),
        PermissionItem(CUSTOMERS_MANAGE, "Mijoz qo‘shish va tahrirlash", "Kontakt ma’lumotlarini yangilash", "Mijoz va Ta’minotchi"),
        PermissionItem(SUPPLIERS_VIEW, "Ta’minotchilarni ko‘rish", "Hamkorlar ro‘yxati", "Mijoz va Ta’minotchi"),
        PermissionItem(SUPPLIERS_MANAGE, "Ta’minotchi boshqarish", "Yangi ta’minotchi qo‘shish", "Mijoz va Ta’minotchi"),

        // Qarzlar
        PermissionItem(DEBTS_VIEW, "Qarzlarni ko‘rish", "Olinadigan va beriladigan qarzlar", "Qarzlar"),
        PermissionItem(DEBTS_CREATE, "Yangi qarz yozish", "Qarz hujjatini yaratish", "Qarzlar"),
        PermissionItem(DEBTS_REPAY, "Qarz to‘lovini qabul qilish", "Qisman yoki to‘liq yopish", "Qarzlar"),

        // Xodimlar
        PermissionItem(EMPLOYEES_VIEW, "Xodimlarni ko‘rish", "Jamoa a’zolari ro‘yxati", "Xodimlar"),
        PermissionItem(EMPLOYEES_INVITE, "Xodim taklif qilish", "Yangi xodimga taklif yuborish", "Xodimlar"),
        PermissionItem(EMPLOYEES_EDIT, "Xodimni boshqarish", "Rol, filial va holatini o‘zgartirish", "Xodimlar"),

        // Rollar
        PermissionItem(ROLES_VIEW, "Rollarni ko‘rish", "Mavjud rollarni ko‘zdan kechirish", "Rollar va Ruxsatlar"),
        PermissionItem(ROLES_MANAGE, "Rol yaratish va tahrirlash", "Ruxsat to‘plamlarini sozlash", "Rollar va Ruxsatlar"),

        // Filiallar
        PermissionItem(BRANCHES_VIEW, "Filiallarni ko‘rish", "Filiallar ro‘yxati va holati", "Filiallar"),
        PermissionItem(BRANCHES_MANAGE, "Filial yaratish va tahrirlash", "Yangi filial qo‘shish", "Filiallar"),
        PermissionItem(BRANCHES_SWITCH, "Filiallar orasida o‘tish", "Boshqa filial ma’lumotlarini ko‘rish", "Filiallar"),

        // Hisobotlar
        PermissionItem(REPORTS_VIEW, "Hisobotlarni ko‘rish", "Moliya va savdo hisobotlari", "Hisobotlar"),
        PermissionItem(REPORTS_PNL, "Foyda va zarar (P&L)", "Tannarx va sof natija tahlili", "Hisobotlar"),
        PermissionItem(REPORTS_EXPORT, "Hisobotni eksport qilish", "CSV formatida yuklash va ulashish", "Hisobotlar"),

        // Sozlamalar
        PermissionItem(SETTINGS_MANAGE, "Biznes sozlamalari", "Biznes profili va modullarni boshqarish", "Sozlamalar"),
        PermissionItem(AUDIT_VIEW, "Audit jurnalini ko‘rish", "Barcha o‘zgarishlar tarixini kuzatish", "Sozlamalar")
    )

    val ALL: List<String> = CATALOG.map { it.key }
    val GROUPS: List<String> = CATALOG.map { it.group }.distinct()

    fun labelFor(key: String): String = CATALOG.firstOrNull { it.key == key }?.titleUz ?: key

    val TEMPLATES: List<RoleTemplate> = listOf(
        RoleTemplate("OWNER", "Egasi", "Barcha bo‘limlar va xavfsizlik ustidan to‘liq nazorat", "ALL", "ALL", ALL.toSet()),
        RoleTemplate(
            "ADMIN", "Administrator", "Kundalik biznes va jamoa boshqaruvi (egalik huquqisiz)", "ALL", "ALL",
            ALL.toSet() - setOf(ROLES_MANAGE)
        ),
        RoleTemplate(
            "MANAGER", "Menejer", "Savdo, ombor, xarid va kundalik operatsiyalar", "ASSIGNED", "OWN_BRANCH",
            setOf(
                DASHBOARD_VIEW, DASHBOARD_SUMMARY, DASHBOARD_ACTIVITY,
                SALES_VIEW, SALES_CREATE, SALES_REFUND, SALES_RECEIPT, SALES_DISCOUNT,
                PRODUCTS_VIEW, PRODUCTS_CREATE, PRODUCTS_EDIT, INVENTORY_VIEW, INVENTORY_STOCK_IN, INVENTORY_STOCK_OUT, INVENTORY_EXPIRY,
                PURCHASES_VIEW, PURCHASES_CREATE, FINANCE_INCOME_VIEW, FINANCE_EXPENSE_VIEW, EXPENSES_CREATE, FINANCE_WALLETS_VIEW,
                CUSTOMERS_VIEW, CUSTOMERS_MANAGE, SUPPLIERS_VIEW, DEBTS_VIEW, DEBTS_CREATE, DEBTS_REPAY,
                EMPLOYEES_VIEW, BRANCHES_VIEW, REPORTS_VIEW
            )
        ),
        RoleTemplate(
            "ACCOUNTANT", "Buxgalter", "Moliya, xarajatlar, qarzlar va hisobotlar", "ALL", "ALL",
            setOf(
                DASHBOARD_VIEW, DASHBOARD_SUMMARY, SALES_VIEW, PURCHASES_VIEW, PURCHASES_PAY,
                FINANCE_INCOME_VIEW, FINANCE_EXPENSE_VIEW, FINANCE_INCOME_CREATE, EXPENSES_CREATE, FINANCE_TRANSFER,
                FINANCE_WALLETS_VIEW, FINANCE_WALLETS_MANAGE, CUSTOMERS_VIEW, SUPPLIERS_VIEW,
                DEBTS_VIEW, DEBTS_CREATE, DEBTS_REPAY, BRANCHES_VIEW, REPORTS_VIEW, REPORTS_PNL, REPORTS_EXPORT
            )
        ),
        RoleTemplate(
            "CASHIER", "Kassir", "Faqat kassa (POS) va biriktirilgan filial savdolari", "SINGLE", "OWN_RECORDS",
            setOf(DASHBOARD_VIEW, SALES_VIEW, SALES_CREATE, SALES_RECEIPT, PRODUCTS_VIEW, CUSTOMERS_VIEW, CUSTOMERS_MANAGE, DEBTS_VIEW, DEBTS_REPAY)
        ),
        RoleTemplate(
            "SELLER", "Sotuvchi", "Mijozlarga xizmat va savdo rasmiylashtirish", "SINGLE", "OWN_RECORDS",
            setOf(DASHBOARD_VIEW, SALES_VIEW, SALES_CREATE, PRODUCTS_VIEW, CUSTOMERS_VIEW, CUSTOMERS_MANAGE)
        ),
        RoleTemplate(
            "WAREHOUSE", "Omborchi", "Mahsulotlar, kirim-chiqim, muddatlar va xaridlar", "SINGLE", "OWN_BRANCH",
            setOf(
                DASHBOARD_VIEW, PRODUCTS_VIEW, PRODUCTS_CREATE, PRODUCTS_EDIT,
                INVENTORY_VIEW, INVENTORY_STOCK_IN, INVENTORY_STOCK_OUT, INVENTORY_ADJUST, INVENTORY_EXPIRY,
                PURCHASES_VIEW, PURCHASES_CREATE, SUPPLIERS_VIEW
            )
        )
    )

    fun defaultPermissionsForRole(roleKey: String): Set<String> =
        TEMPLATES.firstOrNull { it.roleKey.equals(roleKey, ignoreCase = true) }?.permissions ?: emptySet()
}
