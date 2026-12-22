package app.niva.crypto

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * Encrypted backup file (`.nivabak`), version 1.
 *
 * ```
 * "NIVABAK1" | u32 version
 * blob recoverySalt | blob recoveryBlob      -- master key sealed under the recovery key (same as on device)
 * blob wrappedBackupKey                      -- random backup key wrapped under HKDF(master, "niva/v1/backup")
 * blob sealedManifest                        -- manifest (JSON written by the app) sealed under the backup key
 * u32 objectCount, then for each object: u64 length || raw bytes
 * ```
 * Objects are the vault's ciphertext files copied byte for byte. They are already encrypted with per-item keys;
 * the per-item keys travel inside the sealed manifest. No plaintext media is ever written into a backup.
 *
 * To open: either the current vault's master key (same vault), or the recovery key (any device, after reinstall).
 */
object BackupContainer {
    private val MAGIC = "NIVABAK1".toByteArray(Charsets.US_ASCII)
    private const val VERSION = 1
    private val MANIFEST_AAD = "niva/v1/backup-manifest".toByteArray()

    class Writer(out: OutputStream) : AutoCloseable {
        private val o = DataOutputStream(out)
        private var expected = -1
        private var written = 0

        fun begin(masterKey: MasterKey, recoverySalt: ByteArray, recoveryBlob: ByteArray, manifest: ByteArray, objectCount: Int) {
            val backupKey = Secure.bytes(Aead.KEY_BYTES)
            val kek = masterKey.derive(KeyPurpose.BACKUP)
            try {
                o.write(MAGIC)
                o.writeInt(VERSION)
                o.writeBlob(recoverySalt)
                o.writeBlob(recoveryBlob)
                o.writeBlob(KeyWrap.wrap(kek, backupKey, "backup:key"))
                o.writeLongBlob(Aead.seal(backupKey, manifest, MANIFEST_AAD))
                o.writeInt(objectCount)
                expected = objectCount
            } finally {
                Secure.wipe(backupKey, kek)
            }
        }

        fun writeObject(length: Long, data: InputStream) {
            check(expected >= 0 && written < expected) { "Unexpected object" }
            o.writeLong(length)
            val buf = ByteArray(64 * 1024)
            var remaining = length
            while (remaining > 0) {
                val n = data.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                if (n < 0) throw EOFException("Object shorter than declared")
                o.write(buf, 0, n)
                remaining -= n
            }
            written++
        }

        override fun close() {
            o.flush()
            o.close()
            check(written == expected) { "Backup incomplete: $written of $expected objects" }
        }
    }

    class Reader(input: InputStream) : AutoCloseable {
        private val i = DataInputStream(input)
        val recoverySalt: ByteArray
        val recoveryBlob: ByteArray
        private val wrappedBackupKey: ByteArray
        private val sealedManifest: ByteArray
        val objectCount: Int
        private var read = 0
        private var current: BoundedStream? = null

        init {
            val m = ByteArray(MAGIC.size)
            try { i.readFully(m) } catch (e: EOFException) { throw UnsupportedFormatException("Not a Niva backup") }
            if (!m.contentEquals(MAGIC)) throw UnsupportedFormatException("Not a Niva backup")
            val v = i.readInt()
            if (v != VERSION) throw UnsupportedFormatException("Unsupported backup version $v")
            recoverySalt = i.readBlob()
            recoveryBlob = i.readBlob()
            wrappedBackupKey = i.readBlob()
            sealedManifest = i.readLongBlob()
            objectCount = i.readInt()
            if (objectCount < 0) throw UnsupportedFormatException("Bad object count")
        }

        /** Recovers the backup's master key from the recovery key. Throws [CryptoIntegrityException] if wrong. */
        fun masterKeyFromRecovery(recoveryKey: ByteArray): MasterKey =
            MasterKey(KeyEnvelope.openWithRecovery(recoverySalt, recoveryBlob, recoveryKey))

        /** Decrypts the manifest with the given master key. Throws [CryptoIntegrityException] if it is not this backup's key. */
        fun openManifest(masterKey: MasterKey): ByteArray {
            val kek = masterKey.derive(KeyPurpose.BACKUP)
            val bk = try { KeyWrap.unwrap(kek, wrappedBackupKey, "backup:key") } finally { Secure.wipe(kek) }
            try { return Aead.open(bk, sealedManifest, MANIFEST_AAD) } finally { Secure.wipe(bk) }
        }

        /** Returns the next object's length and a stream limited to it. The previous stream is drained. */
        fun nextObject(): Pair<Long, InputStream> {
            current?.drain()
            check(read < objectCount) { "No more objects" }
            val len = i.readLong()
            if (len < 0) throw UnsupportedFormatException("Bad object length")
            read++
            return len to BoundedStream(i, len).also { current = it }
        }

        override fun close() = i.close()
    }

    private class BoundedStream(private val src: InputStream, private var remaining: Long) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0) return -1
            val b = src.read()
            if (b < 0) throw EOFException("Backup truncated")
            remaining--
            return b
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val n = src.read(b, off, minOf(len.toLong(), remaining).toInt())
            if (n < 0) throw EOFException("Backup truncated")
            remaining -= n
            return n
        }
        fun drain() {
            val buf = ByteArray(8192)
            while (remaining > 0) if (read(buf) < 0) break
        }
        override fun close() { drain() }
    }
}

private fun DataOutputStream.writeLongBlob(b: ByteArray) { writeInt(b.size); write(b) }
private fun DataInputStream.readLongBlob(): ByteArray {
    val n = readInt()
    if (n < 0 || n > 256 shl 20) throw UnsupportedFormatException("Bad manifest length")
    return ByteArray(n).also { readFully(it) }
}
