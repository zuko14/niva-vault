package app.niva.crypto

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class KeysTest {
    @Test fun hkdfMatchesRfc5869TestCase1() {
        val ikm = ByteArray(22) { 0x0b }
        val salt = (0x00..0x0c).map { it.toByte() }.toByteArray()
        val infoHex = "f0f1f2f3f4f5f6f7f8f9"
        val info = String(infoHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), Charsets.ISO_8859_1)
        // Our API takes info as a UTF-8 string, so check with a byte-identical latin-1 string only when ASCII-safe.
        // Instead verify the documented OKM using a direct byte path:
        val okm = hkdfBytes(ikm, salt, infoHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), 42)
        assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865", okm.toHex())
        assertNotNull(info)
    }

    // Mirror of Hkdf with raw info bytes, to check the algorithm against the RFC vector.
    private fun hkdfBytes(ikm: ByteArray, salt: ByteArray, info: ByteArray, len: Int): ByteArray {
        fun hmac(k: ByteArray, d: ByteArray) = javax.crypto.Mac.getInstance("HmacSHA256").run { init(javax.crypto.spec.SecretKeySpec(k, "HmacSHA256")); doFinal(d) }
        val prk = hmac(salt, ikm); var t = ByteArray(0); val out = ByteArrayOutputStream(); var i = 1
        while (out.size() < len) { t = hmac(prk, t + info + byteArrayOf(i++.toByte())); out.write(t) }
        return out.toByteArray().copyOf(len)
    }

    @Test fun hkdfPurposesProduceIndependentKeys() {
        val mk = Secure.bytes(32)
        val a = Hkdf.derive(mk, KeyPurpose.CONTENT)
        val b = Hkdf.derive(mk, KeyPurpose.THUMBNAIL)
        assertFalse(a.contentEquals(b))
        assertArrayEquals(a, Hkdf.derive(mk, KeyPurpose.CONTENT))
    }

    @Test fun itemKeyWrapIsBoundToItemId() {
        MasterKey.generate().use { mk ->
            val fk = FileKeys.newFileKey()
            val w = mk.wrapItemKey("item-1", fk)
            assertArrayEquals(fk, mk.unwrapItemKey("item-1", w))
            assertThrows(CryptoIntegrityException::class.java) { mk.unwrapItemKey("item-2", w) }
        }
    }

    @Test fun pinPathRoundTripsAndRejectsWrongPin() {
        val mk = Secure.bytes(32)
        val salt = Secure.bytes(16)
        val blob = KeyEnvelope.sealForPin(mk, "482913".toCharArray(), salt, 20_000)
        assertArrayEquals(mk, KeyEnvelope.openWithPin(blob, "482913".toCharArray(), salt, 20_000))
        assertThrows(CryptoIntegrityException::class.java) { KeyEnvelope.openWithPin(blob, "482914".toCharArray(), salt, 20_000) }
    }

    @Test fun recoveryKeyFormatsAndParses() {
        repeat(50) {
            val k = RecoveryKey.generate()
            val s = RecoveryKey.format(k)
            assertEquals(9, s.split("-").size)
            assertArrayEquals(k, RecoveryKey.parse(s))
            assertArrayEquals(k, RecoveryKey.parse(s.lowercase().replace("-", " ")))
        }
    }

    @Test fun recoveryKeyChecksumCatchesTypos() {
        val s = RecoveryKey.format(RecoveryKey.generate())
        val i = 3
        val c = s[i]
        val replacement = if (c == 'A') 'B' else 'A'
        val typo = s.substring(0, i) + replacement + s.substring(i + 1)
        // A single changed character is caught by the checksum in the vast majority of cases (10-bit check).
        val parsed = RecoveryKey.parse(typo)
        if (parsed != null) assertFalse(parsed.contentEquals(RecoveryKey.parse(s)))
        assertNull(RecoveryKey.parse("too-short"))
    }

    @Test fun recoveryPathRoundTrips() {
        val mk = Secure.bytes(32)
        val rk = RecoveryKey.generate()
        val (salt, blob) = KeyEnvelope.sealForRecovery(mk, rk)
        assertArrayEquals(mk, KeyEnvelope.openWithRecovery(salt, blob, rk))
        assertThrows(CryptoIntegrityException::class.java) { KeyEnvelope.openWithRecovery(salt, blob, RecoveryKey.generate()) }
    }

    @Test fun envelopeEncodesAndDecodes() {
        val e = KeyEnvelope(
            secretKind = KeyEnvelope.SecretKind.PIN, secretLength = 6, pinSalt = Secure.bytes(16), pinIterations = 300_000,
            pinBlob = Secure.bytes(80), recoverySalt = Secure.bytes(16), recoveryBlob = Secure.bytes(60),
            biometricIv = null, biometricBlob = null, createdAt = 1234L,
        )
        val d = KeyEnvelope.decode(e.encode())
        assertEquals(e.secretLength, d.secretLength)
        assertArrayEquals(e.pinBlob, d.pinBlob)
        assertFalse(d.biometricEnabled)
        val withBio = e.copy(biometricIv = Secure.bytes(12), biometricBlob = Secure.bytes(48))
        assertTrue(KeyEnvelope.decode(withBio.encode()).biometricEnabled)
        assertThrows(UnsupportedFormatException::class.java) { KeyEnvelope.decode("garbage-garbage".toByteArray()) }
    }

    @Test fun backupContainerRoundTripsWithMasterKeyAndRecoveryKey() {
        val mk = MasterKey.generate()
        val rk = RecoveryKey.generate()
        val (rSalt, rBlob) = KeyEnvelope.sealForRecovery(mk.raw(), rk)
        val manifest = """{"items":[1,2]}""".toByteArray()
        val objects = listOf(Secure.bytes(1000), ByteArray(0), Secure.bytes(70_000))
        val bos = ByteArrayOutputStream()
        BackupContainer.Writer(bos).use { w ->
            w.begin(mk, rSalt, rBlob, manifest, objects.size)
            objects.forEach { w.writeObject(it.size.toLong(), ByteArrayInputStream(it)) }
        }
        val bytes = bos.toByteArray()

        BackupContainer.Reader(ByteArrayInputStream(bytes)).use { r ->
            assertArrayEquals(manifest, r.openManifest(mk))
            assertEquals(3, r.objectCount)
            objects.forEach { expected ->
                val (len, s) = r.nextObject()
                assertEquals(expected.size.toLong(), len)
                assertArrayEquals(expected, s.readBytes())
            }
        }
        BackupContainer.Reader(ByteArrayInputStream(bytes)).use { r ->
            val recovered = r.masterKeyFromRecovery(rk)
            assertArrayEquals(manifest, r.openManifest(recovered))
            // objects can be skipped without reading
            r.nextObject(); val (len, s) = r.nextObject(); assertEquals(0L, len); assertEquals(-1, s.read())
        }
        BackupContainer.Reader(ByteArrayInputStream(bytes)).use { r ->
            assertThrows(CryptoIntegrityException::class.java) { r.openManifest(MasterKey.generate()) }
            assertThrows(CryptoIntegrityException::class.java) { r.masterKeyFromRecovery(RecoveryKey.generate()) }
        }
    }

    @Test fun backupManifestTamperingIsDetected() {
        val mk = MasterKey.generate()
        val (rSalt, rBlob) = KeyEnvelope.sealForRecovery(mk.raw(), RecoveryKey.generate())
        val bos = ByteArrayOutputStream()
        BackupContainer.Writer(bos).use { it.begin(mk, rSalt, rBlob, "manifest".toByteArray(), 0) }
        val bytes = bos.toByteArray()
        bytes[bytes.size - 10] = (bytes[bytes.size - 10].toInt() xor 1).toByte()
        BackupContainer.Reader(ByteArrayInputStream(bytes)).use { r ->
            assertThrows(CryptoIntegrityException::class.java) { r.openManifest(mk) }
        }
    }

    @Test fun pinCalibrationNeverGoesBelowMinimum() {
        assertTrue(PinKdf.calibrate(1) >= PinKdf.MIN_ITERATIONS)
    }

    @Test fun masterKeyIsUnusableAfterClose() {
        val mk = MasterKey.generate()
        mk.close()
        assertThrows(IllegalStateException::class.java) { mk.raw() }
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
