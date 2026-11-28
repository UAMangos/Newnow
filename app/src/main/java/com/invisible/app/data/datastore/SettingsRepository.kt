package com.invisible.app.data.datastore

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object SettingsRepository {

    private val Context.dataStore by preferencesDataStore(name = "invisible_prefs")

    private val FIRST_LAUNCH = booleanPreferencesKey("first_launch")
    private val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
    private val OPENCELLID_API_KEY = stringPreferencesKey("opencellid_api_key")

    fun isFirstLaunch(context: Context) = context.dataStore.data.map { prefs ->
        prefs[FIRST_LAUNCH] ?: true
    }

    suspend fun markFirstLaunchCompleted(context: Context) = context.dataStore.edit { prefs ->
        prefs[FIRST_LAUNCH] = false
    }

    fun getSoundEnabled(context: Context) = context.dataStore.data.map { prefs ->
        prefs[SOUND_ENABLED] ?: true
    }

    suspend fun setSoundEnabled(context: Context, enabled: Boolean) = context.dataStore.edit { prefs ->
        prefs[SOUND_ENABLED] = enabled
    }

    suspend fun getOpenCellIdKey(context: Context): String? =
        context.dataStore.data.first().let { prefs ->
            prefs[OPENCELLID_API_KEY]
        }

    suspend fun saveOpenCellIdKey(context: Context, key: String) = context.dataStore.edit { prefs ->
        prefs[OPENCELLID_API_KEY] = key
    }

    suspend fun clearOpenCellIdKey(context: Context) = context.dataStore.edit { prefs ->
        prefs.remove(OPENCELLID_API_KEY)
    }
}
