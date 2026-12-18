package com.example.mistri

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log

/** The phone's beep and text-to-speech voice. [onNote] reports problems with the voice to the screen. */
class Voice(context: Context, private val onNote: (Note) -> Unit) {
    private val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 100) }.getOrNull()
    private var ready = false
    private var lang = Lang.ENGLISH
    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { result ->
            ready = result == TextToSpeech.SUCCESS
            Log.i("MistriVoice", "init=$result engine=${tts?.defaultEngine}")
            runCatching {
                tts?.voices.orEmpty()
                    .filter { v -> Lang.entries.any { it.locale.language == v.locale.language } && v.locale.country == "IN" }
                    .forEach { Log.i("MistriVoice", "${it.name} network=${it.isNetworkConnectionRequired} features=${it.features}") }
            }
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {
                    Log.i("MistriVoice", "speaking $id")
                }

                override fun onDone(id: String?) {
                    Log.i("MistriVoice", "done $id")
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) = onError(id, TextToSpeech.ERROR)

                override fun onError(id: String?, errorCode: Int) {
                    Log.w("MistriVoice", "error $errorCode on $id")
                    onNote(Note.VoiceFailed(errorCode))
                }
            })
        }
    }

    fun beep() {
        tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 400)
    }

    fun speak(text: String, language: Lang) {
        val engine = tts
        lang = language
        if (engine == null || !ready) {
            onNote(Note.VoiceNotReady)
            return
        }
        if (engine.setLanguage(language.locale) < TextToSpeech.LANG_AVAILABLE) {
            onNote(Note.NoVoice)
            return
        }
        // Prefer a voice that is already on the phone, so it works in airplane mode.
        runCatching {
            engine.voices.orEmpty()
                .filter { it.locale.language == language.locale.language }
                .filter { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }
                .sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.locale.country != "IN" }, { it.name }))
                .firstOrNull()
                ?.let { engine.voice = it }
        }
        Log.i("MistriVoice", "speaking in $language with ${engine.voice?.name}")
        onNote(Note.None)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "mistri")
    }

    val isSpeaking get() = runCatching { tts?.isSpeaking == true }.getOrDefault(false)

    fun stop() {
        tts?.stop()
    }

    fun release() {
        tone?.release()
        tts?.shutdown()
        tts = null
    }
}
