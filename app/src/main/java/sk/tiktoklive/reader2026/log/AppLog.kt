package sk.tiktoklive.reader2026.log

/**
 * Vrstva LOG: kruhový denník diagnostiky v pamäti (max 200 záznamov).
 * Bez osobných údajov: žiadne texty komentárov, mená ani kľúče.
 */
object AppLog {
    private const val MAX = 200
    private val entries = ArrayDeque<String>()

    @Synchronized
    fun log(tag: String, message: String) {
        val clean = message.replace(Regex("\\s+"), " ").take(160)
        entries.addLast("$tag: $clean")
        while (entries.size > MAX) entries.removeFirst()
    }

    @Synchronized
    fun snapshot(): List<String> = entries.toList()

    @Synchronized
    fun clear() = entries.clear()
}
