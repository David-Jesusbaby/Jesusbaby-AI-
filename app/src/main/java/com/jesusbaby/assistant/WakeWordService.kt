package com.jesusbaby.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

class WakeWordService : Service() {
    companion object {
        const val ACTION_WAKE_WORD = "com.jesusbaby.assistant.WAKE_WORD"
        const val EXTRA_HEARD = "heard"
        const val EXTRA_ENABLED = "enabled"
        private const val CHANNEL_ID = "jesusbaby_wake_word"
        private const val NOTIFICATION_ID = 1001
        private val WAKE_PATTERN = Regex("\\bjesus(?:\\s*)baby\\b", RegexOption.IGNORE_CASE)
    }

    private lateinit var recognizer: SpeechRecognizer
    private val mainHandler = Handler(Looper.getMainLooper())
    private var listening = false
    private var stopped = false
    private var wakeTriggered = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: android.os.Bundle?) {
                listening = true
            }

            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: android.os.Bundle?) = Unit
            override fun onPartialResults(partialResults: android.os.Bundle?) {
                checkWakeWord(partialResults)
            }

            override fun onResults(results: android.os.Bundle?) {
                listening = false
                checkWakeWord(results)
                restartListening()
            }

            override fun onError(error: Int) {
                listening = false
                if (!stopped && error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    restartListening()
                }
            }
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopped = intent?.getBooleanExtra(EXTRA_ENABLED, true)?.not() == true
        if (stopped) {
            stopSelf()
            return START_NOT_STICKY
        }
        restartListening()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopped = true
        mainHandler.removeCallbacksAndMessages(null)
        if (::recognizer.isInitialized) {
            recognizer.cancel()
            recognizer.destroy()
        }
        super.onDestroy()
    }

    private fun restartListening() {
        if (stopped || listening) return
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({ startListening() }, 350)
    }

    private fun startListening() {
        if (stopped || !SpeechRecognizer.isRecognitionAvailable(this)) return
        listening = true
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        try {
            recognizer.startListening(intent)
        } catch (_: Exception) {
            listening = false
            restartListening()
        }
    }

    private fun checkWakeWord(results: android.os.Bundle?) {
        if (wakeTriggered) return
        val matches = results
            ?.getStringArrayList(RecognizerIntent.EXTRA_RESULTS)
            ?: results?.getStringArrayList(RecognizerIntent.EXTRA_PARTIAL_RESULTS)
            ?: return
        val heard = matches.firstOrNull()?.trim() ?: return
        if (!WAKE_PATTERN.containsMatchIn(heard)) return

        val remainder = heard.replace(WAKE_PATTERN, "")
            .replace(Regex("^(?:[,.\\s]+)"), "")
            .replace(Regex("[,.\\s]+$"), "")
            .trim()
        val command = if (remainder.isBlank()) heard else remainder
        wakeTriggered = true
        listening = false
        recognizer.cancel()
        mainHandler.postDelayed({ wakeTriggered = false }, 3000)
        mainHandler.postDelayed({ restartListening() }, 1000)

        val launchIntent = Intent(this, MainActivity::class.java)
            .putExtra(EXTRA_HEARD, command)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        sendBroadcast(Intent(ACTION_WAKE_WORD).putExtra(EXTRA_HEARD, command))
        startActivity(launchIntent)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Jesusbaby wake word",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps wake-word detection active"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Jesusbaby is listening")
            .setContentText("Say “Jesusbaby” followed by a command")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()
    }
}
