package sk.tiktoklive.reader2026.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import sk.tiktoklive.reader2026.model.AppSettings
import sk.tiktoklive.reader2026.i18n.L10n
import java.util.Locale

interface Speech {
    var onDone: ((String) -> Unit)?
    fun applySettings(s: AppSettings)
    fun voices(): List<String>
    fun speak(id: String, text: String)
    fun stop()
    fun shutdown()
}

/** Záloha, keď hlasový engine zlyhá pri štarte: appka sa otvorí a fronta nezamrzne. */
class NoOpSpeech : Speech {
    override var onDone: ((String) -> Unit)? = null
    override fun applySettings(s: AppSettings) {}
    override fun voices(): List<String> = emptyList()
    override fun speak(id: String, text: String) { onDone?.invoke(id) }
    override fun stop() {}
    override fun shutdown() {}
}

/** Google Text-to-Speech (com.google.android.tts), záloha predvolený hlas telefónu. */
class SpeechEngine(context: Context) : Speech {
    override var onDone: ((String) -> Unit)? = null
    private val appContext = context.applicationContext
    private var settings = AppSettings()
    private var ready = false
    private var pending: Pair<String, String>? = null

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    // Audio focus: pri zapnutom stíšení (ducking) MAY_DUCK, inak
    // GAIN_TRANSIENT. Focus sa uvoľní po každej vete, nie až pri STOP.
    private var focusRequest: AudioFocusRequest? = null
    private fun requestFocus() {
        val gain = if (settings.ducking) AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                   else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
        val req = AudioFocusRequest.Builder(gain)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            ).build()
        focusRequest = req
        try { audioManager.requestAudioFocus(req) } catch (_: Throwable) {}
    }
    private fun abandonFocus() {
        focusRequest?.let {
            try { audioManager.abandonAudioFocusRequest(it) } catch (_: Throwable) {}
        }
        focusRequest = null
    }

    private var tts: TextToSpeech? = null
    init {
        // Chýbajúci/pokazený Google TTS nesmie zhodiť appku pri štarte.
        tts = runCatching { createTts("com.google.android.tts") { ok ->
            if (!ok) {
                tts = runCatching { createTts(null) { ready = it; flushPending() } }.getOrNull()
                if (tts == null) flushPending()
            } else { ready = true; flushPending() }
        } }.getOrNull()
        if (tts == null) ready = false
    }

    private fun createTts(engine: String?, onInit: (Boolean) -> Unit): TextToSpeech {
        val t = if (engine != null) TextToSpeech(appContext, { st -> onInit(st == TextToSpeech.SUCCESS) }, engine)
                else TextToSpeech(appContext) { st -> onInit(st == TextToSpeech.SUCCESS) }
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { abandonFocus(); id?.let { onDone?.invoke(it) } }
            @Deprecated("deprecated") override fun onError(id: String?) { abandonFocus(); id?.let { onDone?.invoke(it) } }
            override fun onError(id: String?, code: Int) { abandonFocus(); id?.let { onDone?.invoke(it) } }
        })
        return t
    }

    private fun flushPending() {
        applySettings(settings)
        pending?.let { (id, text) -> pending = null; speak(id, text) }
    }

    override fun applySettings(s: AppSettings) {
        settings = s
        if (!ready) return
        try {
            val lang = L10n.resolve(s.language)
            val loc = L10n.locale(lang)
            val result = tts?.setLanguage(loc)
            if (result == TextToSpeech.LANG_MISSING_DATA ||
                result == TextToSpeech.LANG_NOT_SUPPORTED) {
                // Hlas pre jazyk chýba: záložný hlas telefónu, aplikácia to ohlási.
                try { tts?.language = Locale.getDefault() } catch (_: Throwable) {}
            }
            tts?.setSpeechRate(s.speechRate.coerceIn(0.5f, 2.0f))
            tts?.setPitch(s.pitch.coerceIn(0.5f, 2.0f))
            if (s.voiceName.isNotBlank()) {
                tts?.voices?.firstOrNull { it.name == s.voiceName && it.locale.language == lang }?.let { tts?.voice = it }
            }
        } catch (_: Throwable) {}
    }

    override fun voices(): List<String> = try {
        if (!ready) emptyList()
        else tts?.voices?.filter { it.locale.language == L10n.resolve(settings.language) }
            ?.map { it.name }?.sorted() ?: emptyList()
    } catch (_: Throwable) { emptyList() }

    /** Má telefón hlas pre daný jazyk? */
    fun hasVoiceFor(lang: String): Boolean = try {
        if (!ready) true // ešte nevieme, nehlásime falošne
        else tts?.isLanguageAvailable(L10n.locale(lang))?.let {
            it != TextToSpeech.LANG_MISSING_DATA && it != TextToSpeech.LANG_NOT_SUPPORTED
        } ?: false
    } catch (_: Throwable) { false }

    override fun speak(id: String, text: String) {
        if (tts == null) { onDone?.invoke(id); return }
        if (!ready) { pending = id to text; return }
        try {
            requestFocus()
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, settings.volume.coerceIn(0f, 1f))
            }
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, id)
        } catch (_: Throwable) { onDone?.invoke(id) }
    }

    override fun stop() {
        pending = null
        try { tts?.stop() } catch (_: Throwable) {}
        abandonFocus()
    }

    override fun shutdown() {
        stop()
        try { tts?.shutdown() } catch (_: Throwable) {}
    }
}
