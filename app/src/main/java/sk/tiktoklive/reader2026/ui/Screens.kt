package sk.tiktoklive.reader2026.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import sk.tiktoklive.reader2026.R
import sk.tiktoklive.reader2026.model.*
import sk.tiktoklive.reader2026.sound.SoundPlayer
import sk.tiktoklive.reader2026.i18n.L10n
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    state: UiState,
    onUsername: (String) -> Unit,
    onStartStop: () -> Unit,
    onSkip: () -> Unit,
    onSettings: () -> Unit,
    onMute: () -> Unit = {},
    onStandby: () -> Unit = {},
    onTestTts: () -> Unit = {},
    onReconnect: () -> Unit = {},
    onMuteNames: () -> Unit = {}
) {
    val lang = L10n.resolve(state.settings.language)
    fun tr(key: String, vararg a: Any) = L10n.t(lang, key, *a)
    val haptics = LocalHapticFeedback.current
    val live = state.conn == ConnState.LIVE || state.conn == ConnState.CONNECTING
    var showSheet by remember { mutableStateOf(false) }
    // ZAMKNÚŤ UI: ovládanie sa vypne, ostane len tlačidlo ODOMKNÚŤ.
    var uiLocked by remember { mutableStateOf(false) }
    val giftCount = state.comments.count { it.eventType == EventType.GIFT }
    val commentCount = state.comments.count { it.eventType == EventType.COMMENT }
    Column(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Taktický HUD panel: stav, cieľ a počítadlá ako prístrojová doska.
        Column(
            Modifier.fillMaxWidth()
                .background(Tactical.Panel, RoundedCornerShape(6.dp))
                .border(2.dp, Tactical.PanelBorder, RoundedCornerShape(6.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("VAŠKOV HUD // TIKTOK LIVE",
                fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold,
                color = Tactical.Phosphor, style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics {
                    contentDescription = tr("hud_desc") })
            Text(
                when (state.conn) {
                    ConnState.LIVE -> tr("state_live")
                    ConnState.CONNECTING -> tr("state_connecting")
                    ConnState.ERROR -> tr("state_error")
                    ConnState.OFF -> tr("state_off")
                },
                fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
                color = when (state.conn) {
                    ConnState.LIVE -> Tactical.Phosphor
                    ConnState.CONNECTING -> Tactical.Amber
                    ConnState.ERROR -> Tactical.Danger
                    ConnState.OFF -> Tactical.TextDim
                },
                style = MaterialTheme.typography.titleMedium,
                // Stav vždy aj slovom, nielen farbou; TalkBack ho ohlási.
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            Text(state.status, color = Tactical.TextMain,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            OutlinedTextField(
                value = state.settings.username, onValueChange = onUsername,
                label = { Text(tr("username_label")) },
                singleLine = true, enabled = !live && !uiLocked,
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                    .semantics { contentDescription = tr("username_field") }
            )
            val reading = state.comments.firstOrNull { it.id == state.readingId }
            Text(
                if (reading != null) tr("reading_now_user", reading.user)
                else tr("reading_none"),
                fontFamily = FontFamily.Monospace, color = Tactical.Cyan,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.semantics {
                    contentDescription = if (reading != null)
                        tr("reading_desc_user", reading.user)
                    else tr("reading_desc_none")
                }
            )
        }
        StartStopButton(live = live, connecting = state.conn == ConnState.CONNECTING, lang = lang) {
            if (!uiLocked) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onStartStop()
            }
        }
        // HUD ovládanie: TEST HLASU, ZNOVA PRIPOJIŤ, STLMENÉ MENÁ, ZAMKNÚŤ UI.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton(tr("test_voice"), tr("test_voice_desc2"),
                enabled = !uiLocked, modifier = Modifier.weight(1f)) { onTestTts() }
            HudButton(tr("reconnect"), tr("reconnect_desc"),
                enabled = !uiLocked, modifier = Modifier.weight(1f)) { onReconnect() }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton(
                if (state.settings.readName) tr("muted_names_off") else tr("muted_names_on"),
                if (state.settings.readName) tr("muted_desc_off") else tr("muted_desc_on"),
                enabled = !uiLocked, modifier = Modifier.weight(1f)) { onMuteNames() }
            HudButton(
                if (uiLocked) tr("unlock_ui") else tr("lock_ui"),
                if (uiLocked) tr("unlock_desc") else tr("lock_desc"),
                enabled = true, modifier = Modifier.weight(1f)) { uiLocked = !uiLocked }
        }
        if (uiLocked) Text(tr("ui_locked"),
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            color = Tactical.Amber, style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })

        Text(tr("comments"),
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        if (state.comments.isEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Text(tr("no_comments"),
                    Modifier.padding(20.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(state.comments, key = { it.id }) { c ->
                CommentCard(c = c, reading = c.id == state.readingId, lang = lang)
            }
        }

        OutlinedButton(onClick = { showSheet = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                .semantics { contentDescription = tr("comments_panel_desc") }) {
            Text(tr("comments_panel"), style = MaterialTheme.typography.titleMedium)
        }
        if (showSheet) {
            ModalBottomSheet(onDismissRequest = { showSheet = false }) {
                Text(tr("comments_events"), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.comments, key = { it.id }) { c ->
                        CommentCard(c = c, reading = c.id == state.readingId, lang = lang)
                    }
                }
            }
        }
        if (state.settings.standbyEnabled) OutlinedButton(onClick = onStandby,
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                .semantics { contentDescription = tr("wait_live") }) {
            Icon(Icons.Rounded.HourglassTop, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(tr("wait_live"), style = MaterialTheme.typography.titleMedium)
        }
        OutlinedButton(onClick = onMute, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .semantics { contentDescription = tr("mute10") }) {
            Icon(Icons.Rounded.VolumeOff, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(tr("mute10"), style = MaterialTheme.typography.titleMedium)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = onSkip,
                modifier = Modifier.weight(1f).heightIn(min = 72.dp)
                    .semantics { contentDescription = tr("skip") }
            ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr("skip"), style = MaterialTheme.typography.titleMedium)
            }
            Button(
                onClick = onSettings,
                modifier = Modifier.weight(1f).heightIn(min = 72.dp)
                    .semantics { contentDescription = tr("settings") }
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr("settings"), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
fun HudButton(text: String, description: String, enabled: Boolean,
              modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, enabled = enabled,
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Tactical.Phosphor),
        modifier = modifier.heightIn(min = 64.dp)
            .semantics { contentDescription = description }
    ) {
        Text(text, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun StartStopButton(modifier: Modifier = Modifier, live: Boolean, connecting: Boolean,
                    lang: String = "sk", onClick: () -> Unit) {
    fun tr(key: String, vararg a: Any) = L10n.t(lang, key, *a)
    // Najväčšie tlačidlo obrazovky: hranatý HUD spínač, stav aj slovom.
    val accent = if (live) Tactical.Danger else Tactical.Phosphor
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = Tactical.Panel, contentColor = accent),
        shape = RoundedCornerShape(6.dp),
        modifier = modifier.fillMaxWidth().heightIn(min = 96.dp)
            .border(3.dp, accent, RoundedCornerShape(6.dp))
            .semantics {
                contentDescription = if (live) tr("stop_desc") else tr("start_desc")
            }
    ) {
        if (connecting) CircularProgressIndicator(color = Tactical.Amber)
        else Icon(if (live) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            contentDescription = null, modifier = Modifier.size(44.dp))
        Spacer(Modifier.width(12.dp))
        Text(if (live) tr("stop") else tr("start"),
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun HudCell(label: String, count: Int, modifier: Modifier = Modifier) {
    Column(
        modifier.background(Tactical.Bg, RoundedCornerShape(4.dp))
            .border(1.dp, Tactical.PanelBorder, RoundedCornerShape(4.dp))
            .padding(vertical = 8.dp, horizontal = 4.dp)
            .semantics { contentDescription = "$label $count" },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(count.toString(), fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold, color = Tactical.Phosphor,
            style = MaterialTheme.typography.titleLarge)
        Text(label, fontFamily = FontFamily.Monospace, color = Tactical.TextDim,
            style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun CounterChip(label: String, count: Int) {
    AssistChip(onClick = {},
        label = { Text("$label: $count") },
        modifier = Modifier.heightIn(min = 48.dp)
            .semantics { contentDescription = "$label $count" })
}

@Composable
fun CommentCard(modifier: Modifier = Modifier, c: CommentItem, reading: Boolean, lang: String = "sk") {
    fun tr(key: String, vararg a: Any) = L10n.t(lang, key, *a)
    val skipped = c.state == CommentState.SKIPPED
    Card(
        modifier.fillMaxWidth().then(if (skipped) Modifier.alpha(0.55f) else Modifier),
        colors = CardDefaults.cardColors(
            containerColor = if (reading) MaterialTheme.colorScheme.primaryContainer
                             else MaterialTheme.colorScheme.surfaceVariant
        ),
        shape = RoundedCornerShape(6.dp),
        border = if (reading) androidx.compose.foundation.BorderStroke(
            2.dp, Tactical.Phosphor) else null
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(when (c.eventType) {
                    EventType.GIFT -> Icons.Rounded.CardGiftcard
                    EventType.FOLLOW -> Icons.Rounded.PersonAdd
                    EventType.SHARE -> Icons.Rounded.Share
                    EventType.LIKE -> Icons.Rounded.Favorite
                    EventType.JOIN -> Icons.Rounded.Login
                    EventType.END -> Icons.Rounded.StopCircle
                    EventType.COMMENT -> Icons.Rounded.ChatBubble
                }, contentDescription = tr("event_" + c.eventType.name.lowercase()),
                    tint = when (c.eventType) {
                        EventType.GIFT -> Sunset.Orange
                        EventType.FOLLOW -> Sunset.Pink
                        EventType.LIKE -> Sunset.Pink
                        else -> MaterialTheme.colorScheme.primary
                    })
                Spacer(Modifier.width(8.dp))
                Text(tr("event_" + c.eventType.name.lowercase()) + " • " + c.user, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium)
            }
            Text(c.rawText, style = MaterialTheme.typography.bodyLarge)
            if (reading) Text(tr("reading_now"),
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            if (skipped) Text(tr("skipped", c.skipReason ?: "spam"),
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}


/**
 * Boot intro obrazovka: taktický HUD štart systému.
 * Riadky kontroly nabiehajú postupne, po skončení sa sama prepne ďalej.
 * TalkBack: nadpis a stav sú ohlásené, tlačidlo ZAČAŤ intro preskočí.
 */
@Composable
fun IntroScreen(onDone: () -> Unit) {
    val lang = L10n.resolve("")
    fun tr(key: String, vararg a: Any) = L10n.t(lang, key, *a)
    val bootLines = listOf(
        tr("boot1"),
        tr("boot2"),
        tr("boot3"),
        tr("boot4"),
        tr("boot5")
    )
    var shown by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        for (i in bootLines.indices) {
            shown = i + 1
            kotlinx.coroutines.delay(450)
        }
        kotlinx.coroutines.delay(500)
        onDone()
    }
    Column(
        Modifier.fillMaxSize().background(Tactical.Bg).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("VAŠKOV HUD",
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold,
            color = Tactical.Phosphor, style = MaterialTheme.typography.displaySmall,
            modifier = Modifier.semantics {
                contentDescription = tr("intro_title_desc") })
        Spacer(Modifier.height(8.dp))
        Text(tr("intro_sub"),
            fontFamily = FontFamily.Monospace, color = Tactical.Amber,
            style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(28.dp))
        Column(
            Modifier.fillMaxWidth()
                .background(Tactical.Panel, RoundedCornerShape(6.dp))
                .border(2.dp, Tactical.PanelBorder, RoundedCornerShape(6.dp))
                .padding(16.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            bootLines.take(shown).forEach { line ->
                Text("> $line", fontFamily = FontFamily.Monospace,
                    color = Tactical.Phosphor,
                    style = MaterialTheme.typography.bodyLarge)
            }
        }
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onDone,
            colors = ButtonDefaults.buttonColors(
                containerColor = Tactical.Panel, contentColor = Tactical.Phosphor),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp)
                .border(3.dp, Tactical.Phosphor, RoundedCornerShape(6.dp))
                .semantics { contentDescription = tr("begin_desc") }
        ) {
            Text(tr("begin"), fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    state: UiState,
    onBack: () -> Unit,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onTestVoice: () -> Unit,
    onTestSound: (EventRule) -> Unit = {},
    onAuth: (String, String, Boolean) -> String = { _, _, _ -> "" },
    onSavePassword: (String, String) -> Unit = { _, _ -> }
) {
    val s = state.settings
    val lang = L10n.resolve(s.language)
    fun tr(key: String, vararg a: Any) = L10n.t(lang, key, *a)
    Column(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(56.dp)
                .semantics { contentDescription = tr("back") }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
            }
            Text(tr("settings"),
                style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }

        Section(tr("language"), tr("language_auto"))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf("" to tr("language_auto")) + L10n.supported).chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (code, name) ->
                        FilterChip(selected = s.language == code, label = { Text(name) },
                            onClick = { onChange { it.copy(language = code) } },
                            modifier = Modifier.heightIn(min = 56.dp)
                                .semantics { contentDescription = tr("language") + ": " + name })
                    }
                }
            }
        }

        Section(tr("voice_section"), tr("voice_section_desc"))
        Text(tr("voice_reading"), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = s.voiceEngine == VoiceEngine.PIPER,
                label = { Text(tr("vasek_voice_name")) },
                onClick = { onChange { it.copy(voiceEngine = VoiceEngine.PIPER) } },
                modifier = Modifier.heightIn(min = 56.dp)
                    .semantics { contentDescription = tr("vasek_voice_desc") })
            FilterChip(selected = s.voiceEngine == VoiceEngine.GOOGLE,
                label = { Text(tr("google_voice_name")) },
                onClick = { onChange { it.copy(voiceEngine = VoiceEngine.GOOGLE) } },
                modifier = Modifier.heightIn(min = 56.dp)
                    .semantics { contentDescription = tr("google_voice_desc") })
        }
        SwitchRow(tr("read_username"), s.readName) { v -> onChange { it.copy(readName = v) } }
        SwitchRow(tr("read_gifts"), s.readGifts) { v -> onChange { it.copy(readGifts = v) } }
        SliderRow(tr("voice_speed"), s.speechRate, 0.5f..2.0f) { v -> onChange { it.copy(speechRate = v) } }
        SliderRow(tr("pitch"), s.pitch, 0.5f..2.0f) { v -> onChange { it.copy(pitch = v) } }
        SliderRow(tr("volume"), s.volume, 0f..1f) { v -> onChange { it.copy(volume = v) } }
        if (state.voices.isNotEmpty()) {
            Text(tr("voice_section"), style = MaterialTheme.typography.titleMedium)
            state.voices.take(12).forEach { v ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = s.voiceName == v,
                        onClick = { onChange { it.copy(voiceName = v) } },
                        modifier = Modifier.size(56.dp)
                            .semantics { contentDescription = tr("voice_label", v) })
                    Text(v, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        BigButton(tr("try_voice"), onTestVoice)

        Section(tr("filters"), tr("filters_desc"))
        SwitchRow(tr("filters_on"), s.filtersEnabled) { v -> onChange { it.copy(filtersEnabled = v) } }
        TextFieldRow(tr("blocked_words"), s.blockedWords) { v ->
            onChange { it.copy(blockedWords = v) } }
        TextFieldRow(tr("ignored_users"), s.ignoredUsers) { v ->
            onChange { it.copy(ignoredUsers = v) } }
        SliderRow(tr("max_len", s.maxLength),
            s.maxLength.toFloat(), 30f..500f) { v -> onChange { it.copy(maxLength = v.toInt()) } }
        SliderRow(tr("repeat_window", s.repeatWindowSec),
            s.repeatWindowSec.toFloat(), 5f..300f) { v -> onChange { it.copy(repeatWindowSec = v.toInt()) } }
        SliderRow(tr("flood", s.floodLimit),
            s.floodLimit.toFloat(), 1f..20f) { v -> onChange { it.copy(floodLimit = v.toInt()) } }
        SliderRow(tr("queue_size", s.queueMax),
            s.queueMax.toFloat(), 5f..100f) { v -> onChange { it.copy(queueMax = v.toInt()) } }
        var filterTest by remember { mutableStateOf("") }
        var filterResult by remember { mutableStateOf("") }
        TextFieldRow(tr("filter_test"), filterTest) { filterTest = it }
        BigButton(tr("try_filter")) {
            filterResult = when (val r = sk.tiktoklive.reader2026.filter.CommentFilter()
                .evaluate("test", filterTest, s)) {
                is sk.tiktoklive.reader2026.filter.FilterResult.Ok -> tr("filter_read", r.spoken)
                is sk.tiktoklive.reader2026.filter.FilterResult.Skip -> tr("filter_skip", r.reason)
            }
        }
        if (filterResult.isNotBlank()) Text(filterResult,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })

        Section(tr("display"), tr("display_desc"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(ThemeMode.DARK to tr("theme_dark"), ThemeMode.LIGHT to tr("theme_light"), ThemeMode.AUTO to tr("theme_auto"), ThemeMode.AMOLED to tr("theme_amoled"))
                .forEach { (mode, label) ->
                    FilterChip(selected = s.theme == mode, label = { Text(label) },
                        onClick = { onChange { it.copy(theme = mode) } },
                        modifier = Modifier.heightIn(min = 56.dp)
                            .semantics { contentDescription = tr("theme_desc", label) })
                }
        }
        SliderRow(tr("font_size"), s.fontScale, 0.8f..1.6f) { v -> onChange { it.copy(fontScale = v) } }

        Section(tr("sounds_events"), tr("sounds_events_desc"))
        SwitchRow(tr("vibrations"), s.vibrations) { v -> onChange { it.copy(vibrations = v) } }
        SwitchRow(tr("ducking"), s.ducking) { v -> onChange { it.copy(ducking = v) } }
        SwitchRow(tr("quiet_mode"), s.quietEnabled) { v -> onChange { it.copy(quietEnabled = v) } }
        SliderRow(tr("quiet_from", s.quietFromHour), s.quietFromHour.toFloat(), 0f..23f) { v ->
            onChange { it.copy(quietFromHour = v.toInt()) } }
        SliderRow(tr("quiet_to", s.quietToHour), s.quietToHour.toFloat(), 0f..23f) { v ->
            onChange { it.copy(quietToHour = v.toInt()) } }
        EventRule.decodeAll(s.eventRules).filter { it.type != EventType.LIKE }.forEach { rule ->
            EventRuleEditor(rule, lang = lang,
                onUpdate = { updated ->
                    val rules = EventRule.decodeAll(s.eventRules).map {
                        if (it.type == updated.type) updated else it }
                    onChange { it.copy(eventRules = EventRule.encodeAll(rules)) }
                },
                onTestSound = onTestSound)
        }

        Section(tr("account"), tr("account_desc"))
        if (s.loggedInEmail.isNotBlank())
            Text(tr("logged_in", s.loggedInEmail), style = MaterialTheme.typography.bodyLarge)
        var authEmail by remember { mutableStateOf(s.authEmail) }
        var authPassword by remember { mutableStateOf("") }
        var authMessage by remember { mutableStateOf("") }
        TextFieldRow(tr("email"), authEmail) { authEmail = it }
        OutlinedTextField(value = authPassword, onValueChange = { authPassword = it },
            label = { Text(tr("password")) },
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                .semantics { contentDescription = tr("password") })
        BigButton(tr("register")) {
            authMessage = onAuth(authEmail, authPassword, true)
            if (authMessage.isNotBlank() && s.loggedInEmail.isNotBlank() || authMessage.contains("@")) onSavePassword(authEmail, authPassword)
        }
        BigButton(tr("login")) { authMessage = onAuth(authEmail, authPassword, false) }
        if (s.loggedInEmail.isNotBlank())
            BigButton(tr("logout")) {
                onChange { it.copy(loggedInEmail = "") }; authMessage = tr("logged_out")
            }
        if (authMessage.isNotBlank())
            Text(authMessage, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })

        Section(tr("standby"), tr("standby_desc"))
        SwitchRow(tr("standby_mode"), s.standbyEnabled) { v -> onChange { it.copy(standbyEnabled = v) } }
        SwitchRow(tr("auto_read_live"), s.autoStartLive) { v ->
            onChange { it.copy(autoStartLive = v) } }
        SliderRow(tr("check_minutes", s.standbyIntervalMin),
            s.standbyIntervalMin.toFloat(), 1f..30f) { v ->
            onChange { it.copy(standbyIntervalMin = v.toInt()) } }

        Section(tr("pronunciation"), tr("pronunciation_desc"))
        TextFieldRow(tr("pronunciation_field"), s.pronunciation) { v ->
            onChange { it.copy(pronunciation = v) } }
        Text(tr("pronunciation_example"),
            style = MaterialTheme.typography.bodyMedium)

        Section(tr("export_import"), tr("export_import_desc"))
        var exportText by remember { mutableStateOf("") }
        BigButton(tr("export_settings")) {
            exportText = "meno=" + s.username + "\nhlas=" + s.voiceEngine.name +
                "\ntema=" + s.theme.name + "\nrychlost=" + s.speechRate
        }
        TextFieldRow(tr("export_text"), exportText) { exportText = it }
        BigButton(tr("import_text")) {
            exportText.lines().forEach { line ->
                val parts = line.split("=", limit = 2)
                if (parts.size == 2) when (parts[0].trim()) {
                    "meno" -> onChange { it.copy(username = parts[1].trim()) }
                    "rychlost" -> parts[1].trim().toFloatOrNull()?.let { r ->
                        onChange { it.copy(speechRate = r) } }
                }
            }
        }

        Section(tr("about"), tr("about_desc"))
        Text(tr("about_text"),
            style = MaterialTheme.typography.bodyMedium)

        Section(tr("stability"), tr("stability_desc"))
        val ctx = androidx.compose.ui.platform.LocalContext.current
        BigButton(tr("battery_allow")) {
            try {
                val intent = android.content.Intent(
                    android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    android.net.Uri.parse("package:" + ctx.packageName))
                ctx.startActivity(intent)
            } catch (_: Throwable) {
                try {
                    ctx.startActivity(android.content.Intent(
                        android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (_: Throwable) {}
            }
        }
        Text(tr("battery_help"),
            style = MaterialTheme.typography.bodyMedium)
        var diag by remember { mutableStateOf("") }
        BigButton(tr("show_diag")) {
            val count = ctx.getSharedPreferences("crashes", android.content.Context.MODE_PRIVATE)
                .getInt("count", 0)
            diag = sk.tiktoklive.reader2026.stability.Diagnostics.summary(ctx, count)
        }
        if (diag.isNotBlank()) Text(diag, style = MaterialTheme.typography.bodyMedium)

        Section(tr("test_connection"), tr("test_connection_desc"))
        SwitchRow(tr("fake_mode"), s.fakeMode) { v -> onChange { it.copy(fakeMode = v) } }
        TextFieldRow(tr("euler_key"), s.eulerKey) { v -> onChange { it.copy(eulerKey = v) } }
        if (state.diagnostics.isNotBlank())
            Text(tr("diagnostics", state.diagnostics), style = MaterialTheme.typography.bodyMedium)
        Text(tr("copyright"),
            style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun EventRuleEditor(rule: EventRule, onUpdate: (EventRule) -> Unit,
                            lang: String = "sk",
                            onTestSound: (EventRule) -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchRow(L10n.t(lang, "event_" + rule.type.name.lowercase()), rule.enabled) { v -> onUpdate(rule.copy(enabled = v)) }
            Text(L10n.t(lang, "sound"), style = MaterialTheme.typography.titleMedium)
            SoundPlayer.SOUNDS.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (id, label) ->
                        FilterChip(selected = rule.soundId == id && rule.customSoundUri.isBlank(),
                            label = { Text(L10n.t(lang, "sound_" + id)) },
                            onClick = { onUpdate(rule.copy(soundId = id, customSoundUri = "")) },
                            modifier = Modifier.heightIn(min = 56.dp)
                                .semantics { contentDescription = L10n.t(lang, "sound_desc", L10n.t(lang, "sound_" + id), L10n.t(lang, "event_" + rule.type.name.lowercase())) })
                    }
                }
            }
            val picker = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) onUpdate(rule.copy(customSoundUri = uri.toString()))
            }
            BigButton(L10n.t(lang, "import_sound")) {
                picker.launch(arrayOf("audio/mpeg", "audio/wav", "audio/x-wav", "audio/ogg"))
            }
            if (rule.customSoundUri.isNotBlank())
                Text(L10n.t(lang, "custom_sound_set"), style = MaterialTheme.typography.bodyMedium)
            BigButton(L10n.t(lang, "try_sound", L10n.t(lang, "event_" + rule.type.name.lowercase()))) { onTestSound(rule) }
            SliderRow(L10n.t(lang, "sound_volume"), rule.volume, 0f..1f) { v -> onUpdate(rule.copy(volume = v)) }
            SliderRow(L10n.t(lang, "priority", rule.priority), rule.priority.toFloat(), 1f..5f) { v ->
                onUpdate(rule.copy(priority = v.toInt())) }
            SliderRow(L10n.t(lang, "limit_minute", rule.limitPerMinute),
                rule.limitPerMinute.toFloat(), 1f..60f) { v ->
                onUpdate(rule.copy(limitPerMinute = v.toInt())) }
            TextFieldRow(L10n.t(lang, "template_field"), rule.template) { v ->
                onUpdate(rule.copy(template = v)) }
        }
    }
}

@Composable
private fun Section(title: String, desc: String) {
    Column(Modifier.padding(top = 12.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary)
        Text(desc, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange,
            modifier = Modifier.semantics { contentDescription = label })
    }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>,
                      onChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Slider(value = value, onValueChange = onChange, valueRange = range,
            modifier = Modifier.heightIn(min = 56.dp)
                .semantics { contentDescription = label })
    }
}

@Composable
private fun TextFieldRow(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .semantics { contentDescription = label })
}

@Composable
private fun BigButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
        .semantics { contentDescription = label }) {
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

// ---- Previews: načítavanie, prázdne, chyba, obsah, tmavá, veľké písmo ----
private fun previewState(conn: ConnState, status: String, comments: List<CommentItem> = emptyList()) =
    UiState(settings = AppSettings(username = "vasek"), conn = conn, status = status, comments = comments)

@Preview(showBackground = true) @Composable
private fun PreviewEmpty() = SunsetTheme {
    MainScreen(state = previewState(ConnState.OFF, "Odpojené"), onUsername = {},
        onStartStop = {}, onSkip = {}, onSettings = {}) }

@Preview(showBackground = true) @Composable
private fun PreviewLoading() = SunsetTheme {
    MainScreen(state = previewState(ConnState.CONNECTING, "Pripájam sa k @vasek"),
        onUsername = {}, onStartStop = {}, onSkip = {}, onSettings = {}) }

@Preview(showBackground = true) @Composable
private fun PreviewError() = SunsetTheme {
    MainScreen(state = previewState(ConnState.ERROR, "Používateľ nevysiela LIVE"),
        onUsername = {}, onStartStop = {}, onSkip = {}, onSettings = {}) }

@Preview(showBackground = true) @Composable
private fun PreviewContentDark() = SunsetTheme(ThemeMode.DARK) {
    MainScreen(state = previewState(ConnState.LIVE, "Živé – číta sa", listOf(
        CommentItem(1, "Janka", "Ahoj Vašek", "Janka hovorí Ahoj", CommentState.READING),
        CommentItem(2, "SpamBot", "kúp www.priklad.com", null, CommentState.SKIPPED, "odkaz")
    )).copy(readingId = 1), onUsername = {}, onStartStop = {}, onSkip = {}, onSettings = {}) }

@Preview(showBackground = true) @Composable
private fun PreviewLargeFont() = SunsetTheme(ThemeMode.LIGHT, fontScale = 1.6f) {
    MainScreen(state = previewState(ConnState.OFF, "Odpojené"), onUsername = {},
        onStartStop = {}, onSkip = {}, onSettings = {}) }


@Composable
fun WizardScreen(modifier: Modifier = Modifier, state: UiState,
                 onChange: ((AppSettings) -> AppSettings) -> Unit,
                 onDone: () -> Unit) {
    val lang = L10n.resolve(state.settings.language)
    fun tr(key: String, vararg a: Any) = L10n.t(lang, key, *a)
    var step by remember { mutableIntStateOf(1) }
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(tr("wizard_title"), style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold)
        Text(tr("wizard_step", step), style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        when (step) {
            1 -> {
                Text(tr("wizard_name"),
                    style = MaterialTheme.typography.bodyLarge)
                TextFieldRow(tr("profile_name"), state.settings.profileName) { v ->
                    onChange { it.copy(profileName = v) } }
            }
            2 -> {
                Text(tr("wizard_username"),
                    style = MaterialTheme.typography.bodyLarge)
                TextFieldRow(tr("username_label"), state.settings.username) { v ->
                    onChange { it.copy(username = v) } }
            }
            else -> {
                Text(tr("wizard_voice"),
                    style = MaterialTheme.typography.bodyLarge)
                SwitchRow(tr("standby_detect"), state.settings.standbyEnabled) { v ->
                    onChange { it.copy(standbyEnabled = v) } }
            }
        }
        if (step < 3) BigButton(tr("next")) { step++ }
        else BigButton(tr("wizard_done")) {
            onChange { it.copy(wizardDone = true) }; onDone()
        }
        if (step > 1) BigButton(tr("back")) { step-- }
    }
}
