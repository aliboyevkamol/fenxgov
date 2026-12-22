package com.example.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        UserEntity::class,
        OtpChallengeEntity::class,
        BusinessEntity::class,
        BranchEntity::class,
        WalletEntity::class,
        TransactionEntity::class,
        BudgetEntity::class,
        SavingsGoalEntity::class,
        SavingsContributionEntity::class,
        RecurringTransactionEntity::class,
        CustomCategoryEntity::class,
        ServiceItemEntity::class,
        ProductEntity::class,
        StockBatchEntity::class,
        StockMovementEntity::class,
        SaleEntity::class,
        SaleItemEntity::class,
        PurchaseEntity::class,
        PurchaseItemEntity::class,
        ContactEntity::class,
        DebtEntity::class,
        DebtRepaymentEntity::class,
        RoleEntity::class,
        EmployeeEntity::class,
        NotificationEntity::class,
        AuditLogEntity::class,
        SyncQueueEntity::class,
        ServiceOrderEntity::class,
        SyncConflictEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class PulDaftarDatabase : RoomDatabase() {
    abstract fun dao(): PulDaftarDao

    companion object {
        @Volatile
        private var INSTANCE: PulDaftarDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Non-destructive columns added to existing tables
                db.execSQL("ALTER TABLE businesses ADD COLUMN operatingMode TEXT NOT NULL DEFAULT 'RETAIL_POS'")
                db.execSQL("ALTER TABLE businesses ADD COLUMN posEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE businesses ADD COLUMN inventoryEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE businesses ADD COLUMN servicesEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE businesses ADD COLUMN debtsEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE businesses ADD COLUMN employeesEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE businesses ADD COLUMN isActive INTEGER NOT NULL DEFAULT 1")

                db.execSQL("ALTER TABLE wallets ADD COLUMN description TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE wallets ADD COLUMN isArchived INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE roles ADD COLUMN description TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE roles ADD COLUMN branchScope TEXT NOT NULL DEFAULT 'ASSIGNED'")
                db.execSQL("ALTER TABLE roles ADD COLUMN dataVisibility TEXT NOT NULL DEFAULT 'OWN_BRANCH'")
                db.execSQL("ALTER TABLE roles ADD COLUMN approvalLimit INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE roles ADD COLUMN isActive INTEGER NOT NULL DEFAULT 1")

                db.execSQL("ALTER TABLE employees ADD COLUMN employeeCode TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE employees ADD COLUMN assignedBranchIdsCsv TEXT NOT NULL DEFAULT ''")

                // New Phase 1 & 2 tables
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS personal_budgets (
                        id TEXT NOT NULL PRIMARY KEY,
                        ownerId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        categoryName TEXT,
                        limitAmount INTEGER NOT NULL,
                        periodMonth TEXT NOT NULL,
                        currency TEXT NOT NULL,
                        isActive INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_personal_budgets_ownerId ON personal_budgets(ownerId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_personal_budgets_periodMonth ON personal_budgets(periodMonth)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS savings_goals (
                        id TEXT NOT NULL PRIMARY KEY,
                        ownerId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        targetAmount INTEGER NOT NULL,
                        targetDate INTEGER,
                        currency TEXT NOT NULL,
                        status TEXT NOT NULL,
                        notes TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_savings_goals_ownerId ON savings_goals(ownerId)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS savings_contributions (
                        id TEXT NOT NULL PRIMARY KEY,
                        idempotencyKey TEXT NOT NULL,
                        ownerId TEXT NOT NULL,
                        goalId TEXT NOT NULL,
                        walletId TEXT NOT NULL,
                        type TEXT NOT NULL,
                        amount INTEGER NOT NULL,
                        note TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_savings_contributions_idempotencyKey ON savings_contributions(idempotencyKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_savings_contributions_goalId ON savings_contributions(goalId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_savings_contributions_ownerId ON savings_contributions(ownerId)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS recurring_transactions (
                        id TEXT NOT NULL PRIMARY KEY,
                        ownerId TEXT NOT NULL,
                        scope TEXT NOT NULL,
                        businessId TEXT,
                        walletId TEXT NOT NULL,
                        type TEXT NOT NULL,
                        category TEXT NOT NULL,
                        amount INTEGER NOT NULL,
                        description TEXT NOT NULL,
                        frequency TEXT NOT NULL,
                        nextRunAt INTEGER NOT NULL,
                        lastRunPeriodKey TEXT,
                        isActive INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_recurring_transactions_ownerId ON recurring_transactions(ownerId)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS custom_categories (
                        id TEXT NOT NULL PRIMARY KEY,
                        ownerId TEXT NOT NULL,
                        scope TEXT NOT NULL,
                        businessId TEXT,
                        type TEXT NOT NULL,
                        name TEXT NOT NULL,
                        iconKey TEXT NOT NULL,
                        isActive INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_custom_categories_ownerId ON custom_categories(ownerId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_custom_categories_scope ON custom_categories(scope)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS service_items (
                        id TEXT NOT NULL PRIMARY KEY,
                        businessId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        category TEXT NOT NULL,
                        price INTEGER NOT NULL,
                        durationMinutes INTEGER NOT NULL,
                        description TEXT NOT NULL,
                        isActive INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_service_items_businessId ON service_items(businessId)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE recurring_transactions ADD COLUMN intervalDays INTEGER NOT NULL DEFAULT 30")
                db.execSQL("ALTER TABLE recurring_transactions ADD COLUMN isPaused INTEGER NOT NULL DEFAULT 0")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS service_orders (
                        id TEXT NOT NULL PRIMARY KEY,
                        idempotencyKey TEXT NOT NULL,
                        businessId TEXT NOT NULL,
                        branchId TEXT NOT NULL,
                        serviceId TEXT,
                        serviceName TEXT NOT NULL,
                        customerName TEXT NOT NULL,
                        amount INTEGER NOT NULL,
                        paidAmount INTEGER NOT NULL,
                        status TEXT NOT NULL,
                        note TEXT NOT NULL,
                        createdBy TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_service_orders_businessId ON service_orders(businessId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_service_orders_branchId ON service_orders(branchId)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS sync_conflicts (
                        id TEXT NOT NULL PRIMARY KEY,
                        idempotencyKey TEXT NOT NULL,
                        entityType TEXT NOT NULL,
                        entityId TEXT NOT NULL,
                        message TEXT NOT NULL,
                        resolutionStatus TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sync_conflicts_idempotencyKey ON sync_conflicts(idempotencyKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_conflicts_resolutionStatus ON sync_conflicts(resolutionStatus)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Non-destructive server-auth & identity columns on users
                db.execSQL("ALTER TABLE users ADD COLUMN isServerLinked INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE users ADD COLUMN hasPassword INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE users ADD COLUMN authProvider TEXT NOT NULL DEFAULT 'LOCAL'")

                // Durable full-payload sync queue columns & indexes
                db.execSQL("ALTER TABLE sync_queue ADD COLUMN scope TEXT NOT NULL DEFAULT 'PERSONAL'")
                db.execSQL("ALTER TABLE sync_queue ADD COLUMN businessId TEXT")
                db.execSQL("ALTER TABLE sync_queue ADD COLUMN entityVersion INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE sync_queue ADD COLUMN payloadJson TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE sync_queue ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_sync_queue_idempotencyKey ON sync_queue(idempotencyKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_queue_status ON sync_queue(status)")

                // Preserve both client & server JSON payloads on sync conflicts
                db.execSQL("ALTER TABLE sync_conflicts ADD COLUMN clientPayloadJson TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE sync_conflicts ADD COLUMN serverPayloadJson TEXT NOT NULL DEFAULT '{}'")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Non-destructive multi-user sync queue isolation
                db.execSQL("ALTER TABLE sync_queue ADD COLUMN ownerUserId TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_sync_queue_ownerUserId ON sync_queue(ownerUserId)")
            }
        }

        fun getInstance(context: Context): PulDaftarDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PulDaftarDatabase::class.java,
                    "puldaftar_v2.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
