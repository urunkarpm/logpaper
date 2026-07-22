package com.yourapp.hinglishai.service

import android.inputmethodservice.InputMethodService
import android.inputmethodservice.Keyboard
import android.inputmethodservice.KeyboardView
import android.os.Vibrator
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.LifecycleCoroutineScope
import androidx.lifecycle.lifecycleScope
import com.yourapp.hinglishai.R
import com.yourapp.hinglishai.data.local.AppDatabase
import com.yourapp.hinglishai.utils.PreferencesManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Main InputMethodService for HinglishAI Keyboard.
 * Handles keyboard rendering, key presses, and AI-powered suggestions.
 */
class HinglishImeService : InputMethodService(), KeyboardView.OnKeyboardActionListener {

    // Keyboard view and related UI components
    private var keyboardView: KeyboardView? = null
    private var candidateContainer: LinearLayout? = null
    private var currentKeyboard: Keyboard? = null
    
    // Keyboard state
    private var isCapsLock = false
    private var isSymbolsKeyboard = false
    private var vibrator: Vibrator? = null
    
    // Database and preferences
    private lateinit var database: AppDatabase
    private lateinit var preferencesManager: PreferencesManager
    
    // Auto-suggest debounce job
    private var suggestJob: Job? = null
    
    // Current input connection
    private val inputConnection
        get() = currentInputConnection

    override fun onCreate() {
        super.onCreate()
        // Initialize database and preferences
        database = AppDatabase.getDatabase(this)
        preferencesManager = PreferencesManager(this)
        vibrator = getSystemService(VIBRATOR_SERVICE) as Vibrator
    }

    override fun onCreateInputView(): View {
        // Inflate the keyboard layout
        val view = layoutInflater.inflate(R.layout.keyboard_view, null)
        
        // Get references to UI components
        keyboardView = view.findViewById(R.id.keyboard_view)
        candidateContainer = view.findViewById(R.id.candidate_container)
        
        // Setup keyboard view
        setupKeyboardView()
        
        // Load the QWERTY keyboard
        loadKeyboard(Keyboard(this, R.xml.qwerty))
        
        return view
    }

    /**
     * Setup the custom keyboard view with listeners and configurations.
     */
    private fun setupKeyboardView() {
        keyboardView?.apply {
            setOnKeyboardActionListener(this@HinglishImeService)
            isPreviewEnabled = true
            isEnabled = true
        }
    }

    /**
     * Load a keyboard layout.
     */
    private fun loadKeyboard(keyboard: Keyboard) {
        currentKeyboard = keyboard
        keyboardView?.keyboard = keyboard
    }

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        // Reset keyboard state when input starts
        isSymbolsKeyboard = false
        isCapsLock = false
        loadKeyboard(Keyboard(this, R.xml.qwerty))
    }

    // ========== OnKeyboardActionListener Implementation ==========

    override fun onPress(primaryCode: Int) {
        // Provide haptic feedback on key press
        vibrator?.vibrate(10)
    }

    override fun onRelease(primaryCode: Int) {
        // No action needed on release
    }

    override fun onKey(primaryCode: Int, keyCodes: IntArray?) {
        val inputConnection = currentInputConnection ?: return

        when (primaryCode) {
            Keyboard.KEYCODE_DELETE -> {
                // Handle backspace/delete
                inputConnection.deleteSurroundingText(1, 0)
            }
            
            Keyboard.KEYCODE_SHIFT -> {
                // Toggle caps lock
                isCapsLock = !isCapsLock
                toggleKeyboardCase()
            }
            
            Keyboard.KEYCODE_MODE_CHANGE -> {
                // Switch between letters and symbols
                isSymbolsKeyboard = !isSymbolsKeyboard
                if (isSymbolsKeyboard) {
                    loadKeyboard(Keyboard(this, R.xml.qwerty_symbols))
                } else {
                    loadKeyboard(if (isCapsLock) Keyboard(this, R.xml.qwerty_shift) else Keyboard(this, R.xml.qwerty))
                }
            }
            
            Keyboard.KEYCODE_DONE -> {
                // Handle done action
                inputConnection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                inputConnection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            }
            
            KEYCODE_AI_BUTTON -> {
                // Show AI assistant popup (to be implemented)
                showAiPopup()
            }
            
            KEYCODE_MIC_BUTTON -> {
                // Start voice input (long press handled separately)
                startVoiceInput()
            }
            
            in 0..255 -> {
                // Regular character key
                val char = primaryCode.toChar()
                val charToCommit = if (isCapsLock) char.uppercaseChar() else char.lowercaseChar()
                inputConnection.commitText(charToCommit.toString(), 1)
                
                // Track word frequency (increment after space/punctuation)
                trackWordFrequency(charToCommit.toString())
                
                // Schedule auto-suggest
                scheduleAutoSuggest()
            }
        }
    }

    override fun onText(text: CharSequence?) {
        // Handle text input (for multi-character keys)
        text?.let {
            currentInputConnection?.commitText(it, 1)
        }
    }

    override fun swipeRight() {
        // Swipe right - could be used for cursor movement
    }

    override fun swipeLeft() {
        // Swipe left - could be used for cursor movement
    }

    override fun swipeDown() {
        // Swipe down - could hide keyboard
        requestHideSelfView(0)
    }

    override fun swipeUp() {
        // Swipe up - could show shift/symbols
    }

    // ========== Helper Methods ==========

    /**
     * Toggle keyboard between uppercase and lowercase.
     */
    private fun toggleKeyboardCase() {
        if (!isSymbolsKeyboard) {
            val keyboardRes = if (isCapsLock) R.xml.qwerty_shift else R.xml.qwerty
            loadKeyboard(Keyboard(this, keyboardRes))
        }
    }

    /**
     * Show AI assistant popup for manual AI requests.
     */
    private fun showAiPopup() {
        Toast.makeText(this, "✨ AI Assistant - Coming Soon", Toast.LENGTH_SHORT).show()
        // TODO: Implement AI popup dialog
    }

    /**
     * Start voice input for Hindi/Marathi to Hinglish conversion.
     */
    private fun startVoiceInput() {
        Toast.makeText(this, getString(R.string.voice_listening), Toast.LENGTH_SHORT).show()
        // TODO: Implement voice recognition with Google Speech API
    }

    /**
     * Schedule auto-suggest after user pauses typing.
     */
    private fun scheduleAutoSuggest() {
        suggestJob?.cancel()
        suggestJob = lifecycleScope.launch {
            delay(500) // Wait 500ms after last keystroke
            fetchAiSuggestions()
        }
    }

    /**
     * Fetch AI-powered word suggestions.
     */
    private suspend fun fetchAiSuggestions() {
        try {
            // Get last 5 words from input
            val contextWords = getLastNWords(5)
            
            // TODO: Call AI API to get suggestions
            // For now, show placeholder suggestions
            showCandidateSuggestions(listOf("the", "and", "you"))
            
        } catch (e: Exception) {
            e.printStackTrace()
            // Fallback to basic suggestions
            showCandidateSuggestions(emptyList())
        }
    }

    /**
     * Get the last N words from the current input field.
     */
    private fun getLastNWords(n: Int): String {
        val textBeforeCursor = currentInputConnection?.getTextBeforeCursor(50, 0)?.toString() ?: ""
        return textBeforeCursor.split("\\s+".toRegex()).takeLast(n).joinToString(" ")
    }

    /**
     * Display candidate suggestions in the candidate bar.
     */
    private fun showCandidateSuggestions(suggestions: List<String>) {
        candidateContainer?.removeAllViews()
        
        suggestions.forEach { suggestion ->
            val textView = TextView(this).apply {
                text = suggestion
                textSize = 16f
                setPadding(16, 8, 16, 8)
                setOnClickListener {
                    commitSuggestion(suggestion)
                }
            }
            candidateContainer?.addView(textView)
        }
    }

    /**
     * Commit a suggested word to the input field.
     */
    private fun commitSuggestion(suggestion: String) {
        val inputConnection = currentInputConnection ?: return
        
        // Delete the last word
        val textBeforeCursor = inputConnection.getTextBeforeCursor(50, 0)?.toString() ?: ""
        val lastWordStart = textBeforeCursor.lastIndexOf(' ') + 1
        val charsToDelete = textBeforeCursor.length - lastWordStart
        
        if (charsToDelete > 0) {
            inputConnection.deleteSurroundingText(charsToDelete, 0)
        }
        
        // Commit the suggestion
        inputConnection.commitText("$suggestion ", 1)
        
        // Track word frequency
        trackWordFrequency(suggestion)
    }

    /**
     * Track word frequency in the database.
     */
    private fun trackWordFrequency(word: String) {
        lifecycleScope.launch {
            try {
                // Only track alphabetic words
                if (word.matches(Regex("[a-zA-Z]+"))) {
                    database.wordFrequencyDao().incrementWordCount(word.lowercase())
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    companion object {
        // Custom key codes
        const val KEYCODE_AI_BUTTON = -100
        const val KEYCODE_MIC_BUTTON = -101
    }
}
