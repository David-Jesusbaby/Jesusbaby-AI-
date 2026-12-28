package com.jesusbaby.assistant

import android.Manifest
import android.app.Activity
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var tts: TextToSpeech
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var wakeToggle: Button
    private var ttsReady = false
    private var wakeWordEnabled = false
    private var pendingWakePermission = false
    private val listenCode = 1
    private val permissionCode = 2
    private val memory by lazy { getSharedPreferences("jesusbaby_memory", MODE_PRIVATE) }

    private val wakeWordReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val heard = intent?.getStringExtra(WakeWordService.EXTRA_HEARD) ?: return
            transcript.text = "“$heard”"
            status.text = "Wake word detected"
            handle(heard.lowercase(Locale.getDefault()))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#0B1020")

        val title = TextView(this).apply {
            text = "JESUSBABY"
            textSize = 14f
            letterSpacing = 0.18f
            setTextColor(Color.parseColor("#A5B4FC"))
            gravity = Gravity.CENTER
        }
        transcript = TextView(this).apply {
            text = "Ready"
            textSize = 16f
            setTextColor(Color.parseColor("#94A3B8"))
            gravity = Gravity.CENTER
            setPadding(24, 16, 24, 16)
        }
        status = TextView(this).apply {
            text = "Tap the button and speak"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(32, 32, 32, 32)
        }
        val talk = Button(this).apply {
            text = "🎤"
            textSize = 34f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#6366F1"))
            }
            elevation = 18f
            setOnClickListener { listen() }
        }
        wakeToggle = Button(this).apply {
            text = "START WAKE WORD"
            textSize = 14f
            setTextColor(Color.parseColor("#A5B4FC"))
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { listenForWakeWord() }
        }
        val hint = TextView(this).apply {
            text = "Try “open settings”, “remember my Wi-Fi is home”, or “draft a message”"
            textSize = 13f
            setTextColor(Color.parseColor("#64748B"))
            gravity = Gravity.CENTER
            setPadding(32, 24, 32, 24)
        }

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(48, 64, 48, 48)
                setBackgroundColor(Color.parseColor("#0B1020"))
                addView(title)
                addView(transcript)
                addView(status)
                addView(talk, 280, 280)
                addView(wakeToggle)
                addView(hint)
            })
        })

        tts = TextToSpeech(this) { result ->
            ttsReady = result == TextToSpeech.SUCCESS
        }
        registerWakeWordReceiver()
        intent?.getStringExtra(WakeWordService.EXTRA_HEARD)?.let { handle(it.lowercase(Locale.getDefault())) }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        intent?.getStringExtra(WakeWordService.EXTRA_HEARD)?.let { heard ->
            transcript.text = "“$heard”"
            handle(heard.lowercase(Locale.getDefault()))
        }
    }

    private fun listen() {
        pendingWakePermission = false
        requestPermissionsIfNeeded()
        if (hasMicrophonePermission()) startListening()
    }

    private fun listenForWakeWord() {
        pendingWakePermission = true
        requestPermissionsIfNeeded()
        if (hasMicrophonePermission()) toggleWakeWordListening()
    }

    private fun hasMicrophonePermission() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun requestPermissionsIfNeeded() {
        val permissions = mutableListOf<String>()
        if (!hasMicrophonePermission()) permissions.add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        if (permissions.isNotEmpty()) requestPermissions(permissions.toTypedArray(), permissionCode)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == permissionCode &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            if (pendingWakePermission) toggleWakeWordListening() else startListening()
        } else if (requestCode == permissionCode) {
            say("Microphone access is needed to hear your voice")
        }
    }

    private fun toggleWakeWordListening() {
        wakeWordEnabled = !wakeWordEnabled
        val intent = Intent(this, WakeWordService::class.java)
            .putExtra(WakeWordService.EXTRA_ENABLED, wakeWordEnabled)
        if (wakeWordEnabled) {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
            status.text = "Listening for “Jesusbaby”"
            wakeToggle.text = "STOP WAKE WORD"
        } else {
            stopService(intent)
            status.text = "Wake word listening stopped"
            wakeToggle.text = "START WAKE WORD"
        }
    }

    private fun registerWakeWordReceiver() {
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(wakeWordReceiver, IntentFilter(WakeWordService.ACTION_WAKE_WORD), RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(wakeWordReceiver, IntentFilter(WakeWordService.ACTION_WAKE_WORD))
        }
    }

    private fun startListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Jesusbaby is listening")
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        status.text = "Listening..."
        transcript.text = "Speak now"
        try {
            startActivityForResult(intent, listenCode)
        } catch (e: ActivityNotFoundException) {
            say("Please install or enable the Google app for speech recognition")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != listenCode) return
        if (resultCode != RESULT_OK) {
            say("Listening was cancelled")
            return
        }
        val heard = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
        if (heard.isNullOrBlank()) {
            say("I did not catch that. Please try again")
            return
        }
        transcript.text = "“$heard”"
        handle(heard.lowercase(Locale.getDefault()))
    }

    private fun handle(heard: String) {
        val command = heard
            .replace(Regex("^(hey |ok |okay )?jesus ?baby[, ]*"), "")
            .replace(Regex("[.!?]+$"), "")
            .trim()
        val chains = command.split(Regex("\\s+(?:and then|then|after that)\\s+", RegexOption.IGNORE_CASE))
        if (chains.size > 1) {
            runRoutine(chains)
            return
        }
        when {
            command.contains("enable ui automation") ||
                command.contains("enable accessibility") ||
                command.contains("open accessibility settings") -> openAccessibilitySettings()
            command.contains("settings") -> openSetting(command)
            command.startsWith("open ") -> openApp(command.removePrefix("open ").trim())
            command == "play" || command == "play music" -> play("")
            command.startsWith("play ") -> play(command.removePrefix("play ").removeSuffix(" on spotify").trim())
            command.contains("time") -> say("It is " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date()))
            command.contains("date") || command.contains("day is it") ->
                say("Today is " + SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(Date()))
            command.contains("hello") -> say("Hello, I am Jesusbaby. What can I do for you?")
            command.startsWith("search for ") || command.startsWith("search ") ->
                search(command.removePrefix("search for ").removePrefix("search ").trim())
            command.startsWith("remember ") -> remember(command.removePrefix("remember ").trim())
            command.startsWith("what do you remember") || command.startsWith("recall ") ->
                recall(command.removePrefix("what do you remember").removePrefix("recall").trim())
            command.startsWith("forget ") -> forget(command.removePrefix("forget ").trim())
            command.startsWith("draft ") -> draft(command)
            command.startsWith("tell me ") ->
                say(answerOffline(command.removePrefix("tell me ").trim()))
            command.startsWith("go home") -> accessibilityAction(AccessibilityAction.HOME)
            command.startsWith("go back") -> accessibilityAction(AccessibilityAction.BACK)
            command.startsWith("recent apps") || command.startsWith("show recents") ->
                accessibilityAction(AccessibilityAction.RECENTS)
            command.startsWith("notifications") || command.startsWith("show notifications") ->
                accessibilityAction(AccessibilityAction.NOTIFICATIONS)
            command.startsWith("quick settings") -> accessibilityAction(AccessibilityAction.QUICK_SETTINGS)
            command.startsWith("tap ") -> tapText(command.removePrefix("tap ").trim())
            else -> say(answerOffline(command))
        }
    }

    private fun runRoutine(commands: List<String>) {
        say("Running ${commands.size} steps")
        val handler = Handler(Looper.getMainLooper())
        commands.forEachIndexed { index, step ->
            handler.postDelayed({ handle(step.trim()) }, index * 700L)
        }
    }

    private fun remember(text: String) {
        val match = Regex("my\\s+(.+?)\\s+(?:is|=)\\s+(.+)", RegexOption.IGNORE_CASE).find(text)
        if (match != null) {
            val key = match.groupValues[1].trim().lowercase(Locale.getDefault())
            val value = match.groupValues[2].trim()
            memory.edit().putString(key, value).apply()
            say("I'll remember that")
        } else {
            memory.edit().putString("note_${System.currentTimeMillis()}", text).apply()
            say("Saved to local memory")
        }
    }

    private fun recall(subject: String) {
        val key = subject.trim().lowercase(Locale.getDefault()).replace(Regex("^about\\s+"), "")
        val direct = memory.all.entries.firstOrNull {
            it.key.lowercase(Locale.getDefault()) == key ||
                it.key.lowercase(Locale.getDefault()).contains(key)
        }
        if (direct != null) {
            say("${direct.key.replace('_', ' ')} is ${direct.value}")
        } else if (key.isBlank()) {
            val count = memory.all.size
            say(if (count == 0) "My local memory is empty" else "I remember $count items")
        } else {
            say("I don't remember anything about $subject")
        }
    }

    private fun forget(subject: String) {
        val key = subject.trim().lowercase(Locale.getDefault())
        val match = memory.all.keys.firstOrNull { it.lowercase(Locale.getDefault()).contains(key) }
        if (match != null) {
            memory.edit().remove(match).apply()
            say("Forgot $subject")
        } else {
            say("I could not find $subject in local memory")
        }
    }

    private fun draft(command: String) {
        val emailMatch = Regex("draft (?:an )?email(?: to (.+?))?(?: about (.+))?", RegexOption.IGNORE_CASE).find(command)
        if (emailMatch != null) {
            val recipient = emailMatch.groupValues[1]
            val subject = emailMatch.groupValues[2].ifBlank { "Draft" }
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:$recipient")
                putExtra(Intent.EXTRA_SUBJECT, subject)
            }
            say("Opening an email draft")
            startActivity(Intent.createChooser(intent, "Draft email"))
            return
        }
        val messageMatch = Regex("draft (?:a )?message(?: to (.+?))?(?: saying (.+))?", RegexOption.IGNORE_CASE).find(command)
        if (messageMatch != null) {
            val recipient = messageMatch.groupValues[1]
            val text = messageMatch.groupValues[2]
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("smsto:$recipient")
                putExtra("sms_body", text)
            }
            say("Opening a message draft")
            startActivity(intent)
            return
        }
        say("Use “draft a message to Alex saying hello” or “draft an email about meeting”")
    }

    private fun answerOffline(question: String): String {
        val knowledge = mapOf(
            "capital of france" to "The capital of France is Paris.",
            "capital of nigeria" to "The capital of Nigeria is Abuja.",
            "what is water" to "Water is a clear liquid with the chemical formula H2O.",
            "who am i" to "You are the person using this phone.",
            "what can you do" to "I can open apps, control the interface, change system settings, remember notes, run routines, and draft messages."
        )
        val answer = knowledge.entries.firstOrNull { question.contains(it.key) }?.value
        return answer ?: "I don't know that from my offline knowledge yet"
    }

    private fun openSetting(command: String) {
        val action = when {
            command.contains("wifi") || command.contains("wi-fi") -> Settings.ACTION_WIFI_SETTINGS
            command.contains("bluetooth") -> Settings.ACTION_BLUETOOTH_SETTINGS
            command.contains("location") -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            command.contains("display") || command.contains("brightness") -> Settings.ACTION_DISPLAY_SETTINGS
            command.contains("sound") || command.contains("audio") -> Settings.ACTION_SOUND_SETTINGS
            command.contains("battery") -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            command.contains("accessibility") -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            command.contains("apps") || command.contains("applications") -> Settings.ACTION_APPLICATION_SETTINGS
            command.contains("notifications") -> Settings.ACTION_APP_NOTIFICATION_SETTINGS
            command.contains("airplane") -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action)
        if (command.contains("notification") && action == Settings.ACTION_APP_NOTIFICATION_SETTINGS) {
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        say("Opening settings")
        startActivity(intent)
    }

    private fun openAccessibilitySettings() {
        say("Opening Accessibility settings")
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun openApp(name: String) {
        val wanted = name.replace(" ", "")
        val apps = packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            0
        ).map { it.loadLabel(packageManager).toString().lowercase(Locale.getDefault()) to it.activityInfo.packageName }
        val match = apps.firstOrNull { it.first.replace(" ", "") == wanted }
            ?: apps.firstOrNull { it.first.replace(" ", "").contains(wanted) }
        val intent = match?.let { packageManager.getLaunchIntentForPackage(it.second) }
        if (intent == null) {
            say("I could not find $name")
            return
        }
        say("Opening $name")
        startActivity(intent)
    }

    private fun search(query: String) {
        if (query.isBlank()) {
            say("What would you like me to search for?")
            return
        }
        val intent = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query)
        say("Searching for $query")
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            say("I could not find a search app")
        }
    }

    private fun play(song: String) {
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .putExtra(SearchManager.QUERY, song)
        say(if (song.isEmpty()) "Playing music" else "Playing $song")
        try {
            startActivity(Intent(intent).setPackage("com.spotify.music"))
        } catch (e: ActivityNotFoundException) {
            try {
                startActivity(intent)
            } catch (e2: ActivityNotFoundException) {
                say("I could not find a music app")
            }
        }
    }

    private fun accessibilityAction(action: AccessibilityAction) {
        val success = JesusbabyAccessibilityService.perform(action)
        if (success) say("Done") else say("Enable UI automation for Jesusbaby in Accessibility settings")
    }

    private fun tapText(label: String) {
        val service = JesusbabyAccessibilityService.instance
        if (service == null) {
            say("Enable UI automation for Jesusbaby in Accessibility settings")
            return
        }
        if (service.tapText(label)) say("Tapped $label") else say("I could not find $label")
    }

    private fun say(message: String) {
        status.text = message
        if (ttsReady) {
            tts.stop()
            tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "jesusbaby")
        }
    }

    override fun onDestroy() {
        unregisterReceiver(wakeWordReceiver)
        tts.shutdown()
        super.onDestroy()
    }
}
