package sk.tiktoklive.reader2026.filter

import sk.tiktoklive.reader2026.model.AppSettings
import java.text.Normalizer

sealed interface FilterResult {
    data class Ok(val spoken: String) : FilterResult
    data class Skip(val reason: String) : FilterResult
}

/**
 * Filter komentárov: zátvorky aj s obsahom, spam, odkazy, emoji, reklamy.
 * Stavový (opakovanie, záplava) – jedna inštancia na jedno pripojenie.
 */
class CommentFilter(private val nowMs: () -> Long = System::currentTimeMillis) {
    private val recent = ArrayDeque<Pair<String, Long>>() // normalizovaný text -> čas
    private val userTimes = HashMap<String, ArrayDeque<Long>>()

    fun reset() { recent.clear(); userTimes.clear() }

    fun evaluate(user: String, raw: String, s: AppSettings): FilterResult {
        val cleanUser = user.removePrefix("@").lowercase()
        if (s.ignoredUsers.split(',', '\n').map { it.trim().removePrefix("@").lowercase() }
                .any { it.isNotEmpty() && it == cleanUser }) return FilterResult.Skip("ignorovaný používateľ")

        // Sanitizácia: email a telefón odstráň skôr, než kontrola odkazov
        // uvidí doménu v emaili a celý komentár zahodí ako odkaz.
        var text = removeBracketed(normalize(raw))
            .replace(Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+"), " ")
            .replace(Regex("(\\+?\\d[\\d ]{7,}\\d)"), " ")
            .replace(Regex("\\s+"), " ").trim()
        if (text.isBlank()) return FilterResult.Skip("zátvorky")
        if (!s.filtersEnabled) {
            val spoken = stripSymbols(text)
            return if (spoken.length < 2) FilterResult.Skip("spam") else FilterResult.Ok(spoken)
        }
        if (text.startsWith(".") || text.startsWith("/") || text.startsWith("!"))
            return FilterResult.Skip("príkaz")
        if (Regex("(?i)https?://|www\\.|\\b\\w+\\.(com|sk|cz|net|org|io|gg|me)\\b").containsMatchIn(text))
            return FilterResult.Skip("odkaz")
        if (text.length > s.maxLength) {
            val cut = text.take(s.maxLength)
            val end = maxOf(cut.lastIndexOf('.'), cut.lastIndexOf('!'), cut.lastIndexOf('?'))
            text = if (end > 20) cut.take(end + 1) else cut.substringBeforeLast(' ', cut)
        }
        val lower = text.lowercase()
        if (listOf("kúp", "kupuj", "zľava", "zlava", "promo", "follow me", "sleduj ma", "odoberaj", "giveaway", "výhra zadarmo", "zarob", "follow4follow", "sub4sub", "f4f", "s4s", "free followers", "bezplatní followeri", "zadarmo followeri")
                .any { lower.contains(it) }) return FilterResult.Skip("reklama")
        if (s.blockedWords.split(',', '\n').map { it.trim().lowercase() }
                .any { it.isNotEmpty() && lower.contains(it) }) return FilterResult.Skip("zakázané slovo")

        var spoken = stripSymbols(text)
        if (spoken.isNotBlank() && spoken.all { it.isDigit() || it == ' ' }) return FilterResult.Skip("spam")
        if (spoken.length < 2 || spoken.count { it.isLetter() } < 2) return FilterResult.Skip("spam")
        if (spoken.count { it.isLetter() }.toDouble() / spoken.length < 0.4) return FilterResult.Skip("spam")
        // Opakované znaky/slabiky skráť na najviac 3, nezahadzuj celý komentár.
        spoken = spoken.replace(Regex("(.)\\1{3,}")) { it.groupValues[1].repeat(3) }
        spoken = spoken.replace(Regex("(?i)\\b(ha|he|hi|ho|ja|je|jo){4,}\\b")) { it.groupValues[1].repeat(3) }
        if (spoken.trim().let { it.length >= 3 && it.all { c -> c == it[0] } }) return FilterResult.Skip("spam")
        val words = spoken.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size >= 3 && words.toSet().size == 1) {
            // Krátke opakovanie je spam; dlhý text z jedného slova orež na
            // jedno slovo namiesto zahodenia celého komentára.
            if (words.size <= 10) return FilterResult.Skip("spam")
            spoken = words.first()
        }

        val now = nowMs()
        val window = s.repeatWindowSec.coerceAtLeast(1) * 1000L
        while (recent.isNotEmpty() && now - recent.first().second > window) recent.removeFirst()
        // Dedup: kľúč bez interpunkcie a veľkých písmen, takže
        // "Ahoj!" a "ahoj" sú ten istý komentár.
        val key = spoken.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), "")
            .replace(Regex("\\s+"), " ").trim()
        if (key.isNotEmpty() && recent.any { it.first == key })
            return FilterResult.Skip("opakovaný komentár")
        recent.addLast(key to now)
        // Cleanup: ohraničená pamäť aj pri dlhom LIVE.
        while (recent.size > 200) recent.removeFirst()

        val times = userTimes.getOrPut(cleanUser) { ArrayDeque() }
        while (times.isNotEmpty() && now - times.first() > 10_000L) times.removeFirst()
        times.addLast(now)
        if (userTimes.size > 500) {
            // Zahoď používateľov bez aktivity v poslednej minúte.
            userTimes.entries.removeAll { (_, t) -> t.isEmpty() || now - t.last() > 60_000L }
        }
        if (times.size > s.floodLimit.coerceAtLeast(1)) return FilterResult.Skip("záplava od používateľa")

        val letters = spoken.count { it.isLetter() }
        val upper = spoken.count { it.isUpperCase() }
        val out = if (letters > 4 && upper.toDouble() / letters > 0.8) spoken.lowercase() else spoken
        return FilterResult.Ok(out.trim().trim('.', ',', '!', '?'))
    }

    companion object {
        /** Odstráni () [] {} <> aj s obsahom, vrátane vnorených. */
        fun removeBracketed(raw: String): String {
            val pairs = mapOf(')' to '(', ']' to '[', '}' to '{', '>' to '<',
                '）' to '（', '】' to '【', '」' to '「', '』' to '『', '》' to '《')
            val opens = pairs.values.toSet(); val closes = pairs.keys
            val stack = ArrayDeque<Char>()
            val out = StringBuilder()
            for (ch in raw) {
                when {
                    ch in opens -> stack.addLast(ch)
                    ch in closes -> if (stack.isNotEmpty() && stack.last() == pairs[ch]) stack.removeLast()
                    stack.isEmpty() -> out.append(ch)
                }
            }
            return out.toString().replace(Regex("\\s+"), " ")
        }

        /** NFKC, neviditeľné znaky preč, medzery zlúčené. Diakritika a čísla ostávajú. */
        fun normalize(raw: String): String =
            Normalizer.normalize(raw, Normalizer.Form.NFKC)
                .replace(Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060\\uFEFF\\u00AD]"), "")
                .replace(Regex("\\s+"), " ")

        /** Prezývka bez emoji/symbolov; prázdna -> záloha. */
        fun cleanName(name: String, fallback: String = "divák"): String {
            val c = stripSymbols(normalize(name)).trim()
            return c.ifBlank { fallback }
        }

        /** Nechá písmená, čísla a základnú interpunkciu; emoji/symboly preč. */
        fun stripSymbols(text: String): String =
            text.replace(Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+"), " ")
                .replace(Regex("(\\+?\\d[\\d ]{7,}\\d)"), " ")
                .replace(Regex("@([\\p{L}\\p{N}_.]+)"), "$1")
                .replace(Regex("[^\\p{L}\\p{N} .,!?'-]"), " ")
                .replace(Regex("\\s+"), " ").trim()
    }
}

/** Spätná kompatibilita so starým API a testami. */
object SpamFilter {
    fun clean(raw: String, blockedWords: List<String> = emptyList()): String? {
        val s = AppSettings(blockedWords = blockedWords.joinToString(","))
        return (CommentFilter().evaluate("divak", raw, s) as? FilterResult.Ok)?.spoken
    }
}
