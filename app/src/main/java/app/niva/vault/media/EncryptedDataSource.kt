package app.niva.vault.media

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import app.niva.crypto.DecryptingReader
import app.niva.crypto.FileSource
import app.niva.crypto.Secure
import java.io.File

/**
 * Media3 data source that decrypts a Niva stream on the fly. ExoPlayer seeks by opening at a new position;
 * only the chunk containing that position is decrypted, in memory. No plaintext copy is ever written.
 */
class EncryptedFileDataSource(private val file: File, key: ByteArray) : BaseDataSource(/* isNetwork = */ false) {
    private val key = key.copyOf()
    private var reader: DecryptingReader? = null
    private var uri: Uri? = null
    private var position = 0L
    private var bytesRemaining = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val r = try {
            DecryptingReader(FileSource(file), key)
        } catch (e: Exception) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
        reader = r
        if (dataSpec.position > r.plaintextSize) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        position = dataSpec.position
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else r.plaintextSize - position
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val r = reader ?: return C.RESULT_END_OF_INPUT
        val n = try {
            r.read(position, buffer, offset, minOf(length.toLong(), bytesRemaining).toInt())
        } catch (e: Exception) {
            throw DataSourceException(e, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
        if (n < 0) return C.RESULT_END_OF_INPUT
        position += n
        bytesRemaining -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        uri = null
        reader?.close()
        reader = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    class Factory(private val file: File, key: ByteArray) : DataSource.Factory {
        private val key = key.copyOf()
        override fun createDataSource(): DataSource = EncryptedFileDataSource(file, key)
        fun wipe() = Secure.wipe(key)
    }
}
