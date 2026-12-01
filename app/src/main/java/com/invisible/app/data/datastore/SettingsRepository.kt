package com.invisible.app.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.invisibleDataStore: DataStore<Preferences> by preferencesDataStore(name = "invisible_prefs")

object SettingsRepository {

    private val OPENCELLID_API_KEY = stringPreferencesKey("opencellid_api_key")
    private val BUTTON_STYLE = stringPreferencesKey("button_style")

    /** Дизайн кнопок главного экрана: "3d" (объёмные, по умолчанию) или "neon" (светящиеся плитки). */
    fun buttonStyle(context: Context): Flow<String> =
        context.applicationContext.invisibleDataStore.data.map { prefs -> prefs[BUTTON_STYLE] ?: "3d" }

    suspend fun setButtonStyle(context: Context, style: String) {
        context.applicationContext.invisibleDataStore.edit { prefs -> prefs[BUTTON_STYLE] = style }
    }

    suspend fun getOpenCellIdKey(context: Context): String? =
        context.applicationContext.invisibleDataStore.data.first()[OPENCELLID_API_KEY]

    suspend fun saveOpenCellIdKey(context: Context, key: String) {
        context.applicationContext.invisibleDataStore.edit { prefs ->
            if (key.isBlank()) prefs.remove(OPENCELLID_API_KEY) else prefs[OPENCELLID_API_KEY] = key.trim()
        }
    }
}
