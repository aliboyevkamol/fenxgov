package com.example.core.common

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import android.os.Build

/**
 * Cryptographic password hashing and token utilities using PBKDF2-HMAC-SHA256.
 * Never logs or exposes plaintext passwords or raw tokens.
 */
object SecurityUtils {
    private const val ITERATIONS = 120_000
    private const val KEY_LENGTH_BITS = 256
    private val random = SecureRandom()

    fun generateSalt(): String {
        val salt = ByteArray(16)
        random.nextBytes(salt)
        return encodeBase64(salt)
    }

    fun hashPassword(password: String, saltBase64: String): String {
        val salt = decodeBase64(saltBase64)
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
        val skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val hash = skf.generateSecret(spec).encoded
        spec.clearPassword()
        return encodeBase64(hash)
    }

    fun verifyPassword(password: String, saltBase64: String, expectedHash: String): Boolean {
        val actual = hashPassword(password, saltBase64)
        return MessageDigest.isEqual(actual.toByteArray(Charsets.UTF_8), expectedHash.toByteArray(Charsets.UTF_8))
    }

    fun generateOtpCode(): String {
        val code = 100000 + random.nextInt(900000)
        return code.toString()
    }

    fun generateToken(bytes: Int = 32): String {
        val buf = ByteArray(bytes)
        random.nextBytes(buf)
        return encodeBase64(buf)
    }

    fun generateIdempotencyKey(): String = java.util.UUID.randomUUID().toString()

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

/**
 * Full RBAC permission catalog enforced both in Repository/UseCase layer and UI visibility.
 */
object Permissions {
    const val DASHBOARD_VIEW = "dashboard.view"
    const val SALES_VIEW = "sales.view"
    const val SALES_CREATE = "sales.create"
    const val SALES_REFUND = "sales.refund"
    const val PRODUCTS_VIEW = "products.view"
    const val PRODUCTS_CREATE = "products.create"
    const val PRODUCTS_EDIT = "products.edit"
    const val INVENTORY_VIEW = "inventory.view"
    const val INVENTORY_STOCK_IN = "inventory.stock_in"
    const val INVENTORY_STOCK_OUT = "inventory.stock_out"
    const val PURCHASES_VIEW = "purchases.view"
    const val PURCHASES_CREATE = "purchases.create"
    const val EXPENSES_CREATE = "expenses.create"
    const val DEBTS_VIEW = "debts.view"
    const val DEBTS_CREATE = "debts.create"
    const val DEBTS_REPAY = "debts.repay"
    const val EMPLOYEES_VIEW = "employees.view"
    const val EMPLOYEES_INVITE = "employees.invite"
    const val ROLES_MANAGE = "roles.manage"
    const val BRANCHES_VIEW = "branches.view"
    const val BRANCHES_MANAGE = "branches.manage"
    const val REPORTS_VIEW = "reports.view"
    const val REPORTS_EXPORT = "reports.export"
    const val SETTINGS_MANAGE = "settings.manage"

    val ALL = listOf(
        DASHBOARD_VIEW, SALES_VIEW, SALES_CREATE, SALES_REFUND,
        PRODUCTS_VIEW, PRODUCTS_CREATE, PRODUCTS_EDIT,
        INVENTORY_VIEW, INVENTORY_STOCK_IN, INVENTORY_STOCK_OUT,
        PURCHASES_VIEW, PURCHASES_CREATE, EXPENSES_CREATE,
        DEBTS_VIEW, DEBTS_CREATE, DEBTS_REPAY,
        EMPLOYEES_VIEW, EMPLOYEES_INVITE, ROLES_MANAGE,
        BRANCHES_VIEW, BRANCHES_MANAGE, REPORTS_VIEW, REPORTS_EXPORT, SETTINGS_MANAGE
    )

    fun defaultPermissionsForRole(roleKey: String): Set<String> = when (roleKey.uppercase()) {
        "OWNER", "ADMIN" -> ALL.toSet()
        "MANAGER" -> setOf(
            DASHBOARD_VIEW, SALES_VIEW, SALES_CREATE, SALES_REFUND,
            PRODUCTS_VIEW, PRODUCTS_CREATE, PRODUCTS_EDIT,
            INVENTORY_VIEW, INVENTORY_STOCK_IN, INVENTORY_STOCK_OUT,
            PURCHASES_VIEW, PURCHASES_CREATE, EXPENSES_CREATE,
            DEBTS_VIEW, DEBTS_CREATE, DEBTS_REPAY, EMPLOYEES_VIEW, BRANCHES_VIEW, REPORTS_VIEW
        )
        "ACCOUNTANT" -> setOf(
            DASHBOARD_VIEW, SALES_VIEW, PURCHASES_VIEW, EXPENSES_CREATE,
            DEBTS_VIEW, DEBTS_REPAY, REPORTS_VIEW, REPORTS_EXPORT, BRANCHES_VIEW
        )
        "CASHIER" -> setOf(
            DASHBOARD_VIEW, SALES_VIEW, SALES_CREATE, PRODUCTS_VIEW, DEBTS_VIEW, DEBTS_REPAY
        )
        "WAREHOUSE" -> setOf(
            PRODUCTS_VIEW, PRODUCTS_CREATE, PRODUCTS_EDIT, INVENTORY_VIEW,
            INVENTORY_STOCK_IN, INVENTORY_STOCK_OUT, PURCHASES_VIEW, PURCHASES_CREATE
        )
        else -> setOf(DASHBOARD_VIEW)
    }
}
