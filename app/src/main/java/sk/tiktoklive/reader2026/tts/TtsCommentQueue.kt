package sk.tiktoklive.reader2026.tts

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import sk.tiktoklive.reader2026.model.AppSettings
import sk.tiktoklive.reader2026.model.CommentItem
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Stabilná fronta čítania TikTok LIVE komentárov (návrh od Vašeka, 2026-12-20).
 *
 * - Ohraničený [Channel] s kapacitou 50 a [BufferOverflow.DROP_OLDEST]:
 *   pri prívale správ sa zahodia najstaršie čakajúce komentáre, hlas
 *   nezaostáva o minúty a pamäť sa nezahlcuje.
 * - Každá veta sa číta cez [suspendCancellableCoroutine] okolo callbacku
 *   hlasového enginu (UtteranceProgressListener pri Google TTS, onDone pri
 *   Piperi), takže komentáre idú prísne jeden po druhom a nič sa neprekrýva.
 * - Timeout 15 s chráni pred zaseknutím, ak engine stratí callback.
 * - Filtre (spam, emoji, zátvorky, lajky) bežia pred zaradením do fronty
 *   vo ViewModeli; sem sa dostane len čistý text na prečítanie.
 */
class TtsCommentQueue(
    private val engines: List<Speech>,
    private val speechProvider: () -> Speech,
    private val settingsProvider: () -> AppSettings,
    private val textTransform: (String) -> String = { it },
    private val maxQueueSize: Int = 50,
    private val maxSpeakTimeoutMs: Long = 15_000L,
    private val onReading: (CommentItem) -> Unit = {},
    private val onDone: (CommentItem) -> Unit = {},
    private val onDropped: (CommentItem, String) -> Unit = { _, _ -> },
    private val onQueueSize: (Int) -> Unit = {},
    private val onWatchdog: (String) -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Pri prívale komentárov zahadzujeme najstaršie, aby hlas nezaostával.
    private val commentChannel = Channel<CommentItem>(
        capacity = maxQueueSize,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    private val waiting = AtomicInteger(0)
    private var workerJob: Job? = null

    // Čakajúce pokračovania podľa utterance ID (ako v návrhu).
    private val pendingContinuations = mutableMapOf<String, (Boolean) -> Unit>()

    @Volatile
    private var current: CommentItem? = null

    // TTS watchdog: po 3 timeoutoch za sebou prepni na záložný engine,
    // nech zaseknutý hlas nezastaví celé čítanie.
    @Volatile
    private var consecutiveTimeouts = 0
    @Volatile
    private var fallbackEngine: Speech? = null

    init {
        // Oba enginy (Google aj Piper) hlásia koniec vety sem.
        engines.forEach { it.onDone = { id -> completeUtterance(id, success = true) } }
        startWorker()
    }

    fun enqueue(item: CommentItem) {
        val text = (item.spokenText ?: item.rawText).trim()
        if (text.isEmpty()) {
            onDropped(item, "prázdny text")
            return
        }
        // Backpressure: pri takmer plnej fronte (40+) nové bežné komentáre
        // odmietni, darčeky a systém (priorita 5) pustí ďalej.
        if (waiting.get() >= 40 && item.priority < 5) {
            onDropped(item, "fronta plná")
            return
        }
        // DROP_OLDEST by najstarší zahodil potichu; urobíme to ručne,
        // aby sme ho vedeli v zozname označiť ako preskočený.
        if (waiting.get() >= maxQueueSize) {
            commentChannel.tryReceive().getOrNull()?.let { dropped ->
                waiting.decrementAndGet()
                onDropped(dropped, "fronta plná")
            }
        }
        if (commentChannel.trySend(item).isSuccess) {
            onQueueSize(waiting.incrementAndGet())
        } else {
            onDropped(item, "fronta plná")
        }
    }

    private fun startWorker() {
        workerJob?.cancel()
        workerJob = scope.launch {
            for (item in commentChannel) {
              // Izolácia: chyba jedného komentára/enginu nesmie zabiť worker.
              try {
                onQueueSize(waiting.decrementAndGet().coerceAtLeast(0))
                current = item
                onReading(item)
                val engine = fallbackEngine ?: speechProvider()
                try {
                    engine.applySettings(settingsProvider())
                } catch (_: Throwable) {
                }
                val utterance = textTransform(item.spokenText ?: item.rawText)
                // Timeout chráni pred zaseknutím, ak engine stratí callback.
                val finished = withTimeoutOrNull(maxSpeakTimeoutMs) {
                    speakAndWait(engine, utterance)
                }
                if (finished == null) {
                    // Engine neodpovedal: zastav ho, nech ďalšia veta ide čisto.
                    try {
                        engine.stop()
                    } catch (_: Throwable) {
                    }
                    consecutiveTimeouts++
                    if (consecutiveTimeouts >= 3 && fallbackEngine == null) {
                        val alt = engines.firstOrNull { it !== engine }
                        if (alt != null) {
                            fallbackEngine = alt
                            onWatchdog("Hlas neodpovedal, prepínam na záložný hlas")
                        }
                    }
                } else {
                    consecutiveTimeouts = 0
                }
                if (current?.id == item.id) current = null
                onDone(item)
                // Pauza medzi komentármi podľa nastavenia (2/5/10 s).
                val pause = settingsProvider().pauseSec.coerceIn(0, 30)
                if (pause > 0) kotlinx.coroutines.delay(pause * 1000L)
              } catch (_: Throwable) {
                if (current?.id == item.id) current = null
                try { onDone(item) } catch (_: Throwable) {}
              }
            }
        }
    }

    private suspend fun speakAndWait(engine: Speech, text: String): Boolean =
        suspendCancellableCoroutine { cont ->
            val utteranceId = UUID.randomUUID().toString()
            synchronized(pendingContinuations) {
                pendingContinuations[utteranceId] = { result ->
                    if (cont.isActive) cont.resume(result)
                }
            }
            cont.invokeOnCancellation {
                synchronized(pendingContinuations) {
                    pendingContinuations.remove(utteranceId)
                }
            }
            try {
                engine.speak(utteranceId, text)
            } catch (_: Throwable) {
                completeUtterance(utteranceId, success = false)
            }
        }

    private fun completeUtterance(utteranceId: String?, success: Boolean) {
        if (utteranceId == null) return
        val callback = synchronized(pendingContinuations) {
            pendingContinuations.remove(utteranceId)
        }
        callback?.invoke(success)
    }

    /** Preskočí práve čítaný komentár, fronta pokračuje ďalším. */
    fun skipCurrent() {
        engines.forEach { try { it.stop() } catch (_: Throwable) {} }
        // stop() nemusí vyvolať onDone, preto pokračovanie uvoľníme ručne.
        val callbacks = synchronized(pendingContinuations) {
            val all = pendingContinuations.values.toList()
            pendingContinuations.clear()
            all
        }
        callbacks.forEach { it(false) }
    }

    /** Zastaví čítanie a vyprázdni čakajúce komentáre. Fronta ostáva použiteľná. */
    fun clearPending() {
        while (true) {
            val dropped = commentChannel.tryReceive().getOrNull() ?: break
            waiting.decrementAndGet()
            onDropped(dropped, "zastavené")
        }
        onQueueSize(0)
        skipCurrent()
    }

    fun shutdown() {
        workerJob?.cancel()
        waiting.set(0)
        current = null
        fallbackEngine = null
        consecutiveTimeouts = 0
        commentChannel.close()
        val callbacks = synchronized(pendingContinuations) {
            val all = pendingContinuations.values.toList()
            pendingContinuations.clear()
            all
        }
        callbacks.forEach { it(false) }
        engines.forEach { try { it.stop() } catch (_: Throwable) {} }
    }
}
