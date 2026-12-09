package com.fossdown

import android.app.Application
import com.fossdown.data.AppDatabase
import com.fossdown.data.EventRepository
import com.fossdown.data.UserPreferencesRepository
import com.fossdown.notifications.NotificationHelper
import com.fossdown.update.ApkInstaller
import com.fossdown.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FossdownApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var repository: EventRepository
        private set

    lateinit var userPreferences: UserPreferencesRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val db = AppDatabase.get(this)
        repository = EventRepository(db.eventDao())
        userPreferences = UserPreferencesRepository(this)
        NotificationHelper.createChannels(this)
        appScope.launch {
            ApkInstaller.clearCachedUpdates(this@FossdownApp)
            NotificationHelper.checkAndSchedule(this@FossdownApp)
            WidgetUpdater.refreshAllSuspend(this@FossdownApp)
        }
    }
}
