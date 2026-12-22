package com.example.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        UserEntity::class,
        OtpChallengeEntity::class,
        BusinessEntity::class,
        BranchEntity::class,
        WalletEntity::class,
        TransactionEntity::class,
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
        SyncQueueEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class PulDaftarDatabase : RoomDatabase() {
    abstract fun dao(): PulDaftarDao

    companion object {
        @Volatile
        private var INSTANCE: PulDaftarDatabase? = null

        fun getInstance(context: Context): PulDaftarDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PulDaftarDatabase::class.java,
                    "puldaftar_v2.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
