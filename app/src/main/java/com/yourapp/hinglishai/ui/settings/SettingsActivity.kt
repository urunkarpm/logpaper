package com.yourapp.hinglishai.ui.settings

import android.content.Context
import android.inputmethodservice.InputMethodManager
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.switchmaterial.SwitchMaterial
import com.yourapp.hinglishai.R
import com.yourapp.hinglishai.data.local.AppDatabase
import com.yourapp.hinglishai.ui.stats.StatsActivity
import com.yourapp.hinglishai.utils.PreferencesManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Settings Activity for HinglishAI Keyboard.
 * Allows users to configure API keys, providers, and theme settings.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var preferencesManager: PreferencesManager
    private lateinit var database: AppDatabase

    // UI Components
    private lateinit var providerSpinner: Spinner
    private lateinit var apiKeyInput: EditText
    private lateinit var apiUrlInput: EditText
    private lateinit var darkThemeSwitch: SwitchMaterial
    private lateinit var statsButton: Button
    private lateinit var enableKeyboardButton: Button
    private lateinit var selectKeyboardButton: Button
    private lateinit var saveSettingsButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        // Initialize dependencies
        preferencesManager = PreferencesManager(this)
        database = AppDatabase.getDatabase(this)

        // Initialize UI components
        initViews()

        // Load saved settings
        loadSavedSettings()

        // Setup click listeners
        setupListeners()
    }

    /**
     * Initialize view references.
     */
    private fun initViews() {
        providerSpinner = findViewById(R.id.provider_spinner)
        apiKeyInput = findViewById(R.id.api_key_input)
        apiUrlInput = findViewById(R.id.api_url_input)
        darkThemeSwitch = findViewById(R.id.dark_theme_switch)
        statsButton = findViewById(R.id.stats_button)
        enableKeyboardButton = findViewById(R.id.enable_keyboard_button)
        selectKeyboardButton = findViewById(R.id.select_keyboard_button)
        saveSettingsButton = findViewById(R.id.save_settings_button)
    }

    /**
     * Load saved settings from DataStore.
     */
    private fun loadSavedSettings() {
        lifecycleScope.launch {
            // Load API key
            val apiKey = preferencesManager.getApiKey()
            apiKeyInput.setText(apiKey ?: "")

            // Load API provider
            val provider = preferencesManager.getApiProvider()
            val providerIndex = when (provider) {
                "Gemini" -> 1
                "Groq" -> 2
                else -> 0 // OpenAI
            }
            providerSpinner.setSelection(providerIndex)

            // Load API URL
            val apiUrl = preferencesManager.getApiUrl()
            apiUrlInput.setText(apiUrl ?: "")

            // Load theme preference
            val isDarkTheme = preferencesManager.isDarkThemeEnabled()
            darkThemeSwitch.isChecked = isDarkTheme
            applyTheme(isDarkTheme)
        }
    }

    /**
     * Setup click listeners for buttons.
     */
    private fun setupListeners() {
        // Stats button - navigate to stats screen
        statsButton.setOnClickListener {
            startActivity(android.content.Intent(this, StatsActivity::class.java))
        }

        // Enable keyboard button - open input method settings
        enableKeyboardButton.setOnClickListener {
            openInputMethodSettings()
        }

        // Select keyboard button - show input method picker
        selectKeyboardButton.setOnClickListener {
            showInputMethodPicker()
        }

        // Save settings button
        saveSettingsButton.setOnClickListener {
            saveSettings()
        }
    }

    /**
     * Save all settings to DataStore.
     */
    private fun saveSettings() {
        val apiKey = apiKeyInput.text.toString().trim()
        val apiUrl = apiUrlInput.text.toString().trim()
        val selectedProvider = providerSpinner.selectedItem.toString()
        val isDarkTheme = darkThemeSwitch.isChecked

        if (apiKey.isEmpty()) {
            Toast.makeText(this, R.string.api_key_required, Toast.LENGTH_LONG).show()
            return
        }

        lifecycleScope.launch {
            try {
                // Save all settings
                preferencesManager.saveApiKey(apiKey)
                preferencesManager.saveApiProvider(selectedProvider)
                preferencesManager.saveApiUrl(apiUrl)
                preferencesManager.saveDarkTheme(isDarkTheme)

                // Apply theme
                applyTheme(isDarkTheme)

                Toast.makeText(this@SettingsActivity, R.string.settings_saved, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(this@SettingsActivity, "Error saving settings", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Apply theme based on user preference.
     */
    private fun applyTheme(isDarkTheme: Boolean) {
        // Theme will be applied on next app launch
        // For now, we just store the preference
    }

    /**
     * Open system input method settings to enable keyboard.
     */
    private fun openInputMethodSettings() {
        try {
            val intent = android.content.Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
            startActivity(intent)
            Toast.makeText(this, "Enable 'HinglishAI Keyboard' from the list", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Could not open settings", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Show input method picker dialog.
     */
    private fun showInputMethodPicker() {
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        } catch (e: Exception) {
            e.printStackTrace()
            // Fallback: open settings
            openInputMethodSettings()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // Clean up database connection
        AppDatabase.closeDatabase()
    }
}
