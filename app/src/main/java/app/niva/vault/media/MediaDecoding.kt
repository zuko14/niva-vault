package app.niva.vault.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.os.Build
import app.niva.crypto.DecryptingReader
import app.niva.crypto.FileSource
import app.niva.crypto.Secure
import java.io.File
import java.nio.ByteBuffer

object MediaDecoding {
    private const val IN_MEMORY_LIMIT = 96L * 1024 * 1024

    fun sampleSize(width: Int, height: Int, maxW: Int, maxH: Int): Int {
        var s = 1
        while (width / (s * 2) >= maxW || height / (s * 2) >= maxH) s *= 2
        return s
    }

    /**
     * Decrypts and decodes a full-size photo in memory, down-sampled to fit [maxSide].
     * The decrypted bytes are wiped as soon as decoding finishes.
     */
    fun decodeFull(file: File, contentKey: ByteArray, maxSide: Int, rotation: Int): Bitmap? {
        DecryptingReader(FileSource(file), contentKey).use { reader ->
            if (reader.plaintextSize > IN_MEMORY_LIMIT) {
                return decodeStreaming(reader, maxSide, rotation)
            }
            val bytes = ByteArray(reader.plaintextSize.toInt())
            reader.readFully(0, bytes, 0, bytes.size)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val src = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                    val decoded = runCatching {
                        ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                            decoder.setTargetSampleSize(sampleSize(info.size.width, info.size.height, maxSide, maxSide))
                            decoder.memorySizePolicy = ImageDecoder.MEMORY_POLICY_LOW_RAM
                        }
                    }.getOrNull()
                    // ImageDecoder already applies EXIF orientation.
                    if (decoded != null) return decoded
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide, maxSide) }
                return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.let { rotate(it, rotation) }
            } finally {
                Secure.wipe(bytes)
            }
        }
    }

    private fun decodeStreaming(reader: DecryptingReader, maxSide: Int, rotation: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(reader.inputStream(), null, bounds)
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide, maxSide) }
        return BitmapFactory.decodeStream(reader.inputStream(), null, opts)?.let { rotate(it, rotation) }
    }

    fun rotate(bmp: Bitmap, degrees: Int): Bitmap {
        if (degrees % 360 == 0) return bmp
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (out !== bmp) bmp.recycle()
        return out
    }
}
