package app.niva.vault.security

import android.content.Context

/**
 * Escalating delay after wrong PINs. This slows down guessing through the app's own UI.
 * It is not a cryptographic control: an attacker with root could reset it (see threat model).
 */
class Lockout(context: Context, private val now: () -> Long = System::currentTimeMillis) {
    private val prefs = context.getSharedPreferences("niva_lockout", Context.MODE_PRIVATE)

    val failedAttempts: Int get() = prefs.getInt(KEY_FAILS, 0)

    /** Milliseconds until another attempt is allowed, 0 if allowed now. */
    fun remainingMillis(): Long {
        val until = prefs.getLong(KEY_UNTIL, 0)
        val last = prefs.getLong(KEY_LAST, 0)
        val t = now()
        if (t < last) {
            // Clock moved backwards: restart the current delay rather than letting it lapse.
            prefs.edit().putLong(KEY_LAST, t).putLong(KEY_UNTIL, t + delayFor(failedAttempts)).apply()
            return delayFor(failedAttempts)
        }
        return (until - t).coerceAtLeast(0)
    }

    fun recordFailure() {
        val fails = failedAttempts + 1
        val t = now()
        prefs.edit().putInt(KEY_FAILS, fails).putLong(KEY_LAST, t).putLong(KEY_UNTIL, t + delayFor(fails)).apply()
    }

    fun reset() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_FAILS = "fails"
        private const val KEY_UNTIL = "until"
        private const val KEY_LAST = "last"

        fun delayFor(fails: Int): Long = when {
            fails < 5 -> 0L
            fails == 5 -> 30_000L
            fails == 6 -> 60_000L
            fails == 7 -> 5 * 60_000L
            fails == 8 -> 15 * 60_000L
            else -> 30 * 60_000L
        }
    }
}
