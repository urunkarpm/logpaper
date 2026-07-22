package com.yourapp.hinglishai.utils

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * PreferencesManager handles secure storage of user preferences using DataStore.
 * Stores API keys, provider selection, and theme settings.
 * 
 * Note: For production, API keys should be encrypted using Android Keystore before storing.
 */
class PreferencesManager(private val context: Context) {

    private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "hinglish_ai_prefs")

    // Preference keys
    companion object {
        val API_KEY = stringPreferencesKey("api_key")
        val API_PROVIDER = stringPreferencesKey("api_provider")
        val API_URL = stringPreferencesKey("api_url")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val KEYBOARD_ENABLED = booleanPreferencesKey("keyboard_enabled")
    }

    /**
     * Save API key securely.
     * In production, encrypt the API key before saving.
     */
    suspend fun saveApiKey(apiKey: String) {
        context.dataStore.edit { preferences ->
            preferences[API_KEY] = apiKey
        }
    }

    /**
     * Get API key as a Flow.
     */
    val apiKeyFlow: Flow<String?> = context.dataStore.data.map { preferences ->
        preferences[API_KEY]
    }

    /**
     * Get API key synchronously (use with caution, prefer flow).
     */
    suspend fun getApiKey(): String? {
        return context.dataStore.data.map { preferences ->
            preferences[API_KEY]
        }.firstOrNull()
    }

    /**
     * Save AI provider selection (OpenAI, Gemini, Groq).
     */
    suspend fun saveApiProvider(provider: String) {
        context.dataStore.edit { preferences ->
            preferences[API_PROVIDER] = provider
        }
    }

    /**
     * Get AI provider as a Flow.
     */
    val apiProviderFlow: Flow<String?> = context.dataStore.data.map { preferences ->
        preferences[API_PROVIDER]
    }

    /**
     * Get AI provider synchronously.
     */
    suspend fun getApiProvider(): String? {
        return context.dataStore.data.map { preferences ->
            preferences[API_PROVIDER]
        }.firstOrNull()
    }

    /**
     * Save custom API URL.
     */
    suspend fun saveApiUrl(url: String) {
        context.dataStore.edit { preferences ->
            preferences[API_URL] = url
        }
    }

    /**
     * Get API URL as a Flow.
     */
    val apiUrlFlow: Flow<String?> = context.dataStore.data.map { preferences ->
        preferences[API_URL]
    }

    /**
     * Get API URL synchronously.
     */
    suspend fun getApiUrl(): String? {
        return context.dataStore.data.map { preferences ->
            preferences[API_URL]
        }.firstOrNull()
    }

    /**
     * Save dark theme preference.
     */
    suspend fun saveDarkTheme(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[DARK_THEME] = enabled
        }
    }

    /**
     * Get dark theme preference as a Flow.
     */
    val darkThemeFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[DARK_THEME] ?: false
    }

    /**
     * Get dark theme preference synchronously.
     */
    suspend fun isDarkThemeEnabled(): Boolean {
        return context.dataStore.data.map { preferences ->
            preferences[DARK_THEME] ?: false
        }.firstOrNull() ?: false
    }

    /**
     * Save keyboard enabled state.
     */
    suspend fun saveKeyboardEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEYBOARD_ENABLED] = enabled
        }
    }

    /**
     * Get keyboard enabled state as a Flow.
     */
    val keyboardEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEYBOARD_ENABLED] ?: false
    }

    /**
     * Clear all preferences (for logout/reset).
     */
    suspend fun clearAll() {
        context.dataStore.edit { preferences ->
            preferences.clear()
        }
    }
}
