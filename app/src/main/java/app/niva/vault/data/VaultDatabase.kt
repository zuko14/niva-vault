package app.niva.vault.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

class Converters {
    @TypeConverter fun kindToInt(k: MediaKind): Int = k.ordinal
    @TypeConverter fun intToKind(i: Int): MediaKind = MediaKind.entries[i]
}

@Database(
    entities = [MediaEntity::class, AlbumEntity::class, AlbumMediaRef::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun media(): MediaDao
    abstract fun albums(): AlbumDao

    companion object {
        const val NAME = "vault.db"

        @Volatile private var libraryLoaded = false

        /**
         * Opens the SQLCipher-encrypted database. [rawKey] is a 256-bit key derived from the master key;
         * it is passed as a raw key (x'..') so SQLCipher skips its own passphrase KDF.
         */
        fun open(context: Context, rawKey: ByteArray): VaultDatabase {
            if (!libraryLoaded) {
                System.loadLibrary("sqlcipher")
                libraryLoaded = true
            }
            val hex = rawKey.joinToString("") { "%02x".format(it) }
            val keySpec = "x'$hex'".toByteArray(Charsets.US_ASCII)
            val factory = SupportOpenHelperFactory(keySpec)
            return Room.databaseBuilder(context.applicationContext, VaultDatabase::class.java, NAME)
                .openHelperFactory(factory)
                .build()
        }

        fun delete(context: Context) {
            context.deleteDatabase(NAME)
        }
    }
}
