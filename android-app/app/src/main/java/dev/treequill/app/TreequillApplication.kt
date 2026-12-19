package dev.treequill.app

import android.app.Application
import dev.treequill.app.core.NotificationHelper
import dev.treequill.app.core.SessionStore
import dev.treequill.app.data.SupabaseClient
import dev.treequill.app.data.TreequillLocalDb
import dev.treequill.app.data.TreequillRepository

class AppContainer(application: Application) {
    val sessionStore = SessionStore(application)
    val localDb = TreequillLocalDb(application)
    val supabaseClient = SupabaseClient(application, sessionStore)
    val repository = TreequillRepository(application, sessionStore, supabaseClient, localDb)
}

class TreequillApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
        container = AppContainer(this)
    }
}
