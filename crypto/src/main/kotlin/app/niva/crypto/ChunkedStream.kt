package app.niva.crypto

import java.io.EOFException
import java.io.File
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Niva chunked AEAD file format, version 1 ("NIVA" stream).
 *
 * Layout:
 * ```
 * header (16 bytes):  "NIVA" | version=1 | kind | log2(chunkSize) | 0 | noncePrefix(7) | 0
 * chunk 0..n-1:       AES-256-GCM(ciphertext || 16-byte tag)
 * ```
 * Every chunk except the last holds exactly `chunkSize` plaintext bytes; the last holds 0..chunkSize.
 * Chunk i uses nonce = noncePrefix(7) || uint32_be(i) || finalFlag(1), and the whole header as AAD.
 *
 * Properties:
 * - Each chunk is authenticated, so reordering, swapping, or modifying chunks fails decryption.
 * - The final-chunk flag in the nonce makes truncation at a chunk boundary detectable.
 * - The header (kind, chunk size) is bound into every chunk via AAD.
 * - Any chunk can be decrypted independently, which enables seeking in video without writing plaintext to disk.
 *
 * This is the "STREAM" online-AEAD construction (Hoang, Reyhanitabar, Rogaway, Vizár, 2015) instantiated
 * with AES-GCM, the same approach used by Google Tink's streaming AEAD and by age. Each file uses its own key,
 * so (key, nonce) pairs never repeat across files.
 */
object ChunkedStream {
    val MAGIC = byteArrayOf('N'.code.toByte(), 'I'.code.toByte(), 'V'.code.toByte(), 'A'.code.toByte())
    const val VERSION: Byte = 1
    const val HEADER_BYTES = 16
    const val PREFIX_BYTES = 7
    const val DEFAULT_LOG2_CHUNK = 16 // 64 KiB
    const val KIND_CONTENT: Byte = 0
    const val KIND_THUMBNAIL: Byte = 1
    const val KIND_DOCUMENT: Byte = 2

    fun header(kind: Byte, log2Chunk: Int, prefix: ByteArray): ByteArray {
        require(prefix.size == PREFIX_BYTES)
        require(log2Chunk in 12..22)
        val h = ByteArray(HEADER_BYTES)
        System.arraycopy(MAGIC, 0, h, 0, 4)
        h[4] = VERSION
        h[5] = kind
        h[6] = log2Chunk.toByte()
        h[7] = 0
        System.arraycopy(prefix, 0, h, 8, PREFIX_BYTES)
        h[15] = 0
        return h
    }

    data class Header(val raw: ByteArray, val kind: Byte, val chunkSize: Int, val prefix: ByteArray)

    fun parseHeader(h: ByteArray): Header {
        if (h.size != HEADER_BYTES) throw UnsupportedFormatException("Bad header length")
        for (i in 0 until 4) if (h[i] != MAGIC[i]) throw UnsupportedFormatException("Not a Niva encrypted file")
        if (h[4] != VERSION) throw UnsupportedFormatException("Unsupported Niva stream version ${h[4]}")
        val log2 = h[6].toInt()
        if (log2 !in 12..22) throw UnsupportedFormatException("Bad chunk size")
        return Header(h.copyOf(), h[5], 1 shl log2, h.copyOfRange(8, 8 + PREFIX_BYTES))
    }

    internal fun nonce(prefix: ByteArray, index: Long, last: Boolean): ByteArray {
        require(index in 0..0xFFFF_FFFFL) { "File too large for stream format" }
        val n = ByteArray(Aead.NONCE_BYTES)
        System.arraycopy(prefix, 0, n, 0, PREFIX_BYTES)
        n[7] = (index ushr 24).toByte()
        n[8] = (index ushr 16).toByte()
        n[9] = (index ushr 8).toByte()
        n[10] = index.toByte()
        n[11] = if (last) 1 else 0
        return n
    }

    /** Size of the ciphertext file that results from encrypting [plaintextSize] bytes. */
    fun ciphertextSize(plaintextSize: Long, chunkSize: Int = 1 shl DEFAULT_LOG2_CHUNK): Long {
        val fullChunks = plaintextSize / chunkSize
        val remainder = plaintextSize % chunkSize
        // If the plaintext is an exact multiple (including zero), the last chunk is a full chunk, or empty for 0.
        val chunks = if (plaintextSize == 0L) 1 else if (remainder == 0L) fullChunks else fullChunks + 1
        return HEADER_BYTES + plaintextSize + chunks * Aead.TAG_BYTES
    }

    fun encryptingStream(out: OutputStream, key: ByteArray, kind: Byte, log2Chunk: Int = DEFAULT_LOG2_CHUNK): OutputStream =
        EncryptingOutputStream(out, key, kind, log2Chunk)

    fun encrypt(plaintext: ByteArray, key: ByteArray, kind: Byte, log2Chunk: Int = DEFAULT_LOG2_CHUNK): ByteArray {
        val bos = java.io.ByteArrayOutputStream(plaintext.size + 64)
        encryptingStream(bos, key, kind, log2Chunk).use { it.write(plaintext) }
        return bos.toByteArray()
    }

    fun decrypt(ciphertext: ByteArray, key: ByteArray): ByteArray {
        val src = ByteArraySource(ciphertext)
        DecryptingReader(src, key).use { r ->
            val size = r.plaintextSize
            require(size <= Int.MAX_VALUE)
            val out = ByteArray(size.toInt())
            r.readFully(0, out, 0, out.size)
            return out
        }
    }
}

private class EncryptingOutputStream(
    out: OutputStream,
    key: ByteArray,
    kind: Byte,
    log2Chunk: Int,
) : FilterOutputStream(out) {
    private val keySpec = SecretKeySpec(key.copyOf(), "AES")
    private val prefix = Secure.bytes(ChunkedStream.PREFIX_BYTES)
    private val header = ChunkedStream.header(kind, log2Chunk, prefix)
    private val chunkSize = 1 shl log2Chunk
    private val buffer = ByteArray(chunkSize)
    private var buffered = 0
    private var index = 0L
    private val cipher: Cipher = Aead.newCipher()
    private var closed = false

    init {
        out.write(header)
    }

    override fun write(b: Int) {
        write(byteArrayOf(b.toByte()), 0, 1)
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        check(!closed) { "Stream closed" }
        var o = off
        var remaining = len
        while (remaining > 0) {
            // A full buffer is only flushed when more data arrives, so the final chunk is always known at close().
            if (buffered == chunkSize) {
                emit(last = false)
            }
            val n = minOf(remaining, chunkSize - buffered)
            System.arraycopy(b, o, buffer, buffered, n)
            buffered += n
            o += n
            remaining -= n
        }
    }

    private fun emit(last: Boolean) {
        val nonce = ChunkedStream.nonce(prefix, index, last)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(Aead.TAG_BYTES * 8, nonce))
        cipher.updateAAD(header)
        val ct = cipher.doFinal(buffer, 0, buffered)
        out.write(ct)
        buffer.fill(0, 0, buffered)
        buffered = 0
        index++
    }

    override fun flush() {
        out.flush()
    }

    override fun close() {
        if (closed) return
        try {
            emit(last = true)
            out.flush()
        } finally {
            closed = true
            buffer.fill(0)
            out.close()
        }
    }
}

/** Random-access byte source over ciphertext. */
interface CiphertextSource : java.io.Closeable {
    val size: Long
    fun readFully(position: Long, dst: ByteArray, offset: Int, length: Int)
}

class ByteArraySource(private val data: ByteArray) : CiphertextSource {
    override val size: Long get() = data.size.toLong()
    override fun readFully(position: Long, dst: ByteArray, offset: Int, length: Int) {
        if (position < 0 || position + length > data.size) throw EOFException()
        System.arraycopy(data, position.toInt(), dst, offset, length)
    }
    override fun close() {}
}

class FileSource(file: File) : CiphertextSource {
    private val raf = RandomAccessFile(file, "r")
    override val size: Long = raf.length()
    override fun readFully(position: Long, dst: ByteArray, offset: Int, length: Int) {
        raf.seek(position)
        raf.readFully(dst, offset, length)
    }
    override fun close() = raf.close()
}

/**
 * Decrypts any byte range of a Niva stream. Holds one decrypted chunk in memory at a time.
 * Not thread-safe; use one reader per consumer.
 */
class DecryptingReader(private val source: CiphertextSource, key: ByteArray) : java.io.Closeable {
    private val keySpec = SecretKeySpec(key.copyOf(), "AES")
    private val header: ChunkedStream.Header
    private val chunkSize: Int
    private val chunkCount: Long
    private val lastChunkPlain: Int
    val plaintextSize: Long
    val kind: Byte get() = header.kind
    private val cipher: Cipher = Aead.newCipher()
    private val ctBuffer: ByteArray
    private var cachedIndex = -1L
    private var cached: ByteArray = ByteArray(0)

    init {
        if (source.size < ChunkedStream.HEADER_BYTES + Aead.TAG_BYTES) throw CryptoIntegrityException("File truncated")
        val h = ByteArray(ChunkedStream.HEADER_BYTES)
        source.readFully(0, h, 0, h.size)
        header = ChunkedStream.parseHeader(h)
        chunkSize = header.chunkSize
        val body = source.size - ChunkedStream.HEADER_BYTES
        val stride = (chunkSize + Aead.TAG_BYTES).toLong()
        val full = body / stride
        val rem = body % stride
        if (rem == 0L) {
            chunkCount = full
            lastChunkPlain = chunkSize
        } else {
            if (rem < Aead.TAG_BYTES) throw CryptoIntegrityException("File truncated mid-chunk")
            chunkCount = full + 1
            lastChunkPlain = (rem - Aead.TAG_BYTES).toInt()
        }
        if (chunkCount < 1) throw CryptoIntegrityException("No chunks")
        plaintextSize = (chunkCount - 1) * chunkSize + lastChunkPlain
        ctBuffer = ByteArray(chunkSize + Aead.TAG_BYTES)
    }

    private fun loadChunk(index: Long): ByteArray {
        if (index == cachedIndex) return cached
        val last = index == chunkCount - 1
        val plainLen = if (last) lastChunkPlain else chunkSize
        val ctLen = plainLen + Aead.TAG_BYTES
        val pos = ChunkedStream.HEADER_BYTES + index * (chunkSize + Aead.TAG_BYTES)
        source.readFully(pos, ctBuffer, 0, ctLen)
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(Aead.TAG_BYTES * 8, ChunkedStream.nonce(header.prefix, index, last)))
        cipher.updateAAD(header.raw)
        val plain = try {
            cipher.doFinal(ctBuffer, 0, ctLen)
        } catch (e: AEADBadTagException) {
            throw CryptoIntegrityException("Chunk $index failed authentication", e)
        }
        cached.fill(0)
        cached = plain
        cachedIndex = index
        return plain
    }

    /** Reads up to [length] bytes at [position]; returns -1 at end of plaintext. */
    fun read(position: Long, dst: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (position >= plaintextSize) return -1
        val index = position / chunkSize
        val within = (position % chunkSize).toInt()
        val chunk = loadChunk(index)
        val n = minOf(length.toLong(), (chunk.size - within).toLong(), plaintextSize - position).toInt()
        System.arraycopy(chunk, within, dst, offset, n)
        return n
    }

    fun readFully(position: Long, dst: ByteArray, offset: Int, length: Int) {
        var done = 0
        while (done < length) {
            val n = read(position + done, dst, offset + done, length - done)
            if (n < 0) throw EOFException()
            done += n
        }
    }

    /** Verifies every chunk (full integrity check). */
    fun verifyAll() {
        for (i in 0 until chunkCount) loadChunk(i)
    }

    fun inputStream(start: Long = 0): InputStream = object : InputStream() {
        var pos = start
        private var mark = start
        override fun read(): Int {
            val one = ByteArray(1)
            val n = read(one, 0, 1)
            return if (n <= 0) -1 else one[0].toInt() and 0xFF
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = this@DecryptingReader.read(pos, b, off, len)
            if (n > 0) pos += n
            return n
        }
        override fun skip(n: Long): Long {
            val k = minOf(n, plaintextSize - pos).coerceAtLeast(0)
            pos += k
            return k
        }
        override fun available(): Int = minOf(Int.MAX_VALUE.toLong(), plaintextSize - pos).toInt().coerceAtLeast(0)
        override fun markSupported() = true
        override fun mark(readlimit: Int) { mark = pos }
        override fun reset() { pos = mark }
        override fun close() { this@DecryptingReader.close() }
    }

    override fun close() {
        cached.fill(0)
        ctBuffer.fill(0)
        source.close()
    }
}
