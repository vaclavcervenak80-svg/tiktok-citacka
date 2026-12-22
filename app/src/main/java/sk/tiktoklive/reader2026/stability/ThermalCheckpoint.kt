package sk.tiktoklive.reader2026.stability

import android.content.Context
import android.os.Build
import android.os.PowerManager

/**
 * Tepelná ochrana: pri prehriatí telefónu (thermal status SEVERE a horšie)
 * sa čítajú len darčeky a systémové správy, komentáre sa preskakujú,
 * aby sa telefón ďalej neprehrieval syntézou hlasu.
 */
object ThermalPolicy {
    // PowerManager.THERMAL_STATUS_SEVERE = 3
    fun shouldThrottle(thermalStatus: Int): Boolean = thermalStatus >= 3
}

object ThermalGuard {
    fun isThrottled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return try {
            val pm = context.getSystemService(PowerManager::class.java)
            ThermalPolicy.shouldThrottle(pm.currentThermalStatus)
        } catch (_: Throwable) {
            false
        }
    }
}

/**
 * Checkpoint: malý záznam stavu (meno, stav pripojenia, počítadlá),
 * aby po páde/reštarte appka vedela, kde skončila. Bez textov komentárov.
 */
data class Checkpoint(
    val username: String = "",
    val wasLive: Boolean = false,
    val commentsRead: Int = 0,
    val savedAtMs: Long = 0L
) {
    fun encode(): String =
        listOf(username.replace("|", ""), wasLive, commentsRead, savedAtMs)
            .joinToString("|")

    companion object {
        fun decode(raw: String): Checkpoint? {
            val f = raw.split("|")
            if (f.size != 4) return null
            return Checkpoint(
                username = f[0],
                wasLive = f[1].toBoolean(),
                commentsRead = f[2].toIntOrNull() ?: 0,
                savedAtMs = f[3].toLongOrNull() ?: 0L
            )
        }
    }
}
