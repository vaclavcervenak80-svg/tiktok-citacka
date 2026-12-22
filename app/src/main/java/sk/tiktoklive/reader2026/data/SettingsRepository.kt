package sk.tiktoklive.reader2026.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import sk.tiktoklive.reader2026.model.AppSettings
import sk.tiktoklive.reader2026.model.ThemeMode
import sk.tiktoklive.reader2026.model.VoiceEngine

private val Context.dataStore by preferencesDataStore(name = "nastavenia")

interface SettingsStore {
    val settings: Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

class SettingsRepository(private val context: Context) : SettingsStore {
    override val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            username = p[stringPreferencesKey("username")] ?: "",
            readName = p[booleanPreferencesKey("readName")] ?: true,
            filtersEnabled = p[booleanPreferencesKey("filters")] ?: true,
            blockedWords = p[stringPreferencesKey("blocked")] ?: "",
            ignoredUsers = p[stringPreferencesKey("ignored")] ?: "",
            maxLength = p[intPreferencesKey("maxLength")] ?: 180,
            repeatWindowSec = p[intPreferencesKey("repeatWindow")] ?: 60,
            floodLimit = p[intPreferencesKey("flood")] ?: 5,
            queueMax = p[intPreferencesKey("queueMax")] ?: 30,
            voiceName = p[stringPreferencesKey("voice")] ?: "",
            speechRate = p[floatPreferencesKey("rate")] ?: 1.0f,
            pitch = p[floatPreferencesKey("pitch")] ?: 1.0f,
            volume = p[floatPreferencesKey("volume")] ?: 1.0f,
            theme = runCatching { ThemeMode.valueOf(p[stringPreferencesKey("theme")] ?: "DARK") }
                .getOrDefault(ThemeMode.DARK),
            fontScale = p[floatPreferencesKey("fontScale")] ?: 1.0f,
            fakeMode = p[booleanPreferencesKey("fake")] ?: false,
            readGifts = p[booleanPreferencesKey("gifts")] ?: true,
            eulerKey = p[stringPreferencesKey("eulerKey")] ?: "",
            eventRules = p[stringPreferencesKey("eventRules")] ?: "",
            quietEnabled = p[booleanPreferencesKey("quiet")] ?: false,
            quietFromHour = p[intPreferencesKey("quietFrom")] ?: 22,
            quietToHour = p[intPreferencesKey("quietTo")] ?: 7,
            muteUntilMs = p[longPreferencesKey("muteUntil")] ?: 0L,
            vibrations = p[booleanPreferencesKey("vibrations")] ?: true,
            ducking = p[booleanPreferencesKey("ducking")] ?: true,
            voiceEngine = runCatching { VoiceEngine.valueOf(p[stringPreferencesKey("voiceEngine")] ?: "GOOGLE") }
                .getOrDefault(VoiceEngine.GOOGLE),
            profileName = p[stringPreferencesKey("profileName")] ?: "",
            googleClientId = p[stringPreferencesKey("googleClientId")] ?: "",
            wizardDone = p[booleanPreferencesKey("wizardDone")] ?: false,
            standbyEnabled = p[booleanPreferencesKey("standby")] ?: false,
            standbyIntervalMin = p[intPreferencesKey("standbyMin")] ?: 5,
            autoStartLive = p[booleanPreferencesKey("autoStart")] ?: true,
            pauseSec = p[intPreferencesKey("pauseSec")] ?: 5,
            readComments = p[booleanPreferencesKey("readComments")] ?: true,
            authEmail = p[stringPreferencesKey("authEmail")] ?: "",
            authSalt = p[stringPreferencesKey("authSalt")] ?: "",
            authHash = p[stringPreferencesKey("authHash")] ?: "",
            loggedInEmail = p[stringPreferencesKey("loggedInEmail")] ?: "",
            pronunciation = p[stringPreferencesKey("pronunciation")] ?: "",
            language = p[stringPreferencesKey("language")] ?: ""
        )
    }

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val cur = AppSettings(
                username = p[stringPreferencesKey("username")] ?: "",
                readName = p[booleanPreferencesKey("readName")] ?: true,
                filtersEnabled = p[booleanPreferencesKey("filters")] ?: true,
                blockedWords = p[stringPreferencesKey("blocked")] ?: "",
                ignoredUsers = p[stringPreferencesKey("ignored")] ?: "",
                maxLength = p[intPreferencesKey("maxLength")] ?: 180,
                repeatWindowSec = p[intPreferencesKey("repeatWindow")] ?: 60,
                floodLimit = p[intPreferencesKey("flood")] ?: 5,
                queueMax = p[intPreferencesKey("queueMax")] ?: 30,
                voiceName = p[stringPreferencesKey("voice")] ?: "",
                speechRate = p[floatPreferencesKey("rate")] ?: 1.0f,
                pitch = p[floatPreferencesKey("pitch")] ?: 1.0f,
                volume = p[floatPreferencesKey("volume")] ?: 1.0f,
                theme = runCatching { ThemeMode.valueOf(p[stringPreferencesKey("theme")] ?: "DARK") }
                    .getOrDefault(ThemeMode.DARK),
                fontScale = p[floatPreferencesKey("fontScale")] ?: 1.0f,
                fakeMode = p[booleanPreferencesKey("fake")] ?: false,
                readGifts = p[booleanPreferencesKey("gifts")] ?: true,
                eulerKey = p[stringPreferencesKey("eulerKey")] ?: "",
            eventRules = p[stringPreferencesKey("eventRules")] ?: "",
            quietEnabled = p[booleanPreferencesKey("quiet")] ?: false,
            quietFromHour = p[intPreferencesKey("quietFrom")] ?: 22,
            quietToHour = p[intPreferencesKey("quietTo")] ?: 7,
            muteUntilMs = p[longPreferencesKey("muteUntil")] ?: 0L,
            vibrations = p[booleanPreferencesKey("vibrations")] ?: true,
            ducking = p[booleanPreferencesKey("ducking")] ?: true,
            voiceEngine = runCatching { VoiceEngine.valueOf(p[stringPreferencesKey("voiceEngine")] ?: "GOOGLE") }
                .getOrDefault(VoiceEngine.GOOGLE),
            profileName = p[stringPreferencesKey("profileName")] ?: "",
            googleClientId = p[stringPreferencesKey("googleClientId")] ?: "",
            wizardDone = p[booleanPreferencesKey("wizardDone")] ?: false,
            standbyEnabled = p[booleanPreferencesKey("standby")] ?: false,
            standbyIntervalMin = p[intPreferencesKey("standbyMin")] ?: 5,
            autoStartLive = p[booleanPreferencesKey("autoStart")] ?: true,
            pauseSec = p[intPreferencesKey("pauseSec")] ?: 5,
            readComments = p[booleanPreferencesKey("readComments")] ?: true,
            authEmail = p[stringPreferencesKey("authEmail")] ?: "",
            authSalt = p[stringPreferencesKey("authSalt")] ?: "",
            authHash = p[stringPreferencesKey("authHash")] ?: "",
            loggedInEmail = p[stringPreferencesKey("loggedInEmail")] ?: "",
            pronunciation = p[stringPreferencesKey("pronunciation")] ?: "",
            language = p[stringPreferencesKey("language")] ?: ""
            )
            val n = transform(cur)
            p[stringPreferencesKey("username")] = n.username
            p[booleanPreferencesKey("readName")] = n.readName
            p[booleanPreferencesKey("filters")] = n.filtersEnabled
            p[stringPreferencesKey("blocked")] = n.blockedWords
            p[stringPreferencesKey("ignored")] = n.ignoredUsers
            p[intPreferencesKey("maxLength")] = n.maxLength
            p[intPreferencesKey("repeatWindow")] = n.repeatWindowSec
            p[intPreferencesKey("flood")] = n.floodLimit
            p[intPreferencesKey("queueMax")] = n.queueMax
            p[stringPreferencesKey("voice")] = n.voiceName
            p[floatPreferencesKey("rate")] = n.speechRate
            p[floatPreferencesKey("pitch")] = n.pitch
            p[floatPreferencesKey("volume")] = n.volume
            p[stringPreferencesKey("theme")] = n.theme.name
            p[floatPreferencesKey("fontScale")] = n.fontScale
            p[booleanPreferencesKey("fake")] = n.fakeMode
            p[booleanPreferencesKey("gifts")] = n.readGifts
            p[stringPreferencesKey("eulerKey")] = n.eulerKey
            p[stringPreferencesKey("eventRules")] = n.eventRules
            p[booleanPreferencesKey("quiet")] = n.quietEnabled
            p[intPreferencesKey("quietFrom")] = n.quietFromHour
            p[intPreferencesKey("quietTo")] = n.quietToHour
            p[longPreferencesKey("muteUntil")] = n.muteUntilMs
            p[booleanPreferencesKey("vibrations")] = n.vibrations
            p[booleanPreferencesKey("ducking")] = n.ducking
            p[stringPreferencesKey("voiceEngine")] = n.voiceEngine.name
            p[stringPreferencesKey("profileName")] = n.profileName
            p[stringPreferencesKey("googleClientId")] = n.googleClientId
            p[booleanPreferencesKey("wizardDone")] = n.wizardDone
            p[booleanPreferencesKey("standby")] = n.standbyEnabled
            p[intPreferencesKey("standbyMin")] = n.standbyIntervalMin
            p[booleanPreferencesKey("autoStart")] = n.autoStartLive
            p[intPreferencesKey("pauseSec")] = n.pauseSec
            p[booleanPreferencesKey("readComments")] = n.readComments
            p[stringPreferencesKey("authEmail")] = n.authEmail
            p[stringPreferencesKey("authSalt")] = n.authSalt
            p[stringPreferencesKey("authHash")] = n.authHash
            p[stringPreferencesKey("loggedInEmail")] = n.loggedInEmail
            p[stringPreferencesKey("pronunciation")] = n.pronunciation
            p[stringPreferencesKey("language")] = n.language
            try { context.getSharedPreferences("i18n", Context.MODE_PRIVATE)
                .edit().putString("language", n.language).apply() } catch (_: Throwable) {}
        }
    }
}
