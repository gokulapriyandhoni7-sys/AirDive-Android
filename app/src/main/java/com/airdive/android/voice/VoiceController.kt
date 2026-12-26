package com.airdive.android.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.content.ContextCompat
import java.util.Locale

class VoiceController(
    private val context: Context,
    private val onTranscriptReady: (String) -> Unit,
    private val onRmsChanged: (Float) -> Unit,
    private val onVoiceError: (String) -> Unit
) : TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var isListeningRequested = false

    val pcmAudioEngine = PcmAudioEngine()

    init {
        tts = TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.getDefault()
            ttsReady = true
        }
    }

    fun hasRecordPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || !ttsReady) return
        mainHandler.post {
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "airdive_${System.currentTimeMillis()}")
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            tts?.stop()
        }
        pcmAudioEngine.interruptPlayback()
    }

    fun startSpeechTurnListening() {
        if (!hasRecordPermission()) {
            onVoiceError("Microphone permission required for voice mode.")
            return
        }
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onVoiceError("Speech recognition service unavailable on this device.")
                return@post
            }
            isListeningRequested = true
            stopSpeaking()
            startRecognizerInternal()
        }
    }

    fun stopListening() {
        isListeningRequested = false
        pcmAudioEngine.stopCapture()
        mainHandler.post {
            runCatching { speechRecognizer?.stopListening() }
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
        }
    }

    fun release() {
        stopListening()
        pcmAudioEngine.releaseAll()
        mainHandler.post {
            runCatching { tts?.shutdown() }
            tts = null
            ttsReady = false
        }
    }

    private fun startRecognizerInternal() {
        runCatching { speechRecognizer?.destroy() }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                onRmsChanged(normalized)
            }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onError(error: Int) {
                onRmsChanged(0f)
                if (!isListeningRequested) return
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    mainHandler.postDelayed({
                        if (isListeningRequested) startRecognizerInternal()
                    }, 350L)
                } else {
                    isListeningRequested = false
                    onVoiceError("Speech recognizer error ($error)")
                }
            }

            override fun onResults(results: Bundle?) {
                onRmsChanged(0f)
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.firstOrNull()?.trim().orEmpty()
                if (spoken.isNotEmpty()) {
                    onTranscriptReady(spoken)
                }
                if (isListeningRequested) {
                    mainHandler.postDelayed({
                        if (isListeningRequested) startRecognizerInternal()
                    }, 450L)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        recognizer.startListening(intent)
    }
}
