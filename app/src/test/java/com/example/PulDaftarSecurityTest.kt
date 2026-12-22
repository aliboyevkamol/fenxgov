package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.example.core.common.SecurityUtils
import com.example.core.common.TokenCrypto
import com.example.core.database.PulDaftarDatabase
import com.example.core.database.SyncQueueEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PulDaftarSecurityTest {

    @Test
    fun passwordHashing_supportsSha256AndApi24Sha1Fallback() {
        val salt = SecurityUtils.generateSalt()
        val sha256Hash = SecurityUtils.hashPasswordWithAlgorithm("Str0ngP@ss!", salt, sha1Fallback = false)
        assertFalse(sha256Hash.startsWith("v1sha1:"))
        assertTrue(SecurityUtils.verifyPassword("Str0ngP@ss!", salt, sha256Hash))
        assertFalse(SecurityUtils.verifyPassword("WrongPass!", salt, sha256Hash))

        val sha1Hash = SecurityUtils.hashPasswordWithAlgorithm("Str0ngP@ss!", salt, sha1Fallback = true)
        assertTrue(sha1Hash.startsWith("v1sha1:"))
        assertTrue(SecurityUtils.verifyPassword("Str0ngP@ss!", salt, sha1Hash))
        assertFalse(SecurityUtils.verifyPassword("WrongPass!", salt, sha1Hash))
    }

    @Test
    fun tokenCrypto_rejectsUnprefixedPlaintextAndCorruptCiphertext() {
        // Legacy/unprefixed plaintext must never be accepted as valid encrypted token material.
        assertEquals("", TokenCrypto.decrypt("raw_plaintext_token"))
        // Malformed enc:v1 payload must fail closed to empty string.
        assertEquals("", TokenCrypto.decrypt("enc:v1:!!!not-base64!!!"))
        // Empty input stays empty.
        assertEquals("", TokenCrypto.encrypt(""))
        assertEquals("", TokenCrypto.decrypt(""))
    }

    @Test
    fun tokenCrypto_roundTripsInRobolectricTestHarnessWithExplicitTestPrefix() {
        val stored = TokenCrypto.encrypt("jwt.header.payload.sig")
        assertTrue(stored.startsWith("test-plain:") || stored.startsWith("enc:v1:"))
        assertEquals("jwt.header.payload.sig", TokenCrypto.decrypt(stored))
    }

    @Test
    fun syncQueue_isolatesPendingItemsByOwnerUserId() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, PulDaftarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.dao()
            dao.enqueueSync(
                SyncQueueEntity(
                    id = "s_a",
                    entityType = "TRANSACTION",
                    entityId = "tx_a",
                    operation = "CREATE",
                    idempotencyKey = "idem_a",
                    ownerUserId = "user_a"
                )
            )
            dao.enqueueSync(
                SyncQueueEntity(
                    id = "s_b",
                    entityType = "TRANSACTION",
                    entityId = "tx_b",
                    operation = "CREATE",
                    idempotencyKey = "idem_b",
                    ownerUserId = "user_b"
                )
            )

            val userAItems = dao.getPendingSyncItems(ownerUserId = "user_a", limit = 100)
            val userBItems = dao.getPendingSyncItems(ownerUserId = "user_b", limit = 100)

            assertEquals(listOf("idem_a"), userAItems.map { it.idempotencyKey })
            assertEquals(listOf("idem_b"), userBItems.map { it.idempotencyKey })
        } finally {
            db.close()
        }
    }

    @Test
    fun migration4To5_preservesExistingSyncQueueRowsAndAddsOwnerUserId() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_4_5_test.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS sync_queue (
                                id TEXT NOT NULL PRIMARY KEY,
                                entityType TEXT NOT NULL,
                                entityId TEXT NOT NULL,
                                operation TEXT NOT NULL,
                                idempotencyKey TEXT NOT NULL,
                                scope TEXT NOT NULL DEFAULT 'PERSONAL',
                                businessId TEXT,
                                entityVersion INTEGER NOT NULL DEFAULT 1,
                                payloadJson TEXT NOT NULL DEFAULT '{}',
                                attempts INTEGER NOT NULL DEFAULT 0,
                                status TEXT NOT NULL DEFAULT 'PENDING',
                                lastError TEXT,
                                createdAt INTEGER NOT NULL DEFAULT 0,
                                updatedAt INTEGER NOT NULL DEFAULT 0
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            val sdb = helper.writableDatabase
            sdb.execSQL(
                "INSERT INTO sync_queue (id, entityType, entityId, operation, idempotencyKey) " +
                    "VALUES ('legacy_1', 'WALLET', 'w_1', 'CREATE', 'idem_legacy_1')"
            )

            PulDaftarDatabase.MIGRATION_4_5.migrate(sdb)

            sdb.query("SELECT id, ownerUserId FROM sync_queue WHERE id = 'legacy_1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("legacy_1", c.getString(0))
                assertEquals("", c.getString(1))
            }
            sdb.query("PRAGMA index_list('sync_queue')").use { c ->
                var hasIndex = false
                while (c.moveToNext()) {
                    if (c.getString(1) == "index_sync_queue_ownerUserId") {
                        hasIndex = true
                        break
                    }
                }
                assertTrue("Expected index_sync_queue_ownerUserId to exist after MIGRATION_4_5", hasIndex)
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }
}
