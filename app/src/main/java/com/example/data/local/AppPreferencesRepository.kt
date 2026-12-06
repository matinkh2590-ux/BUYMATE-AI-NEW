package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.buyMateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "buymate_preferences"
)

class AppPreferencesRepository(private val context: Context) {
    private object Keys {
        val AUTHORIZED_GATEWAY_URL = stringPreferencesKey("authorized_gateway_url")
    }

    val authorizedGatewayUrl: Flow<String> = context.buyMateDataStore.data
        .map { prefs -> prefs[Keys.AUTHORIZED_GATEWAY_URL].orEmpty() }

    suspend fun setAuthorizedGatewayUrl(url: String) {
        context.buyMateDataStore.edit { prefs ->
            val sanitized = url.trim()
            if (sanitized.isEmpty()) {
                prefs.remove(Keys.AUTHORIZED_GATEWAY_URL)
            } else {
                prefs[Keys.AUTHORIZED_GATEWAY_URL] = sanitized
            }
        }
    }
}
