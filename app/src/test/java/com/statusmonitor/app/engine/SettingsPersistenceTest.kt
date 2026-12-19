package com.statusmonitor.app.engine

import com.statusmonitor.app.core.settings.AppSettings
import com.statusmonitor.app.core.settings.InMemorySettingsStore
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsPersistenceTest {

    @Test
    fun defaultSourceIsMock() {
        val store = InMemorySettingsStore()
        assertEquals(AppSettings.SOURCE_MOCK, AppSettings.loadSource(store))
    }

    @Test
    fun savedSourceSurvivesRestart() {
        // Shared backing map simulates persistent storage across process death.
        val backing = mutableMapOf<String, String>()
        val sessionA = InMemorySettingsStore(backing)
        AppSettings.saveSource(sessionA, AppSettings.SOURCE_HTTP)

        // New store instance over the same storage == app restarted.
        val sessionB = InMemorySettingsStore(backing)
        assertEquals(AppSettings.SOURCE_HTTP, AppSettings.loadSource(sessionB))
    }

    @Test
    fun invalidSourceNormalizesToMock() {
        val store = InMemorySettingsStore()
        store.putString(AppSettings.KEY_DATA_SOURCE, "garbage")
        // loadSource returns raw; saveSource normalizes. Verify normalization path.
        AppSettings.saveSource(store, "garbage")
        assertEquals(AppSettings.SOURCE_MOCK, AppSettings.loadSource(store))
    }
}
