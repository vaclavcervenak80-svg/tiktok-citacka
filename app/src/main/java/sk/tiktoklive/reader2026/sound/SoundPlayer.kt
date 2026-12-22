package sk.tiktoklive.reader2026.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.net.Uri
import sk.tiktoklive.reader2026.R

/** 6 vstavaných CC0/vlastných zvukov + import mp3/wav/ogg cez URI. */
class SoundPlayer(context: Context) {
    private val appContext = context.applicationContext
    private val pool = SoundPool.Builder().setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        ).build()
    private val loaded = HashMap<String, Int>()
    private val customLoaded = HashMap<String, Int>()

    companion object {
        val SOUNDS = listOf(
            "peniaze" to "Veľké peniaze", "minca" to "Minca", "follow" to "Nový sledovateľ",
            "ruzicka" to "Ružička", "rieka" to "Šiška", "pistola" to "Pištoľ na peniaze",
            "labut" to "Labuť", "vlak" to "Vlak", "galaxia" to "Galaxia", "lev" to "Lev"
        )
        private val RES = mapOf(
            "peniaze" to R.raw.peniaze, "minca" to R.raw.minca, "follow" to R.raw.follow,
            "ruzicka" to R.raw.ruzicka, "rieka" to R.raw.rieka, "pistola" to R.raw.pistola,
            "labut" to R.raw.labut, "vlak" to R.raw.vlak, "galaxia" to R.raw.galaxia,
            "lev" to R.raw.lev,
            // staré uložené pravidlá hrajú nové schválené zvuky
            "darcek" to R.raw.minca, "mince" to R.raw.minca, "potlesk" to R.raw.follow,
            "velky_darcek" to R.raw.peniaze, "zvoncek" to R.raw.minca,
            "fanfara" to R.raw.follow
        )
    }

    init {
        RES.forEach { (id, res) -> try { loaded[id] = pool.load(appContext, res, 1) } catch (_: Throwable) {} }
    }

    fun play(soundId: String, volume: Float, customUri: String = "") {
        val v = volume.coerceIn(0f, 1f)
        try {
            if (customUri.isNotBlank()) {
                val id = customLoaded.getOrPut(customUri) {
                    appContext.contentResolver.openFileDescriptor(Uri.parse(customUri), "r")
                        ?.use { pool.load(it.fileDescriptor, 0, it.statSize, 1) } ?: 0
                }
                if (id != 0) { pool.play(id, v, v, 1, 0, 1f); return }
            }
            loaded[soundId]?.let { pool.play(it, v, v, 1, 0, 1f) }
        } catch (_: Throwable) {}
    }

    fun release() { try { pool.release() } catch (_: Throwable) {} }
}
