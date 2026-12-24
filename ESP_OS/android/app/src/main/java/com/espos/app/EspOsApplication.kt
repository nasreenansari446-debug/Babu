package com.espos.app

import android.app.Application
import com.espos.communication.ConnectionManager
import com.espos.settings.SettingsManager
import com.espos.storage.AndroidLocalStore

class EspOsApplication : Application() {
    lateinit var settings: SettingsManager
        private set
    lateinit var localStore: AndroidLocalStore
        private set
    lateinit var connectionManager: ConnectionManager
        private set

    override fun onCreate() {
        super.onCreate()
        settings = SettingsManager(this)
        localStore = AndroidLocalStore(this)
        connectionManager = ConnectionManager(this, settings)
    }

    override fun onTerminate() {
        connectionManager.shutdown()
        super.onTerminate()
    }
}
