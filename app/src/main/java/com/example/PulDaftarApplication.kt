package com.example

import android.app.Application
import android.content.Context
import com.example.core.database.PulDaftarDatabase
import com.example.core.database.SessionPreferences
import com.example.core.domain.PulDaftarRepository
import com.example.core.sync.SyncScheduler

class AppContainer(context: Context) {
    val database: PulDaftarDatabase = PulDaftarDatabase.getInstance(context)
    val sessionPreferences: SessionPreferences = SessionPreferences(context)
    val repository: PulDaftarRepository = PulDaftarRepository(database, sessionPreferences)
}

class PulDaftarApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        runCatching { SyncScheduler.schedulePeriodic(this) }
    }
}
