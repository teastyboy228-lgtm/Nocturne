package com.shadow.nocturne

import android.net.Uri

data class AudioTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val uri: Uri,
    val duration: Long,
    val folderPath: String = "",
    // Дата добавления из MediaStore (секунды Unix); 0 — неизвестна.
    val dateAdded: Long = 0L,
    // Год из тегов (MediaStore.YEAR); 0 — неизвестен.
    val year: Int = 0,
    // Номер трека и диска (MediaStore.TRACK: 2005 — диск 2, трек 5); 0 — неизвестны.
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val sizeBytes: Long = 0L,
    val mimeType: String = "",
    // Имя файла и каталог в хранилище с исходным регистром (RELATIVE_PATH): нужны для M3U.
    val fileName: String = "",
    val relativeDir: String = ""
)
