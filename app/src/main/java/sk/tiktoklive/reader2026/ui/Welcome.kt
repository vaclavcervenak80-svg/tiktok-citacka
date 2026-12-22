package sk.tiktoklive.reader2026.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sk.tiktoklive.reader2026.model.*
import sk.tiktoklive.reader2026.i18n.L10n

private val Bg = Color(0xFF0B1F1A)
private val Green = Color(0xFF1DB954)
private val CardBg = Color(0xFF14332A)

@Composable
fun WelcomeScreen(onContinue: () -> Unit, language: String = "") {
    val lang = L10n.resolve(language)
    fun tr(key: String, vararg a: Any) = L10n.t(lang, key, *a)
    Column(
        Modifier.fillMaxSize().background(Bg).padding(24.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(tr("bubbles"),
            color = Color(0xFF9FE8C0), fontSize = 18.sp)
        Text(tr("welcome_title"), color = Color.White,
            fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
        Text(tr("welcome_text"),
            color = Color.White, fontSize = 22.sp, lineHeight = 32.sp)
        Button(onClick = onContinue,
            modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp)
                .semantics { contentDescription = tr("continue_desc") },
            shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Green)) {
            Text(tr("continue"), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold,
                color = Color.White)
        }
    }
}

@Composable
private fun ToggleRow(label: String, on: Boolean, lang: String = "sk", onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().background(CardBg, RoundedCornerShape(16.dp)).padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text("$label: ${L10n.t(lang, if (on) "on" else "off")}", color = Color.White,
            fontSize = 20.sp, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onChange,
            modifier = Modifier.semantics {
                contentDescription = "$label, ${L10n.t(lang, if (on) "on_small" else "off_small")}"
            })
    }
}

@Composable
private fun ChoiceRow(label: String, options: List<String>, selected: Int,
                      lang: String = "sk", onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, o ->
                Button(onClick = { onSelect(i) },
                    modifier = Modifier.weight(1f).heightIn(min = 64.dp)
                        .semantics { contentDescription = "$label: $o${if (i == selected) ", " + L10n.t(lang, "selected") else ""}" },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (i == selected) Green else CardBg)) {
                    Text(o, color = Color.White, fontSize = 17.sp,
                        fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun NewSettingsScreen(state: UiState,
                      onChange: ((AppSettings) -> AppSettings) -> Unit,
                      onTestVoice: () -> Unit,
                      onSaveStart: () -> Unit) {
    val s = state.settings
    val lang = L10n.resolve(s.language)
    fun tr(key: String, vararg a: Any) = L10n.t(lang, key, *a)
    val rules = EventRule.decodeAll(s.eventRules)
    fun setRule(type: EventType, enabled: Boolean) {
        val updated = rules.map { if (it.type == type) it.copy(enabled = enabled) else it }
        onChange { it.copy(eventRules = EventRule.encodeAll(updated),
            readGifts = if (type == EventType.GIFT) enabled else it.readGifts) }
    }
    fun ruleOn(type: EventType) = rules.first { it.type == type }.enabled
    Column(
        Modifier.fillMaxSize().background(Bg).padding(20.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(tr("what_read"), color = Color.White, fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold)
        Text(tr("language"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val langOptions = listOf("" to tr("language_auto")) + L10n.supported
            langOptions.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (code, name) ->
                        Button(onClick = { onChange { it.copy(language = code) } },
                            modifier = Modifier.weight(1f).heightIn(min = 64.dp)
                                .semantics { contentDescription = tr("language") + ": " + name +
                                    if (s.language == code) ", " + tr("selected") else "" },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (s.language == code) Green else CardBg)) {
                            Text(name, color = Color.White, fontSize = 16.sp,
                                fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        OutlinedTextField(value = s.username,
            onValueChange = { v -> onChange { it.copy(username = v.trim()) } },
            label = { Text(tr("my_username")) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
                .semantics { contentDescription = tr("my_username") })
        ToggleRow(tr("comments"), s.readComments, lang) { v -> onChange { it.copy(readComments = v) } }
        ToggleRow(tr("names_before"), s.readName, lang) { v ->
            onChange { it.copy(readName = v) } }
        ToggleRow(tr("gifts_sounds"), ruleOn(EventType.GIFT), lang) { setRule(EventType.GIFT, it) }
        ToggleRow(tr("new_followers"), ruleOn(EventType.FOLLOW), lang) { setRule(EventType.FOLLOW, it) }
        ToggleRow(tr("shares"), ruleOn(EventType.SHARE), lang) { setRule(EventType.SHARE, it) }
        ToggleRow(tr("joins"), ruleOn(EventType.JOIN), lang) { setRule(EventType.JOIN, it) }
        Text(tr("likes_note"),
            color = Color(0xFF9FE8C0), fontSize = 18.sp)
        ChoiceRow(tr("reader_voice"), listOf(tr("vasek_voice"), tr("google_voice")),
            if (s.voiceEngine == VoiceEngine.PIPER) 0 else 1, lang) { i ->
            onChange { it.copy(voiceEngine = if (i == 0) VoiceEngine.PIPER else VoiceEngine.GOOGLE) } }
        ChoiceRow(tr("speed"), listOf(tr("slow"), tr("normal"), tr("fast")),
            when { s.speechRate < 0.9f -> 0; s.speechRate > 1.1f -> 2; else -> 1 }, lang) { i ->
            onChange { it.copy(speechRate = listOf(0.75f, 1.0f, 1.35f)[i]) } }
        ChoiceRow(tr("pause"), listOf("2 s", "5 s", "10 s"),
            when (s.pauseSec) { 2 -> 0; 10 -> 2; else -> 1 }, lang) { i ->
            onChange { it.copy(pauseSec = listOf(2, 5, 10)[i]) } }
        ToggleRow(tr("auto_start"), s.autoStartLive, lang) { v ->
            onChange { it.copy(autoStartLive = v, standbyEnabled = v) } }
        OutlinedButton(onClick = onTestVoice,
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
                .semantics { contentDescription = tr("test_voice_desc") }) {
            Text(tr("test_voice"), fontSize = 24.sp, fontWeight = FontWeight.Bold,
                color = Color.White)
        }
        Button(onClick = onSaveStart,
            modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp)
                .semantics { contentDescription = tr("save_start_desc") },
            shape = RoundedCornerShape(20.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Green)) {
            Text(tr("save_start"), fontSize = 28.sp, fontWeight = FontWeight.ExtraBold,
                color = Color.White)
        }
        var showPrivacy by remember { mutableStateOf(false) }
        var deleted by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { showPrivacy = !showPrivacy },
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
                .semantics { contentDescription = tr("privacy_desc") }) {
            Text(tr("privacy_contact"), fontSize = 22.sp,
                fontWeight = FontWeight.Bold, color = Color.White)
        }
        if (showPrivacy) {
            Text(tr("privacy_text"),
                color = Color.White, fontSize = 18.sp, lineHeight = 26.sp)
        }
        OutlinedButton(onClick = {
                onChange { AppSettings() }; deleted = true
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
                .semantics { contentDescription = tr("delete_desc") }) {
            Text(tr("delete_data"), fontSize = 22.sp,
                fontWeight = FontWeight.Bold, color = Color.White)
        }
        if (deleted) {
            Text(tr("deleted"),
                color = Color(0xFF9FE8C0), fontSize = 18.sp)
        }
    }
}
