package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.*
import com.example.core.domain.CartLine
import com.example.core.domain.PulDaftarRepository
import com.example.core.domain.PurchaseLineInput
import com.example.core.domain.RepoResult
import com.example.core.network.SyncBatchResponse
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PulDaftarDatabaseTest {

    private lateinit var db: PulDaftarDatabase
    private lateinit var prefs: SessionPreferences
    private lateinit var repo: PulDaftarRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, PulDaftarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = SessionPreferences(context)
        repo = PulDaftarRepository(db, prefs)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun v3Tables_persistBudgetsSavingsServicesAndOrders() = runBlocking {
        val dao = db.dao()
        dao.upsertBudget(BudgetEntity(id = "bg1", ownerId = "u1", name = "Oziq-ovqat limiti", categoryName = "Oziq-ovqat", limitAmount = 1_500_000L, periodMonth = "2026-12"))
        dao.upsertSavingsGoal(SavingsGoalEntity(id = "sg1", ownerId = "u1", name = "Telefon", targetAmount = 5_000_000L))
        dao.upsertService(ServiceItemEntity(id = "sv1", businessId = "b1", name = "Soch olish", category = "Sartarosh", price = 70_000L, durationMinutes = 40))

        assertEquals(1, dao.observeAllBudgets().first().size)
        assertEquals("Telefon", dao.observeAllSavingsGoals().first().first().name)
        assertEquals(70_000L, dao.observeAllServices().first().first().price)
    }

    @Test
    fun registerUser_normalizesAndRejectsDuplicatePhoneOrEmail() = runBlocking {
        val first = repo.registerUser("Ali Valiyev", "+998 (90) 111-22-33", "ALI@MAIL.UZ", "secret123")
        assertTrue(first is RepoResult.Ok)

        val dupPhone = repo.registerUser("Other", "998901112233", "other@mail.uz", "secret123")
        assertTrue(dupPhone is RepoResult.Err)

        val dupEmail = repo.registerUser("Other", "+998909998877", "ali@mail.uz", "secret123")
        assertTrue(dupEmail is RepoResult.Err)
    }

    @Test
    fun completeSale_rejectsOversellAndRefundCancelsLinkedDebt() = runBlocking {
        val dao = db.dao()
        val prod = ProductEntity(id = "p1", businessId = "b1", name = "Suv", purchasePrice = 2_000L, sellingPrice = 5_000L, minStock = 1L)
        dao.upsertProduct(prod)
        dao.upsertWallet(WalletEntity(id = "wb1", scope = "BUSINESS", ownerId = "u1", businessId = "b1", branchId = "br1", name = "Kassa", type = "CASH"))
        dao.upsertBatch(StockBatchEntity(id = "bat1", businessId = "b1", branchId = "br1", productId = "p1", batchCode = "B1", qtyInitial = 3L, qtyRemaining = 3L, purchaseCost = 2_000L))

        val oversell = repo.completeSale(
            businessId = "b1", branchId = "br1", walletId = "wb1", cashierId = "u1", cashierName = "Ali",
            cart = listOf(CartLine(prod, quantity = 5L)), orderDiscount = 0L, taxAmount = 0L,
            paymentMethod = "CASH", paidAmountInput = 25_000L, customerId = null, customerName = null,
            notes = "", idempotencyKey = "idem_over"
        )
        assertTrue(oversell is RepoResult.Err)
        assertTrue(dao.observeSales().first().isEmpty())

        val validCredit = repo.completeSale(
            businessId = "b1", branchId = "br1", walletId = "wb1", cashierId = "u1", cashierName = "Ali",
            cart = listOf(CartLine(prod, quantity = 2L)), orderDiscount = 0L, taxAmount = 0L,
            paymentMethod = "CASH", paidAmountInput = 4_000L, customerId = "c1", customerName = "Jasur",
            notes = "", idempotencyKey = "idem_credit"
        )
        assertTrue(validCredit is RepoResult.Ok)
        val sale = (validCredit as RepoResult.Ok).data
        assertEquals(6_000L, sale.remainingDebt)
        assertEquals("OPEN", dao.getDebtsByRef("SALE", sale.id).first().status)

        val refundRes = repo.refundSale(sale.id, "wb1", "u1", "Ali")
        assertTrue(refundRes is RepoResult.Ok)
        assertEquals("CANCELLED", dao.getDebtsByRef("SALE", sale.id).first().status)
    }

    @Test
    fun createPurchase_rejectsDuplicateIdempotencyKey() = runBlocking {
        val dao = db.dao()
        val prod = ProductEntity(id = "p2", businessId = "b1", name = "Non", purchasePrice = 3_000L, sellingPrice = 4_500L)
        dao.upsertProduct(prod)
        val r1 = repo.createPurchase("b1", "br1", "wb1", null, "Supplier", listOf(PurchaseLineInput(prod, 10L, 3_000L)), 0L, 30_000L, "", "u1", "Ali", idempotencyKey = "pur_dup_1")
        val r2 = repo.createPurchase("b1", "br1", "wb1", null, "Supplier", listOf(PurchaseLineInput(prod, 10L, 3_000L)), 0L, 30_000L, "", "u1", "Ali", idempotencyKey = "pur_dup_1")
        assertTrue(r1 is RepoResult.Ok)
        assertTrue(r2 is RepoResult.Err)
        assertEquals(1, dao.observePurchases().first().size)
    }

    @Test
    fun recurring_skipsPausedRules() = runBlocking {
        val now = System.currentTimeMillis()
        val paused = RecurringTransactionEntity(
            id = "rec_p", ownerId = "u1", walletId = "w1", type = "EXPENSE", category = "Internet",
            amount = 100_000L, frequency = "MONTHLY", intervalDays = 30, nextRunAt = now - 1000L, isPaused = true
        )
        val executed = repo.processDueRecurringTransactions(listOf(paused), now)
        assertEquals(0, executed)
    }

    @Test
    fun syncBatch_appliesPerKeyPartialAckAndRecordsConflicts() = runBlocking {
        val dao = db.dao()
        val opOk = SyncQueueEntity(id = "s1", entityType = "TRANSACTION", entityId = "t1", operation = "CREATE", idempotencyKey = "k_ok")
        val opConf = SyncQueueEntity(id = "s2", entityType = "SALE", entityId = "sa1", operation = "UPDATE", idempotencyKey = "k_conf")
        val opFail = SyncQueueEntity(id = "s3", entityType = "PRODUCT", entityId = "p1", operation = "CREATE", idempotencyKey = "k_fail")
        listOf(opOk, opConf, opFail).forEach { dao.enqueueSync(it) }

        repo.applySyncBatchResult(
            listOf(opOk, opConf, opFail),
            SyncBatchResponse(
                acceptedKeys = listOf("k_ok"),
                conflictKeys = listOf("k_conf"),
                rejectedKeys = listOf("k_fail")
            )
        )

        val queue = dao.observeSyncQueue().first().associateBy { it.idempotencyKey }
        assertEquals("SYNCED", queue["k_ok"]?.status)
        assertEquals("CONFLICT", queue["k_conf"]?.status)
        assertEquals("FAILED", queue["k_fail"]?.status)
        assertEquals(1, dao.observeOpenSyncConflicts().first().size)
    }

    @Test
    fun serviceOrder_completionCreatesBusinessIncome() = runBlocking {
        val dao = db.dao()
        dao.upsertWallet(WalletEntity(id = "wb_srv", scope = "BUSINESS", ownerId = "u1", businessId = "b_srv", branchId = "br_srv", name = "Kassa", type = "CASH"))
        val created = repo.createServiceOrder("b_srv", "br_srv", null, "Avtoyuvish", "Sardor", 80_000L, "", "u1", "Ali")
        assertTrue(created is RepoResult.Ok)
        val order = (created as RepoResult.Ok).data
        val done = repo.completeServiceOrder(order.id, "wb_srv", "u1", "Ali")
        assertTrue(done is RepoResult.Ok)
        val txs = dao.observeTransactionsByScope("BUSINESS").first()
        assertEquals(1, txs.size)
        assertEquals(80_000L, txs.first().amount)
        assertEquals("SERVICE", txs.first().refType)
    }

    @Test
    fun loadSampleStoreData_usesOnlyTargetBusinessWallet() = runBlocking {
        val dao = db.dao()
        dao.upsertWallet(WalletEntity(id = "w_other", scope = "BUSINESS", ownerId = "u1", businessId = "b_other", branchId = "br_o", name = "Other Kassa", type = "CASH"))
        dao.upsertWallet(WalletEntity(id = "w_target", scope = "BUSINESS", ownerId = "u1", businessId = "b_target", branchId = "br_t", name = "Target Kassa", type = "CASH"))

        repo.loadSampleStoreData("b_target", "br_t", "u1", "Ali")
        val txs = dao.observeTransactionsByScope("BUSINESS").first()
        assertEquals(1, txs.size)
        assertEquals("w_target", txs.first().walletId)
    }
}
