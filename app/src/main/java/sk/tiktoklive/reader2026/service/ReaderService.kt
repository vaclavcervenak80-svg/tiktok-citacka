package sk.tiktoklive.reader2026.service

import sk.tiktoklive.reader2026.adapter.LiveEventAdapter
import sk.tiktoklive.reader2026.adapter.ReaderEvent
import sk.tiktoklive.reader2026.log.AppLog
import sk.tiktoklive.reader2026.source.CommentSource

/**
 * Vrstva SERVICE: riadi pripojenie na LIVE cez adaptér.
 * Izolácia: chyba zdroja ani jednej udalosti nezhodí aplikáciu,
 * preklad udalostí robí [LiveEventAdapter], denník píše [AppLog].
 * Foreground službu na pozadí drží LiveService.
 */
class ReaderService(
    private val realSource: CommentSource,
    private val fakeSource: CommentSource
) {
    @Volatile
    private var active: CommentSource? = null

    suspend fun connect(
        user: String,
        eulerKey: String,
        fakeMode: Boolean,
        onEvent: (ReaderEvent) -> Unit
    ) {
        val src = if (fakeMode) fakeSource else realSource
        active = src
        AppLog.log("service", "pripojenie fake=$fakeMode")
        try {
            src.connect(user, eulerKey) { raw ->
                val event = try {
                    LiveEventAdapter.adapt(raw)
                } catch (_: Throwable) {
                    null
                }
                if (event != null) {
                    try {
                        onEvent(event)
                    } catch (_: Throwable) {
                        AppLog.log("service", "chyba spracovania udalosti")
                    }
                }
            }
        } catch (_: Throwable) {
            AppLog.log("service", "pripojenie zlyhalo")
            onEvent(ReaderEvent.Disconnected("Pripojenie zlyhalo"))
        }
    }

    fun disconnect() {
        try {
            active?.disconnect()
        } catch (_: Throwable) {
        }
        active = null
        AppLog.log("service", "odpojené")
    }
}
