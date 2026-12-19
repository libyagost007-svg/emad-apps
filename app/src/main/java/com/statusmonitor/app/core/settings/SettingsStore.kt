package com.statusmonitor.app.core.settings

/**
 * Minimal key/value persistence seam. Pure interface so the settings logic is
 * unit-testable without Android (see [InMemorySettingsStore]); the Android app
 * backs it with SharedPreferences.
 */
interface SettingsStore {
    fun getString(key: String, default: String): String
    fun putString(key: String, value: String)
}

/** In-memory implementation. The backing map can be shared between two
 *  instances in a test to simulate an app restart over persistent storage. */
class InMemorySettingsStore(
    private val backing: MutableMap<String, String> = mutableMapOf(),
) : SettingsStore {
    override fun getString(key: String, default: String): String = backing[key] ?: default
    override fun putString(key: String, value: String) { backing[key] = value }
}

/** Keys and codec for persisted app settings. Pure — safe to unit-test. */
object AppSettings {
    const val KEY_DATA_SOURCE = "data_source"
    const val SOURCE_MOCK = "mock"
    const val SOURCE_HTTP = "http"

    fun loadSource(store: SettingsStore): String =
        store.getString(KEY_DATA_SOURCE, SOURCE_MOCK)

    fun saveSource(store: SettingsStore, sourceId: String) {
        val normalized = if (sourceId == SOURCE_HTTP) SOURCE_HTTP else SOURCE_MOCK
        store.putString(KEY_DATA_SOURCE, normalized)
    }
}
