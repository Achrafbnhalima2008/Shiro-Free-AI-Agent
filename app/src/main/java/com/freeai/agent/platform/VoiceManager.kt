package com.freeai.agent.platform

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.freeai.agent.data.model.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

class VoiceManager(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var onSpeechCompletedCallback: (() -> Unit)? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    init {
        initTts()
    }

    private fun initTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                        val cb = onSpeechCompletedCallback
                        onSpeechCompletedCallback = null
                        if (cb != null) {
                            mainHandler.post { cb() }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                        val cb = onSpeechCompletedCallback
                        onSpeechCompletedCallback = null
                        if (cb != null) {
                            mainHandler.post { cb() }
                        }
                    }
                })
            }
        }
    }

    fun isSpeechRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(
        language: AppLanguage,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        mainHandler.post {
            stopSpeaking()
            if (!isSpeechRecognitionAvailable()) {
                onError(
                    if (language == AppLanguage.AR) {
                        "خدمة التعرف على الصوت غير متوفرة على هذا الجهاز."
                    } else {
                        "Speech recognition service is not available on this device."
                    }
                )
                return@post
            }

            try {
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            _isListening.value = true
                            _partialTranscript.value = ""
                        }

                        override fun onBeginningOfSpeech() {}
                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}
                        override fun onEndOfSpeech() {
                            _isListening.value = false
                        }

                        override fun onError(error: Int) {
                            _isListening.value = false
                            _partialTranscript.value = ""
                            val msg = mapSpeechError(error, language)
                            onError(msg)
                        }

                        override fun onResults(results: Bundle?) {
                            _isListening.value = false
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val text = matches?.firstOrNull()?.trim().orEmpty()
                            _partialTranscript.value = ""
                            if (text.isNotEmpty()) {
                                onResult(text)
                            } else {
                                onError(
                                    if (language == AppLanguage.AR) "لم ألتقط صوتاً واضحاً، حاول مجدداً."
                                    else "No clear speech detected, please try again."
                                )
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            val partial = partialResults
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                .orEmpty()
                            if (partial.isNotBlank()) {
                                _partialTranscript.value = partial
                            }
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }

                val langTag = if (language == AppLanguage.AR) "ar-SA" else "en-US"
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                speechRecognizer?.startListening(intent)
                _isListening.value = true
            } catch (e: Exception) {
                _isListening.value = false
                onError(e.message ?: "Voice recognition error")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
            _isListening.value = false
            _partialTranscript.value = ""
        }
    }

    fun speak(
        text: String,
        preferredLanguage: AppLanguage,
        onDone: (() -> Unit)? = null
    ) {
        val cleanText = cleanForSpeech(text)
        if (cleanText.isBlank()) {
            onDone?.invoke()
            return
        }
        mainHandler.post {
            val engine = tts
            if (!ttsReady || engine == null) {
                onDone?.invoke()
                return@post
            }

            val containsArabic = cleanText.any { it in '\u0600'..'\u06FF' }
            val locale = when {
                containsArabic -> Locale("ar")
                preferredLanguage == AppLanguage.AR -> Locale("ar")
                else -> Locale.US
            }
            val result = engine.setLanguage(locale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.language = Locale.getDefault()
            }

            onSpeechCompletedCallback = onDone
            _isSpeaking.value = true
            engine.speak(
                cleanText.take(2500),
                TextToSpeech.QUEUE_FLUSH,
                null,
                UUID.randomUUID().toString()
            )
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            onSpeechCompletedCallback = null
            try {
                tts?.stop()
            } catch (_: Exception) {
            }
            _isSpeaking.value = false
        }
    }

    fun release() {
        stopListening()
        stopSpeaking()
        mainHandler.post {
            speechRecognizer?.destroy()
            speechRecognizer = null
            tts?.shutdown()
            tts = null
        }
    }

    private fun cleanForSpeech(raw: String): String {
        return raw
            .replace(Regex("```[\\s\\S]*?```"), " كود برمجي ")
            .replace(Regex("[*_`#~>]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun mapSpeechError(code: Int, language: AppLanguage): String {
        val ar = language == AppLanguage.AR
        return when (code) {
            SpeechRecognizer.ERROR_AUDIO -> if (ar) "مشكلة في تسجيل الصوت" else "Audio recording error"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> if (ar) "يرجى منح إذن الميكروفون أولاً" else "Microphone permission required"
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                if (ar) "تأكد من الاتصال بالإنترنت للتعرف الصوتي" else "Network error during speech recognition"
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                if (ar) "لم يتم سماع صوت واضح، اضغط للتحدث مجدداً" else "No speech heard, tap to speak again"
            else -> if (ar) "تعذر التعرف على الصوت (رمز $code)" else "Speech recognition error ($code)"
        }
    }
}
