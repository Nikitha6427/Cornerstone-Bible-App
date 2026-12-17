package com.cornerstone.bible.core.scripture

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages the immutable bundled scripture SQLite database (unpacked atomically once from
 * compressed assets) completely isolated from the mutable personal Room user database.
 */
@Singleton
class ScriptureDatabaseProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val lock = Any()
    @Volatile
    private var bundledDb: SQLiteDatabase? = null

    @Volatile
    private var importedDb: SQLiteDatabase? = null

    fun getBundledDatabase(): SQLiteDatabase {
        bundledDb?.let { if (it.isOpen) return it }
        synchronized(lock) {
            bundledDb?.let { if (it.isOpen) return it }
            val dbFile = ensureUnpackedDatabase()
            val db = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            )
            bundledDb = db
            return db
        }
    }

    /**
     * Separate SQLite database for user-imported legally licensed USFM/Bible translations
     * so bundled scripture remains immutable.
     */
    fun getImportedDatabase(): SQLiteDatabase {
        importedDb?.let { if (it.isOpen) return it }
        synchronized(lock) {
            importedDb?.let { if (it.isOpen) return it }
            val file = context.getDatabasePath(IMPORTED_DB_NAME)
            file.parentFile?.mkdirs()
            val db = SQLiteDatabase.openOrCreateDatabase(file, null)
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS translations (
                    id TEXT PRIMARY KEY,
                    code TEXT NOT NULL,
                    name TEXT NOT NULL,
                    english_name TEXT NOT NULL,
                    language_code TEXT NOT NULL,
                    iso639_3 TEXT NOT NULL,
                    script TEXT NOT NULL,
                    text_direction TEXT NOT NULL DEFAULT 'ltr',
                    license_name TEXT NOT NULL,
                    copyright TEXT NOT NULL,
                    source_url TEXT NOT NULL,
                    update_date TEXT NOT NULL,
                    sha256 TEXT NOT NULL,
                    book_count INTEGER NOT NULL,
                    chapter_count INTEGER NOT NULL,
                    verse_count INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS books (
                    translation_id TEXT NOT NULL,
                    book_id TEXT NOT NULL,
                    book_order INTEGER NOT NULL,
                    testament TEXT NOT NULL,
                    name TEXT NOT NULL,
                    short_name TEXT NOT NULL,
                    english_name TEXT NOT NULL,
                    chapter_count INTEGER NOT NULL,
                    PRIMARY KEY (translation_id, book_id)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS chapters (
                    translation_id TEXT NOT NULL,
                    book_id TEXT NOT NULL,
                    chapter_number INTEGER NOT NULL,
                    verse_count INTEGER NOT NULL,
                    PRIMARY KEY (translation_id, book_id, chapter_number)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS verses (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    translation_id TEXT NOT NULL,
                    book_id TEXT NOT NULL,
                    chapter_number INTEGER NOT NULL,
                    verse_number INTEGER NOT NULL,
                    verse_label TEXT NOT NULL,
                    text TEXT NOT NULL,
                    paragraph_break INTEGER NOT NULL DEFAULT 0,
                    section_heading TEXT
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS idx_imp_verses_lookup ON verses(translation_id, book_id, chapter_number, verse_number)",
            )
            importedDb = db
            return db
        }
    }

    private fun ensureUnpackedDatabase(): File {
        val targetFile = context.getDatabasePath(BUNDLED_DB_NAME)
        val versionMarker = File(targetFile.parentFile, "$BUNDLED_DB_NAME.v$BUNDLED_DB_VERSION")
        if (targetFile.exists() && targetFile.length() > 1024 * 1024 && versionMarker.exists()) {
            return targetFile
        }
        targetFile.parentFile?.mkdirs()
        val tempFile = File(targetFile.parentFile, "$BUNDLED_DB_NAME.tmp")
        if (tempFile.exists()) tempFile.delete()

        context.assets.open(ASSET_PATH).use { raw ->
            GZIPInputStream(raw, 65536).use { gzip ->
                FileOutputStream(tempFile).use { out ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val read = gzip.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }
        }
        if (targetFile.exists()) targetFile.delete()
        if (!tempFile.renameTo(targetFile)) {
            tempFile.copyTo(targetFile, overwrite = true)
            tempFile.delete()
        }
        versionMarker.writeText("v$BUNDLED_DB_VERSION")
        return targetFile
    }

    companion object {
        private const val ASSET_PATH = "databases/scripture.db.gz"
        private const val BUNDLED_DB_NAME = "scripture_bundled_v1.db"
        private const val IMPORTED_DB_NAME = "scripture_imported.db"
        private const val BUNDLED_DB_VERSION = 1
    }
}
