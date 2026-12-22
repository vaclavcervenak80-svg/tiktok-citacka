package sk.tiktoklive.reader2026

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import sk.tiktoklive.reader2026.model.AppSettings
import sk.tiktoklive.reader2026.model.CommentItem
import sk.tiktoklive.reader2026.model.CommentState
import sk.tiktoklive.reader2026.tts.Speech
import sk.tiktoklive.reader2026.tts.TtsCommentQueue

@OptIn(ExperimentalCoroutinesApi::class)
class TtsCommentQueueTest {

    private class ManualSpeech : Speech {
        override var onDone: ((String) -> Unit)? = null
        val spoken = mutableListOf<String>()
        var currentId: String? = null
        var stopped = false
        override fun applySettings(s: AppSettings) {}
        override fun voices() = emptyList<String>()
        override fun speak(id: String, text: String) {
            spoken += text
            currentId = id
        }
        override fun stop() { stopped = true }
        override fun shutdown() {}
        fun finish() { currentId?.let { onDone?.invoke(it) } }
    }

    private fun item(id: Long) = CommentItem(
        id = id, user = "divak$id", rawText = "text $id",
        spokenText = "text $id", state = CommentState.QUEUED
    )

    @Test fun readsStrictlyOneByOne() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val speech = ManualSpeech()
            val done = mutableListOf<Long>()
            val queue = TtsCommentQueue(
                engines = listOf(speech), speechProvider = { speech },
                settingsProvider = { AppSettings(pauseSec = 0) },
                onDone = { done += it.id }
            )
            queue.enqueue(item(1)); queue.enqueue(item(2)); queue.enqueue(item(3))
            runCurrent()
            // Druhý komentár nesmie začať, kým prvý neskončí.
            assertEquals(listOf("text 1"), speech.spoken)
            speech.finish(); runCurrent()
            assertEquals(listOf("text 1", "text 2"), speech.spoken)
            speech.finish(); runCurrent()
            speech.finish(); advanceUntilIdle()
            assertEquals(listOf(1L, 2L, 3L), done)
            queue.shutdown()
        } finally { Dispatchers.resetMain() }
    }

    @Test fun dropOldestWhenFull() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val speech = ManualSpeech()
            val dropped = mutableListOf<Long>()
            val queue = TtsCommentQueue(
                engines = listOf(speech), speechProvider = { speech },
                settingsProvider = { AppSettings() },
                maxQueueSize = 2,
                onDropped = { item, _ -> dropped += item.id }
            )
            queue.enqueue(item(1)); runCurrent() // číta sa
            queue.enqueue(item(2)); queue.enqueue(item(3))
            queue.enqueue(item(4)) // fronta plná: najstarší čakajúci (2) padá
            assertEquals(listOf(2L), dropped)
            queue.clearPending(); advanceUntilIdle()
            assertTrue(dropped.containsAll(listOf(3L, 4L)))
            queue.shutdown()
        } finally { Dispatchers.resetMain() }
    }

    @Test fun timeoutUnblocksQueue() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val speech = ManualSpeech() // nikdy nezavolá onDone
            val done = mutableListOf<Long>()
            val queue = TtsCommentQueue(
                engines = listOf(speech), speechProvider = { speech },
                settingsProvider = { AppSettings(pauseSec = 0) },
                maxSpeakTimeoutMs = 15_000L,
                onDone = { done += it.id }
            )
            queue.enqueue(item(1)); queue.enqueue(item(2))
            runCurrent()
            assertEquals(listOf("text 1"), speech.spoken)
            advanceTimeBy(15_001); runCurrent()
            // Po timeoute sa číta ďalší komentár, fronta nezamrzne.
            assertEquals(listOf("text 1", "text 2"), speech.spoken)
            assertTrue(speech.stopped)
            queue.shutdown(); advanceUntilIdle()
        } finally { Dispatchers.resetMain() }
    }
}

class StabilityQueueTest {
    @Test fun backoffCapsAt60sWithJitter() {
        val b = sk.tiktoklive.reader2026.stability.Backoff
        assertTrue(b.delayMs(1, random = { 0.5 }) in 3_000..5_000)
        assertTrue(b.delayMs(20, random = { 1.0 }) <= 60_000)
        assertTrue(b.delayMs(20, random = { 0.0 }) >= 1_000)
    }

    @Test fun reconnectPolicyPausesAfterFive() {
        val policy = sk.tiktoklive.reader2026.stability.ReconnectPolicy()
        var delay = 0L
        repeat(5) { delay = policy.nextDelayMs(now = 1_000L) }
        assertEquals(120_000L, delay)
        policy.onConnected()
        assertEquals(0, policy.attempt)
    }

    @Test fun dedupIgnoresPunctuationAndEmailSanitized() {
        val f = sk.tiktoklive.reader2026.filter.CommentFilter { 0L }
        val s = AppSettings()
        assertTrue(f.evaluate("a", "Ahoj Vašek!", s)
            is sk.tiktoklive.reader2026.filter.FilterResult.Ok)
        assertTrue(f.evaluate("b", "ahoj vašek", s)
            is sk.tiktoklive.reader2026.filter.FilterResult.Skip)
        // Email sa odstráni, komentár sa nezahodí ako odkaz.
        val r = sk.tiktoklive.reader2026.filter.SpamFilter
            .clean("Píš mi na test@example.com prosím")
        assertTrue(r != null && r.contains("Píš") && !r.contains("example"))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun watchdogFallsBackAfterThreeTimeouts() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val stuck = object : Speech {
                override var onDone: ((String) -> Unit)? = null
                override fun applySettings(s: AppSettings) {}
                override fun voices() = emptyList<String>()
                override fun speak(id: String, text: String) {} // nikdy neskončí
                override fun stop() {}
                override fun shutdown() {}
            }
            val backup = object : Speech {
                override var onDone: ((String) -> Unit)? = null
                val spoken = mutableListOf<String>()
                override fun applySettings(s: AppSettings) {}
                override fun voices() = emptyList<String>()
                override fun speak(id: String, text: String) {
                    spoken += text; onDone?.invoke(id)
                }
                override fun stop() {}
                override fun shutdown() {}
            }
            var watchdogMsg = ""
            val queue = TtsCommentQueue(
                engines = listOf(stuck, backup), speechProvider = { stuck },
                settingsProvider = { AppSettings() },
                maxSpeakTimeoutMs = 1_000L,
                onWatchdog = { watchdogMsg = it }
            )
            fun item(id: Long) = CommentItem(id, "divak", "text $id", "text $id",
                CommentState.QUEUED)
            repeat(4) { queue.enqueue(item(it + 1L)) }
            advanceUntilIdle()
            assertTrue(watchdogMsg.contains("záložný"))
            assertEquals(listOf("text 4"), backup.spoken)
            queue.shutdown()
        } finally { Dispatchers.resetMain() }
    }
}

class LayersTest {
    @Test fun adapterDropsLikes() {
        val a = sk.tiktoklive.reader2026.adapter.LiveEventAdapter
        assertEquals(null, a.adapt(
            sk.tiktoklive.reader2026.source.SourceEvent.Like("Eva", 100)))
        assertTrue(a.adapt(
            sk.tiktoklive.reader2026.source.SourceEvent.Comment("Janka", "Ahoj"))
            is sk.tiktoklive.reader2026.adapter.ReaderEvent.Comment)
        val follow = a.adapt(
            sk.tiktoklive.reader2026.source.SourceEvent.Follow("Eva"))
            as sk.tiktoklive.reader2026.adapter.ReaderEvent.Simple
        assertEquals(sk.tiktoklive.reader2026.model.EventType.FOLLOW, follow.type)
    }

    @Test fun stateStoreAndLog() {
        val store = sk.tiktoklive.reader2026.state.ReaderStateStore()
        store.update { it.copy(status = "Živé") }
        assertEquals("Živé", store.value.status)
        assertEquals("Živé", store.state.value.status)
        val log = sk.tiktoklive.reader2026.log.AppLog
        log.clear()
        repeat(250) { log.log("test", "zaznam $it") }
        assertEquals(200, log.snapshot().size) // kruhový denník, cleanup
        log.clear()
        assertTrue(log.snapshot().isEmpty())
    }
}

class FinalStabilityTest {
    @Test fun thermalPolicy() {
        val t = sk.tiktoklive.reader2026.stability.ThermalPolicy
        assertFalse(t.shouldThrottle(0))
        assertFalse(t.shouldThrottle(2))
        assertTrue(t.shouldThrottle(3))
        assertTrue(t.shouldThrottle(6))
    }

    @Test fun checkpointRoundTrip() {
        val c = sk.tiktoklive.reader2026.stability.Checkpoint("vasek", true, 42, 123L)
        assertEquals(c, sk.tiktoklive.reader2026.stability.Checkpoint.decode(c.encode()))
        assertEquals(null, sk.tiktoklive.reader2026.stability.Checkpoint.decode("zle"))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun backpressureDropsLowPriorityWhenNearFull() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val speech = object : Speech {
                override var onDone: ((String) -> Unit)? = null
                override fun applySettings(s: AppSettings) {}
                override fun voices() = emptyList<String>()
                override fun speak(id: String, text: String) {} // drží frontu
                override fun stop() {}
                override fun shutdown() {}
            }
            val dropped = mutableListOf<Long>()
            val queue = TtsCommentQueue(
                engines = listOf(speech), speechProvider = { speech },
                settingsProvider = { AppSettings() },
                onDropped = { item, _ -> dropped += item.id }
            )
            fun item(id: Long, priority: Int = 2) = CommentItem(
                id, "divak", "text $id", "text $id", CommentState.QUEUED,
                priority = priority)
            queue.enqueue(item(1)); runCurrent() // číta sa
            for (i in 2..41) queue.enqueue(item(i.toLong())) // 40 čaká
            queue.enqueue(item(100)) // bežný komentár: backpressure ho odmietne
            assertTrue(dropped.contains(100L))
            queue.enqueue(item(101, priority = 5)) // darček prejde
            assertFalse(dropped.contains(101L))
            queue.shutdown(); advanceUntilIdle()
        } finally { Dispatchers.resetMain() }
    }
}
