package com.example

import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.common.FinancialRules
import com.example.core.common.SecurityUtils
import com.example.core.database.*
import com.example.core.network.SyncChangeDto
import com.example.core.sync.SyncPullApplier
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PulDaftarPullSyncAndOtpTest {

    private lateinit var db: PulDaftarDatabase
    private lateinit var dao: PulDaftarDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, PulDaftarDatabase::class.java)
            .openHelperFactory(FrameworkSQLiteOpenHelperFactory())
            .allowMainThreadQueries()
            .build()
        dao = db.dao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun incrementalPull_appliesRemoteEntitiesWithoutEchoingToSyncQueue() = runTest {
        val changes = listOf(
            SyncChangeDto(
                seq = 10L,
                idempotencyKey = "remote-wal-1",
                scope = "PERSONAL",
                entityType = "WALLET",
                entityId = "wal_remote_1",
                operation = "CREATE",
                clientVersion = 1L,
                payloadJson = """{"id":"wal_remote_1","scope":"PERSONAL","name":"Humo karta","walletType":"CARD","currency":"UZS","openingBalance":500000}""",
                processedAt = "2026-12-20T10:00:00Z"
            ),
            SyncChangeDto(
                seq = 11L,
                idempotencyKey = "remote-tx-1",
                scope = "PERSONAL",
                entityType = "TRANSACTION",
                entityId = "tx_remote_1",
                operation = "CREATE",
                clientVersion = 1L,
                payloadJson = """{"id":"tx_remote_1","idempotencyKey":"remote-tx-1","scope":"PERSONAL","walletId":"wal_remote_1","txType":"INCOME","category":"Maosh","amount":2500000,"currency":"UZS","description":"Oylik"}""",
                processedAt = "2026-12-20T10:05:00Z"
            ),
            SyncChangeDto(
                seq = 12L,
                idempotencyKey = "remote-prod-1",
                scope = "BUSINESS",
                businessId = "biz_1",
                entityType = "PRODUCT",
                entityId = "prod_remote_1",
                operation = "CREATE",
                clientVersion = 2L,
                payloadJson = """{"id":"prod_remote_1","businessId":"biz_1","name":"Choy 100g","sku":"CH-100","purchasePrice":8000,"sellingPrice":12000,"unit":"quti","minStock":10,"isActive":true}""",
                processedAt = "2026-12-20T10:10:00Z"
            )
        )

        val summary = SyncPullApplier.applyChanges(dao, "usr_device_b", changes)

        assertEquals(3, summary.appliedCount)
        assertEquals(0, summary.skippedEchoCount)
        assertEquals(0, summary.conflictCount)
        assertEquals(0, summary.rejectedCount)
        assertEquals(12L, summary.maxSeqSeen)

        val wallet = dao.getWalletById("wal_remote_1")
        assertNotNull(wallet)
        assertEquals("Humo karta", wallet?.name)
        assertEquals(500_000L, wallet?.openingBalance)

        val tx = dao.getTransactionById("tx_remote_1")
        assertNotNull(tx)
        assertEquals(2_500_000L, tx?.amount)
        assertEquals("SYNCED", tx?.syncState)

        val prod = dao.getProductById("prod_remote_1")
        assertNotNull(prod)
        assertEquals(12_000L, prod?.sellingPrice)

        // CRITICAL: pulled server rows MUST NOT be echoed back into the local sync upload queue!
        val queueAfterPull = dao.observeSyncQueue().first()
        assertTrue("sync_queue must stay empty after pull", queueAfterPull.isEmpty())
    }

    @Test
    fun incrementalPull_preservesUnsyncedLocalEditAndRecordsExplicitConflict() = runTest {
        val localWallet = WalletEntity(
            id = "wal_shared",
            scope = "PERSONAL",
            ownerId = "usr_1",
            name = "Lokal nomi",
            type = "CASH",
            openingBalance = 100_000L
        )
        dao.upsertWallet(localWallet)
        dao.enqueueSync(
            SyncQueueEntity(
                id = "syn_local_edit",
                entityType = "WALLET",
                entityId = "wal_shared",
                operation = "UPDATE",
                idempotencyKey = "key-local-unsynced",
                scope = "PERSONAL",
                entityVersion = 2L,
                payloadJson = """{"id":"wal_shared","name":"Lokal nomi","openingBalance":100000}""",
                status = "PENDING"
            )
        )

        val serverChange = SyncChangeDto(
            seq = 25L,
            idempotencyKey = "key-server-other-device",
            scope = "PERSONAL",
            entityType = "WALLET",
            entityId = "wal_shared",
            operation = "UPDATE",
            clientVersion = 3L,
            payloadJson = """{"id":"wal_shared","name":"Server nomi","openingBalance":900000}""",
            processedAt = "2026-12-20T12:00:00Z"
        )

        val summary = SyncPullApplier.applyChanges(dao, "usr_1", listOf(serverChange))

        assertEquals(0, summary.appliedCount)
        assertEquals(1, summary.conflictCount)
        assertEquals(25L, summary.maxSeqSeen)

        // Local wallet must NOT be silently overwritten!
        val stillLocal = dao.getWalletById("wal_shared")
        assertEquals("Lokal nomi", stillLocal?.name)
        assertEquals(100_000L, stillLocal?.openingBalance)

        // Explicit conflict must be preserved with BOTH client and server JSON payloads.
        val conflicts = dao.observeOpenSyncConflicts().first()
        assertEquals(1, conflicts.size)
        assertTrue(conflicts[0].clientPayloadJson.contains("Lokal nomi"))
        assertTrue(conflicts[0].serverPayloadJson.contains("Server nomi"))
    }

    @Test
    fun incrementalPull_skipsEchoForAlreadySyncedKey() = runTest {
        dao.enqueueSync(
            SyncQueueEntity(
                id = "syn_done",
                entityType = "WALLET",
                entityId = "wal_1",
                operation = "CREATE",
                idempotencyKey = "key-already-synced",
                scope = "PERSONAL",
                entityVersion = 1L,
                payloadJson = "{}",
                status = "SYNCED"
            )
        )

        val summary = SyncPullApplier.applyChanges(
            dao,
            "usr_1",
            listOf(
                SyncChangeDto(
                    seq = 30L,
                    idempotencyKey = "key-already-synced",
                    scope = "PERSONAL",
                    entityType = "WALLET",
                    entityId = "wal_1",
                    operation = "CREATE",
                    clientVersion = 1L,
                    payloadJson = """{"id":"wal_1","name":"Should Skip"}"""
                )
            )
        )

        assertEquals(0, summary.appliedCount)
        assertEquals(1, summary.skippedEchoCount)
        assertEquals(30L, summary.maxSeqSeen)
    }

    @Test
    fun incrementalPull_rejectsInvalidScopeAndNegativeAmount() = runTest {
        val summary = SyncPullApplier.applyChanges(
            dao,
            "usr_1",
            listOf(
                SyncChangeDto(
                    seq = 1L,
                    idempotencyKey = "bad-scope",
                    scope = "UNKNOWN",
                    entityType = "WALLET",
                    entityId = "w1",
                    operation = "CREATE",
                    payloadJson = """{"name":"Bad"}"""
                ),
                SyncChangeDto(
                    seq = 2L,
                    idempotencyKey = "bad-amount",
                    scope = "PERSONAL",
                    entityType = "TRANSACTION",
                    entityId = "t1",
                    operation = "CREATE",
                    payloadJson = """{"walletId":"w1","amount":-500,"txType":"INCOME"}"""
                ),
                SyncChangeDto(
                    seq = 3L,
                    idempotencyKey = "missing-biz",
                    scope = "BUSINESS",
                    businessId = null,
                    entityType = "PRODUCT",
                    entityId = "p1",
                    operation = "CREATE",
                    payloadJson = """{"name":"No Biz"}"""
                )
            )
        )

        assertEquals(0, summary.appliedCount)
        assertEquals(3, summary.rejectedCount)
        assertEquals(3L, summary.maxSeqSeen)
    }

    @Test
    fun phoneNormalizationAndFinancialTransferIntegrity() {
        assertEquals("+998901234567", SecurityUtils.normalizePhone("+998 (90) 123-45-67"))

        val w1 = WalletEntity("w1", "PERSONAL", "u1", null, null, "Naqd", "CASH", "UZS", 1_000_000L)
        val w2 = WalletEntity("w2", "PERSONAL", "u1", null, null, "Karta", "CARD", "UZS", 200_000L)
        val transfer = TransactionEntity(
            id = "t_tr",
            idempotencyKey = "idem_tr",
            scope = "PERSONAL",
            walletId = "w1",
            targetWalletId = "w2",
            category = "O‘tkazma",
            type = "TRANSFER",
            amount = 300_000L
        )
        assertEquals(700_000L, FinancialRules.computeWalletBalance(w1.openingBalance, 0L, transfer.amount))
        assertEquals(500_000L, FinancialRules.computeWalletBalance(w2.openingBalance, transfer.amount, 0L))
        assertEquals(Long.MAX_VALUE, FinancialRules.safeAdd(Long.MAX_VALUE, 100L))
        assertEquals(Long.MAX_VALUE, FinancialRules.safeMultiply(Long.MAX_VALUE / 2, 10L))
    }
}
