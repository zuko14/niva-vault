package app.niva.crypto

/**
 * Wraps one 256-bit key under another with AES-256-GCM.
 * The AAD binds a wrapped key to its purpose and owner (for example a media item id), so a wrapped
 * key copied onto another record will not unwrap.
 */
object KeyWrap {
    fun wrap(kek: ByteArray, key: ByteArray, context: String): ByteArray =
        Aead.seal(kek, key, context.toByteArray(Charsets.UTF_8))

    fun unwrap(kek: ByteArray, wrapped: ByteArray, context: String): ByteArray {
        val k = Aead.open(kek, wrapped, context.toByteArray(Charsets.UTF_8))
        if (k.size != Aead.KEY_BYTES) throw CryptoIntegrityException("Unwrapped key has wrong length")
        return k
    }
}

/**
 * Derived keys for the vault master key. The master key itself never touches disk unwrapped.
 */
class MasterKey(private val bytes: ByteArray) : AutoCloseable {
    init { require(bytes.size == Aead.KEY_BYTES) }

    private var wiped = false

    fun raw(): ByteArray {
        check(!wiped) { "Master key wiped" }
        return bytes
    }

    fun derive(purpose: String): ByteArray = Hkdf.derive(raw(), purpose)

    /** Wraps a per-item file key. */
    fun wrapItemKey(itemId: String, fileKey: ByteArray): ByteArray {
        val kek = derive(KeyPurpose.ITEM_WRAP)
        try { return KeyWrap.wrap(kek, fileKey, "item:$itemId") } finally { Secure.wipe(kek) }
    }

    fun unwrapItemKey(itemId: String, wrapped: ByteArray): ByteArray {
        val kek = derive(KeyPurpose.ITEM_WRAP)
        try { return KeyWrap.unwrap(kek, wrapped, "item:$itemId") } finally { Secure.wipe(kek) }
    }

    override fun close() {
        Secure.wipe(bytes)
        wiped = true
    }

    companion object {
        fun generate() = MasterKey(Secure.bytes(Aead.KEY_BYTES))
    }
}

/** Per-file key; content and thumbnail streams use separate HKDF subkeys so their nonces never collide. */
object FileKeys {
    fun newFileKey(): ByteArray = Secure.bytes(Aead.KEY_BYTES)
    fun contentKey(fileKey: ByteArray) = Hkdf.derive(fileKey, KeyPurpose.CONTENT)
    fun thumbnailKey(fileKey: ByteArray) = Hkdf.derive(fileKey, KeyPurpose.THUMBNAIL)
}
