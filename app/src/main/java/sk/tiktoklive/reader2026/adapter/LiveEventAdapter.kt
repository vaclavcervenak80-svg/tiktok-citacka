package sk.tiktoklive.reader2026.adapter

import sk.tiktoklive.reader2026.model.EventType
import sk.tiktoklive.reader2026.source.SourceEvent

/**
 * Vrstva ADAPTER: prekladá surové udalosti zdroja (TikTok) na doménové
 * udalosti čítačky. Lajky adaptér zámerne zahadzuje – nikdy sa nečítajú.
 */
sealed interface ReaderEvent {
    data object Connected : ReaderEvent
    data class Comment(val user: String, val text: String) : ReaderEvent
    data class Gift(val user: String, val gift: String, val combo: Int) : ReaderEvent
    data class Simple(val type: EventType, val user: String) : ReaderEvent
    data class Disconnected(val reason: String) : ReaderEvent
    data class Error(val message: String, val detail: String) : ReaderEvent
}

object LiveEventAdapter {
    /** Vráti null pre udalosti, ktoré sa nemajú čítať (lajky). */
    fun adapt(ev: SourceEvent): ReaderEvent? = when (ev) {
        SourceEvent.Connected -> ReaderEvent.Connected
        is SourceEvent.Comment -> ReaderEvent.Comment(ev.user, ev.text)
        is SourceEvent.Gift -> ReaderEvent.Gift(ev.user, ev.gift, ev.combo)
        is SourceEvent.Follow -> ReaderEvent.Simple(EventType.FOLLOW, ev.user)
        is SourceEvent.Share -> ReaderEvent.Simple(EventType.SHARE, ev.user)
        is SourceEvent.Like -> null // lajky sa nikdy nečítajú
        is SourceEvent.Join -> ReaderEvent.Simple(EventType.JOIN, ev.user)
        SourceEvent.StreamEnd -> ReaderEvent.Simple(EventType.END, "Systém")
        is SourceEvent.Disconnected -> ReaderEvent.Disconnected(ev.reason)
        is SourceEvent.Error -> ReaderEvent.Error(ev.message, ev.detail)
    }
}
