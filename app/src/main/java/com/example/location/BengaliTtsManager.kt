package com.example.location

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

private const val TTS_TAG = "BengaliTts"

enum class TtsVoiceStatus {
    INITIALIZING,
    READY_BENGALI,
    READY_DEFAULT_LOCALE,
    UNAVAILABLE
}

class BengaliTtsManager(context: Context) : TextToSpeech.OnInitListener {
    private val _status = MutableStateFlow(TtsVoiceStatus.INITIALIZING)
    val status: StateFlow<TtsVoiceStatus> = _status.asStateFlow()

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext, this)

    override fun onInit(initStatus: Int) {
        if (initStatus != TextToSpeech.SUCCESS) {
            Log.w(TTS_TAG, "TextToSpeech init failed with status $initStatus")
            _status.value = TtsVoiceStatus.UNAVAILABLE
            return
        }

        val bdLocale = Locale.Builder().setLanguage("bn").setRegion("BD").build()
        val bnLocale = Locale.Builder().setLanguage("bn").build()

        val bdResult = tts.setLanguage(bdLocale)
        if (bdResult != TextToSpeech.LANG_MISSING_DATA && bdResult != TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setSpeechRate(0.95f)
            _status.value = TtsVoiceStatus.READY_BENGALI
            Log.d(TTS_TAG, "Bengali (bn-BD) TTS ready")
            return
        }

        val bnResult = tts.setLanguage(bnLocale)
        if (bnResult != TextToSpeech.LANG_MISSING_DATA && bnResult != TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setSpeechRate(0.95f)
            _status.value = TtsVoiceStatus.READY_BENGALI
            Log.d(TTS_TAG, "Bengali (bn) TTS ready")
            return
        }

        Log.w(TTS_TAG, "Bengali TTS voice pack not installed on device; falling back to default locale")
        _status.value = TtsVoiceStatus.READY_DEFAULT_LOCALE
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        val current = _status.value
        if (current == TtsVoiceStatus.READY_BENGALI || current == TtsVoiceStatus.READY_DEFAULT_LOCALE) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "corridor_${System.currentTimeMillis()}")
        }
    }

    fun stop() {
        tts.stop()
    }

    fun shutdown() {
        tts.stop()
        tts.shutdown()
    }
}
