package br.papito.launcher

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech

/** Ouve (reconhecimento de voz do Google, em português) e fala as respostas. */
class VoiceAssistant(private val act: Activity, private val listener: Listener) :
    RecognitionListener, TextToSpeech.OnInitListener {

    interface Listener {
        fun onListening()
        fun onRms(rms: Float)
        fun onPartial(text: String)
        fun onResult(text: String)
        fun onError(message: String)
    }

    private var recognizer: SpeechRecognizer? = null
    private val tts = TextToSpeech(act, this)
    private var ttsReady = false

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Text.PT
            ttsReady = true
        }
    }

    fun available(): Boolean = SpeechRecognizer.isRecognitionAvailable(act)

    fun recognizerIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, act.packageName)

    fun start() {
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(act).also {
            it.setRecognitionListener(this)
            recognizer = it
        }
        r.startListening(recognizerIntent())
    }

    fun cancel() {
        recognizer?.cancel()
    }

    fun speak(text: String) {
        if (ttsReady && text.isNotBlank()) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "papito")
    }

    fun stopSpeaking() {
        if (ttsReady) tts.stop()
    }

    fun destroy() {
        recognizer?.destroy()
        recognizer = null
        tts.shutdown()
    }

    // --- RecognitionListener ---
    override fun onReadyForSpeech(params: Bundle?) = listener.onListening()
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) = listener.onRms(rmsdB)
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onEvent(eventType: Int, params: Bundle?) {}

    override fun onError(error: Int) {
        val msg = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                "Não ouvi nada. Toca no microfone e fala de novo."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                "Sem internet para entender a voz. Confere o Wi-Fi ou o roteador do celular."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                "Preciso de permissão para usar o microfone."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                "O microfone está ocupado. Tenta de novo."
            else -> "Deu um erro no reconhecimento de voz (código $error)."
        }
        listener.onError(msg)
    }

    override fun onResults(results: Bundle?) {
        val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val best = list?.firstOrNull()
        if (best.isNullOrBlank()) onError(SpeechRecognizer.ERROR_NO_MATCH) else listener.onResult(best)
    }

    override fun onPartialResults(partialResults: Bundle?) {
        partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { listener.onPartial(it) }
    }
}
