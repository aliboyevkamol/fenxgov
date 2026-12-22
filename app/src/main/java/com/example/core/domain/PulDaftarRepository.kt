package com.example.core.domain

import androidx.room.withTransaction
import com.example.BuildConfig
import com.example.core.common.DateFormatter
import com.example.core.common.FinancialRules
import com.example.core.common.Permissions
import com.example.core.common.SecurityUtils
import com.example.core.database.*
import com.example.core.network.*
import com.example.core.sync.PullApplySummary
import com.example.core.sync.SyncPayloadBuilder
import com.example.core.sync.SyncPullApplier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import org.json.JSONObject
import retrofit2.HttpException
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
    val lineSubtotal: Long get() = FinancialRules.safeMultiply(effectiveUnitPrice, quantity)
    val lineTotal: Long get() = (lineSubtotal - discountAmount).coerceAtLeast(0L)
}

data class PurchaseLineInput(
    val product: ProductEntity,
    val quantity: Long,
    val unitCost: Long,
    val expiryDate: Long? = null
) {
    val lineTotal: Long get() = FinancialRules.safeMultiply(quantity, unitCost)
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
    val allBudgets: Flow<List<BudgetEntity>> = dao.observeAllBudgets()
    val allSavingsGoals: Flow<List<SavingsGoalEntity>> = dao.observeAllSavingsGoals()
    val allSavingsContributions: Flow<List<SavingsContributionEntity>> = dao.observeAllSavingsContributions()
    val allRecurring: Flow<List<RecurringTransactionEntity>> = dao.observeAllRecurring()
    val allCustomCategories: Flow<List<CustomCategoryEntity>> = dao.observeAllCustomCategories()
    val allServices: Flow<List<ServiceItemEntity>> = dao.observeAllServices()
    val allServiceOrders: Flow<List<ServiceOrderEntity>> = dao.observeAllServiceOrders()
    val openSyncConflicts: Flow<List<SyncConflictEntity>> = dao.observeOpenSyncConflicts()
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

    // ==================== AUTH (Personal-First! Business is OPTIONAL) ====================
    suspend fun registerUser(
        fullName: String,
        phone: String,
        email: String,
        password: String,
        optionalBusinessName: String = ""
    ): RepoResult<UserEntity> {
        val normPhone = SecurityUtils.normalizePhone(phone)
        val normEmail = SecurityUtils.normalizeEmail(email)
        if (fullName.isBlank()) return RepoResult.Err("Ism-familiyani kiriting")
        if (normPhone.isBlank() && normEmail.isBlank()) return RepoResult.Err("Telefon yoki email kiriting")
        if (password.length < 6) return RepoResult.Err("Parol kamida 6 ta belgidan iborat bo‘lsin")

        val existingUsers = dao.getAllUsersForLookup()
        if (normPhone.isNotBlank() && existingUsers.any { SecurityUtils.normalizePhone(it.phone) == normPhone }) {
            return RepoResult.Err("Bu telefon raqami allaqachon ro‘yxatdan o‘tgan")
        }
        if (normEmail.isNotBlank() && existingUsers.any { SecurityUtils.normalizeEmail(it.email) == normEmail }) {
            return RepoResult.Err("Bu email allaqachon ro‘yxatdan o‘tgan")
        }

        val salt = SecurityUtils.generateSalt()
        val hash = SecurityUtils.hashPassword(password, salt)
        val userId = newId("usr")
        val user = UserEntity(userId, fullName.trim(), normPhone, normEmail, hash, salt)
        var createdBizId: String? = null
        var createdBranchId: String? = null

        db.withTransaction {
            dao.insertUser(user)
            // Always create isolated PERSONAL wallets first
            dao.upsertWallet(WalletEntity(newId("wal"), "PERSONAL", userId, null, null, "Naqd pul", "CASH", "UZS", 0L))
            dao.upsertWallet(WalletEntity(newId("wal"), "PERSONAL", userId, null, null, "Bank karta", "CARD", "UZS", 0L))

            // Create business ONLY if user explicitly requested it
            if (optionalBusinessName.isNotBlank()) {
                val res = createBusinessInternal(
                    ownerId = userId,
                    ownerName = user.fullName,
                    ownerPhone = user.phone,
                    ownerEmail = user.email,
                    name = optionalBusinessName.trim(),
                    businessType = "Chakana savdo",
                    operatingMode = "RETAIL_POS",
                    posEnabled = true,
                    inventoryEnabled = true,
                    servicesEnabled = false,
                    debtsEnabled = true,
                    employeesEnabled = true
                )
                createdBizId = res.first
                createdBranchId = res.second
            }
            logAudit(null, userId, user.fullName, "USER_REGISTER", "USER", userId, "Shaxsiy hisob yaratildi")
        }

        prefs.saveSession(userId, SecurityUtils.generateToken(), createdBizId, createdBranchId, isServerAuthenticated = false)
        prefs.setActiveMode("PERSONAL")
        return RepoResult.Ok(user)
    }

    private suspend fun findUserByNormalizedContact(contact: String): UserEntity? {
        val normPhone = SecurityUtils.normalizePhone(contact)
        val normEmail = SecurityUtils.normalizeEmail(contact)
        return dao.findUserByContact(contact.trim())
            ?: dao.getAllUsersForLookup().firstOrNull { u ->
                (normPhone.isNotBlank() && SecurityUtils.normalizePhone(u.phone) == normPhone) ||
                    (normEmail.isNotBlank() && SecurityUtils.normalizeEmail(u.email) == normEmail)
            }
    }

    suspend fun login(contact: String, password: String): RepoResult<UserEntity> {
        val clean = contact.trim()
        if (clean.isBlank() || password.isBlank()) return RepoResult.Err("Ma’lumotlarni to‘liq kiriting")
        val user = findUserByNormalizedContact(clean) ?: return RepoResult.Err("Foydalanuvchi topilmadi")
        if (!SecurityUtils.verifyPassword(password, user.passwordSalt, user.passwordHash)) {
            return RepoResult.Err("Parol noto‘g‘ri")
        }
        val token = SecurityUtils.generateToken()
        prefs.saveSession(user.id, token, null, null, isServerAuthenticated = false)
        logAudit(null, user.id, user.fullName, "USER_LOGIN", "SESSION", token.take(8), "Tizimga kirildi (lokal oflayn sessiya)")
        return RepoResult.Ok(user)
    }

    /** Returns preview code ONLY in debug builds; production relies on configured SMS provider. */
    suspend fun createOtpChallenge(target: String, purpose: String): String? {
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
        return if (BuildConfig.DEBUG) code else null
    }

    suspend fun verifyOtpChallenge(target: String, purpose: String, code: String): RepoResult<Boolean> {
        val challenge = dao.getLatestOtp(target.trim(), purpose) ?: return RepoResult.Err("Tasdiqlash kodi topilmadi")
        if (System.currentTimeMillis() > challenge.expiresAt) return RepoResult.Err("Kod muddati tugagan")
        if (challenge.attempts >= challenge.maxAttempts) return RepoResult.Err("Urinishlar limiti tugadi")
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
        val user = findUserByNormalizedContact(contact.trim()) ?: return RepoResult.Err("Foydalanuvchi topilmadi")
        val salt = SecurityUtils.generateSalt()
        dao.updateUser(user.copy(passwordHash = SecurityUtils.hashPassword(newPassword, salt), passwordSalt = salt))
        logAudit(null, user.id, user.fullName, "PASSWORD_RESET", "USER", user.id, "Parol yangilandi")
        return RepoResult.Ok(Unit)
    }

    suspend fun updateProfile(userId: String, fullName: String, phone: String, email: String): RepoResult<Unit> {
        val user = dao.getUserById(userId) ?: return RepoResult.Err("Foydalanuvchi topilmadi")
        dao.updateUser(user.copy(fullName = fullName.trim(), phone = phone.trim(), email = email.trim()))
        logAudit(null, userId, fullName, "PROFILE_UPDATE", "USER", userId, "Profil yangilandi")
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

    // ==================== ONLINE SERVER AUTH & GOOGLE IDENTITY ====================
    private suspend fun upsertServerUserLocal(
        userId: String,
        fullName: String,
        phone: String,
        email: String,
        authProvider: String,
        hasPassword: Boolean
    ): UserEntity {
        val existing = dao.getUserById(userId)
        val user = if (existing != null) {
            existing.copy(
                fullName = fullName.ifBlank { existing.fullName },
                phone = phone.ifBlank { existing.phone },
                email = email.ifBlank { existing.email },
                isServerLinked = true,
                hasPassword = hasPassword,
                authProvider = authProvider
            )
        } else {
            UserEntity(
                id = userId,
                fullName = fullName.ifBlank { email.substringBefore("@").ifBlank { "Foydalanuvchi" } },
                phone = phone,
                email = email,
                passwordHash = "",
                passwordSalt = "",
                status = "ACTIVE",
                isServerLinked = true,
                hasPassword = hasPassword,
                authProvider = authProvider
            )
        }
        db.withTransaction {
            dao.upsertUser(user)
            val hasPersonalWallet = dao.observeWalletsByScope("PERSONAL").firstOrNull()
                ?.any { it.ownerId == userId } == true
            if (!hasPersonalWallet) {
                dao.upsertWallet(WalletEntity(newId("wal"), "PERSONAL", userId, null, null, "Naqd pul", "CASH", "UZS", 0L))
                dao.upsertWallet(WalletEntity(newId("wal"), "PERSONAL", userId, null, null, "Bank karta", "CARD", "UZS", 0L))
            }
        }
        return user
    }

    suspend fun loginOnline(baseUrl: String, contact: String, password: String): RepoResult<UserEntity> {
        if (contact.isBlank() || password.isBlank()) return RepoResult.Err("Ma’lumotlarni to‘liq kiriting")
        return try {
            val api = NetworkFactory.createApi(baseUrl, prefs)
            val resp = api.login(AuthLoginRequest(contact.trim(), password, "Android"))
            val data = resp.data
            if (!resp.success || data == null) {
                return RepoResult.Err(resp.error?.message ?: "Serverga kirib bo‘lmadi")
            }
            val user = upsertServerUserLocal(
                userId = data.userId,
                fullName = data.fullName,
                phone = if (contact.contains("@")) "" else SecurityUtils.normalizePhone(contact),
                email = data.email.ifBlank { if (contact.contains("@")) SecurityUtils.normalizeEmail(contact) else "" },
                authProvider = "SERVER_PASSWORD",
                hasPassword = true
            )
            prefs.saveSession(
                userId = user.id,
                token = data.accessToken,
                businessId = null,
                branchId = null,
                refreshToken = data.refreshToken,
                isServerAuthenticated = true
            )
            logAudit(null, user.id, user.fullName, "SERVER_LOGIN", "SESSION", data.sessionId.take(8), "Server JWT orqali kirildi")
            RepoResult.Ok(user)
        } catch (e: Exception) {
            RepoResult.Err("Server bilan aloqa yo‘q: ${e.localizedMessage ?: "tarmoq xatosi"}")
        }
    }

    suspend fun registerOnline(
        baseUrl: String,
        fullName: String,
        phone: String,
        email: String,
        password: String
    ): RepoResult<UserEntity> {
        if (fullName.isBlank() || (phone.isBlank() && email.isBlank())) {
            return RepoResult.Err("Ism va telefon yoki emailni kiriting")
        }
        if (password.length < 6) return RepoResult.Err("Parol kamida 6 ta belgidan iborat bo‘lsin")
        return try {
            val api = NetworkFactory.createApi(baseUrl, prefs)
            val resp = api.register(AuthRegisterRequest(fullName.trim(), SecurityUtils.normalizePhone(phone), SecurityUtils.normalizeEmail(email), password, "Android"))
            val data = resp.data
            if (!resp.success || data == null) {
                return RepoResult.Err(resp.error?.message ?: "Ro‘yxatdan o‘tib bo‘lmadi")
            }
            val user = upsertServerUserLocal(
                userId = data.userId,
                fullName = data.fullName,
                phone = SecurityUtils.normalizePhone(phone),
                email = SecurityUtils.normalizeEmail(email),
                authProvider = "SERVER_PASSWORD",
                hasPassword = true
            )
            prefs.saveSession(
                userId = user.id,
                token = data.accessToken,
                businessId = null,
                branchId = null,
                refreshToken = data.refreshToken,
                isServerAuthenticated = true
            )
            prefs.setActiveMode("PERSONAL")
            logAudit(null, user.id, user.fullName, "SERVER_REGISTER", "USER", user.id, "Serverda shaxsiy hisob yaratildi")
            RepoResult.Ok(user)
        } catch (e: Exception) {
            RepoResult.Err(parseNetworkError(e))
        }
    }

    // ==================== DEVSMS UNIVERSAL OTP SERVER AUTH ====================

    private fun parseNetworkError(e: Exception): String {
        if (e is HttpException) {
            val rawBody = try { e.response()?.errorBody()?.string() } catch (_: Exception) { null }
            if (!rawBody.isNullOrBlank()) {
                try {
                    val errObj = JSONObject(rawBody).optJSONObject("error")
                    val code = errObj?.optString("code").orEmpty()
                    val msg = errObj?.optString("message").orEmpty()
                    return mapServerErrorCode(code, msg, e.code())
                } catch (_: Exception) { /* fall back */ }
            }
            return mapServerErrorCode("", "", e.code())
        }
        return "Server bilan aloqa yo‘q: ${e.localizedMessage ?: "tarmoq xatosi"}"
    }

    private fun mapServerErrorCode(code: String, fallbackMsg: String, httpStatus: Int): String = when (code) {
        "SMS_UNCONFIGURED" -> "Serverda DevSMS OTP sozlanmagan (DEVSMS_API_TOKEN kerak)."
        "SMS_AUTH_FAILED" -> "DevSMS autentifikatsiya xatosi. Server tokenini tekshiring."
        "SMS_REJECTED" -> "SMS provayder so‘rovni rad etdi (balans yoki shablon cheklovi)."
        "SMS_PROCESSING" -> "SMS yuborilmoqda. Biroz kutib qayta urining."
        "SMS_IDEMPOTENCY_CONFLICT" -> "So‘rov kaliti ziddiyati. Qaytadan kod so‘rang."
        "SMS_RATE_LIMITED", "OTP_COOLDOWN", "OTP_RATE_LIMITED" ->
            fallbackMsg.ifBlank { "Juda ko‘p urinish. Biroz kutib qayta urining." }
        "SMS_UNKNOWN_OUTCOME" -> "SMS yetkazish holati noma’lum. Xuddi shu so‘rovni qayta tekshiring."
        "SMS_UNAVAILABLE" -> "SMS xizmati vaqtincha mavjud emas."
        "OTP_INVALID" -> "Tasdiqlash kodi noto‘g‘ri."
        "OTP_EXPIRED" -> "Tasdiqlash kodi muddati tugagan. Yangi kod so‘rang."
        "OTP_ATTEMPTS_EXCEEDED" -> "Urinishlar soni tugadi. Yangi kod so‘rang."
        "OTP_ALREADY_USED" -> "Bu kod allaqachon ishlatilgan. Yangi kod so‘rang."
        "OTP_NOT_FOUND" -> "Faol tasdiqlash kodi topilmadi. Avval kod yuboring."
        "OTP_REQUIRED" -> "Telefon raqam orqali ro‘yxatdan o‘tish uchun SMS OTP tasdiqlash majburiy."
        else -> when (httpStatus) {
            429 -> fallbackMsg.ifBlank { "Juda ko‘p urinish. Biroz kuting." }
            503 -> fallbackMsg.ifBlank { "Xizmat vaqtincha mavjud emas." }
            else -> fallbackMsg.ifBlank { "Server xatosi (HTTP $httpStatus)" }
        }
    }

    suspend fun requestServerOtp(
        baseUrl: String,
        phone: String,
        purpose: String,
        idempotencyKey: String = SecurityUtils.generateIdempotencyKey()
    ): RepoResult<OtpRequestResponseDto> {
        val normPhone = SecurityUtils.normalizePhone(phone)
        if (normPhone.length < 10) return RepoResult.Err("To‘g‘ri telefon raqamini kiriting")
        return try {
            val api = NetworkFactory.createApi(baseUrl, prefs)
            val resp = api.requestOtp(
                OtpRequestBody(
                    phone = normPhone,
                    purpose = purpose.uppercase(),
                    deviceId = "android",
                    idempotencyKey = idempotencyKey
                ),
                idempotencyKey = idempotencyKey
            )
            val data = resp.data
            if (!resp.success || data == null) {
                return RepoResult.Err(mapServerErrorCode(resp.error?.code.orEmpty(), resp.error?.message.orEmpty(), 400))
            }
            RepoResult.Ok(data)
        } catch (e: Exception) {
            RepoResult.Err(parseNetworkError(e))
        }
    }

    suspend fun verifyServerOtp(
        baseUrl: String,
        phone: String,
        purpose: String,
        code: String
    ): RepoResult<Boolean> {
        val normPhone = SecurityUtils.normalizePhone(phone)
        val cleanCode = code.trim()
        if (cleanCode.length !in 4..8 || !cleanCode.all { it.isDigit() }) {
            return RepoResult.Err("Tasdiqlash kodi 6 xonali raqam bo‘lishi kerak")
        }
        return try {
            val api = NetworkFactory.createApi(baseUrl, prefs)
            val resp = api.verifyOtp(OtpVerifyBody(phone = normPhone, purpose = purpose.uppercase(), code = cleanCode))
            if (!resp.success || resp.data?.verified != true) {
                return RepoResult.Err(mapServerErrorCode(resp.error?.code.orEmpty(), resp.error?.message.orEmpty(), 400))
            }
            RepoResult.Ok(true)
        } catch (e: Exception) {
            RepoResult.Err(parseNetworkError(e))
        }
    }

    suspend fun registerWithServerOtp(
        baseUrl: String,
        fullName: String,
        phone: String,
        password: String,
        otpCode: String
    ): RepoResult<UserEntity> {
        if (fullName.isBlank()) return RepoResult.Err("Ism va familiyani kiriting")
        if (password.length < 6) return RepoResult.Err("Parol kamida 6 ta belgidan iborat bo‘lsin")
        val normPhone = SecurityUtils.normalizePhone(phone)
        return try {
            val api = NetworkFactory.createApi(baseUrl, prefs)
            val resp = api.otpRegister(OtpRegisterRequest(fullName.trim(), normPhone, password, otpCode.trim(), "Android"))
            val data = resp.data
            if (!resp.success || data == null) {
                return RepoResult.Err(mapServerErrorCode(resp.error?.code.orEmpty(), resp.error?.message.orEmpty(), 400))
            }
            val user = upsertServerUserLocal(
                userId = data.userId,
                fullName = data.fullName,
                phone = normPhone,
                email = data.email,
                authProvider = "OTP",
                hasPassword = true
            )
            prefs.saveSession(user.id, data.accessToken, null, null, data.refreshToken, isServerAuthenticated = true)
            prefs.setActiveMode("PERSONAL")
            logAudit(null, user.id, user.fullName, "OTP_REGISTER", "USER", user.id, "DevSMS OTP orqali serverda ro‘yxatdan o‘tildi")
            RepoResult.Ok(user)
        } catch (e: Exception) {
            RepoResult.Err(parseNetworkError(e))
        }
    }

    suspend fun loginWithServerOtp(
        baseUrl: String,
        phone: String,
        otpCode: String
    ): RepoResult<UserEntity> {
        val normPhone = SecurityUtils.normalizePhone(phone)
        return try {
            val api = NetworkFactory.createApi(baseUrl, prefs)
            val resp = api.otpLogin(OtpLoginRequest(normPhone, otpCode.trim(), "Android"))
            val data = resp.data
            if (!resp.success || data == null) {
                return RepoResult.Err(mapServerErrorCode(resp.error?.code.orEmpty(), resp.error?.message.orEmpty(), 401))
            }
            val user = upsertServerUserLocal(
                userId = data.userId,
                fullName = data.fullName,
                phone = normPhone,
                email = data.email,
                authProvider = "OTP",
                hasPassword = true
            )
            prefs.saveSession(user.id, data.accessToken, null, null, data.refreshToken, isServerAuthenticated = true)
            logAudit(null, user.id, user.fullName, "OTP_LOGIN", "SESSION", data.sessionId.take(8), "DevSMS OTP orqali kirildi")
            RepoResult.Ok(user)
        } catch (e: Exception) {
            RepoResult.Err(parseNetworkError(e))
        }
    }

    suspend fun resetPasswordWithServerOtp(
        baseUrl: String,
        contact: String,
        otpCode: String,
        newPassword: String
    ): RepoResult<Unit> {
        if (newPassword.length < 6) return RepoResult.Err("Yangi parol kamida 6 ta belgi bo‘lishi kerak")
        val normContact = if (contact.contains("@")) SecurityUtils.normalizeEmail(contact) else SecurityUtils.normalizePhone(contact)
        return try {
            val api = NetworkFactory.createApi(baseUrl, prefs)
            val resp = api.resetPassword(PasswordResetRequest(normContact, otpCode.trim(), newPassword))
            if (!resp.success) {
                return RepoResult.Err(mapServerErrorCode(resp.error?.code.orEmpty(), resp.error?.message.orEmpty(), 400))
            }
            RepoResult.Ok(Unit)
        } catch (e: Exception) {
            RepoResult.Err(parseNetworkError(e))
        }
    }

    suspend fun confirmActionWithServerOtp(
        baseUrl: String,
        bearerToken: String,
        phone: String,
        code: String
    ): RepoResult<Unit> {
        val normPhone = SecurityUtils.normalizePhone(phone)
        return try {
            val api = NetworkFactory.createApi(baseUrl, prefs)
            val resp = api.otpConfirm("Bearer $bearerToken", OtpConfirmRequest(normPhone, code.trim()))
            if (!resp.success) {
                return RepoResult.Err(mapServerErrorCode(resp.error?.code.orEmpty(), resp.error?.message.orEmpty(), 400))
            }
            RepoResult.Ok(Unit)
        } catch (e: Exception) {
            RepoResult.Err(parseNetworkError(e))
        }
    }

    suspend fun authenticateWithGoogle(baseUrl: String, idToken: String, nonce: String): RepoResult<UserEntity> {
        return try {
            val api = NetworkFactory.createApi(baseUrl, prefs)
            val resp = api.googleAuth(GoogleAuthRequest(idToken = idToken, nonce = nonce, deviceName = "Android"))
            val data = resp.data
            if (!resp.success || data == null) {
                val msg = when (resp.error?.code) {
                    "EMAIL_ACCOUNT_EXISTS" -> "Bu email bilan hisob mavjud. Parolingiz bilan kiring va Xavfsizlik bo‘limida Google hisobini qo‘lda ulang."
                    "GOOGLE_AUTH_UNCONFIGURED" -> "Serverda Google autentifikatsiya hali sozlanmagan."
                    "GOOGLE_EMAIL_UNVERIFIED" -> "Google email manzilingiz tasdiqlanmagan."
                    else -> resp.error?.message ?: "Google orqali kirib bo‘lmadi"
                }
                return RepoResult.Err(msg)
            }
            val user = upsertServerUserLocal(
                userId = data.userId,
                fullName = data.fullName,
                phone = "",
                email = data.email,
                authProvider = "GOOGLE",
                hasPassword = !data.isNewUser
            )
            prefs.saveSession(
                userId = user.id,
                token = data.accessToken,
                businessId = null,
                branchId = null,
                refreshToken = data.refreshToken,
                isServerAuthenticated = true
            )
            if (data.isNewUser) prefs.setActiveMode("PERSONAL")
            logAudit(null, user.id, user.fullName, "GOOGLE_AUTH", "SESSION", data.sessionId.take(8), "Tasdiqlangan Google hisobi orqali kirildi")
            RepoResult.Ok(user)
        } catch (e: Exception) {
            RepoResult.Err("Server bilan aloqa yo‘q: ${e.localizedMessage ?: "tarmoq xatosi"}")
        }
    }

    suspend fun linkGoogleAccount(baseUrl: String, bearerToken: String, idToken: String, nonce: String): RepoResult<IdentityInfoDto> {
        return try {
            val api = NetworkFactory.createApi(baseUrl, prefs)
            val resp = api.linkGoogle("Bearer $bearerToken", GoogleLinkRequest(idToken = idToken, nonce = nonce))
            val info = resp.data
            if (!resp.success || info == null) {
                return RepoResult.Err(resp.error?.message ?: "Google hisobini ulab bo‘lmadi")
            }
            RepoResult.Ok(info)
        } catch (e: Exception) {
            RepoResult.Err("Tarmoq xatosi: ${e.localizedMessage ?: "serverga ulanib bo‘lmadi"}")
        }
    }

    suspend fun unlinkGoogleAccount(baseUrl: String, bearerToken: String): RepoResult<Unit> {
        return try {
            val api = NetworkFactory.createApi(baseUrl, prefs)
            val resp = api.unlinkGoogle("Bearer $bearerToken")
            if (!resp.success) {
                return RepoResult.Err(resp.error?.message ?: "Google hisobini uzib bo‘lmadi")
            }
            RepoResult.Ok(Unit)
        } catch (e: Exception) {
            RepoResult.Err("Tarmoq xatosi: ${e.localizedMessage ?: "serverga ulanib bo‘lmadi"}")
        }
    }

    suspend fun fetchLinkedIdentities(baseUrl: String, bearerToken: String): RepoResult<IdentitiesResponseDto> {
        return try {
            val api = NetworkFactory.createApi(baseUrl, prefs)
            val resp = api.listIdentities("Bearer $bearerToken")
            val data = resp.data
            if (!resp.success || data == null) {
                return RepoResult.Err(resp.error?.message ?: "Bog‘langan hisoblarni yuklab bo‘lmadi")
            }
            RepoResult.Ok(data)
        } catch (e: Exception) {
            RepoResult.Err("Tarmoq xatosi: ${e.localizedMessage ?: "serverga ulanib bo‘lmadi"}")
        }
    }

    suspend fun logoutFromServer(baseUrl: String, bearerToken: String?) {
        if (!bearerToken.isNullOrBlank()) {
            runCatching {
                NetworkFactory.createApi(baseUrl, prefs).logout("Bearer $bearerToken")
            }
        }
        prefs.clearSession()
    }

    // ==================== MULTI-BUSINESS CREATION & MODES ====================
    suspend fun createBusiness(
        owner: UserEntity,
        name: String,
        businessType: String,
        operatingMode: String, // SIMPLE_ACCOUNTING / RETAIL_POS / SERVICE_BUSINESS
        posEnabled: Boolean,
        inventoryEnabled: Boolean,
        servicesEnabled: Boolean,
        debtsEnabled: Boolean,
        employeesEnabled: Boolean
    ): RepoResult<Pair<String, String>> {
        if (name.isBlank()) return RepoResult.Err("Biznes nomini kiriting")
        val result = db.withTransaction {
            createBusinessInternal(
                ownerId = owner.id,
                ownerName = owner.fullName,
                ownerPhone = owner.phone,
                ownerEmail = owner.email,
                name = name.trim(),
                businessType = businessType.ifBlank { "Umumiy" },
                operatingMode = operatingMode,
                posEnabled = posEnabled,
                inventoryEnabled = inventoryEnabled,
                servicesEnabled = servicesEnabled,
                debtsEnabled = debtsEnabled,
                employeesEnabled = employeesEnabled
            )
        }
        prefs.setActiveBusiness(result.first, result.second)
        prefs.setActiveMode("BUSINESS")
        return RepoResult.Ok(result)
    }

    private suspend fun createBusinessInternal(
        ownerId: String,
        ownerName: String,
        ownerPhone: String,
        ownerEmail: String,
        name: String,
        businessType: String,
        operatingMode: String,
        posEnabled: Boolean,
        inventoryEnabled: Boolean,
        servicesEnabled: Boolean,
        debtsEnabled: Boolean,
        employeesEnabled: Boolean
    ): Pair<String, String> {
        val bizId = newId("biz")
        val branchId = newId("br")
        val bizEntity = BusinessEntity(
            id = bizId,
            ownerId = ownerId,
            name = name,
            businessType = businessType,
            phone = ownerPhone,
            email = ownerEmail,
            operatingMode = operatingMode,
            posEnabled = posEnabled,
            inventoryEnabled = inventoryEnabled,
            servicesEnabled = servicesEnabled,
            debtsEnabled = debtsEnabled,
            employeesEnabled = employeesEnabled
        )
        val branchEntity = BranchEntity(branchId, bizId, "Asosiy filial", phone = ownerPhone, isMain = true)
        val cashWallet = WalletEntity(newId("wal"), "BUSINESS", ownerId, bizId, branchId, "Asosiy kassa (Naqd)", "CASH", "UZS", 0L)
        val cardWallet = WalletEntity(newId("wal"), "BUSINESS", ownerId, bizId, branchId, "Terminal / Karta", "CARD", "UZS", 0L)
        dao.upsertBusiness(bizEntity)
        dao.upsertBranch(branchEntity)
        dao.upsertWallet(cashWallet)
        dao.upsertWallet(cardWallet)

        // Seed editable role templates
        Permissions.TEMPLATES.forEach { tpl ->
            dao.upsertRole(
                RoleEntity(
                    id = newId("role"),
                    businessId = bizId,
                    roleKey = tpl.roleKey,
                    name = tpl.nameUz,
                    permissionsCsv = tpl.permissions.joinToString(","),
                    isSystem = tpl.roleKey == "OWNER",
                    description = tpl.descriptionUz,
                    branchScope = tpl.branchScope,
                    dataVisibility = tpl.dataVisibility
                )
            )
        }
        dao.upsertEmployee(
            EmployeeEntity(
                id = newId("emp"),
                businessId = bizId,
                branchId = branchId,
                fullName = ownerName,
                phone = ownerPhone,
                email = ownerEmail,
                roleKey = "OWNER",
                roleName = "Egasi",
                status = "ACTIVE",
                assignedBranchIdsCsv = branchId
            )
        )
        logAudit(bizId, ownerId, ownerName, "BUSINESS_CREATE", "BUSINESS", bizId, "$name ($operatingMode)")
        enqueueSync("BUSINESS", bizId, "UPDATE", "BUSINESS", bizId, SyncPayloadBuilder.business(bizEntity))
        enqueueSync("BRANCH", branchId, "CREATE", "BUSINESS", bizId, SyncPayloadBuilder.branch(branchEntity))
        enqueueSync("WALLET", cashWallet.id, "CREATE", "BUSINESS", bizId, SyncPayloadBuilder.wallet(cashWallet))
        enqueueSync("WALLET", cardWallet.id, "CREATE", "BUSINESS", bizId, SyncPayloadBuilder.wallet(cardWallet))
        return bizId to branchId
    }

    // ==================== WALLETS, BUDGETS, SAVINGS, RECURRING, CATEGORIES ====================
    suspend fun addOrUpdateWallet(
        existing: WalletEntity?,
        scope: String,
        ownerId: String,
        businessId: String?,
        branchId: String?,
        name: String,
        type: String,
        currency: String,
        openingBalance: Long,
        description: String = ""
    ): RepoResult<Unit> {
        if (name.isBlank()) return RepoResult.Err("Hamyon nomini kiriting")
        val id = existing?.id ?: newId("wal")
        val wallet = WalletEntity(
            id = id,
            scope = scope,
            ownerId = ownerId,
            businessId = businessId,
            branchId = branchId,
            name = name.trim(),
            type = type,
            currency = currency,
            openingBalance = openingBalance,
            description = description.trim(),
            isActive = true,
            isArchived = false
        )
        db.withTransaction {
            dao.upsertWallet(wallet)
            enqueueSync(
                entityType = if (scope == "PERSONAL") "PERSONAL_WALLET" else "WALLET",
                entityId = id,
                operation = if (existing == null) "CREATE" else "UPDATE",
                scope = scope,
                businessId = businessId,
                payloadJson = SyncPayloadBuilder.wallet(wallet)
            )
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun archiveWallet(walletId: String, actorId: String, actorName: String) {
        db.withTransaction {
            val w = dao.getWalletById(walletId)
            dao.archiveWallet(walletId)
            logAudit(w?.businessId, actorId, actorName, "WALLET_ARCHIVE", "WALLET", walletId, "Hamyon arxivlandi")
            if (w != null) {
                enqueueSync(
                    entityType = if (w.scope == "PERSONAL") "PERSONAL_WALLET" else "WALLET",
                    entityId = walletId,
                    operation = "DELETE",
                    scope = w.scope,
                    businessId = w.businessId,
                    payloadJson = SyncPayloadBuilder.wallet(w.copy(isArchived = true, isActive = false))
                )
            }
        }
    }

    suspend fun saveBudget(ownerId: String, name: String, categoryName: String?, limitAmount: Long, periodMonth: String): RepoResult<Unit> {
        if (name.isBlank()) return RepoResult.Err("Byudjet nomini kiriting")
        if (limitAmount <= 0L) return RepoResult.Err("Limit 0 dan katta bo‘lsin")
        val budget = BudgetEntity(newId("bdg"), ownerId, name.trim(), categoryName?.ifBlank { null }, limitAmount, periodMonth)
        db.withTransaction {
            dao.upsertBudget(budget)
            enqueueSync("BUDGET", budget.id, "CREATE", "PERSONAL", null, SyncPayloadBuilder.budget(budget), ownerUserId = ownerId)
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun deleteBudget(id: String) {
        db.withTransaction {
            val existing = dao.getBudgetById(id)
            dao.deactivateBudget(id)
            if (existing != null) {
                enqueueSync("BUDGET", id, "DELETE", "PERSONAL", null, SyncPayloadBuilder.budget(existing.copy(isActive = false)), entityVersion = 2L, ownerUserId = existing.ownerId)
            }
        }
    }

    suspend fun createSavingsGoal(ownerId: String, name: String, targetAmount: Long, targetDate: Long?, notes: String): RepoResult<Unit> {
        if (name.isBlank()) return RepoResult.Err("Maqsad nomini kiriting")
        if (targetAmount <= 0L) return RepoResult.Err("Maqsad summasi 0 dan katta bo‘lsin")
        val goal = SavingsGoalEntity(newId("svg"), ownerId, name.trim(), targetAmount, targetDate, "UZS", "ACTIVE", notes.trim())
        db.withTransaction {
            dao.upsertSavingsGoal(goal)
            enqueueSync("SAVINGS_GOAL", goal.id, "CREATE", "PERSONAL", null, SyncPayloadBuilder.savingsGoal(goal), ownerUserId = ownerId)
        }
        return RepoResult.Ok(Unit)
    }

    /**
     * Consistent savings accounting: depositing moves money out of wallet into goal via linked ledger entry
     * (with refType = SAVINGS) so every contribution syncs atomically with its wallet transaction.
     */
    suspend fun contributeToSavings(
        ownerId: String,
        ownerName: String,
        goal: SavingsGoalEntity,
        walletId: String,
        amount: Long,
        isDeposit: Boolean,
        note: String
    ): RepoResult<Unit> {
        if (amount <= 0L) return RepoResult.Err("Summa 0 dan katta bo‘lsin")
        val idem = SecurityUtils.generateIdempotencyKey()
        val contribution = SavingsContributionEntity(
            newId("svc"),
            idem,
            ownerId,
            goal.id,
            walletId,
            if (isDeposit) "DEPOSIT" else "WITHDRAW",
            amount,
            note.trim()
        )
        val tx = TransactionEntity(
            id = newId("tx"),
            idempotencyKey = "${idem}_tx",
            scope = "PERSONAL",
            walletId = walletId,
            category = if (isDeposit) "Jamg‘arma: ${goal.name}" else "Jamg‘armadan yechish: ${goal.name}",
            type = if (isDeposit) "EXPENSE" else "INCOME",
            amount = amount,
            description = note.ifBlank { if (isDeposit) "Maqsadga o‘tkazma" else "Maqsaddan qaytarish" },
            refType = "SAVINGS",
            refId = goal.id,
            createdBy = ownerId
        )
        db.withTransaction {
            dao.insertSavingsContribution(contribution)
            dao.insertTransaction(tx)
            enqueueSync("SAVINGS_CONTRIBUTION", contribution.id, "CREATE", "PERSONAL", null, SyncPayloadBuilder.savingsContribution(contribution), ownerUserId = ownerId)
            enqueueSync("TRANSACTION", tx.id, "CREATE", "PERSONAL", null, SyncPayloadBuilder.transaction(tx), ownerUserId = ownerId)
            logAudit(null, ownerId, ownerName, if (isDeposit) "SAVINGS_DEPOSIT" else "SAVINGS_WITHDRAW", "SAVINGS", goal.id, "${goal.name}: $amount UZS")
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun saveRecurringRule(
        ownerId: String,
        walletId: String,
        type: String,
        category: String,
        amount: Long,
        description: String,
        frequency: String,
        startAt: Long,
        intervalDays: Int = 30
    ): RepoResult<Unit> {
        if (amount <= 0L) return RepoResult.Err("Summa 0 dan katta bo‘lsin")
        val rule = RecurringTransactionEntity(
            id = newId("rec"),
            ownerId = ownerId,
            scope = "PERSONAL",
            businessId = null,
            walletId = walletId,
            type = type,
            category = category,
            amount = amount,
            description = description.trim(),
            frequency = frequency,
            intervalDays = intervalDays.coerceAtLeast(1),
            nextRunAt = startAt
        )
        db.withTransaction {
            dao.upsertRecurring(rule)
            enqueueSync("RECURRING_TRANSACTION", rule.id, "CREATE", "PERSONAL", null, SyncPayloadBuilder.recurringTransaction(rule), ownerUserId = ownerId)
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun toggleRecurringPaused(id: String, paused: Boolean) {
        db.withTransaction {
            val existing = dao.getRecurringById(id)
            dao.setRecurringPaused(id, paused)
            if (existing != null) {
                val updated = existing.copy(isPaused = paused)
                enqueueSync("RECURRING_TRANSACTION", id, "UPDATE", updated.scope, updated.businessId, SyncPayloadBuilder.recurringTransaction(updated), entityVersion = 2L, ownerUserId = existing.ownerId)
            }
        }
    }

    suspend fun deleteRecurring(id: String) {
        db.withTransaction {
            val existing = dao.getRecurringById(id)
            dao.deactivateRecurring(id)
            if (existing != null) {
                enqueueSync("RECURRING_TRANSACTION", id, "DELETE", existing.scope, existing.businessId, SyncPayloadBuilder.recurringTransaction(existing.copy(isActive = false)), entityVersion = 2L, ownerUserId = existing.ownerId)
            }
        }
    }

    /** Processes due recurring rules idempotently (safe offline & across retries; skips paused rules). */
    suspend fun processDueRecurringTransactions(rules: List<RecurringTransactionEntity>, nowMillis: Long = System.currentTimeMillis()): Int {
        var executed = 0
        for (rule in rules) {
            if (!rule.isActive || rule.isPaused || rule.nextRunAt > nowMillis) continue
            val periodKey = FinancialRules.recurringPeriodKey(rule.frequency, rule.nextRunAt, rule.intervalDays)
            if (rule.lastRunPeriodKey == periodKey) continue
            val idemKey = FinancialRules.recurringIdempotencyKey(rule.id, periodKey)
            db.withTransaction {
                val tx = TransactionEntity(
                    id = newId("tx"),
                    idempotencyKey = idemKey,
                    scope = rule.scope,
                    businessId = rule.businessId,
                    walletId = rule.walletId,
                    category = rule.category,
                    type = rule.type,
                    amount = rule.amount,
                    description = "[Takroriy] ${rule.description}".trim(),
                    refType = "RECURRING",
                    refId = rule.id,
                    createdBy = rule.ownerId,
                    occurredAt = rule.nextRunAt
                )
                val inserted = dao.insertTransaction(tx)
                if (inserted != -1L) {
                    executed++
                    enqueueSync("TRANSACTION", tx.id, "CREATE", tx.scope, tx.businessId, SyncPayloadBuilder.transaction(tx), ownerUserId = rule.ownerId)
                }
                val updatedRule = rule.copy(
                    lastRunPeriodKey = periodKey,
                    nextRunAt = FinancialRules.advanceNextRun(rule.frequency, rule.nextRunAt, rule.intervalDays)
                )
                dao.upsertRecurring(updatedRule)
                enqueueSync("RECURRING_TRANSACTION", updatedRule.id, "UPDATE", updatedRule.scope, updatedRule.businessId, SyncPayloadBuilder.recurringTransaction(updatedRule), entityVersion = 2L, ownerUserId = rule.ownerId)
            }
        }
        return executed
    }

    suspend fun addCustomCategory(ownerId: String, scope: String, businessId: String?, type: String, name: String): RepoResult<Unit> {
        if (name.isBlank()) return RepoResult.Err("Kategoriya nomini kiriting")
        val cat = CustomCategoryEntity(newId("cat"), ownerId, scope, businessId, type, name.trim())
        db.withTransaction {
            dao.upsertCustomCategory(cat)
            enqueueSync("CUSTOM_CATEGORY", cat.id, "CREATE", scope, businessId, SyncPayloadBuilder.customCategory(cat), ownerUserId = ownerId)
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun saveService(businessId: String, name: String, category: String, price: Long, durationMin: Int, desc: String): RepoResult<Unit> {
        if (name.isBlank()) return RepoResult.Err("Xizmat nomini kiriting")
        if (price < 0L) return RepoResult.Err("Xizmat narxi manfiy bo‘lmasin")
        val item = ServiceItemEntity(newId("srv"), businessId, name.trim(), category.ifBlank { "Xizmatlar" }, price, durationMin, desc.trim())
        db.withTransaction {
            dao.upsertService(item)
            enqueueSync("SERVICE_ITEM", item.id, "CREATE", "BUSINESS", businessId, SyncPayloadBuilder.serviceItem(item))
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun createServiceOrder(
        businessId: String,
        branchId: String,
        service: ServiceItemEntity?,
        serviceName: String,
        customerName: String,
        amount: Long,
        note: String,
        actorId: String,
        actorName: String
    ): RepoResult<ServiceOrderEntity> {
        val cleanName = serviceName.ifBlank { service?.name.orEmpty() }.trim()
        if (cleanName.isBlank()) return RepoResult.Err("Xizmat nomini kiriting")
        if (amount <= 0L) return RepoResult.Err("Buyurtma summasi 0 dan katta bo‘lsin")
        val order = ServiceOrderEntity(
            id = newId("ord"),
            idempotencyKey = SecurityUtils.generateIdempotencyKey(),
            businessId = businessId,
            branchId = branchId,
            serviceId = service?.id,
            serviceName = cleanName,
            customerName = customerName.trim(),
            amount = amount,
            paidAmount = 0L,
            status = "OPEN",
            note = note.trim(),
            createdBy = actorId
        )
        db.withTransaction {
            dao.insertServiceOrder(order)
            logAudit(businessId, actorId, actorName, "SERVICE_ORDER_CREATE", "SERVICE_ORDER", order.id, "$cleanName: $amount UZS")
            enqueueSync("SERVICE_ORDER", order.id, "CREATE", "BUSINESS", businessId, SyncPayloadBuilder.serviceOrder(order))
        }
        return RepoResult.Ok(order)
    }

    suspend fun completeServiceOrder(
        orderId: String,
        walletId: String,
        actorId: String,
        actorName: String
    ): RepoResult<Unit> {
        return db.withTransaction {
            val order = dao.getServiceOrderById(orderId) ?: return@withTransaction RepoResult.Err("Buyurtma topilmadi")
            if (order.status == "COMPLETED") return@withTransaction RepoResult.Err("Buyurtma allaqachon yakunlangan")
            dao.updateServiceOrderStatus(orderId, "COMPLETED", order.amount)
            val completedOrder = order.copy(status = "COMPLETED", paidAmount = order.amount)
            val payTx = TransactionEntity(
                id = newId("tx"),
                idempotencyKey = "${order.idempotencyKey}_pay",
                scope = "BUSINESS",
                businessId = order.businessId,
                branchId = order.branchId,
                walletId = walletId,
                category = "Xizmat tushumi",
                type = "INCOME",
                amount = order.amount,
                description = "Xizmat buyurtmasi: ${order.serviceName}",
                partyName = order.customerName.ifBlank { null },
                refType = "SERVICE",
                refId = orderId,
                createdBy = actorId
            )
            dao.insertTransaction(payTx)
            logAudit(order.businessId, actorId, actorName, "SERVICE_ORDER_COMPLETE", "SERVICE_ORDER", orderId, "${order.serviceName}: ${order.amount} UZS")
            enqueueSync("SERVICE_ORDER", orderId, "UPDATE", "BUSINESS", order.businessId, SyncPayloadBuilder.serviceOrder(completedOrder), entityVersion = 2L)
            enqueueSync("TRANSACTION", payTx.id, "CREATE", "BUSINESS", order.businessId, SyncPayloadBuilder.transaction(payTx))
            RepoResult.Ok(Unit)
        }
    }

    // ==================== TRANSACTIONS ====================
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
            enqueueSync(
                entityType = if (scope == "PERSONAL") "PERSONAL_TRANSACTION" else "TRANSACTION",
                entityId = tx.id,
                operation = "CREATE",
                scope = scope,
                businessId = businessId,
                payloadJson = SyncPayloadBuilder.transaction(tx)
            )
        }
        if (scope == "PERSONAL" && type == "EXPENSE") {
            checkAndNotifyBudgetExceeded(actorId, tx.category, occurredAt)
        }
        return RepoResult.Ok(tx)
    }

    private suspend fun checkAndNotifyBudgetExceeded(ownerId: String, category: String, occurredAt: Long) {
        val monthKey = FinancialRules.monthKeyOf(occurredAt)
        val bounds = FinancialRules.boundsFor(com.example.core.common.PeriodFilter.THIS_MONTH, occurredAt)
        val targets = (dao.observeBudgets(ownerId).firstOrNull() ?: emptyList())
            .filter {
                it.isActive && it.periodMonth == monthKey &&
                    (it.categoryName == null || it.categoryName.equals(category, ignoreCase = true))
            }
        if (targets.isEmpty()) return
        val txs = (dao.observeTransactionsByScope("PERSONAL").firstOrNull() ?: emptyList())
            .filter { it.type == "EXPENSE" && it.refType != "SAVINGS" && it.occurredAt in bounds.startMillis..bounds.endMillis && it.createdBy == ownerId }
        for (b in targets) {
            val spent = txs.filter { b.categoryName == null || it.category.equals(b.categoryName, ignoreCase = true) }.sumOf { it.amount }
            val prog = FinancialRules.computeBudgetProgress(b.limitAmount, spent)
            if (prog.isExceeded) {
                val title = "Byudjet oshib ketdi: ${b.name}"
                dao.clearDuplicateNotification(title)
                dao.upsertNotification(
                    NotificationEntity(newId("ntf"), null, "BUDGET_EXCEEDED", title, "Limit: ${b.limitAmount} UZS, sarflangan: ${prog.spent} UZS.")
                )
            }
        }
    }

    suspend fun voidTransaction(txId: String, actorId: String, actorName: String) {
        db.withTransaction {
            val tx = dao.getTransactionById(txId) ?: return@withTransaction
            dao.voidTransaction(txId)
            logAudit(tx.businessId, actorId, actorName, "TX_VOID", "TRANSACTION", txId, "Amal bekor qilindi (${tx.category})")
            enqueueSync(
                entityType = if (tx.scope == "PERSONAL") "PERSONAL_TRANSACTION" else "TRANSACTION",
                entityId = txId,
                operation = "VOID",
                scope = tx.scope,
                businessId = tx.businessId,
                payloadJson = SyncPayloadBuilder.transaction(tx.copy(status = "VOIDED")),
                entityVersion = 2L
            )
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
                val batch = StockBatchEntity(batchId, product.businessId, branchId, product.id, "B-${System.currentTimeMillis() % 100000}", initialStock, initialStock, product.purchasePrice)
                val mov = StockMovementEntity(newId("mov"), SecurityUtils.generateIdempotencyKey(), product.businessId, branchId, product.id, product.name, batchId, "IN", initialStock, product.purchasePrice, note = "Boshlang‘ich qoldiq", createdBy = actorId)
                dao.upsertBatch(batch)
                dao.insertStockMovement(mov)
                enqueueSync("PRODUCT", product.id, "CREATE", "BUSINESS", product.businessId, SyncPayloadBuilder.product(product))
                enqueueSync("STOCK_BATCH", batch.id, "CREATE", "BUSINESS", product.businessId, SyncPayloadBuilder.stockBatch(batch))
                enqueueSync("STOCK_MOVEMENT", mov.id, "CREATE", "BUSINESS", product.businessId, SyncPayloadBuilder.stockMovement(mov))
            } else {
                enqueueSync("PRODUCT", product.id, "CREATE", "BUSINESS", product.businessId, SyncPayloadBuilder.product(product))
            }
            logAudit(product.businessId, actorId, actorName, "PRODUCT_SAVE", "PRODUCT", product.id, product.name)
        }
        return RepoResult.Ok(product)
    }

    suspend fun archiveProduct(productId: String, bizId: String, actorId: String, actorName: String) {
        db.withTransaction {
            val existing = dao.getProductById(productId)
            dao.archiveProduct(productId)
            logAudit(bizId, actorId, actorName, "PRODUCT_ARCHIVE", "PRODUCT", productId, "Mahsulot arxivlandi")
            if (existing != null) {
                enqueueSync("PRODUCT", productId, "DELETE", "BUSINESS", bizId, SyncPayloadBuilder.product(existing.copy(active = false)), entityVersion = 2L)
            }
        }
    }

    suspend fun stockIn(businessId: String, branchId: String, product: ProductEntity, quantity: Long, unitCost: Long, expiryDate: Long?, supplierName: String, note: String, actorId: String, actorName: String): RepoResult<Unit> {
        if (quantity <= 0L) return RepoResult.Err("Miqdor 0 dan katta bo‘lsin")
        db.withTransaction {
            val batchId = newId("bat")
            val batch = StockBatchEntity(batchId, businessId, branchId, product.id, "IN-${System.currentTimeMillis() % 100000}", quantity, quantity, unitCost, expiryDate = expiryDate, supplierName = supplierName)
            val mov = StockMovementEntity(newId("mov"), SecurityUtils.generateIdempotencyKey(), businessId, branchId, product.id, product.name, batchId, "IN", quantity, unitCost, note = note.ifBlank { "Kirim" }, createdBy = actorId)
            dao.upsertBatch(batch)
            dao.insertStockMovement(mov)
            logAudit(businessId, actorId, actorName, "STOCK_IN", "PRODUCT", product.id, "${product.name}: +$quantity")
            enqueueSync("STOCK_BATCH", batchId, "CREATE", "BUSINESS", businessId, SyncPayloadBuilder.stockBatch(batch))
            enqueueSync("STOCK_MOVEMENT", mov.id, "CREATE", "BUSINESS", businessId, SyncPayloadBuilder.stockMovement(mov))
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun stockOutFefo(businessId: String, branchId: String, product: ProductEntity, quantity: Long, note: String, actorId: String, actorName: String): RepoResult<Unit> {
        if (quantity <= 0L) return RepoResult.Err("Miqdor 0 dan katta bo‘lsin")
        return db.withTransaction {
            val batches = dao.getAvailableBatchesFefo(product.id, branchId)
            val plan = FinancialRules.planFefoDeduction(batches.map { FinancialRules.BatchAllocation(it.id, it.qtyRemaining) }, quantity)
                ?: return@withTransaction RepoResult.Err("Omborda yetarli qoldiq yo‘q")
            val byId = batches.associateBy { it.id }
            plan.forEach { (batchId, take) ->
                val b = byId[batchId]!!
                dao.updateBatch(b.copy(qtyRemaining = b.qtyRemaining - take))
            }
            val totalAfter = batches.sumOf { it.qtyRemaining } - quantity
            dao.insertStockMovement(StockMovementEntity(newId("mov"), SecurityUtils.generateIdempotencyKey(), businessId, branchId, product.id, product.name, type = "OUT", quantity = quantity, unitCost = product.purchasePrice, note = note.ifBlank { "Chiqim (FEFO)" }, createdBy = actorId))
            if (totalAfter <= product.minStock) createLowStockAlert(businessId, product.name, totalAfter)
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
        val subtotal = cart.fold(0L) { acc, line -> FinancialRules.safeAdd(acc, line.lineTotal) }
        val total = (subtotal - orderDiscount + taxAmount).coerceAtLeast(0L)
        val paid = paidAmountInput.coerceIn(0L, total)
        val remainingDebt = (total - paid).coerceAtLeast(0L)
        if (remainingDebt > 0L && customerName.isNullOrBlank()) {
            return RepoResult.Err("Nasiya savdo uchun mijozni tanlang yoki ismini kiriting")
        }
        val saleId = newId("sale")
        val receiptNo = "PD-${(System.currentTimeMillis() / 1000) % 1000000}"

        return db.withTransaction {
            // Validate FEFO stock availability strictly BEFORE creating the sale (prevents oversell).
            val plans = mutableListOf<Triple<CartLine, List<StockBatchEntity>, List<Pair<String, Long>>>>()
            for (line in cart) {
                val batches = dao.getAvailableBatchesFefo(line.product.id, branchId)
                val plan = FinancialRules.planFefoDeduction(
                    batches.map { FinancialRules.BatchAllocation(it.id, it.qtyRemaining) },
                    line.quantity
                ) ?: return@withTransaction RepoResult.Err(
                    "\"${line.product.name}\" uchun omborda yetarli qoldiq yo‘q (mavjud: ${batches.sumOf { it.qtyRemaining }})"
                )
                plans.add(Triple(line, batches, plan))
            }

            val sale = SaleEntity(saleId, idempotencyKey, receiptNo, businessId, branchId, customerId, customerName, cashierId, cashierName, subtotal, orderDiscount, taxAmount, total, paid, remainingDebt, paymentMethod, "COMPLETED", notes)
            if (dao.insertSale(sale) == -1L) return@withTransaction RepoResult.Err("Takroriy chek aniqlandi")

            val saleItems = cart.map {
                SaleItemEntity(newId("si"), saleId, it.product.id, it.product.name, it.product.sku, it.quantity, it.effectiveUnitPrice, it.product.purchasePrice, it.discountAmount, it.lineTotal)
            }
            dao.insertSaleItems(saleItems)
            enqueueSync("SALE", saleId, "CREATE", "BUSINESS", businessId, SyncPayloadBuilder.sale(sale))
            saleItems.forEach { si ->
                enqueueSync("SALE_ITEM", si.id, "CREATE", "BUSINESS", businessId, SyncPayloadBuilder.saleItem(si))
            }
            for ((line, batches, plan) in plans) {
                val byId = batches.associateBy { it.id }
                val totalAvail = batches.sumOf { it.qtyRemaining }
                for ((batchId, take) in plan) {
                    val b = byId[batchId]!!
                    val updatedBatch = b.copy(qtyRemaining = b.qtyRemaining - take)
                    dao.updateBatch(updatedBatch)
                    enqueueSync("STOCK_BATCH", updatedBatch.id, "UPDATE", "BUSINESS", businessId, SyncPayloadBuilder.stockBatch(updatedBatch), entityVersion = 2L)
                }
                val mov = StockMovementEntity(newId("mov"), "${idempotencyKey}_${line.product.id}", businessId, branchId, line.product.id, line.product.name, type = "SALE", quantity = line.quantity, unitCost = line.product.purchasePrice, refType = "SALE", refId = saleId, note = "Savdo $receiptNo", createdBy = cashierId)
                dao.insertStockMovement(mov)
                val afterQty = (totalAvail - line.quantity).coerceAtLeast(0L)
                if (afterQty <= line.product.minStock) createLowStockAlert(businessId, line.product.name, afterQty)
            }
            if (paid > 0L) {
                val payTx = TransactionEntity(newId("tx"), "${idempotencyKey}_pay", "BUSINESS", businessId, branchId, walletId, null, "Savdo tushumi", "INCOME", paid, "UZS", "Chek $receiptNo ($paymentMethod)", customerName, "SALE", saleId, cashierId)
                dao.insertTransaction(payTx)
                enqueueSync("TRANSACTION", payTx.id, "CREATE", "BUSINESS", businessId, SyncPayloadBuilder.transaction(payTx))
            }
            if (remainingDebt > 0L) {
                val debt = DebtEntity(newId("dbt"), businessId, branchId, "CUSTOMER", customerId, customerName ?: "Mijoz", "RECEIVABLE", remainingDebt, description = "Nasiya savdo $receiptNo", refType = "SALE", refId = saleId, dueDate = System.currentTimeMillis() + 14L * 86_400_000L)
                dao.upsertDebt(debt)
                enqueueSync("DEBT", debt.id, "CREATE", "BUSINESS", businessId, SyncPayloadBuilder.debt(debt))
            }
            logAudit(businessId, cashierId, cashierName, "SALE_COMPLETE", "SALE", saleId, "Chek $receiptNo: $total UZS")
            RepoResult.Ok(sale)
        }
    }

    suspend fun refundSale(saleId: String, walletId: String, actorId: String, actorName: String): RepoResult<Unit> {
        return db.withTransaction {
            val sale = dao.getSaleById(saleId) ?: return@withTransaction RepoResult.Err("Savdo topilmadi")
            if (sale.status == "REFUNDED") return@withTransaction RepoResult.Err("Bu chek allaqachon qaytarilgan")
            val items = dao.getSaleItems(saleId)
            dao.markSaleRefunded(saleId)
            for (item in items) {
                val retBatch = StockBatchEntity(newId("bat"), sale.businessId, sale.branchId, item.productId, "RET-${sale.receiptNo}", item.quantity, item.quantity, item.purchaseCost)
                dao.upsertBatch(retBatch)
                dao.insertStockMovement(StockMovementEntity(newId("mov"), SecurityUtils.generateIdempotencyKey(), sale.businessId, sale.branchId, item.productId, item.productName, type = "RETURN", quantity = item.quantity, unitCost = item.purchaseCost, refType = "SALE_REFUND", refId = saleId, note = "Qaytarish ${sale.receiptNo}", createdBy = actorId))
                enqueueSync("STOCK_BATCH", retBatch.id, "CREATE", "BUSINESS", sale.businessId, SyncPayloadBuilder.stockBatch(retBatch))
            }
            if (sale.paidAmount > 0L) {
                val refundTx = TransactionEntity(newId("tx"), SecurityUtils.generateIdempotencyKey(), "BUSINESS", sale.businessId, sale.branchId, walletId, null, "Savdo qaytarish", "REFUND", sale.paidAmount, description = "Qaytarilgan chek ${sale.receiptNo}", partyName = sale.customerName, refType = "SALE_REFUND", refId = saleId, createdBy = actorId)
                dao.insertTransaction(refundTx)
                enqueueSync("TRANSACTION", refundTx.id, "CREATE", "BUSINESS", sale.businessId, SyncPayloadBuilder.transaction(refundTx))
            }
            // Cancel linked receivable debt so customer no longer owes money on a refunded sale.
            val linkedDebts = dao.getDebtsByRef("SALE", saleId)
            for (d in linkedDebts) {
                if (d.status != "PAID" && d.status != "CANCELLED") {
                    val cancelled = d.copy(status = "CANCELLED", description = "${d.description} [Qaytarildi: ${sale.receiptNo}]".trim())
                    dao.upsertDebt(cancelled)
                    enqueueSync("DEBT", cancelled.id, "VOID", "BUSINESS", sale.businessId, SyncPayloadBuilder.debt(cancelled), entityVersion = 2L)
                }
            }
            logAudit(sale.businessId, actorId, actorName, "SALE_REFUND", "SALE", saleId, "Chek ${sale.receiptNo} qaytarildi (qarz bekor qilindi: ${linkedDebts.size})")
            enqueueSync("SALE", saleId, "VOID", "BUSINESS", sale.businessId, SyncPayloadBuilder.sale(sale.copy(status = "REFUNDED")), entityVersion = 2L)
            RepoResult.Ok(Unit)
        }
    }

    // ==================== PURCHASES, CONTACTS, DEBTS ====================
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
        actorName: String,
        idempotencyKey: String = SecurityUtils.generateIdempotencyKey()
    ): RepoResult<PurchaseEntity> {
        if (lines.isEmpty()) return RepoResult.Err("Kamida bitta mahsulot qo‘shing")
        val subtotal = lines.fold(0L) { acc, line -> FinancialRules.safeAdd(acc, line.lineTotal) }
        val total = (subtotal - discount).coerceAtLeast(0L)
        val paid = paidAmount.coerceIn(0L, total)
        val payable = (total - paid).coerceAtLeast(0L)
        val status = when { paid >= total -> "PAID"; paid > 0L -> "PARTIAL"; else -> "UNPAID" }
        val purchaseId = newId("pur")
        val purchase = PurchaseEntity(purchaseId, idempotencyKey, businessId, branchId, supplierId, supplierName.ifBlank { "Ta’minotchi" }, subtotal, discount, total, paid, payable, status, notes)

        return db.withTransaction {
            if (dao.insertPurchase(purchase) == -1L) {
                return@withTransaction RepoResult.Err("Takroriy xarid hujjati aniqlandi")
            }
            val pItems = lines.map { PurchaseItemEntity(newId("pi"), purchaseId, it.product.id, it.product.name, it.quantity, it.unitCost, it.expiryDate, it.lineTotal) }
            dao.insertPurchaseItems(pItems)
            enqueueSync("PURCHASE", purchaseId, "CREATE", "BUSINESS", businessId, SyncPayloadBuilder.purchase(purchase))
            pItems.forEach { pi ->
                enqueueSync("PURCHASE_ITEM", pi.id, "CREATE", "BUSINESS", businessId, SyncPayloadBuilder.purchaseItem(pi))
            }
            lines.forEach { line ->
                val batchId = newId("bat")
                val batch = StockBatchEntity(batchId, businessId, branchId, line.product.id, "P-${purchaseId.takeLast(5)}", line.quantity, line.quantity, line.unitCost, expiryDate = line.expiryDate, supplierName = supplierName)
                dao.upsertBatch(batch)
                dao.insertStockMovement(StockMovementEntity(newId("mov"), "${idempotencyKey}_${line.product.id}", businessId, branchId, line.product.id, line.product.name, batchId, "PURCHASE", line.quantity, line.unitCost, refType = "PURCHASE", refId = purchaseId, note = "Xarid: $supplierName", createdBy = actorId))
                enqueueSync("STOCK_BATCH", batchId, "CREATE", "BUSINESS", businessId, SyncPayloadBuilder.stockBatch(batch))
            }
            if (paid > 0L) {
                val pTx = TransactionEntity(newId("tx"), "${idempotencyKey}_pay", "BUSINESS", businessId, branchId, walletId, null, "Mahsulot xaridi", "EXPENSE", paid, description = "Xarid: $supplierName", partyName = supplierName, refType = "PURCHASE", refId = purchaseId, createdBy = actorId)
                dao.insertTransaction(pTx)
                enqueueSync("TRANSACTION", pTx.id, "CREATE", "BUSINESS", businessId, SyncPayloadBuilder.transaction(pTx))
            }
            if (payable > 0L) {
                val debt = DebtEntity(newId("dbt"), businessId, branchId, "SUPPLIER", supplierId, supplierName.ifBlank { "Ta’minotchi" }, "PAYABLE", payable, description = "Xarid qarzdorligi", refType = "PURCHASE", refId = purchaseId, dueDate = System.currentTimeMillis() + 30L * 86_400_000L)
                dao.upsertDebt(debt)
                enqueueSync("DEBT", debt.id, "CREATE", "BUSINESS", businessId, SyncPayloadBuilder.debt(debt))
            }
            logAudit(businessId, actorId, actorName, "PURCHASE_CREATE", "PURCHASE", purchaseId, "$supplierName: $total UZS")
            RepoResult.Ok(purchase)
        }
    }

    suspend fun saveContact(contact: ContactEntity, actorId: String, actorName: String): RepoResult<Unit> {
        if (contact.name.isBlank()) return RepoResult.Err("Ismni kiriting")
        db.withTransaction {
            dao.upsertContact(contact)
            logAudit(contact.businessId, actorId, actorName, "CONTACT_SAVE", contact.type, contact.id, contact.name)
            enqueueSync("CONTACT", contact.id, "CREATE", "BUSINESS", contact.businessId, SyncPayloadBuilder.contact(contact))
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun createDebt(debt: DebtEntity, actorId: String, actorName: String): RepoResult<Unit> {
        if (debt.partyName.isBlank()) return RepoResult.Err("Shaxs yoki kompaniya nomini kiriting")
        if (debt.originalAmount <= 0L) return RepoResult.Err("Summa 0 dan katta bo‘lsin")
        db.withTransaction {
            dao.upsertDebt(debt)
            logAudit(debt.businessId, actorId, actorName, "DEBT_CREATE", "DEBT", debt.id, "${debt.partyName}: ${debt.originalAmount}")
            enqueueSync("DEBT", debt.id, "CREATE", "BUSINESS", debt.businessId, SyncPayloadBuilder.debt(debt))
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun recordRepayment(debtId: String, amount: Long, walletId: String?, paymentMethod: String, note: String, actorId: String, actorName: String): RepoResult<Unit> {
        if (amount <= 0L) return RepoResult.Err("To‘lov summasi 0 dan katta bo‘lsin")
        return db.withTransaction {
            val debt = dao.getDebtById(debtId) ?: return@withTransaction RepoResult.Err("Qarz topilmadi")
            val paidSoFar = dao.getRepaymentsForDebt(debtId).sumOf { it.amount }
            val remaining = FinancialRules.computeDebtRemaining(debt.originalAmount, paidSoFar)
            if (amount > remaining) return@withTransaction RepoResult.Err("Summa qoldiqdan katta bo‘lmasligi kerak (qoldiq: $remaining)")
            val repId = newId("rep")
            val repayment = DebtRepaymentEntity(repId, SecurityUtils.generateIdempotencyKey(), debtId, amount, walletId, paymentMethod, note.trim(), createdBy = actorId)
            dao.insertRepayment(repayment)
            val newStatus = if (paidSoFar + amount >= debt.originalAmount) "PAID" else "PARTIAL"
            val updatedDebt = debt.copy(status = newStatus)
            dao.upsertDebt(updatedDebt)
            if (walletId != null) {
                val tx = TransactionEntity(newId("tx"), SecurityUtils.generateIdempotencyKey(), "BUSINESS", debt.businessId, debt.branchId, walletId, null, if (debt.debtType == "RECEIVABLE") "Qarz qaytarish" else "Qarz to‘lash", if (debt.debtType == "RECEIVABLE") "INCOME" else "EXPENSE", amount, description = "${debt.partyName} — $note".trim(), partyName = debt.partyName, refType = "DEBT_REPAYMENT", refId = repId, createdBy = actorId)
                dao.insertTransaction(tx)
                enqueueSync("TRANSACTION", tx.id, "CREATE", "BUSINESS", debt.businessId, SyncPayloadBuilder.transaction(tx))
            }
            logAudit(debt.businessId, actorId, actorName, "DEBT_REPAY", "DEBT", debtId, "${debt.partyName}: $amount UZS")
            enqueueSync("DEBT", debtId, "UPDATE", "BUSINESS", debt.businessId, SyncPayloadBuilder.debt(updatedDebt), entityVersion = 2L)
            enqueueSync("DEBT_REPAYMENT", repId, "CREATE", "BUSINESS", debt.businessId, SyncPayloadBuilder.debtRepayment(repayment))
            RepoResult.Ok(Unit)
        }
    }

    // ==================== EMPLOYEES, ROLES & BRANCHES ====================
    suspend fun saveEmployee(emp: EmployeeEntity, actorId: String, actorName: String): RepoResult<Unit> {
        if (emp.fullName.isBlank()) return RepoResult.Err("Xodim ismini kiriting")
        db.withTransaction {
            dao.upsertEmployee(emp)
            logAudit(emp.businessId, actorId, actorName, "EMPLOYEE_SAVE", "EMPLOYEE", emp.id, "${emp.fullName} (${emp.roleName})")
            enqueueSync("EMPLOYEE", emp.id, "UPDATE", "BUSINESS", emp.businessId, SyncPayloadBuilder.employee(emp))
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun saveRole(role: RoleEntity, actorId: String, actorName: String): RepoResult<Unit> {
        if (role.name.isBlank()) return RepoResult.Err("Rol nomini kiriting")
        db.withTransaction {
            dao.upsertRole(role)
            logAudit(role.businessId, actorId, actorName, "ROLE_SAVE", "ROLE", role.id, "${role.name} (${role.branchScope})")
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun saveBranch(branch: BranchEntity, actorId: String, actorName: String): RepoResult<Unit> {
        if (branch.name.isBlank()) return RepoResult.Err("Filial nomini kiriting")
        db.withTransaction {
            dao.upsertBranch(branch)
            logAudit(branch.businessId, actorId, actorName, "BRANCH_SAVE", "BRANCH", branch.id, branch.name)
            enqueueSync("BRANCH", branch.id, "CREATE", "BUSINESS", branch.businessId, SyncPayloadBuilder.branch(branch))
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun saveBusiness(business: BusinessEntity, actorId: String, actorName: String): RepoResult<Unit> {
        if (business.name.isBlank()) return RepoResult.Err("Biznes nomini kiriting")
        db.withTransaction {
            dao.upsertBusiness(business)
            logAudit(business.id, actorId, actorName, "BUSINESS_UPDATE", "BUSINESS", business.id, "${business.name} (${business.operatingMode})")
            enqueueSync("BUSINESS", business.id, "UPDATE", "BUSINESS", business.id, SyncPayloadBuilder.business(business), entityVersion = 2L)
        }
        return RepoResult.Ok(Unit)
    }

    suspend fun markNotificationRead(id: String) = dao.markNotificationRead(id)
    suspend fun markAllNotificationsRead() = dao.markAllNotificationsRead()

    suspend fun resetStuckSyncOperations() {
        dao.resetStuckProcessing()
    }

    /**
     * HONEST PER-KEY PARTIAL-ACK SYNC:
     * - Sends real serialized JSON payloads, entity scope, businessId, and entityVersion.
     * - Uses OkHttp TokenRefreshAuthenticator for safe JWT rotation on 401.
     * - Marks items PROCESSING while in-flight and recovers safely on failure/crash.
     * - Never marks local operations as SYNCED unless the server explicitly returns their idempotencyKey in acceptedKeys.
     */
    suspend fun attemptServerSync(
        baseUrl: String,
        bearerToken: String? = null,
        activeBusinessId: String? = null,
        isServerAuthenticated: Boolean = false
    ): RepoResult<String> {
        var inFlightKeys: List<String> = emptyList()
        return try {
            val api = NetworkFactory.createApi(baseUrl, prefs)
            val health = api.health()
            if (!health.success) {
                dao.recordSyncAttemptFailure("Server tayyor emas")
                return RepoResult.Err("Server javob bermadi. Ma’lumotlar lokal navbatda xavfsiz saqlandi.")
            }
            if (!isServerAuthenticated || bearerToken.isNullOrBlank()) {
                dao.recordSyncAttemptFailure("Server autentifikatsiya talab qiladi (JWT ulanmagan)")
                return RepoResult.Err("Serverga ulandi, lekin sinxronizatsiya uchun server JWT kirishi talab qilinadi. Ma’lumotlar lokal navbatda saqlanmoqda.")
            }
            val currentPrefs = prefs.prefs.firstOrNull()
            val userId = currentPrefs?.userId
            if (userId.isNullOrBlank()) {
                dao.recordSyncAttemptFailure("Faol foydalanuvchi topilmadi")
                return RepoResult.Err("Sinxronizatsiya uchun avval hisobga kiring. Ma’lumotlar lokal navbatda saqlanmoqda.")
            }
            dao.resetStuckProcessing()
            val pending = dao.getPendingSyncItems(ownerUserId = userId, limit = 100)
            var pushedAccepted = 0
            var pushedConflicts = 0
            var pushedRejected = 0

            if (pending.isNotEmpty()) {
                inFlightKeys = pending.map { it.idempotencyKey }
                dao.markProcessingByKeys(inFlightKeys)

                val req = SyncBatchRequest(
                    businessId = activeBusinessId,
                    operations = pending.map { item ->
                        val effectiveScope = item.scope.ifBlank { if (item.businessId != null) "BUSINESS" else "PERSONAL" }
                        SyncOperationDto(
                            idempotencyKey = item.idempotencyKey,
                            scope = effectiveScope,
                            businessId = item.businessId ?: if (effectiveScope == "BUSINESS") activeBusinessId else null,
                            entityType = item.entityType,
                            entityId = item.entityId,
                            operation = item.operation,
                            clientVersion = item.entityVersion.coerceAtLeast(1L),
                            payloadJson = item.payloadJson.ifBlank { "{}" }
                        )
                    }
                )
                val resp = api.pushSyncBatch("Bearer $bearerToken", req)
                val body = resp.data
                if (!resp.success || body == null) {
                    val errMsg = resp.error?.message ?: "Server rad etdi"
                    dao.recordSyncFailureByKeys(inFlightKeys, errMsg)
                    return RepoResult.Err("Sinxronlash xatosi: $errMsg")
                }
                applySyncBatchResult(pending, body)
                pushedAccepted = body.acceptedKeys.size
                pushedConflicts = body.conflictKeys.size
                pushedRejected = body.rejectedKeys.size
                inFlightKeys = emptyList()
            }

            // Incremental pull & merge from GET /api/v1/sync/changes (zero echo back to upload queue)
            val pullSummary = pullServerChanges(api, bearerToken, userId, currentPrefs)

            prefs.setLastSyncAt(System.currentTimeMillis())
            val totalConflicts = pushedConflicts + pullSummary.conflictCount
            val totalRejected = pushedRejected + pullSummary.rejectedCount
            RepoResult.Ok(
                "Yuklandi: $pushedAccepted · Qabul qilindi: ${pullSummary.appliedCount} · Ziddiyat: $totalConflicts · Rad etildi: $totalRejected"
            )
        } catch (e: Exception) {
            if (inFlightKeys.isNotEmpty()) {
                dao.recordSyncFailureByKeys(inFlightKeys, e.localizedMessage ?: "Tarmoq xatosi")
            } else {
                dao.recordSyncAttemptFailure(e.localizedMessage ?: "Tarmoq xatosi")
            }
            RepoResult.Err("Server bilan aloqa yo‘q. Barcha yozuvlar telefonda xavfsiz saqlanmoqda.")
        }
    }

    /**
     * Pulls incremental server changes in pages of 100, applies each page atomically in Room,
     * and advances `lastSyncSeq` ONLY after the Room transaction commits.
     */
    suspend fun pullServerChanges(
        api: PulDaftarApi,
        bearerToken: String,
        userId: String,
        sessionPrefs: UserSessionPrefs? = null
    ): PullApplySummary {
        val current = sessionPrefs ?: prefs.prefs.firstOrNull()
        var cursor = if (current?.lastSyncUserId == userId) current.lastSyncSeq else 0L
        var totalApplied = 0
        var totalSkipped = 0
        var totalConflicts = 0
        var totalRejected = 0

        for (page in 0 until 20) {
            val resp = api.syncChanges("Bearer $bearerToken", sinceSeq = cursor, limit = 100)
            val changes = resp.data
            if (!resp.success || changes.isNullOrEmpty()) break

            val pageSummary = db.withTransaction {
                SyncPullApplier.applyChanges(dao, userId, changes)
            }
            totalApplied += pageSummary.appliedCount
            totalSkipped += pageSummary.skippedEchoCount
            totalConflicts += pageSummary.conflictCount
            totalRejected += pageSummary.rejectedCount

            if (pageSummary.maxSeqSeen > cursor) {
                cursor = pageSummary.maxSeqSeen
                // Cursor advances strictly AFTER the Room transaction has committed cleanly.
                prefs.setLastSyncCursor(userId, cursor)
            } else {
                break
            }
            if (changes.size < 100) break
        }

        return PullApplySummary(
            appliedCount = totalApplied,
            skippedEchoCount = totalSkipped,
            conflictCount = totalConflicts,
            rejectedCount = totalRejected,
            maxSeqSeen = cursor
        )
    }

    /** Applies explicit per-key ACK results from server — separated for deterministic unit testing. */
    suspend fun applySyncBatchResult(pending: List<SyncQueueEntity>, result: SyncBatchResponse) {
        val byKey = pending.associateBy { it.idempotencyKey }
        if (result.acceptedKeys.isNotEmpty()) {
            dao.markSyncedByKeys(result.acceptedKeys)
        }
        if (result.conflictKeys.isNotEmpty()) {
            dao.markConflictByKeys(result.conflictKeys, "Serverda yangiroq versiya mavjud")
            result.conflictKeys.forEach { key ->
                val item = byKey[key] ?: return@forEach
                dao.insertSyncConflict(
                    SyncConflictEntity(
                        id = newId("cnf"),
                        idempotencyKey = key,
                        entityType = item.entityType,
                        entityId = item.entityId,
                        message = result.errors[key] ?: "Lokal va server versiyalari orasida ziddiyat aniqlandi — xavfsiz ko‘rib chiqish kerak",
                        clientPayloadJson = item.payloadJson
                    )
                )
            }
        }
        if (result.rejectedKeys.isNotEmpty()) {
            result.rejectedKeys.forEach { key ->
                val reason = result.errors[key] ?: "Server tomonidan rad etildi"
                dao.recordSyncFailureByKeys(listOf(key), reason)
            }
        }
    }

    suspend fun resolveSyncConflict(id: String, resolution: String) {
        db.withTransaction {
            val conflict = dao.getSyncConflictById(id)
            dao.resolveSyncConflict(id, resolution)
            if (resolution == "RESOLVED_CLIENT" && conflict != null) {
                val original = dao.getSyncQueueByKey(conflict.idempotencyKey)
                val nextVersion = (original?.entityVersion ?: 1L) + 1L
                val ownerId = original?.ownerUserId?.takeIf { it.isNotBlank() } ?: (prefs.prefs.firstOrNull()?.userId ?: "")
                dao.enqueueSync(
                    SyncQueueEntity(
                        id = newId("syn"),
                        entityType = conflict.entityType,
                        entityId = conflict.entityId,
                        operation = original?.operation ?: "UPDATE",
                        idempotencyKey = SecurityUtils.generateIdempotencyKey(),
                        scope = original?.scope ?: "PERSONAL",
                        businessId = original?.businessId,
                        ownerUserId = ownerId,
                        entityVersion = nextVersion,
                        payloadJson = conflict.clientPayloadJson.ifBlank { original?.payloadJson ?: "{}" }
                    )
                )
            }
        }
    }

    suspend fun loadSampleStoreData(businessId: String, branchId: String, actorId: String, actorName: String) {
        val bWallet = dao.getFirstWalletForBusiness(businessId) ?: return
        val now = System.currentTimeMillis()
        db.withTransaction {
            val prods = listOf(
                ProductEntity(newId("p"), businessId, "Coca-Cola 1.5L", "CC-15", "4600001001015", "Ichimliklar", "", 11500, 14000, "dona", 10, true, true),
                ProductEntity(newId("p"), businessId, "Non (Yopgan)", "NON-01", "4600001001022", "Non mahsulotlari", "", 3000, 4500, "dona", 15, true, true),
                ProductEntity(newId("p"), businessId, "Shakar 1kg", "SH-1KG", "4600001001039", "Oziq-ovqat", "", 12000, 14500, "kg", 20, true, false),
                ProductEntity(newId("p"), businessId, "Yog‘ (O‘simlik) 1L", "YG-1L", "4600001001046", "Oziq-ovqat", "", 18000, 22000, "dona", 8, true, true)
            )
            prods.forEachIndexed { idx, prod ->
                dao.upsertProduct(prod)
                val qty = if (idx == 3) 4L else 25L + idx * 5L
                dao.upsertBatch(StockBatchEntity(newId("bat"), businessId, branchId, prod.id, "SMPL-${idx + 1}", qty, qty, prod.purchasePrice, expiryDate = if (prod.trackExpiry) now + 20L * 86_400_000L else null))
            }
            dao.upsertContact(ContactEntity(newId("c"), businessId, "CUSTOMER", "Jasur Karimov", "+998 90 123 45 67", notes = "[Namuna]"))
            dao.upsertContact(ContactEntity(newId("s"), businessId, "SUPPLIER", "Toshkent Optom MChJ", "+998 71 200 10 20", notes = "[Namuna]"))
            dao.insertTransaction(TransactionEntity(newId("tx"), SecurityUtils.generateIdempotencyKey(), "BUSINESS", businessId, branchId, bWallet.id, null, "Savdo tushumi", "INCOME", 1_920_000, "UZS", "[Namuna] Kunlik savdo", createdBy = actorId, occurredAt = now - 3_600_000L))
            createLowStockAlert(businessId, "Yog‘ (O‘simlik) 1L", 4L)
        }
    }

    private suspend fun createLowStockAlert(businessId: String, productName: String, left: Long) {
        val title = "Kam qolgan: $productName"
        dao.clearDuplicateNotification(title)
        dao.upsertNotification(NotificationEntity(newId("ntf"), businessId, "LOW_STOCK", title, "Omborda faqat $left dona qoldi."))
    }

    private suspend fun logAudit(businessId: String?, actorId: String, actorName: String, action: String, entityType: String, entityId: String, summary: String) {
        dao.insertAuditLog(AuditLogEntity(newId("aud"), businessId, actorId, actorName, action, entityType, entityId, summary))
    }

    private suspend fun enqueueSync(
        entityType: String,
        entityId: String,
        operation: String,
        scope: String = "PERSONAL",
        businessId: String? = null,
        payloadJson: String = "{}",
        entityVersion: Long = 1L,
        ownerUserId: String? = null
    ) {
        val resolvedOwner = ownerUserId?.takeIf { it.isNotBlank() } ?: (prefs.prefs.firstOrNull()?.userId ?: "")
        val now = System.currentTimeMillis()
        dao.enqueueSync(
            SyncQueueEntity(
                id = newId("syn"),
                entityType = entityType,
                entityId = entityId,
                operation = operation,
                idempotencyKey = SecurityUtils.generateIdempotencyKey(),
                scope = scope,
                businessId = businessId,
                ownerUserId = resolvedOwner,
                entityVersion = entityVersion,
                payloadJson = payloadJson,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    private fun newId(prefix: String) = "${prefix}_${UUID.randomUUID().toString().take(12)}"

    fun buildTransactionsCsv(txs: List<TransactionEntity>): String {
        val sb = StringBuilder("Sana,Kontekst,Turi,Kategoriya,Summa (UZS),Izoh,Shaxs\n")
        txs.forEach { tx ->
            sb.append("${DateFormatter.formatDateTime(tx.occurredAt)},${tx.scope},${tx.type},\"${tx.category}\",${tx.amount},\"${tx.description.replace("\"", "'")}\",\"${tx.partyName ?: ""}\"\n")
        }
        return sb.toString()
    }
}
