package sk.tiktoklive.reader2026.tts

import android.content.Context
import android.media.*
import sk.tiktoklive.reader2026.model.AppSettings
import sk.vasek.vaskovhlas.AiVoiceSynthesizer
import sk.vasek.vaskovhlas.HlasSettings
import java.util.concurrent.Executors

/**
 * Vstavaný Vaškov hlas: Piper sk_SK-lili-medium cez sherpa-onnx, offline,
 * bez inštalácie ďalšej aplikácie. Google TTS je záloha vo ViewModeli.
 */
class PiperSpeech(context: Context) : Speech {
    override var onDone: ((String) -> Unit)? = null
    private val appContext = context.applicationContext
    private val synth = runCatching { AiVoiceSynthesizer.getInstance(appContext) }.getOrNull()
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var settings = AppSettings()
    @Volatile private var track: AudioTrack? = null
    @Volatile private var generation = 0

    private val audioManager = runCatching {
        appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager }.getOrNull()
    // Audio focus podľa nastavenia stíšenia; uvoľní sa po každej vete.
    private fun focusRequest(): AudioFocusRequest {
        val gain = if (settings.ducking) AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                   else AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
        return AudioFocusRequest.Builder(gain)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            ).build()
    }

    init {
        // Model (61 MB) sa nenačítava pri štarte obrazovky, ale o 3 s neskôr,
        // aby sa appka po inštalácii otvorila okamžite a bez záseku.
        // Model sa sťahuje až pri prvom výbere Vaškovho hlasu; ak už je
        // v telefóne, nahrej ho vopred. Inak nič nesťahuj (Google hlas).
        try {
            if (synth?.isModelDownloaded == true) {
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    try { synth?.warmUpAsync() } catch (_: Throwable) {}
                }, 3000)
            }
        } catch (_: Throwable) {}
    }

    override fun applySettings(s: AppSettings) {
        settings = s
        // Výber Vaškovho hlasu = prvé použitie: stiahni/nahraj model.
        if (s.voiceEngine == sk.tiktoklive.reader2026.model.VoiceEngine.PIPER) {
            try { synth?.warmUpAsync() } catch (_: Throwable) {}
        }
    }
    override fun voices(): List<String> = listOf("Vaškov hlas (Piper)")

    override fun speak(id: String, text: String) {
        val gen = ++generation
        executor.execute {
            var ok = false
            val focus = focusRequest()
            try {
                try { audioManager?.requestAudioFocus(focus) } catch (_: Throwable) {}
                val hs = HlasSettings()
                val t = createTrack()
                track = t
                t.play()
                ok = synth?.synthesize(text, settings.speechRate, settings.pitch, hs) { pcm ->
                    if (gen != generation) false
                    else {
                        val scaled = scale(pcm, settings.volume)
                        t.write(scaled, 0, scaled.size) >= 0
                    }
                } ?: false
                if (gen == generation) {
                    try { t.stop() } catch (_: Throwable) {}
                }
                t.release()
                if (track === t) track = null
            } catch (_: Throwable) {
                ok = false
            } finally {
                try { audioManager?.abandonAudioFocusRequest(focus) } catch (_: Throwable) {}
                if (gen == generation) onDone?.invoke(id)
            }
            if (!ok && gen == generation) {
                // Syntéza zlyhala – ViewModel dostane onDone a fronta pokračuje.
            }
        }
    }

    private fun createTrack(): AudioTrack {
        val sr = AiVoiceSynthesizer.SAMPLE_RATE
        val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(sr)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(minBuf, sr))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun scale(pcm: ShortArray, volume: Float): ShortArray {
        val v = volume.coerceIn(0f, 1f)
        if (v >= 0.99f) return pcm
        return ShortArray(pcm.size) { (pcm[it] * v).toInt().toShort() }
    }

    override fun stop() {
        generation++
        try { synth?.stop() } catch (_: Throwable) {}
        try { track?.pause(); track?.flush(); track?.stop() } catch (_: Throwable) {}
    }

    override fun shutdown() {
        stop()
        executor.shutdownNow()
    }
}
