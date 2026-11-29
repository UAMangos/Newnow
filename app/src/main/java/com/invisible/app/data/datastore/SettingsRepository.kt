package com.invisible.app.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.invisibleDataStore: DataStore<Preferences> by preferencesDataStore(name = "invisible_prefs")

object SettingsRepository {

    private val FIRST_LAUNCH = booleanPreferencesKey("first_launch")
    private val OPENCELLID_API_KEY = stringPreferencesKey("opencellid_api_key")

    fun isFirstLaunch(context: Context): Flow<Boolean> =
        context.applicationContext.invisibleDataStore.data.map { prefs -> prefs[FIRST_LAUNCH] ?: true }

    suspend fun markFirstLaunchCompleted(context: Context) {
        context.applicationContext.invisibleDataStore.edit { prefs -> prefs[FIRST_LAUNCH] = false }
    }

    suspend fun getOpenCellIdKey(context: Context): String? =
        context.applicationContext.invisibleDataStore.data.first()[OPENCELLID_API_KEY]

    suspend fun saveOpenCellIdKey(context: Context, key: String) {
        context.applicationContext.invisibleDataStore.edit { prefs ->
            if (key.isBlank()) prefs.remove(OPENCELLID_API_KEY) else prefs[OPENCELLID_API_KEY] = key.trim()
        }
    }
}
