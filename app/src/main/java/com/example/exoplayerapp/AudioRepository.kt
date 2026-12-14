package com.example.exoplayerapp

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore

/**
 * Достаёт список mp3 из MediaStore — системной базы всех медиафайлов телефона.
 * Android сам сканирует память и держит эту базу актуальной, поэтому ходить
 * по папкам вручную не нужно.
 */
object AudioRepository {

    private const val MP3_MIME_TYPE = "audio/mpeg"
    private const val UNKNOWN_ARTIST = "<unknown>"   // так MediaStore помечает пустой тег

    // ВАЖНО: вызывать из фонового потока — чтение базы может занять время.
    fun loadMp3(context: Context): List<Track> {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST
        )

        // Аналог SQL: WHERE mime_type = 'audio/mpeg' ORDER BY date_added DESC
        // Чтобы показывать вообще всю музыку (m4a, flac, ...), убери selection и args.
        val selection = "${MediaStore.Audio.Media.MIME_TYPE} = ?"
        val selectionArgs = arrayOf(MP3_MIME_TYPE)
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC, " + "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        val result = ArrayList<Track>()

        context.contentResolver.query(collection, projection, selection, selectionArgs, sortOrder)
            ?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val title = cursor.getString(titleColumn)
                        ?: context.getString(R.string.unknown_title)
                    val artistRaw = cursor.getString(artistColumn)
                    val artist = if (artistRaw == null || artistRaw == UNKNOWN_ARTIST) "" else artistRaw

                    result.add(Track(id, title, artist, ContentUris.withAppendedId(collection, id)))
                }
            }

        return result
    }
}
