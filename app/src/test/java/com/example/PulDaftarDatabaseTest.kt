package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.BudgetEntity
import com.example.core.database.PulDaftarDatabase
import com.example.core.database.SavingsGoalEntity
import com.example.core.database.ServiceItemEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PulDaftarDatabaseTest {

    private lateinit var db: PulDaftarDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, PulDaftarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun v2Tables_persistBudgetsSavingsAndServices() = runBlocking {
        val dao = db.dao()
        dao.upsertBudget(BudgetEntity(id = "bg1", ownerId = "u1", name = "Oziq-ovqat limiti", categoryName = "Oziq-ovqat", limitAmount = 1_500_000L, periodMonth = "2026-12"))
        dao.upsertSavingsGoal(SavingsGoalEntity(id = "sg1", ownerId = "u1", name = "Telefon", targetAmount = 5_000_000L))
        dao.upsertService(ServiceItemEntity(id = "sv1", businessId = "b1", name = "Soch olish", category = "Sartarosh", price = 70_000L, durationMinutes = 40))

        val budgets = dao.observeAllBudgets().first()
        val goals = dao.observeAllSavingsGoals().first()
        val services = dao.observeAllServices().first()

        assertEquals(1, budgets.size)
        assertEquals(1_500_000L, budgets.first().limitAmount)
        assertEquals(1, goals.size)
        assertEquals("Telefon", goals.first().name)
        assertEquals(1, services.size)
        assertEquals(70_000L, services.first().price)
    }
}
