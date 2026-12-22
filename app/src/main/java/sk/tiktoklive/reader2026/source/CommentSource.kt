package sk.tiktoklive.reader2026.source

import io.github.jwdeveloper.tiktok.api.live.LiveClient
import io.github.jwdeveloper.tiktok.client.TikTokLive
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface SourceEvent {
    data object Connected : SourceEvent
    data class Comment(val user: String, val text: String) : SourceEvent
    data class Gift(val user: String, val gift: String, val combo: Int) : SourceEvent
    data class Follow(val user: String) : SourceEvent
    data class Share(val user: String) : SourceEvent
    data class Like(val user: String, val count: Int) : SourceEvent
    data class Join(val user: String) : SourceEvent
    data object StreamEnd : SourceEvent
    data class Disconnected(val reason: String) : SourceEvent
    data class Error(val message: String, val detail: String) : SourceEvent
}

/** Zdroj komentárov. TikTok nemá oficiálne API – implementácia je neoficiálna. */
interface CommentSource {
    suspend fun connect(username: String, eulerKey: String, onEvent: (SourceEvent) -> Unit)
    fun disconnect()
}

class TikTokCommentSource : CommentSource {
    @Volatile private var client: LiveClient? = null

    override suspend fun connect(username: String, eulerKey: String, onEvent: (SourceEvent) -> Unit) {
        disconnect()
        withContext(Dispatchers.IO) {
            try {
                val c = TikTokLive.newClient(username)
                    .onConnected { _, _ -> onEvent(SourceEvent.Connected) }
                    .onComment { _, e -> onEvent(SourceEvent.Comment(evUser(e), evText(e))) }
                    .onGift { _, e ->
                        val (g, combo) = giftInfo(e)
                        onEvent(SourceEvent.Gift(evUser(e), g, combo))
                    }
                    .onFollow { _, e -> onEvent(SourceEvent.Follow(evUser(e))) }
                    .onShare { _, e -> onEvent(SourceEvent.Share(evUser(e))) }
                    // onLike zámerne nie je registrovaný: lajky sa nečítajú.
                    .onJoin { _, e -> onEvent(SourceEvent.Join(evUser(e))) }
                    .onDisconnected { _, _ ->
                        onEvent(SourceEvent.StreamEnd)
                        onEvent(SourceEvent.Disconnected("Stream ukončený alebo odpojený"))
                    }
                    .onError { _, e -> onEvent(SourceEvent.Error("Chyba pripojenia", "onError: $e")) }
                    .configure { settings ->
                        settings.setClientLanguage("sk-SK")
                        // Opakovanie riadi aplikácia; knižnica by inak míňala
                        // limit podpisovacieho servera Euler v slučke.
                        settings.setRetryOnConnectionFailure(false)
                        // Zoznam darčekov sa nesťahuje: jeho chyba predtým
                        // zhodila celé pripojenie ešte pred WebSocketom.
                        // Názov darčeka chodí priamo v udalosti.
                        settings.setFetchGifts(false)
                        settings.httpSettings.setTimeout(java.time.Duration.ofSeconds(20))
                        // Hlavička authority je HTTP/2 pseudo hlavička a mala
                        // vždy hodnotu www.tiktok.com aj pre Euler/webcast.
                        // Vo WebSocket handshaku ju server môže odmietnuť.
                        settings.httpSettings.headers.remove("authority")
                        settings.httpSettings.headers["User-Agent"] =
                            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                            "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                        settings.httpSettings.headers["Accept-Language"] = "sk-SK,sk;q=0.9,en;q=0.8"
                        if (eulerKey.isNotBlank()) settings.setApiKey(eulerKey.trim())
                    }
                    .build()
                client = c
                c.connect()
            } catch (t: Throwable) {
                // Aj Error z knižnice nesmie zhodiť aplikáciu.
                onEvent(SourceEvent.Error(errorStatus(t, username), "${t.javaClass.name}: ${t.message}"))
            }
        }
    }

    override fun disconnect() {
        val c = client; client = null
        if (c != null) Thread { try { c.disconnect() } catch (_: Throwable) {} }.start()
    }

    private fun evUser(e: Any?): String {
        if (e == null) return "divák"
        for (m in listOf("getUserName", "getName", "getProfileName")) {
            try {
                val v = e.javaClass.getMethod(m).invoke(e)
                if (v is String && v.isNotBlank()) return v
            } catch (_: Exception) {}
        }
        try {
            val u = e.javaClass.getMethod("getUser").invoke(e)
            if (u != null) for (m in listOf("getProfileName", "getName", "getUserName")) {
                try {
                    val v = u.javaClass.getMethod(m).invoke(u)
                    if (v is String && v.isNotBlank()) return v
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
        return "divák"
    }

    private fun evText(e: Any?): String {
        if (e == null) return ""
        for (m in listOf("getText", "getComment", "getMessage")) {
            try {
                val v = e.javaClass.getMethod(m).invoke(e)
                if (v is String) return v
            } catch (_: Exception) {}
        }
        return ""
    }

    private fun giftInfo(e: Any?): Pair<String, Int> {
        var combo = 1; var name = "darček"
        try {
            val v = e?.javaClass?.getMethod("getCombo")?.invoke(e)
            if (v is Int && v > 0) combo = v
        } catch (_: Exception) {}
        try {
            val g = e?.javaClass?.getMethod("getGift")?.invoke(e)
            if (g != null) {
                val n = g.javaClass.getMethod("getName").invoke(g)
                if (n is String && n.isNotBlank()) name = n
            }
        } catch (_: Exception) {}
        return name to combo
    }

    companion object {
        fun normalizeUsername(raw: String): String {
            var u = raw.trim()
            val at = u.indexOf('@')
            if (at >= 0) u = u.substring(at + 1)
            u = u.substringBefore('/').substringBefore('?').substringBefore('#')
            return u.filter { !it.isWhitespace() }.trim()
        }

        fun errorStatus(t: Throwable, user: String): String {
            val n = t.javaClass.simpleName; val m = (t.message ?: "").lowercase()
            return when {
                n.contains("OfflineHost") || m.contains("offline") ->
                    "Používateľ @$user podľa TikToku práve nevysiela LIVE. Skontroluj presné meno bez @."
                n.contains("UnknownHost") || m.contains("not found") || m.contains("does not exist") ->
                    "Používateľ @$user sa nenašiel. Skontroluj presné TikTok meno, nie zobrazované meno."
                m.contains("401") || m.contains("unauthorized") || m.contains("anonymous access") ->
                    "Euler bez API kľúča z tejto siete pripojenie nepovolil. Vlož bezplatný Euler API kľúč v Nastaveniach."
                m.contains("429") || m.contains("rate limit") ->
                    "Euler limit je vyčerpaný. Počkaj pár minút alebo vlož bezplatný Euler API kľúč v Nastaveniach."
                m.contains("420") || m.contains("cloudflare") ->
                    "TikTok túto sieť dočasne blokuje. Skús iný internet, napríklad mobilné dáta."
                n.contains("SignServer") || m.contains("sign server") || m.contains("websocket connection credentials") ->
                    "Podpisovací server Euler odmietol pripojenie. Skús o chvíľu znova, prípadne vlož Euler API kľúč v Nastaveniach."
                m.contains("timeout") || m.contains("timed out") ->
                    "TikTok neodpovedal včas. Skontroluj internet a skús znova."
                else -> "Nepodarilo sa pripojiť k @$user: $n. Aplikácia beží ďalej."
            }
        }
    }
}

/** Testovací zdroj bez TikToku. */
class FakeLiveEventSource(
    private val script: List<Pair<String, String>> = defaultScript,
    private val intervalMs: Long = 2500L
) : CommentSource {
    private var job: Job? = null
    override suspend fun connect(username: String, eulerKey: String, onEvent: (SourceEvent) -> Unit) {
        disconnect()
        onEvent(SourceEvent.Connected)
        job = CoroutineScope(Dispatchers.Default).launch {
            var i = 0
            while (isActive) {
                val (u, t) = script[i % script.size]; i++
                onEvent(SourceEvent.Comment(u, t))
                when (i % 11) {
                    0 -> onEvent(SourceEvent.Gift("TestDivak", "Ruža", 3))
                    3 -> onEvent(SourceEvent.Follow("NovaDivacka"))
                    5 -> onEvent(SourceEvent.Share("Peter"))
                    7 -> onEvent(SourceEvent.Like("Eva", 25))
                    9 -> onEvent(SourceEvent.Join("Tomas"))
                }
                delay(intervalMs)
            }
        }
    }
    override fun disconnect() { job?.cancel(); job = null }

    companion object {
        val defaultScript = listOf(
            "Janka" to "Ahoj Vašek, krásne spievaš",
            "Peter" to "Pozdravujem z Košíc (srdiečko)",
            "SpamBot" to "kúp teraz www.priklad.com",
            "Mária" to "❤️❤️❤️",
            "Tomáš" to "[test] Aká pesnička bude ďalšia?",
            "Janka" to "Ahoj Vašek, krásne spievaš",
            "Eva" to "Super hlas, pokračuj"
        )
    }
}

typealias FakeCommentSource = FakeLiveEventSource
