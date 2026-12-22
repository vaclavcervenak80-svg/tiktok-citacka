package sk.tiktoklive.reader2026.model

enum class ConnState { OFF, CONNECTING, LIVE, ERROR }
enum class ThemeMode { DARK, LIGHT, AUTO, AMOLED }
enum class CommentState { QUEUED, READING, DONE, SKIPPED }

data class AppSettings(
    val username: String = "",
    val readName: Boolean = true,
    val filtersEnabled: Boolean = true,
    val blockedWords: String = "",
    val ignoredUsers: String = "",
    val maxLength: Int = 180,
    val repeatWindowSec: Int = 60,
    val floodLimit: Int = 5,
    val queueMax: Int = 30,
    val voiceName: String = "",
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val volume: Float = 1.0f,
    val theme: ThemeMode = ThemeMode.DARK,
    val fontScale: Float = 1.0f,
    val fakeMode: Boolean = false,
    val readGifts: Boolean = true,
    val eulerKey: String = "",
    val eventRules: String = "",
    val quietEnabled: Boolean = false,
    val quietFromHour: Int = 22,
    val quietToHour: Int = 7,
    val muteUntilMs: Long = 0L,
    val vibrations: Boolean = true,
    val ducking: Boolean = true,
    val voiceEngine: VoiceEngine = VoiceEngine.GOOGLE,
    val profileName: String = "",
    val googleClientId: String = "",
    val wizardDone: Boolean = false,
    val standbyEnabled: Boolean = false,
    val standbyIntervalMin: Int = 5,
    val autoStartLive: Boolean = true,
    val authEmail: String = "",
    val authSalt: String = "",
    val authHash: String = "",
    val loggedInEmail: String = "",
    val pronunciation: String = "",
    val pauseSec: Int = 5,
    val readComments: Boolean = true,
    val language: String = "" // "" = automaticky podľa telefónu
)

data class CommentItem(
    val id: Long,
    val user: String,
    val rawText: String,
    val spokenText: String?,
    val state: CommentState,
    val skipReason: String? = null,
    val eventType: EventType = EventType.COMMENT,
    val priority: Int = 2,
    val timeMs: Long = System.currentTimeMillis()
)

data class UiState(
    val settings: AppSettings = AppSettings(),
    val conn: ConnState = ConnState.OFF,
    val status: String = "Odpojené",
    val comments: List<CommentItem> = emptyList(),
    val readingId: Long? = null,
    val queueSize: Int = 0,
    val diagnostics: String = "",
    val voices: List<String> = emptyList()
)

enum class EventType(val labelSk: String) {
    COMMENT("Komentáre"), GIFT("Darčeky"), FOLLOW("Nový sledovateľ"),
    SHARE("Zdieľanie"), LIKE("Lajky"), JOIN("Príchod diváka"), END("Koniec streamu")
}

data class EventRule(
    val type: EventType,
    val enabled: Boolean = true,
    val soundId: String = "darcek",
    val volume: Float = 0.8f,
    val priority: Int = 2,
    val limitPerMinute: Int = 10,
    val template: String = "",
    val customSoundUri: String = ""
) {
    fun encode(): String = listOf(type.name, enabled, soundId, volume, priority,
        limitPerMinute, template.replace("|", "/").replace(";", ","),
        customSoundUri.replace("|", "")).joinToString("|")
    companion object {
        fun defaults(): List<EventRule> = listOf(
            EventRule(EventType.COMMENT, true, "minca", 0.5f, 2, 60, "{meno} hovorí: {text}"),
            EventRule(EventType.GIFT, true, "peniaze", 1.0f, 5, 20, "Ďakujem za darček {darcek}, {meno}"),
            EventRule(EventType.FOLLOW, true, "follow", 0.8f, 4, 10, "Nový sledovateľ, vitaj {meno}"),
            EventRule(EventType.SHARE, false, "minca", 0.7f, 3, 10, "{meno} zdieľal stream"),
            EventRule(EventType.LIKE, false, "minca", 0.5f, 1, 0, ""), // lajky sa nikdy nečítajú
            EventRule(EventType.JOIN, false, "minca", 0.5f, 1, 6, "{meno} prišiel na stream"),
            EventRule(EventType.END, true, "follow", 0.8f, 5, 2, "Stream sa skončil")
        )
        fun decodeAll(s: String): List<EventRule> {
            if (s.isBlank()) return defaults()
            val map = defaults().associateBy { it.type }.toMutableMap()
            s.split(";").forEach { part ->
                val f = part.split("|")
                if (f.size >= 7) runCatching {
                    val t = EventType.valueOf(f[0])
                    map[t] = EventRule(t, f[1].toBoolean(), f[2],
                        f[3].toFloatOrNull() ?: 0.8f, f[4].toIntOrNull() ?: 2,
                        f[5].toIntOrNull() ?: 10, f[6], f.getOrNull(7) ?: "")
                }
            }
            return EventType.entries.map { val r = map[it]!!; if (it == EventType.LIKE) r.copy(enabled = false, limitPerMinute = 0) else r }
        }
        fun encodeAll(rules: List<EventRule>): String = rules.joinToString(";") { it.encode() }
    }
}

enum class VoiceEngine { PIPER, GOOGLE }
