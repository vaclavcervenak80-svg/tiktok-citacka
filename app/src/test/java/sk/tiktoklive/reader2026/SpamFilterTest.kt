package sk.tiktoklive.reader2026

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import sk.tiktoklive.reader2026.data.SettingsStore
import sk.tiktoklive.reader2026.filter.CommentFilter
import sk.tiktoklive.reader2026.filter.FilterResult
import sk.tiktoklive.reader2026.filter.SpamFilter
import sk.tiktoklive.reader2026.model.AppSettings
import sk.tiktoklive.reader2026.model.CommentState
import sk.tiktoklive.reader2026.source.CommentSource
import sk.tiktoklive.reader2026.source.SourceEvent
import sk.tiktoklive.reader2026.source.FakeLiveEventSource
import sk.tiktoklive.reader2026.tts.Speech

class SpamFilterTest {
    @Test fun heartsOnlySkipped() { assertNull(SpamFilter.clean("((((❤️❤️")) }
    @Test fun greetingWithHeartRead() { assertEquals("Ahoj Vašek", SpamFilter.clean("Ahoj Vašek ❤️")) }
    @Test fun bracketedContentRemoved() {
        assertEquals("Ahoj", SpamFilter.clean("Ahoj (tajné) [x] {y} <z>"))
        assertNull(SpamFilter.clean("[[[super stream]]]"))
    }
    @Test fun nestedBrackets() {
        assertEquals("Vonku", CommentFilter.removeBracketed("Vonku (a (b) c) [d]").trim())
    }
    @Test fun repeatedCharsSkipped() { assertNull(SpamFilter.clean("aaaaaa")) }
    @Test fun repeatedWordSkipped() { assertNull(SpamFilter.clean("hahaha hahaha hahaha")) }
    @Test fun urlSkipped() { assertNull(SpamFilter.clean("https://example.com")) }
    @Test fun slovakKept() { assertEquals("Ďakujem pekne, si skvelý", SpamFilter.clean("Ďakujem pekne, si skvelý!")) }

    @Test fun repeatWindowAndFlood() {
        var now = 0L
        val f = CommentFilter { now }
        val s = AppSettings(repeatWindowSec = 60, floodLimit = 2)
        assertTrue(f.evaluate("a", "Ahoj svet", s) is FilterResult.Ok)
        assertTrue(f.evaluate("b", "Ahoj svet", s) is FilterResult.Skip) // opakovanie
        now += 61_000
        assertTrue(f.evaluate("b", "Ahoj svet", s) is FilterResult.Ok)
        val f2 = CommentFilter { 0L }
        f2.evaluate("x", "Prvý komentár", s); f2.evaluate("x", "Druhý komentár", s)
        val third = f2.evaluate("x", "Tretí komentár", s)
        assertTrue(third is FilterResult.Skip)
    }

    @Test fun longAndAdSkipped() {
        val f = CommentFilter()
        assertTrue(f.evaluate("a", "x".repeat(300), AppSettings()) is FilterResult.Skip)
        assertTrue(f.evaluate("a", "kúp teraz zľava", AppSettings()) is FilterResult.Skip)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {
    private class FakeStore(initial: AppSettings) : SettingsStore {
        val flow = MutableStateFlow(initial)
        override val settings: Flow<AppSettings> = flow
        override suspend fun update(transform: (AppSettings) -> AppSettings) {
            flow.value = transform(flow.value)
        }
    }
    private class FakeSpeech : Speech {
        override var onDone: ((String) -> Unit)? = null
        val spoken = mutableListOf<String>()
        var stopped = false
        override fun applySettings(s: AppSettings) {}
        override fun voices() = emptyList<String>()
        override fun speak(id: String, text: String) { spoken += text }
        override fun stop() { stopped = true }
        override fun shutdown() {}
    }
    private class FakeSource : CommentSource {
        override suspend fun connect(username: String, eulerKey: String,
                                     onEvent: (SourceEvent) -> Unit) {
            onEvent(SourceEvent.Connected)
            onEvent(SourceEvent.Like("Eva", 25))
            onEvent(SourceEvent.Comment("Janka", "Ahoj Vašek"))
            onEvent(SourceEvent.Comment("Spam", "www.priklad.com kúp"))
        }
        override fun disconnect() {}
    }

    @Test fun queueSkipAndStop() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val speech = FakeSpeech()
            val vm = MainViewModel(
                FakeStore(AppSettings(username = "vasek", fakeMode = true, queueMax = 2)),
                speech, speech, null, {}, FakeSource(), FakeSource())
            advanceUntilIdle()
            vm.start(); advanceUntilIdle()
            // systémová správa + komentár vo fronte, spam preskočený
            assertTrue(vm.state.value.comments.any { it.state == CommentState.SKIPPED })
            assertTrue(vm.state.value.comments.none {
                it.eventType == sk.tiktoklive.reader2026.model.EventType.LIKE })
            assertTrue(speech.spoken.none { it.contains("lajk", ignoreCase = true) })
            assertTrue(speech.spoken.isNotEmpty())
            vm.skipCurrent(); advanceUntilIdle()
            vm.stop(); advanceUntilIdle()
            assertEquals(0, vm.state.value.queueSize)
            assertTrue(speech.stopped)
        } finally { Dispatchers.resetMain() }
    }
}

class EventEngineTest {
    @Test fun comboMerge() {
        val m = sk.tiktoklive.reader2026.events.GiftMerger(2000)
        assertTrue(m.add("Janka", "Ruža", 1, 0).isEmpty())
        assertTrue(m.add("Janka", "Ruža", 2, 1000).isEmpty())
        val done = m.flushExpired(3100)
        assertEquals(1, done.size); assertEquals(3, done[0].combo)
    }
    @Test fun priorityQueue() {
        val q = sk.tiktoklive.reader2026.events.PriorityQueue<Pair<String, Int>> { it.second }
        q.add("komentar" to 2); q.add("darcek" to 5); q.add("lajk" to 1)
        assertEquals("darcek", q.poll()?.first)
        assertEquals("komentar", q.poll()?.first)
    }
    @Test fun templates() {
        assertEquals("Janka poslal Ruža 3 krát",
            sk.tiktoklive.reader2026.events.Templates.render(
                "{meno} poslal {darcek} {pocet} krát", "Janka", "Ruža", 3))
        assertEquals("Eva dal 25 lajkov",
            sk.tiktoklive.reader2026.events.Templates.render(
                "{meno} dal {lajky} lajkov", "Eva", lajky = 25))
    }
    @Test fun quietAndLimit() {
        assertTrue(sk.tiktoklive.reader2026.events.QuietHours.isQuiet(23, 22, 7))
        assertTrue(sk.tiktoklive.reader2026.events.QuietHours.isQuiet(3, 22, 7))
        assertFalse(sk.tiktoklive.reader2026.events.QuietHours.isQuiet(12, 22, 7))
        val rl = sk.tiktoklive.reader2026.events.RateLimiter()
        val t = sk.tiktoklive.reader2026.model.EventType.LIKE
        assertTrue(rl.allow(t, 2, 0)); assertTrue(rl.allow(t, 2, 1000))
        assertFalse(rl.allow(t, 2, 2000)); assertTrue(rl.allow(t, 2, 61000))
    }
}

class StandbyTest {
    @Test fun fakeStatusSequence() = kotlinx.coroutines.test.runTest {
        val src = sk.tiktoklive.reader2026.source.FakeLiveStatusSource(listOf(false, null, true))
        assertEquals(false, src.isLive("vasek"))
        assertNull(src.isLive("vasek"))
        assertEquals(true, src.isLive("vasek"))
    }
    @Test fun eventRuleEncodeRoundTrip() {
        val rules = sk.tiktoklive.reader2026.model.EventRule.defaults()
        val decoded = sk.tiktoklive.reader2026.model.EventRule.decodeAll(
            sk.tiktoklive.reader2026.model.EventRule.encodeAll(rules))
        assertEquals(rules.size, decoded.size)
        assertEquals(rules[1].template, decoded[1].template)
    }
}

class AuthTest {
    @Test fun localRegisterLogin() {
        var saved = Triple("", "", "")
        val repo = sk.tiktoklive.reader2026.auth.LocalAuthRepository(
            load = { saved }, save = { e, s, h -> saved = Triple(e, s, h) })
        assertTrue(repo.register("Vasek@Priklad.sk", "tajne123")
            is sk.tiktoklive.reader2026.auth.AuthResult.Ok)
        assertTrue(repo.login("vasek@priklad.sk", "tajne123")
            is sk.tiktoklive.reader2026.auth.AuthResult.Ok)
        assertTrue(repo.login("vasek@priklad.sk", "zle")
            is sk.tiktoklive.reader2026.auth.AuthResult.Error)
        assertFalse(saved.third.contains("tajne123"))
    }
    @Test fun localOnlyWithoutFirebaseConfig() {
        var saved = Triple("", "", "")
        val repo = sk.tiktoklive.reader2026.auth.LocalAuthRepository(
            load = { saved }, save = { e, s, h -> saved = Triple(e, s, h) })
        assertEquals(sk.tiktoklive.reader2026.auth.AuthMode.LOCAL_ONLY, repo.mode(false))
    }
}

class StabilityTest {
    @Test fun backoffGrowsAndCaps() {
        val b = sk.tiktoklive.reader2026.stability.Backoff
        assertTrue(b.delayMs(2) > b.delayMs(1))
        assertTrue(b.delayMs(20) <= 60_000L) // strop 60 s podľa špecifikácie
    }
    @Test fun circuitBreakerOpens() {
        val cb = sk.tiktoklive.reader2026.stability.CircuitBreaker(3, 60_000)
        repeat(3) { cb.recordFailure(1_000) }
        assertTrue(cb.isOpen(2_000))
        assertFalse(cb.isOpen(100_000))
        cb.recordSuccess(); assertFalse(cb.isOpen(2_000))
    }
    @Test fun safeModeAfterThreeCrashes() {
        assertFalse(sk.tiktoklive.reader2026.stability.CrashGuard.shouldSafeMode(2))
        assertTrue(sk.tiktoklive.reader2026.stability.CrashGuard.shouldSafeMode(3))
    }
}

class PronunciationTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun dictionaryReplaces() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = object : SettingsStore {
            val flow = kotlinx.coroutines.flow.MutableStateFlow(AppSettings())
            override val settings = flow
            override suspend fun update(t: (AppSettings) -> AppSettings) { flow.value = t(flow.value) }
        }
        val speech = object : Speech {
            override var onDone: ((String) -> Unit)? = null
            override fun applySettings(s: AppSettings) {}
            override fun voices() = emptyList<String>()
            override fun speak(id: String, text: String) {}
            override fun stop() {}
            override fun shutdown() {}
        }
        val vm = MainViewModel(store, speech, realSource = FakeLiveEventSource(), fakeSource = FakeLiveEventSource())
        vm.updateSettings { it.copy(pronunciation = "TikTok=tik tok") }
        advanceUntilIdle()
        assertEquals("Ahoj tik tok", vm.applyPronunciation("Ahoj TikTok"))
    }
}

class ConnectionFixTest {
    @Test fun normalizeUsernameStripsAtAndUrl() {
        assertEquals("vakog6", sk.tiktoklive.reader2026.source.TikTokCommentSource.normalizeUsername("@vakog6"))
        assertEquals("vakog6", sk.tiktoklive.reader2026.source.TikTokCommentSource.normalizeUsername("https://www.tiktok.com/@vakog6/live"))
    }
    @Test fun euler401MessageMentionsApiKey() {
        val msg = sk.tiktoklive.reader2026.source.TikTokCommentSource.errorStatus(
            RuntimeException("Unable to get websocket connection credentials, status 401"), "x")
        assertTrue(msg.contains("API kľúč"))
    }
    @Test fun euler429MessageMentionsLimit() {
        val msg = sk.tiktoklive.reader2026.source.TikTokCommentSource.errorStatus(
            RuntimeException("Sign server rate limit reached 429"), "x")
        assertTrue(msg.contains("limit"))
    }
    @Test fun offlineMessage() {
        val msg = sk.tiktoklive.reader2026.source.TikTokCommentSource.errorStatus(
            RuntimeException("host is offline"), "x")
        assertTrue(msg.contains("nevysiela"))
    }
}


class LikeDisabledTest {
    @Test fun savedEnabledLikeRuleForcedOff() {
        val encoded = "LIKE|true|mince|0.5|1|6|{meno} dal {lajky} lajkov|"
        val like = sk.tiktoklive.reader2026.model.EventRule.decodeAll(encoded)
            .first { it.type == sk.tiktoklive.reader2026.model.EventType.LIKE }
        assertFalse(like.enabled)
        assertEquals(0, like.limitPerMinute)
        assertFalse(sk.tiktoklive.reader2026.model.EventRule.defaults()
            .first { it.type == sk.tiktoklive.reader2026.model.EventType.LIKE }.enabled)
    }
}
