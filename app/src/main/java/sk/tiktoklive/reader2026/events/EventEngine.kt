package sk.tiktoklive.reader2026.events

import sk.tiktoklive.reader2026.model.EventType

object Templates {
    fun render(template: String, meno: String = "", darcek: String = "",
               pocet: Int = 0, lajky: Int = 0, text: String = ""): String =
        template.replace("{meno}", meno.removePrefix("@"))
            .replace("{darcek}", darcek)
            .replace("{pocet}", pocet.toString())
            .replace("{lajky}", lajky.toString())
            .replace("{text}", text)
            .replace(Regex("\\s+"), " ").trim()
}

/** Spájanie darčekového comba: rovnaký divák + darček v okne sa sčíta. */
class GiftMerger(private val windowMs: Long = 2000L) {
    data class Pending(val user: String, val gift: String, var combo: Int, var lastMs: Long)
    private val pending = LinkedHashMap<String, Pending>()

    /** Vráti zoznam hotových (expirovaných) darčekov na ohlásenie. */
    fun add(user: String, gift: String, combo: Int, nowMs: Long): List<Pending> {
        val key = "${user.lowercase()}|${gift.lowercase()}"
        val existing = pending[key]
        if (existing != null) {
            existing.combo += combo.coerceAtLeast(1)
            existing.lastMs = nowMs
        } else {
            pending[key] = Pending(user, gift, combo.coerceAtLeast(1), nowMs)
        }
        return flushExpired(nowMs)
    }

    fun flushExpired(nowMs: Long): List<Pending> {
        val done = pending.values.filter { nowMs - it.lastMs >= windowMs }
        done.forEach { pending.remove("${it.user.lowercase()}|${it.gift.lowercase()}") }
        return done
    }

    fun flushAll(): List<Pending> {
        val all = pending.values.toList(); pending.clear(); return all
    }
}

/** Limit udalostí za minútu podľa typu. */
class RateLimiter {
    private val times = HashMap<EventType, ArrayDeque<Long>>()
    fun allow(type: EventType, limitPerMinute: Int, nowMs: Long): Boolean {
        if (limitPerMinute <= 0) return false
        val q = times.getOrPut(type) { ArrayDeque() }
        while (q.isNotEmpty() && nowMs - q.first() > 60_000L) q.removeFirst()
        if (q.size >= limitPerMinute) return false
        q.addLast(nowMs); return true
    }
    fun reset() = times.clear()
}

object QuietHours {
    /** Tichý režim cez polnoc, napr. 22 -> 7. */
    fun isQuiet(hour: Int, fromHour: Int, toHour: Int): Boolean {
        if (fromHour == toHour) return false
        return if (fromHour < toHour) hour in fromHour until toHour
               else hour >= fromHour || hour < toHour
    }
}

/** Prioritná fronta: vyššia priorita skôr, v rovnakej priorite poradie príchodu. */
class PriorityQueue<T>(private val priorityOf: (T) -> Int) {
    private data class Entry<T>(val item: T, val seq: Long)
    private val items = mutableListOf<Entry<T>>()
    private var seq = 0L
    val size: Int get() = items.size
    fun isEmpty() = items.isEmpty()
    fun add(item: T) { items += Entry(item, seq++) }
    fun poll(): T? {
        if (items.isEmpty()) return null
        val best = items.maxWithOrNull(
            compareBy<Entry<T>> { priorityOf(it.item) }.thenBy { -it.seq })!!
        items.remove(best); return best.item
    }
    fun removeOldestLowest(): T? {
        if (items.isEmpty()) return null
        val worst = items.minWithOrNull(
            compareBy<Entry<T>> { priorityOf(it.item) }.thenBy { -it.seq })!!
        items.remove(worst); return worst.item
    }
    fun clear() = items.clear()
}
