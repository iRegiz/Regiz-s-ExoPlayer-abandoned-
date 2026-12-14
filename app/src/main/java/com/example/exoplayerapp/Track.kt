package com.example.exoplayerapp

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

/** Один аудиофайл из медиатеки телефона. */
data class Track(
    val id: Long,        // _ID в MediaStore, уникален в пределах устройства
    val title: String,
    val artist: String,
    val uri: Uri         // content://... — по нему ExoPlayer читает файл
)

/** Превращает наш Track в MediaItem — "карточку" трека, которую понимает ExoPlayer. */
fun Track.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setUri(uri)
        .setMediaId(id.toString())   // потом по нему узнаём, какой трек сейчас играет
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .build()
        )
        .build()
