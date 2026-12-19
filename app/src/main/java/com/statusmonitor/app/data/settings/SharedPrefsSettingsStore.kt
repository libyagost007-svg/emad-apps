package com.statusmonitor.app.data.settings

import android.content.Context
import com.statusmonitor.app.core.settings.SettingsStore

/** SharedPreferences-backed [SettingsStore]. Values persist across process
 *  death and app restarts. */
class SharedPrefsSettingsStore(context: Context) : SettingsStore {
    private val prefs =
        context.applicationContext.getSharedPreferences("status_monitor_prefs", Context.MODE_PRIVATE)

    override fun getString(key: String, default: String): String =
        prefs.getString(key, default) ?: default

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }
}
