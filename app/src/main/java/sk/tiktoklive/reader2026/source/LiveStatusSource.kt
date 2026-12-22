package sk.tiktoklive.reader2026.source

import io.github.jwdeveloper.tiktok.client.TikTokLive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Kontrola, či používateľ vysiela LIVE (pohotovostný režim). */
interface LiveStatusSource {
    suspend fun isLive(username: String): Boolean?
}

class TikTokLiveStatusSource : LiveStatusSource {
    override suspend fun isLive(username: String): Boolean? = withContext(Dispatchers.IO) {
        try {
            val r = TikTokLive.requests {
                it.setClientLanguage("sk-SK")
                it.httpSettings.setTimeout(java.time.Duration.ofSeconds(20))
                it.httpSettings.headers.remove("authority")
            }.fetchLiveUserData(username)
            r.isLiveOnline
        } catch (_: Throwable) {
            null // nevieme – nehlásime falošné LIVE
        }
    }
}

class FakeLiveStatusSource(private val sequence: List<Boolean?>) : LiveStatusSource {
    private var i = 0
    override suspend fun isLive(username: String): Boolean? =
        sequence.getOrElse(i++) { sequence.lastOrNull() }
}
