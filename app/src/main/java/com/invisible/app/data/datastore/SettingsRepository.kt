package com.invisible.app.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.invisibleDataStore: DataStore<Preferences> by preferencesDataStore(name = "invisible_prefs")

object SettingsRepository {

    private val OPENCELLID_API_KEY = stringPreferencesKey("opencellid_api_key")

    suspend fun getOpenCellIdKey(context: Context): String? =
        context.applicationContext.invisibleDataStore.data.first()[OPENCELLID_API_KEY]

    suspend fun saveOpenCellIdKey(context: Context, key: String) {
        context.applicationContext.invisibleDataStore.edit { prefs ->
            if (key.isBlank()) prefs.remove(OPENCELLID_API_KEY) else prefs[OPENCELLID_API_KEY] = key.trim()
        }
    }
}
