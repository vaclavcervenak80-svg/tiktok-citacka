package sk.tiktoklive.reader2026.stability

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import kotlin.math.min
import kotlin.math.pow

/**
 * Exponenciálny backoff 2 s -> 60 s s jitterom (náhodné rozptýlenie,
 * aby sa reconnecty nehrnuli naraz). Strop podľa špecifikácie 60 s.
 */
object Backoff {
    fun delayMs(attempt: Int, baseMs: Long = 2_000, maxMs: Long = 60_000,
                jitterFraction: Double = 0.25,
                random: () -> Double = { kotlin.random.Random.nextDouble() }): Long {
        val exp = baseMs * 2.0.pow(attempt.coerceIn(0, 10).toDouble())
        val capped = min(exp.toLong(), maxMs)
        val jitter = (capped * jitterFraction * (random() * 2 - 1)).toLong()
        return (capped + jitter).coerceIn(baseMs / 2, maxMs)
    }
}

/**
 * Politika reconnectu: skúšaj ďalej s backoffom, po 5 pádoch za sebou
 * pauza 2 minúty (circuit breaker), potom znova. Nikdy sa nevzdaj sám,
 * zastaví ho len používateľ tlačidlom STOP.
 */
class ReconnectPolicy(private val breaker: CircuitBreaker = CircuitBreaker()) {
    var attempt = 0
        private set
    fun onConnected() { attempt = 0; breaker.recordSuccess() }
    /** Vráti, koľko ms čakať pred ďalším pokusom. */
    fun nextDelayMs(now: Long = System.currentTimeMillis()): Long {
        attempt++
        breaker.recordFailure(now)
        return if (breaker.isOpen(now)) 120_000L else Backoff.delayMs(attempt)
    }
    fun reset() { attempt = 0; breaker.recordSuccess() }
}

/** Po 5 chybách za sebou pauza 2 minúty, potom nový pokus. */
class CircuitBreaker(private val threshold: Int = 5, private val pauseMs: Long = 120_000) {
    private var failures = 0
    private var openUntil = 0L
    fun recordFailure(now: Long = System.currentTimeMillis()) {
        failures++
        if (failures >= threshold) openUntil = now + pauseMs
    }
    fun recordSuccess() { failures = 0; openUntil = 0 }
    fun isOpen(now: Long = System.currentTimeMillis()): Boolean = now < openUntil
}

/** Po 3 pádoch za sebou bezpečný režim (bez auto-štartu). */
object CrashGuard {
    fun shouldSafeMode(crashCount: Int): Boolean = crashCount >= 3
}

object Diagnostics {
    /** Miestna diagnostika bez osobných údajov: žiadne mená, emaily, texty. */
    fun summary(context: Context, crashCount: Int): String {
        val sb = StringBuilder()
        sb.append("Verzia: 5.1.0\nAndroid: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
        sb.append("Telefón: ${Build.MANUFACTURER} ${Build.MODEL}\nPády za sebou: $crashCount\n")
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val am = context.getSystemService(ActivityManager::class.java)
                val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 3)
                exits.forEach {
                    sb.append("Ukončenie: dôvod ${it.reason}, stav ${it.status}\n")
                    if (it.reason == ApplicationExitInfo.REASON_CRASH)
                        sb.append("Posledné ukončenie bolo pád aplikácie.\n")
                }
            } catch (_: Throwable) {}
        }
        return sb.toString()
    }
}
