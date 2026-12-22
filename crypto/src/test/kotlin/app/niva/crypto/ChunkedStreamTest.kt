package app.niva.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class ChunkedStreamTest {
    private val key = Secure.bytes(32)
    private val log2 = 12 // 4 KiB chunks make edge cases cheap to test
    private val chunk = 1 shl log2

    private fun roundTrip(size: Int) {
        val plain = Random(size).nextBytes(size)
        val ct = ChunkedStream.encrypt(plain, key, ChunkedStream.KIND_CONTENT, log2)
        assertEquals("ciphertext size for $size", ChunkedStream.ciphertextSize(size.toLong(), chunk), ct.size.toLong())
        assertArrayEquals(plain, ChunkedStream.decrypt(ct, key))
    }

    @Test fun roundTripsEdgeSizes() {
        listOf(0, 1, 15, 16, 17, chunk - 1, chunk, chunk + 1, 2 * chunk, 3 * chunk + 7, 100_003).forEach(::roundTrip)
    }

    @Test fun roundTripsDefaultChunkSizeLargePayload() {
        val plain = Random(7).nextBytes(3 * 65536 + 12345)
        val ct = ChunkedStream.encrypt(plain, key, ChunkedStream.KIND_CONTENT)
        assertArrayEquals(plain, ChunkedStream.decrypt(ct, key))
    }

    @Test fun ciphertextDoesNotContainPlaintext() {
        val plain = ByteArray(10_000) { 'A'.code.toByte() }
        val ct = ChunkedStream.encrypt(plain, key, ChunkedStream.KIND_CONTENT, log2)
        val run = ByteArray(32) { 'A'.code.toByte() }
        assertFalse(String(ct, Charsets.ISO_8859_1).contains(String(run, Charsets.ISO_8859_1)))
    }

    @Test fun sameInputEncryptsDifferentlyEachTime() {
        val plain = ByteArray(100) { 1 }
        val a = ChunkedStream.encrypt(plain, key, ChunkedStream.KIND_CONTENT, log2)
        val b = ChunkedStream.encrypt(plain, key, ChunkedStream.KIND_CONTENT, log2)
        assertFalse(a.contentEquals(b))
    }

    @Test fun wrongKeyFails() {
        val ct = ChunkedStream.encrypt(ByteArray(5000), key, ChunkedStream.KIND_CONTENT, log2)
        assertThrows(CryptoIntegrityException::class.java) { ChunkedStream.decrypt(ct, Secure.bytes(32)) }
    }

    @Test fun anySingleBitFlipFails() {
        val plain = Random(1).nextBytes(chunk * 2 + 100)
        val ct = ChunkedStream.encrypt(plain, key, ChunkedStream.KIND_CONTENT, log2)
        val positions = listOf(5, 9, 16, 17, chunk, chunk + 40, ct.size - 1)
        for (p in positions) {
            val bad = ct.copyOf()
            bad[p] = (bad[p].toInt() xor 0x01).toByte()
            val ex = runCatching { ChunkedStream.decrypt(bad, key) }.exceptionOrNull()
            assertTrue("flip at $p must fail, got $ex", ex is CryptoIntegrityException || ex is UnsupportedFormatException)
        }
    }

    @Test fun truncationAtChunkBoundaryIsDetected() {
        val plain = Random(2).nextBytes(chunk * 3)
        val ct = ChunkedStream.encrypt(plain, key, ChunkedStream.KIND_CONTENT, log2)
        val oneChunkFewer = ct.copyOf(ct.size - (chunk + 16))
        assertThrows(CryptoIntegrityException::class.java) { ChunkedStream.decrypt(oneChunkFewer, key) }
    }

    @Test fun truncationMidChunkIsDetected() {
        val ct = ChunkedStream.encrypt(Random(3).nextBytes(chunk * 2), key, ChunkedStream.KIND_CONTENT, log2)
        for (cut in listOf(1, 5, 16, 100)) {
            assertThrows(CryptoIntegrityException::class.java) { ChunkedStream.decrypt(ct.copyOf(ct.size - cut), key) }
        }
    }

    @Test fun swappingChunksIsDetected() {
        val plain = Random(4).nextBytes(chunk * 3)
        val ct = ChunkedStream.encrypt(plain, key, ChunkedStream.KIND_CONTENT, log2)
        val stride = chunk + 16
        val bad = ct.copyOf()
        System.arraycopy(ct, 16, bad, 16 + stride, stride)
        System.arraycopy(ct, 16 + stride, bad, 16, stride)
        assertThrows(CryptoIntegrityException::class.java) { ChunkedStream.decrypt(bad, key) }
    }

    @Test fun headerKindIsAuthenticated() {
        val ct = ChunkedStream.encrypt(ByteArray(10), key, ChunkedStream.KIND_CONTENT, log2)
        ct[5] = ChunkedStream.KIND_THUMBNAIL
        assertThrows(CryptoIntegrityException::class.java) { ChunkedStream.decrypt(ct, key) }
    }

    @Test fun randomAccessReadsMatchPlaintext() {
        val plain = Random(5).nextBytes(chunk * 5 + 321)
        val ct = ChunkedStream.encrypt(plain, key, ChunkedStream.KIND_CONTENT, log2)
        DecryptingReader(ByteArraySource(ct), key).use { r ->
            assertEquals(plain.size.toLong(), r.plaintextSize)
            val rnd = Random(9)
            repeat(200) {
                val pos = rnd.nextInt(plain.size)
                val len = rnd.nextInt(1, minOf(9000, plain.size - pos) + 1)
                val buf = ByteArray(len)
                r.readFully(pos.toLong(), buf, 0, len)
                assertArrayEquals(plain.copyOfRange(pos, pos + len), buf)
            }
            assertEquals(-1, r.read(plain.size.toLong(), ByteArray(4), 0, 4))
        }
    }

    @Test fun inputStreamSkipAndMarkWork() {
        val plain = Random(6).nextBytes(chunk * 2 + 10)
        val ct = ChunkedStream.encrypt(plain, key, ChunkedStream.KIND_CONTENT, log2)
        val ins = DecryptingReader(ByteArraySource(ct), key).inputStream()
        ins.skip(chunk + 3L)
        ins.mark(0)
        val a = ByteArray(20); ins.read(a)
        ins.reset()
        val b = ByteArray(20); ins.read(b)
        assertArrayEquals(a, b)
        assertArrayEquals(plain.copyOfRange(chunk + 3, chunk + 23), a)
        ins.close()
    }

    @Test fun fileSourceStreamingWorks() {
        val f = File.createTempFile("niva", ".nv")
        try {
            val plain = Random(8).nextBytes(200_000)
            f.outputStream().use { fo ->
                ChunkedStream.encryptingStream(fo, key, ChunkedStream.KIND_CONTENT).use { enc ->
                    // write in odd-sized pieces to exercise buffering
                    var p = 0
                    val r = Random(1)
                    while (p < plain.size) { val n = minOf(r.nextInt(1, 7000), plain.size - p); enc.write(plain, p, n); p += n }
                }
            }
            DecryptingReader(FileSource(f), key).use { r ->
                r.verifyAll()
                assertArrayEquals(plain, r.inputStream().readBytes())
            }
        } finally { f.delete() }
    }

    @Test fun rejectsForeignFiles() {
        val junk = "this is not encrypted".toByteArray() + ByteArray(40)
        assertThrows(UnsupportedFormatException::class.java) { ChunkedStream.decrypt(junk, key) }
    }

    @Test fun noncesAreUniquePerChunkAndFinalFlag() {
        val prefix = ByteArray(7)
        val a = ChunkedStream.nonce(prefix, 1, false)
        val b = ChunkedStream.nonce(prefix, 1, true)
        val c = ChunkedStream.nonce(prefix, 2, false)
        assertNotEquals(a.toList(), b.toList()); assertNotEquals(a.toList(), c.toList())
    }
}
