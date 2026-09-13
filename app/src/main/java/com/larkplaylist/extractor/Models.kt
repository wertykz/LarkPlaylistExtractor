package com.larkplaylist.extractor

data class Playlist(val id: Long, val name: String)

data class Song(
    val audioId: Long,
    val playOrder: Int,
    val title: String,
    val artist: String,
    val album: String,
    val fileName: String,
    val durationMs: Long
)
