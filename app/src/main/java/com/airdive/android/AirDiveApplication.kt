package com.airdive.android

import android.app.Application
import com.airdive.android.data.SessionLogStore
import com.airdive.android.data.SettingsRepository
import com.airdive.android.service.AgentOrchestrator

class AirDiveApplication : Application() {

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var sessionLogStore: SessionLogStore
        private set

    lateinit var orchestrator: AgentOrchestrator
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        sessionLogStore = SessionLogStore()
        orchestrator = AgentOrchestrator(this, settingsRepository, sessionLogStore)
    }

    override fun onTerminate() {
        orchestrator.shutdown()
        super.onTerminate()
    }
}
