package sk.tiktoklive.reader2026

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import sk.tiktoklive.reader2026.data.SettingsStore
import sk.tiktoklive.reader2026.filter.CommentFilter
import sk.tiktoklive.reader2026.filter.FilterResult
import sk.tiktoklive.reader2026.model.*
import sk.tiktoklive.reader2026.source.*
import sk.tiktoklive.reader2026.tts.Speech
import sk.tiktoklive.reader2026.tts.TtsCommentQueue
import sk.tiktoklive.reader2026.events.*
import sk.tiktoklive.reader2026.sound.SoundPlayer
import java.util.Calendar
import sk.tiktoklive.reader2026.i18n.L10n

/** Udalosti z notifikácie (tlačidlo Stop). */
object LiveEvents {
    val stopRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}

class MainViewModel(
    private val store: SettingsStore,
    private val piperSpeech: Speech,
    private val googleSpeech: Speech = piperSpeech,
    private val soundPlayer: SoundPlayer? = null,
    private val onVibrate: () -> Unit = {},
    private val realSource: CommentSource,
    private val fakeSource: CommentSource,
    private val onServiceStart: (String) -> Unit = {},
    private val onServiceStop: () -> Unit = {},
    private val liveStatus: LiveStatusSource = TikTokLiveStatusSource(),
    private val restoreOnStart: Boolean = false,
    private val isThermalThrottled: () -> Boolean = { false },
    private val checkpointSave: (String) -> Unit = {},
    private val checkpointLoad: () -> String = { "" }
) : ViewModel() {

    // Vrstva STATE
    private val _state = sk.tiktoklive.reader2026.state.ReaderStateStore()
    val state: StateFlow<UiState> = _state.state

    // Vrstva SERVICE (+ ADAPTER a LOG vnútri)
    private val readerService =
        sk.tiktoklive.reader2026.service.ReaderService(realSource, fakeSource)
    private val filter = CommentFilter()
    private var nextId = 1L
    private val giftMerger = GiftMerger()
    private val rateLimiter = RateLimiter()
    private val reconnectPolicy = sk.tiktoklive.reader2026.stability.ReconnectPolicy()
    private var reconnectJob: kotlinx.coroutines.Job? = null
    private var standbyJob: kotlinx.coroutines.Job? = null
    private var restoreDone = false
    private var lastSpeaker: String? = null

    // Stabilná Channel fronta (kapacita 50, DROP_OLDEST): komentáre sa
    // čítajú prísne jeden po druhom, čakanie na koniec vety cez
    // suspendCancellableCoroutine, timeout 15 s. Filtre bežia pred ňou.
    private val ttsQueue = TtsCommentQueue(
        engines = listOf(piperSpeech, googleSpeech).distinct(),
        speechProvider = { speech() },
        settingsProvider = { _state.value.settings },
        textTransform = { applyPronunciation(it) },
        onReading = { item ->
            markState(item.id, CommentState.READING)
            _state.update { it.copy(readingId = item.id) }
        },
        onDone = { item ->
            markState(item.id, CommentState.DONE)
            _state.update { if (it.readingId == item.id) it.copy(readingId = null) else it }
        },
        onDropped = { item, reason -> markState(item.id, CommentState.SKIPPED, reason) },
        onQueueSize = { size -> _state.update { it.copy(queueSize = size) } },
        onWatchdog = { msg ->
            sk.tiktoklive.reader2026.log.AppLog.log("tts-watchdog", msg)
            _state.update { it.copy(status = msg) }
        }
    )

    init {
        viewModelScope.launch {
            store.settings
                .catch { emit(AppSettings()) } // poškodené nastavenia nesmú zhodiť štart
                .collect { s ->
                    _state.update { it.copy(settings = s,
                        voices = runCatching { speech().voices() }.getOrDefault(emptyList())) }
                    try { piperSpeech.applySettings(s) } catch (_: Throwable) {}
                    try { googleSpeech.applySettings(s) } catch (_: Throwable) {}
                    // Po zabití procesu systémom obnov čítanie samo, bez klikania.
                    if (restoreOnStart && !restoreDone && s.username.isNotBlank() &&
                        _state.value.conn == ConnState.OFF) {
                        restoreDone = true
                        start()
                    }
                }
        }
        // onDone enginov obsluhuje TtsCommentQueue.
        viewModelScope.launch { LiveEvents.stopRequests.collect { stop() } }
    }

    private fun lang(): String = L10n.resolve(_state.value.settings.language)
    private fun tr(key: String, vararg a: Any) = L10n.t(lang(), key, *a)
    // Piper je slovenský hlas; pre ostatné jazyky číta Google hlas v danom jazyku.
    private fun speech(): Speech =
        if (lang() == "sk" && _state.value.settings.voiceEngine == VoiceEngine.PIPER)
            piperSpeech else googleSpeech

    private fun rule(type: EventType): EventRule =
        EventRule.decodeAll(_state.value.settings.eventRules).first { it.type == type }

    private fun isQuietNow(): Boolean {
        val s = _state.value.settings
        if (System.currentTimeMillis() < s.muteUntilMs) return true
        if (!s.quietEnabled) return false
        return QuietHours.isQuiet(Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
            s.quietFromHour, s.quietToHour)
    }

    fun mute10Minutes() {
        updateSettings { it.copy(muteUntilMs = System.currentTimeMillis() + 10 * 60 * 1000L) }
        ttsQueue.clearPending()
        _state.update { it.copy(status = tr("muted_status")) }
    }

    /** TEST HLASU: prečíta skúšobnú vetu aktuálnym hlasom. */
    fun testTts() {
        if (lang() != "sk" && googleSpeech is sk.tiktoklive.reader2026.tts.SpeechEngine &&
            !(googleSpeech as sk.tiktoklive.reader2026.tts.SpeechEngine).hasVoiceFor(lang()))
            enqueueSystem(tr("voice_missing"))
        enqueueSystem(tr("test_sentence"))
        _state.update { it.copy(status = tr("test_status")) }
    }

    /** ZNOVA PRIPOJIŤ: ručný reconnect bez čakania na backoff. */
    fun reconnect() {
        reconnectPolicy.reset()
        _state.update { it.copy(status = tr("reconnecting_status")) }
        start()
    }

    /** STLMENÉ MENÁ: zapne/vypne čítanie mien pred komentárom. */
    fun toggleMuteNames() {
        val muted = _state.value.settings.readName
        updateSettings { it.copy(readName = !muted) }
        _state.update { it.copy(status = if (muted) tr("names_not_read") else tr("names_read")) }
    }

    fun testSound(rule: EventRule) {
        soundPlayer?.play(rule.soundId, rule.volume, rule.customSoundUri)
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { store.update(transform) }
    }

    /** Pohotovostný režim: pravidelne kontroluje LIVE a pri začiatku spustí čítanie. */
    fun startStandby() {
        stopStandby()
        val s = _state.value.settings
        val user = TikTokCommentSource.normalizeUsername(s.username)
        if (user.isEmpty()) {
            _state.update { it.copy(status = tr("enter_name_first")) }; return
        }
        _state.update { it.copy(status = tr("standby_waiting", user)) }
        standbyJob = viewModelScope.launch {
            while (true) {
                val live = liveStatus.isLive(user)
                if (live == true) {
                    _state.update { it.copy(status = tr("user_started_live", user)) }
                    enqueueSystem(tr("user_started_stream", user))
                    if (_state.value.settings.autoStartLive) start()
                    break
                }
                kotlinx.coroutines.delay(
                    _state.value.settings.standbyIntervalMin.coerceIn(1, 60) * 60_000L)
            }
        }
    }

    fun stopStandby() { standbyJob?.cancel(); standbyJob = null }

    fun start() {
        val s = _state.value.settings
        val user = TikTokCommentSource.normalizeUsername(s.username)
        if (user.isEmpty() && !s.fakeMode) {
            _state.update { it.copy(status = tr("enter_name_first"), conn = ConnState.ERROR) }
            return
        }
        stopInternal(clearStatus = false)
        filter.reset(); lastSpeaker = null
        _state.update { it.copy(conn = ConnState.CONNECTING, status = tr("connecting_to", user)) }
        try { onServiceStart(user) } catch (_: Throwable) {}
        viewModelScope.launch {
            // Vrstva SERVICE: izolácia + adaptér udalostí.
            readerService.connect(user, s.eulerKey, s.fakeMode) { ev ->
                viewModelScope.launch {
                    try { handle(ev, user) } catch (_: Throwable) {}
                }
            }
        }
    }

    private fun handle(ev: sk.tiktoklive.reader2026.adapter.ReaderEvent, user: String) {
        when (ev) {
            sk.tiktoklive.reader2026.adapter.ReaderEvent.Connected -> {
                reconnectPolicy.onConnected()
                _state.update { it.copy(conn = ConnState.LIVE, status = tr("live_reading", user)) }
                saveCheckpoint(wasLive = true, user = user)
                enqueueSystem(tr("connected_stream", user))
            }
            is sk.tiktoklive.reader2026.adapter.ReaderEvent.Comment -> onComment(ev.user, ev.text)
            is sk.tiktoklive.reader2026.adapter.ReaderEvent.Gift -> {
                if (_state.value.settings.readGifts) {
                    val done = giftMerger.add(ev.user, ev.gift, ev.combo, System.currentTimeMillis())
                    done.forEach { announceGift(it) }
                    viewModelScope.launch {
                        kotlinx.coroutines.delay(2100)
                        giftMerger.flushExpired(System.currentTimeMillis()).forEach { announceGift(it) }
                    }
                }
            }
            is sk.tiktoklive.reader2026.adapter.ReaderEvent.Simple ->
                announceEvent(ev.type, ev.user)
            is sk.tiktoklive.reader2026.adapter.ReaderEvent.Disconnected -> {
                if ((_state.value.conn == ConnState.LIVE ||
                     _state.value.conn == ConnState.CONNECTING) &&
                    !_state.value.settings.fakeMode) {
                    // Reconnect s exponenciálnym backoffom 2-60 s a jitterom;
                    // po 5 pádoch pauza 2 minúty. Zastaví len STOP.
                    val waitMs = reconnectPolicy.nextDelayMs()
                    val attempt = reconnectPolicy.attempt
                    _state.update { it.copy(conn = ConnState.CONNECTING,
                        status = tr("conn_dropped", waitMs / 1000, attempt)) }
                    reconnectJob?.cancel()
                    reconnectJob = viewModelScope.launch {
                        kotlinx.coroutines.delay(waitMs)
                        if (_state.value.conn == ConnState.CONNECTING) start()
                    }
                } else if (_state.value.conn != ConnState.OFF) {
                    stopInternal(clearStatus = false)
                    _state.update { it.copy(conn = ConnState.OFF, status = ev.reason) }
                }
            }
            is sk.tiktoklive.reader2026.adapter.ReaderEvent.Error -> {
                stopInternal(clearStatus = false)
                _state.update { it.copy(conn = ConnState.ERROR, status = ev.message, diagnostics = ev.detail) }
                enqueueSystem(ev.message)
            }
        }
    }

    private fun announceGift(g: GiftMerger.Pending) {
        // Nové schválené zvuky podľa darčeka; hlas hovorí len pri najväčších.
        val n = g.gift.lowercase()
        val sound = when {
            "rose" in n || "ruž" in n || "ruz" in n -> "ruzicka"
            "doughnut" in n || "šiš" in n || "sis" in n -> "rieka"
            "money gun" in n || "pišto" in n -> "pistola"
            "swan" in n || "labu" in n -> "labut"
            "train" in n || "vlak" in n -> "vlak"
            "galaxy" in n || "galax" in n -> "galaxia"
            "lion" in n || "lev" in n -> "lev"
            "universe" in n || "gorilla" in n || "whale" in n || "phoenix" in n ||
                "jet" in n || "sports car" in n || "motorcycle" in n -> "peniaze"
            else -> "minca"
        }
        val biggest = sound == "lev" || sound == "galaxia" || sound == "peniaze"
        soundPlayer?.play(sound, 1.0f)
        if (biggest) {
            val text = tr("gift_thanks", g.gift, g.user)
            addItem(g.user, text, text, CommentState.QUEUED, null, EventType.GIFT, 5)
                ?.let { enqueue(it) }
        } else {
            addItem(g.user, g.gift, null, CommentState.SKIPPED, tr("only_sound"), EventType.GIFT, 5)
        }
    }

    private fun announceEvent(type: EventType, user: String, darcek: String = "",
                              pocet: Int = 0, lajky: Int = 0) {
        if (type == EventType.LIKE) return
        val r = rule(type)
        val tpl = localizedTemplate(type, r.template)
        val text = Templates.render(tpl, user, darcek, pocet, lajky)
        if (!r.enabled) {
            addItem(user, text, null, CommentState.SKIPPED, tr("disabled_reason"), type, r.priority); return
        }
        if (!rateLimiter.allow(type, r.limitPerMinute, System.currentTimeMillis())) {
            addItem(user, text, null, CommentState.SKIPPED, tr("limit_reason"), type, r.priority); return
        }
        if (isQuietNow()) {
            addItem(user, text, null, CommentState.SKIPPED, tr("quiet_reason"), type, r.priority); return
        }
        if (_state.value.settings.vibrations) try { onVibrate() } catch (_: Throwable) {}
        // Zvuk + TTS ducking: zvuk hrá, hlas nasleduje vo fronte.
        soundPlayer?.play(r.soundId, r.volume, r.customSoundUri)
        addItem(user, text, text, CommentState.QUEUED, null, type, r.priority)?.let { enqueue(it) }
    }

    /** Predvolené slovenské šablóny sa čítajú vo vybranom jazyku; vlastné šablóny používateľa sa nemenia. */
    private fun localizedTemplate(type: EventType, template: String): String {
        val defaults = EventRule.defaults().first { it.type == type }.template
        return if (template == defaults) tr("tpl_" + type.name.lowercase()) else template
    }

    fun onComment(user: String, raw: String) {
        val s = _state.value.settings
        if (!s.readComments) return
        // Tepelná ochrana: pri prehriatí komentáre preskoč, darčeky idú ďalej.
        if (try { isThermalThrottled() } catch (_: Throwable) { false }) {
            addItem(user, raw, null, CommentState.SKIPPED, tr("overheat_reason"))
            return
        }
        val result = try { filter.evaluate(user, raw, s) }
            catch (_: Throwable) { FilterResult.Skip(tr("filter_error")) }
        when (val r = result) {
            is FilterResult.Ok -> {
                val rule = rule(EventType.COMMENT)
                if (!rule.enabled) {
                    addItem(user, raw, null, CommentState.SKIPPED, tr("disabled_reason"), EventType.COMMENT, rule.priority)
                } else if (!rateLimiter.allow(EventType.COMMENT, rule.limitPerMinute, System.currentTimeMillis())) {
                    addItem(user, raw, null, CommentState.SKIPPED, tr("limit_reason"), EventType.COMMENT, rule.priority)
                } else if (isQuietNow()) {
                    addItem(user, raw, null, CommentState.SKIPPED, tr("quiet_reason"), EventType.COMMENT, rule.priority)
                } else {
                    // Meno čítaj len keď sa zmení oproti predošlému komentáru.
                    val cleanUser = sk.tiktoklive.reader2026.filter.CommentFilter.cleanName(user)
                    val spoken = if (s.readName && cleanUser != lastSpeaker)
                        Templates.render(localizedTemplate(EventType.COMMENT, rule.template), cleanUser, text = r.spoken) else r.spoken
                    lastSpeaker = cleanUser
                    addItem(user, raw, spoken, CommentState.QUEUED, null,
                        EventType.COMMENT, rule.priority)?.let { enqueue(it) }
                }
            }
            is FilterResult.Skip -> addItem(user, raw, null, CommentState.SKIPPED, r.reason)
        }
    }

    private fun enqueueSystem(text: String) {
        addItem(tr("system"), text, text, CommentState.QUEUED)?.let { enqueue(it) }
    }

    private fun addItem(user: String, raw: String, spoken: String?,
                        state: CommentState, reason: String? = null,
                        type: EventType = EventType.COMMENT, priority: Int = 2): CommentItem? {
        val item = CommentItem(nextId++, user, raw, spoken, state, reason,
            eventType = type, priority = priority)
        _state.update { it.copy(comments = (listOf(item) + it.comments).take(60)) }
        return item
    }

    private fun enqueue(item: CommentItem) {
        ttsQueue.enqueue(item)
    }

    fun applyPronunciation(text: String): String {
        var out = text
        _state.value.settings.pronunciation.lines().forEach { line ->
            val parts = line.split("=", limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank())
                out = out.replace(parts[0].trim(), parts[1].trim(), ignoreCase = true)
        }
        return out
    }

    fun skipCurrent() {
        ttsQueue.skipCurrent()
    }

    /** Stop okamžite zastaví reč a vyčistí frontu. */
    private fun saveCheckpoint(wasLive: Boolean, user: String =
        _state.value.settings.username) {
        try {
            checkpointSave(
                sk.tiktoklive.reader2026.stability.Checkpoint(
                    username = user, wasLive = wasLive,
                    commentsRead = _state.value.comments
                        .count { it.state == CommentState.DONE },
                    savedAtMs = System.currentTimeMillis()
                ).encode()
            )
        } catch (_: Throwable) {}
    }

    /** Posledný checkpoint (po páde/reštarte), alebo null. */
    fun lastCheckpoint(): sk.tiktoklive.reader2026.stability.Checkpoint? =
        try {
            sk.tiktoklive.reader2026.stability.Checkpoint.decode(checkpointLoad())
        } catch (_: Throwable) { null }

    fun stop() {
        saveCheckpoint(wasLive = false)
        reconnectPolicy.reset()
        stopStandby()
        stopInternal(clearStatus = false)
        _state.update { it.copy(conn = ConnState.OFF, status = tr("disconnected"), queueSize = 0, readingId = null) }
    }

    private fun stopInternal(clearStatus: Boolean) {
        reconnectJob?.cancel(); reconnectJob = null
        readerService.disconnect()
        ttsQueue.clearPending()
        giftMerger.flushAll(); rateLimiter.reset()
        try { onServiceStop() } catch (_: Throwable) {}
        if (clearStatus) _state.update { it.copy(queueSize = 0, readingId = null) }
    }

    private fun markState(id: Long, st: CommentState, reason: String? = null) {
        _state.update { ui ->
            ui.copy(comments = ui.comments.map {
                if (it.id == id) it.copy(state = st, skipReason = reason ?: it.skipReason) else it
            })
        }
    }

    override fun onCleared() {
        stopStandby()
        stopInternal(clearStatus = true)
        ttsQueue.shutdown()
        piperSpeech.shutdown(); googleSpeech.shutdown(); soundPlayer?.release()
        super.onCleared()
    }
}
