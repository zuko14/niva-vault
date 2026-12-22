package app.niva.crypto

import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Stretches a PIN or passphrase into a 256-bit key with PBKDF2-HMAC-SHA256.
 * PBKDF2 is used because it ships with every Android version we support (API 26+);
 * memory-hard KDFs (Argon2) would need a third-party native library.
 * The PIN-derived key is additionally bound to the device by an Android Keystore key,
 * so offline brute force from a copied data folder is not possible on its own (see SECURITY_THREAT_MODEL.md).
 */
object PinKdf {
    const val SALT_BYTES = 16
    const val MIN_ITERATIONS = 120_000
    const val DEFAULT_ITERATIONS = 310_000

    fun derive(secret: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        require(iterations >= 10_000) { "Iteration count too low" }
        val spec = PBEKeySpec(secret, salt, iterations, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** Picks an iteration count that takes roughly [targetMillis] on this device, never below the minimum. */
    fun calibrate(targetMillis: Long = 450, clock: () -> Long = System::nanoTime): Int {
        val probe = 20_000
        val salt = Secure.bytes(SALT_BYTES)
        val start = clock()
        derive("calibration".toCharArray(), salt, probe)
        val elapsedMs = ((clock() - start) / 1_000_000L).coerceAtLeast(1)
        val scaled = (probe.toLong() * targetMillis / elapsedMs).coerceIn(MIN_ITERATIONS.toLong(), 2_000_000L)
        return scaled.toInt()
    }
}
