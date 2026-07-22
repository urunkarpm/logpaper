package com.yourapp.hinglishai

import android.app.Application
import com.yourapp.hinglishai.data.local.AppDatabase
import com.yourapp.hinglishai.utils.PreferencesManager

/**
 * Application class for HinglishAI Keyboard.
 * Initializes app-wide dependencies like database and preferences.
 */
class HinglishApplication : Application() {

    // Lazy-initialized database instance
    val database: AppDatabase by lazy {
        AppDatabase.getDatabase(this)
    }

    // Lazy-initialized preferences manager
    val preferencesManager: PreferencesManager by lazy {
        PreferencesManager(this)
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onTerminate() {
        super.onTerminate()
        // Clean up database connection
        AppDatabase.closeDatabase()
    }

    companion object {
        lateinit var instance: HinglishApplication
            private set

        /**
         * Get the application instance.
         * Make sure to call this only after application is created.
         */
        fun getInstance(): HinglishApplication {
            return instance
        }
    }
}
