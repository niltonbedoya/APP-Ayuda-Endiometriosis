package com.ayudaendo.app.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.ayudaendo.app.domain.port.ReminderSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Holds only the reminder toggle: no health data lives in preferences. */
class DataStoreReminderSettings(private val store: DataStore<Preferences>) : ReminderSettings {
    override val enabled: Flow<Boolean> = store.data.map { it[REMINDER_ENABLED] ?: false }

    override suspend fun setEnabled(enabled: Boolean) {
        store.edit { it[REMINDER_ENABLED] = enabled }
    }

    override suspend fun clear() {
        store.edit { it.clear() }
    }

    private companion object {
        val REMINDER_ENABLED = booleanPreferencesKey("daily_reminder_enabled")
    }
}
