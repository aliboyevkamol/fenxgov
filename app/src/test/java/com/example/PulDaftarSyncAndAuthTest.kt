package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.*
import com.example.core.domain.PulDaftarRepository
import com.example.core.domain.RepoResult
import com.example.core.network.SyncBatchResponse
import com.example.core.sync.SyncPayloadBuilder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PulDaftarSyncAndAuthTest {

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
    fun syncPayloadBuilder_outputsExactIntegerUzsJson() {
        val tx = TransactionEntity(
            id = "tx_100",
            idempotencyKey = "idem_tx_100",
            scope = "BUSINESS",
            businessId = "biz_1",
            branchId = "br_1",
            walletId = "wal_1",
            category = "Savdo",
            type = "INCOME",
            amount = 15_250_000L,
            currency = "UZS",
            description = "Katta savdo",
            status = "COMPLETED",
            occurredAt = 1_700_000_000_000L
        )
        val raw = SyncPayloadBuilder.transaction(tx)
        val json = JSONObject(raw)
        assertEquals("tx_100", json.getString("id"))
        assertEquals("BUSINESS", json.getString("scope"))
        assertEquals(15_250_000L, json.getLong("amount"))
        assertFalse("Must not emit scientific notation", raw.contains("E+") || raw.contains("e+"))

        val sale = SaleEntity(
            id = "sale_1",
            idempotencyKey = "idem_sale_1",
            receiptNo = "R-0001",
            businessId = "biz_1",
            branchId = "br_1",
            cashierId = "u1",
            cashierName = "Ali",
            subtotal = 100_000L,
            discountAmount = 5_000L,
            taxAmount = 0L,
            totalAmount = 95_000L,
            paidAmount = 50_000L,
            remainingDebt = 45_000L,
            paymentMethod = "CASH",
            status = "COMPLETED"
        )
        val saleJson = JSONObject(SyncPayloadBuilder.sale(sale))
        assertEquals(95_000L, saleJson.getLong("totalAmount"))
        assertEquals(45_000L, saleJson.getLong("remainingDebt"))
    }

    @Test
    fun applySyncBatchResult_preservesPerKeyErrorAndClientPayload() = runBlocking {
        val dao = db.dao()
        val payload = """{"id":"p1","name":"Olma","sellingPrice":12000}"""
        val okItem = SyncQueueEntity(
            id = "sq1", entityType = "WALLET", entityId = "w1", operation = "CREATE",
            idempotencyKey = "k_acc", scope = "PERSONAL", payloadJson = """{"id":"w1"}"""
        )
        val conflictItem = SyncQueueEntity(
            id = "sq2", entityType = "PRODUCT", entityId = "p1", operation = "UPDATE",
            idempotencyKey = "k_cnf", scope = "BUSINESS", businessId = "b1", entityVersion = 2L, payloadJson = payload
        )
        val rejectedItem = SyncQueueEntity(
            id = "sq3", entityType = "SALE", entityId = "s1", operation = "CREATE",
            idempotencyKey = "k_rej", scope = "BUSINESS", businessId = "b1", payloadJson = """{"id":"s1"}"""
        )
        listOf(okItem, conflictItem, rejectedItem).forEach { dao.enqueueSync(it) }

        repo.applySyncBatchResult(
            listOf(okItem, conflictItem, rejectedItem),
            SyncBatchResponse(
                acceptedKeys = listOf("k_acc"),
                conflictKeys = listOf("k_cnf"),
                rejectedKeys = listOf("k_rej"),
                errors = mapOf(
                    "k_cnf" to "Server version 3 > client 2",
                    "k_rej" to "Missing permission: sales.create"
                )
            )
        )

        val queue = dao.observeSyncQueue().first().associateBy { it.idempotencyKey }
        assertEquals("SYNCED", queue["k_acc"]?.status)
        assertEquals("CONFLICT", queue["k_cnf"]?.status)
        assertEquals("FAILED", queue["k_rej"]?.status)
        assertEquals("Missing permission: sales.create", queue["k_rej"]?.lastError)

        val conflict = dao.observeOpenSyncConflicts().first().single()
        assertEquals(payload, conflict.clientPayloadJson)
        assertEquals("Server version 3 > client 2", conflict.message)
    }

    @Test
    fun resolveSyncConflict_keepClient_reenqueuesWithBumpedVersion() = runBlocking {
        val dao = db.dao()
        val payload = """{"id":"prod_x","name":"Anor","sellingPrice":25000}"""
        val original = SyncQueueEntity(
            id = "sq_orig", entityType = "PRODUCT", entityId = "prod_x", operation = "UPDATE",
            idempotencyKey = "k_orig", scope = "BUSINESS", businessId = "biz_x",
            entityVersion = 4L, payloadJson = payload, status = "CONFLICT"
        )
        dao.enqueueSync(original)
        dao.insertSyncConflict(
            SyncConflictEntity(
                id = "cnf_x",
                idempotencyKey = "k_orig",
                entityType = "PRODUCT",
                entityId = "prod_x",
                message = "Version mismatch",
                clientPayloadJson = payload
            )
        )

        repo.resolveSyncConflict("cnf_x", "RESOLVED_CLIENT")

        assertTrue(dao.observeOpenSyncConflicts().first().isEmpty())
        val all = dao.observeSyncQueue().first()
        val requeued = all.firstOrNull { it.idempotencyKey != "k_orig" }
        assertNotNull(requeued)
        assertEquals("PENDING", requeued!!.status)
        assertEquals("BUSINESS", requeued.scope)
        assertEquals("biz_x", requeued.businessId)
        assertEquals(5L, requeued.entityVersion)
        assertEquals(payload, requeued.payloadJson)
    }

    @Test
    fun resetStuckProcessing_returnsItemsToPending() = runBlocking {
        val dao = db.dao()
        dao.enqueueSync(
            SyncQueueEntity(
                id = "sq_proc", entityType = "WALLET", entityId = "w9", operation = "CREATE",
                idempotencyKey = "k_proc", status = "PROCESSING"
            )
        )
        repo.resetStuckSyncOperations()
        val item = dao.getSyncQueueByKey("k_proc")
        assertEquals("PENDING", item?.status)
    }

    @Test
    fun localLogin_setsServerAuthenticatedFalse() = runBlocking {
        val reg = repo.registerUser("Malika Karimova", "+998901234567", "malika@puldaftar.uz", "pass1234")
        assertTrue(reg is RepoResult.Ok)
        prefs.clearSession()

        val login = repo.login("malika@puldaftar.uz", "pass1234")
        assertTrue(login is RepoResult.Ok)
        val currentPrefs = prefs.prefs.first()
        assertFalse("Offline PBKDF2 login must NEVER claim server JWT auth", currentPrefs.isServerAuthenticated)
    }

    @Test
    fun migration3To4_addsColumnsWithoutDroppingRows() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helperConfig = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE users (id TEXT PRIMARY KEY NOT NULL, fullName TEXT NOT NULL, phone TEXT NOT NULL, email TEXT NOT NULL, passwordHash TEXT NOT NULL, passwordSalt TEXT NOT NULL, status TEXT NOT NULL, createdAt INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "INSERT INTO users VALUES ('u_old', 'Legacy User', '+998901001010', 'old@uz.uz', 'h', 's', 'ACTIVE', 1000)"
                    )
                    db.execSQL(
                        "CREATE TABLE sync_queue (id TEXT PRIMARY KEY NOT NULL, entityType TEXT NOT NULL, entityId TEXT NOT NULL, operation TEXT NOT NULL, idempotencyKey TEXT NOT NULL, status TEXT NOT NULL, retries INTEGER NOT NULL, lastError TEXT, createdAt INTEGER NOT NULL)"
                    )
                    db.execSQL(
                        "INSERT INTO sync_queue VALUES ('sq_old', 'WALLET', 'w_old', 'CREATE', 'k_old', 'PENDING', 0, NULL, 1000)"
                    )
                    db.execSQL(
                        "CREATE TABLE sync_conflicts (id TEXT PRIMARY KEY NOT NULL, idempotencyKey TEXT NOT NULL, entityType TEXT NOT NULL, entityId TEXT NOT NULL, message TEXT NOT NULL, resolutionStatus TEXT NOT NULL, createdAt INTEGER NOT NULL)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(helperConfig)
        try {
            val supportDb = helper.writableDatabase
            PulDaftarDatabase.MIGRATION_3_4.migrate(supportDb)

            supportDb.query("SELECT id, isServerLinked, hasPassword, authProvider FROM users WHERE id = 'u_old'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("u_old", c.getString(0))
                assertEquals(0, c.getInt(1))
                assertEquals(1, c.getInt(2))
                assertEquals("LOCAL", c.getString(3))
            }

            supportDb.query("SELECT id, scope, entityVersion, payloadJson FROM sync_queue WHERE id = 'sq_old'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("sq_old", c.getString(0))
                assertEquals("PERSONAL", c.getString(1))
                assertEquals(1L, c.getLong(2))
                assertEquals("{}", c.getString(3))
            }

            supportDb.query("SELECT clientPayloadJson, serverPayloadJson FROM sync_conflicts").use { c ->
                assertTrue(c.columnNames.contains("clientPayloadJson"))
                assertTrue(c.columnNames.contains("serverPayloadJson"))
            }
        } finally {
            helper.close()
        }
    }
}
