package com.hinata.ai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView
    private lateinit var etCommand: EditText
    private lateinit var etApiKey: EditText
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val micPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceInput() else reply("Microphone permission is needed to hear you.")
    }

    private val voiceLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) {
                etCommand.setText(spoken)
                handleInput(spoken)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        tvLog = findViewById(R.id.tvLog)
        etCommand = findViewById(R.id.etCommand)
        etApiKey = findViewById(R.id.etApiKey)

        tts = TextToSpeech(this, this)

        val prefs = getSharedPreferences("hinata_prefs", MODE_PRIVATE)
        etApiKey.setText(prefs.getString("gemini_key", ""))

        findViewById<Button>(R.id.btnListen).setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED
            ) {
                startVoiceInput()
            } else {
                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }

        findViewById<Button>(R.id.btnRun).setOnClickListener {
            val cmd = etCommand.text.toString().trim()
            if (cmd.isNotEmpty()) handleInput(cmd)
        }

        findViewById<Button>(R.id.btnSaveKey).setOnClickListener {
            prefs.edit().putString("gemini_key", etApiKey.text.toString().trim()).apply()
            reply("API key saved securely on this device.")
        }

        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            tts?.language = Locale("bn", "BD")
        }
    }

    private fun startVoiceInput() {
        tvStatus.text = "Status: Listening..."
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say 'Hinata' and your command...")
        }
        voiceLauncher.launch(intent)
    }

    private fun handleInput(raw: String) {
        val lower = raw.lowercase(Locale.getDefault()).trim()
        if (lower == "hinata" || lower == "হিনাতা") {
            reply("Yes! I'm listening. What would you like me to do?")
            return
        }
        val cleaned = lower
            .removePrefix("hinata,")
            .removePrefix("hinata")
            .removePrefix("হিনাতা,")
            .removePrefix("হিনাতা")
            .trim()

        when {
            cleaned.contains("youtube") && (cleaned.contains("search") || cleaned.contains("সার্চ")) -> {
                val query = extractQuery(cleaned)
                searchYouTube(query)
            }
            cleaned.contains("open youtube") || cleaned.contains("youtube খোলো") -> {
                openAppByName("youtube", "com.google.android.youtube")
            }
            cleaned.contains("whatsapp") && (cleaned.contains("message") || cleaned.contains("মেসেজ") || cleaned.contains("লিখো")) -> {
                confirmWhatsAppMessage(raw)
            }
            cleaned.startsWith("open ") || cleaned.endsWith(" খোলো") -> {
                val target = cleaned.removePrefix("open ").removeSuffix(" খোলো").trim()
                openAppByName(target, null)
            }
            cleaned.contains("scroll down") || cleaned.contains("নিচে") -> {
                val ok = HinataAccessibilityService.instance?.scrollScreen(true) == true
                reply(if (ok) "Scrolling down." else "Please enable Accessibility Service first.")
            }
            cleaned.contains("scroll up") || cleaned.contains("উপরে") -> {
                val ok = HinataAccessibilityService.instance?.scrollScreen(false) == true
                reply(if (ok) "Scrolling up." else "Please enable Accessibility Service first.")
            }
            cleaned.contains("go back") || cleaned.contains("back") || cleaned.contains("পেছনে") -> {
                val ok = HinataAccessibilityService.instance?.goBack() == true
                reply(if (ok) "Going back." else "Please enable Accessibility Service first.")
            }
            cleaned.contains("home") || cleaned.contains("হোম") -> {
                val ok = HinataAccessibilityService.instance?.goHome() == true
                reply(if (ok) "Going to home screen." else "Please enable Accessibility Service first.")
            }
            cleaned.contains("how are you") || cleaned.contains("কেমন আছ") -> {
                reply("I'm doing well! What would you like me to do?")
            }
            else -> {
                reply("I heard: $raw. For full AI chat, add your API key or use a voice command.")
            }
        }
    }

    private fun extractQuery(text: String): String {
        return text
            .replace("youtube-এ", "")
            .replace("youtube এ", "")
            .replace("youtube", "")
            .replace("সার্চ করো", "")
            .replace("সার্চ", "")
            .replace("search", "")
            .trim()
    }

    private fun searchYouTube(query: String) {
        reply("Searching on YouTube for $query.")
        val intent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra("query", query)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            val uri = Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(query)}")
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        }
    }

    private fun openAppByName(name: String, fallbackPkg: String?) {
        val pm = packageManager
        val matched = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .firstOrNull { pm.getApplicationLabel(it).toString().lowercase().contains(name) }
        val launchIntent = matched?.let { pm.getLaunchIntentForPackage(it.packageName) }
            ?: fallbackPkg?.let { pm.getLaunchIntentForPackage(it) }
        if (launchIntent != null) {
            reply("Sure! Opening $name now.")
            startActivity(launchIntent)
        } else {
            reply("I couldn't find $name on this phone.")
        }
    }

    private fun confirmWhatsAppMessage(raw: String) {
        AlertDialog.Builder(this)
            .setTitle("Confirm WhatsApp Message")
            .setMessage("Do you want to open WhatsApp with this request?\n\n$raw")
            .setPositiveButton("Confirm & Open") { _, _ ->
                openAppByName("whatsapp", "com.whatsapp")
            }
            .setNegativeButton("Cancel") { _, _ ->
                reply("Cancelled. No message was sent.")
            }
            .show()
    }

    private fun reply(message: String) {
        tvStatus.text = "Status: Ready"
        tvLog.text = "Hinata: $message"
        if (ttsReady) {
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "hinata_utt")
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
