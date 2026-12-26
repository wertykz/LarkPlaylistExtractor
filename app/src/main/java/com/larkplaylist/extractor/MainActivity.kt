package com.larkplaylist.extractor

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var statusText: TextView
    private lateinit var playlistsList: ListView
    private lateinit var songsList: ListView
    private lateinit var songsTitle: TextView
    private lateinit var refreshButton: Button
    private lateinit var backButton: Button
    private lateinit var exportTxtButton: Button
    private lateinit var exportJsonButton: Button
    private lateinit var copyTitlesButton: Button
    private lateinit var songsSummary: TextView

    private var playlists = emptyList<Playlist>()
    private var selectedPlaylist: Playlist? = null
    private var selectedSongs = emptyList<Song>()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) loadPlaylists() else statusText.setText(R.string.permission_required)
    }

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        uri?.let { writeExport(it) }
    }

    private var pendingExportJson = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        playlistsList = findViewById(R.id.playlistsList)
        songsList = findViewById(R.id.songsList)
        songsTitle = findViewById(R.id.songsTitle)
        refreshButton = findViewById(R.id.refreshButton)
        backButton = findViewById(R.id.backButton)
        exportTxtButton = findViewById(R.id.exportTxtButton)
        exportJsonButton = findViewById(R.id.exportJsonButton)
        copyTitlesButton = findViewById(R.id.copyTitlesButton)
        songsSummary = findViewById(R.id.songsSummary)

        playlistsList.onItemClickListener = android.widget.AdapterView.OnItemClickListener { _, _, position, _ ->
            showPlaylist(playlists[position])
        }
        exportTxtButton.setOnClickListener { beginExport(false) }
        exportJsonButton.setOnClickListener { beginExport(true) }
        copyTitlesButton.setOnClickListener { copyTitles() }
        refreshButton.setOnClickListener { requestPermissionAndLoad() }
        backButton.setOnClickListener { showPlaylists() }

        requestPermissionAndLoad()
    }

    private fun requestPermissionAndLoad() {
        if (checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            loadPlaylists()
        } else {
            permissionLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO)
        }
    }

    private fun loadPlaylists() {
        try {
            val loaded = mutableListOf<Playlist>()
            val projection = arrayOf(MediaStore.Audio.Playlists._ID, MediaStore.Audio.Playlists.NAME)
            contentResolver.query(
                MediaStore.Audio.Playlists.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                MediaStore.Audio.Playlists.NAME + " COLLATE NOCASE ASC"
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Playlists._ID)
                val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Playlists.NAME)
                while (cursor.moveToNext()) {
                    loaded += Playlist(cursor.getLong(idIndex), cursor.getString(nameIndex).orEmpty())
                }
            }
            loaded.add(0, Playlist(-1L, "SnapTube Audio (carpeta)"))   // <- línea nueva
            playlists = loaded
            showPlaylists()
            statusText.text = if (loaded.isEmpty()) getString(R.string.no_playlists)
            else getString(R.string.playlist_count, loaded.size)
        } catch (_: Exception) {
            playlists = emptyList()
            playlistsList.adapter = null
            statusText.setText(R.string.mediastore_error)
        }
    }

    private fun showPlaylist(playlist: Playlist) {
        selectedPlaylist = playlist
        val result = loadSongs(playlist.id)
        selectedSongs = result.songs
        playlistsList.visibility = View.GONE
        refreshButton.visibility = View.GONE
        backButton.visibility = View.VISIBLE
        songsTitle.visibility = View.VISIBLE
        songsList.visibility = View.VISIBLE
        exportTxtButton.visibility = View.VISIBLE
        exportJsonButton.visibility = View.VISIBLE
        copyTitlesButton.visibility = View.VISIBLE
        songsSummary.visibility = View.VISIBLE
        songsList.adapter = SongAdapter(selectedSongs)
        songsTitle.text = getString(R.string.song_count, playlist.name, selectedSongs.size)
        songsSummary.text = getString(
            R.string.song_file_diagnostic,
            selectedSongs.size,
            selectedSongs.count { it.fileName.isNotBlank() }
        )
        statusText.text = if (result.error) {
            getString(R.string.mediastore_error)
        } else if (result.missingCount > 0) {
            getString(R.string.missing_songs, result.missingCount)
        } else if (selectedSongs.isEmpty()) {
            getString(R.string.empty_playlist)
        } else {
            getString(R.string.playlist_loaded)
        }
    }

    private fun showPlaylists() {
        selectedPlaylist = null
        playlistsList.visibility = View.VISIBLE
        refreshButton.visibility = View.VISIBLE
        backButton.visibility = View.GONE
        songsTitle.visibility = View.GONE
        songsList.visibility = View.GONE
        exportTxtButton.visibility = View.GONE
        exportJsonButton.visibility = View.GONE
        copyTitlesButton.visibility = View.GONE
        songsSummary.visibility = View.GONE
        playlistsList.adapter = ArrayAdapter(this, R.layout.item_playlist, playlists.map { it.name })
    }

    private data class SongsResult(val songs: List<Song>, val missingCount: Int, val error: Boolean = false)

    private fun loadSongs(playlistId: Long): SongsResult {
        if (playlistId == -1L) return loadFolderSongs()
        val songs = mutableListOf<Song>()
        var missingCount = 0
        val membersUri = MediaStore.Audio.Playlists.Members.getContentUri("external", playlistId)
        val memberProjection = arrayOf(
            MediaStore.Audio.Playlists.Members.AUDIO_ID,
            MediaStore.Audio.Playlists.Members.PLAY_ORDER
        )
        try {
            contentResolver.query(membersUri, memberProjection, null, null, MediaStore.Audio.Playlists.Members.PLAY_ORDER + " ASC")?.use { members ->
                val audioIdIndex = members.getColumnIndexOrThrow(MediaStore.Audio.Playlists.Members.AUDIO_ID)
                val orderIndex = members.getColumnIndexOrThrow(MediaStore.Audio.Playlists.Members.PLAY_ORDER)
                while (members.moveToNext()) {
                    querySong(members.getLong(audioIdIndex), members.getInt(orderIndex))?.let(songs::add)
                        ?: run { missingCount++ }
                }     
            }
        } catch (_: Exception) {
            return SongsResult(emptyList(), 0, true)
        }
        return SongsResult(songs, missingCount)
    }
    private fun loadFolderSongs(): SongsResult {
        val songs = mutableListOf<Song>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION
        )
        try {
            contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Audio.Media.DATA} LIKE ?",
                arrayOf("%/SnapTube Audio/%"),
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    songs += Song(
                        c.getLong(0),
                        songs.size + 1,
                        c.getString(1).orEmpty(),
                        c.getString(2).orEmpty(),
                        c.getString(3).orEmpty(),
                        c.getString(4).orEmpty(),
                        c.getLong(5)
                    )
                }
            }
        } catch (_: Exception) {
            return SongsResult(emptyList(), 0, true)
        }
        return SongsResult(songs, 0)
    }
    private fun querySong(audioId: Long, playOrder: Int): Song? {
        val projection = arrayOf(
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION
        )
        return contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            "${MediaStore.Audio.Media._ID} = ?",
            arrayOf(audioId.toString()),
            null
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            Song(
                audioId,
                playOrder,
                cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)),
                cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)),
                cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)),
                cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)).orEmpty(),
                cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION))
            )
        }
    }

    private fun beginExport(asJson: Boolean) {
        val playlist = selectedPlaylist ?: return
        pendingExportJson = asJson
        val extension = if (asJson) "json" else "txt"
        exportLauncher.launch("${safeFileName(playlist.name)}.$extension")
    }

    private fun writeExport(uri: Uri) {
        val playlist = selectedPlaylist ?: return
        val content = if (pendingExportJson) toJson(playlist) else toText(playlist)
        runCatching {
            contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
        }.onSuccess {
            Toast.makeText(this, "Export terminé", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(this, "Impossible d’exporter la playlist", Toast.LENGTH_LONG).show()
        }
    }

    private fun toText(playlist: Playlist): String = buildString {
        selectedSongs.forEachIndexed { index, song ->
            append(index + 1).append(". ").append(song.title).append(" - ").append(song.artist)
            appendLine()
        }
    }

    private fun toJson(playlist: Playlist): String {
        val songs = JSONArray()
        selectedSongs.forEach { song ->
            songs.put(JSONObject().apply {
                put("title", song.title)
                put("artist", song.artist)
                put("album", song.album)
                put("filename", song.fileName)
            })
        }
        return JSONObject().apply {
            put("playlist", playlist.name)
            put("count", selectedSongs.size)
            put("songs", songs)
        }.toString(2)
    }

    private fun copyTitles() {
        val titles = selectedSongs.joinToString("\n") { it.title }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.titles_clip_label), titles))
        Toast.makeText(this, R.string.titles_copied, Toast.LENGTH_SHORT).show()
    }

    private fun safeFileName(name: String): String = name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "playlist" }

    private inner class SongAdapter(private val songs: List<Song>) : BaseAdapter() {
        override fun getCount() = songs.size
        override fun getItem(position: Int) = songs[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(parent.context).inflate(R.layout.item_song, parent, false)
            val song = songs[position]
            view.findViewById<TextView>(R.id.songTitle).text = song.title
            view.findViewById<TextView>(R.id.songDetails).text = listOf(
                song.artist,
                song.album,
                formatDuration(song.durationMs),
                song.fileName
            )
                .filter { it.isNotBlank() && it != "<unknown>" }
                .joinToString(" • ")
            return view
        }
    }

    private fun formatDuration(durationMs: Long): String {
        val totalSeconds = durationMs / 1000
        return String.format(Locale.getDefault(), "%d:%02d", totalSeconds / 60, totalSeconds % 60)
    }
}
