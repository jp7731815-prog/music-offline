package mx.musicoffline.app

import android.app.Application
import android.content.ComponentName
import android.media.AudioManager
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class Now(
    val song: Song? = null, val playing: Boolean = false, val loading: Boolean = false,
    val position: Long = 0, val duration: Long = 0, val shuffle: Boolean = false, val repeat: Int = Player.REPEAT_MODE_OFF,
)

data class Results(val songs: List<Song> = emptyList(), val loading: Boolean = false, val error: Boolean = false, val asked: Boolean = false)

class Vm(app: Application) : AndroidViewModel(app) {
    private val dao = Db.get(app).songs()
    private val audio = app.getSystemService<AudioManager>()!!
    private var player: MediaController? = null
    private val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()

    var now by mutableStateOf(Now()); private set
    var home by mutableStateOf(Results()); private set
    var found by mutableStateOf(Results()); private set
    var genre by mutableStateOf<String?>(null); private set
    var query by mutableStateOf("")
    var message by mutableStateOf<String?>(null)
    var volume by mutableStateOf(readVolume()); private set

    val downloads = dao.downloads().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val states = dao.downloads().map { l -> l.associateBy { it.id } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    val playlists = dao.playlists().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun songsOf(id: Long): Flow<List<Song>> = dao.songsOf(id)

    private var homeJob: Job? = null
    private var searchJob: Job? = null

    init {
        future.addListener({
            val p = try { future.get() } catch (_: Exception) { return@addListener }
            player = p
            p.addListener(object : Player.Listener {
                override fun onEvents(pl: Player, e: Player.Events) = refresh()
                override fun onPlayerError(e: PlaybackException) { message = "No se pudo reproducir. Revisa tu conexión." }
            })
            viewModelScope.launch { if (p.mediaItemCount == 0) restore(p); refresh() }
        }, ContextCompat.getMainExecutor(app))
        viewModelScope.launch {
            while (true) {
                delay(500)
                val p = player ?: continue
                if (p.isPlaying) now = now.copy(position = p.currentPosition, duration = p.duration.coerceAtLeast(0))
                val v = readVolume()
                if (v != volume) volume = v
            }
        }
        loadHome(null)
    }

    private suspend fun restore(p: Player) {
        val q = LastQueue.load(getApplication()) ?: return
        val songs = dao.byIds(q.ids).associateBy { it.id }
        val list = q.ids.mapNotNull { songs[it] }
        if (list.isEmpty()) return
        val current = q.ids.getOrNull(q.index)
        val i = list.indexOfFirst { it.id == current }
        p.setMediaItems(list.map { it.toMediaItem() }, i.coerceAtLeast(0), if (i < 0) 0 else q.position)
        p.shuffleModeEnabled = q.shuffle
        p.repeatMode = q.repeat
    }

    private fun refresh() {
        val p = player ?: return
        val id = p.currentMediaItem?.mediaId
        now = now.copy(
            song = now.song?.takeIf { it.id == id }, playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playbackState != Player.STATE_IDLE,
            loading = p.playbackState == Player.STATE_BUFFERING, position = p.currentPosition,
            duration = p.duration.coerceAtLeast(0), shuffle = p.shuffleModeEnabled, repeat = p.repeatMode,
        )
        if (id != null && now.song == null) viewModelScope.launch {
            val s = dao.get(id)
            if (player?.currentMediaItem?.mediaId == id) now = now.copy(song = s)
        }
    }

    fun loadHome(g: String?) {
        genre = g
        homeJob?.cancel()
        home = Results(loading = true, asked = true)
        homeJob = viewModelScope.launch {
            collect(if (g == null) Archive.recommended((1..8).random()) else Archive.genre(g, 1)) { home = it }
        }
    }

    fun search() {
        if (query.isBlank()) return
        searchJob?.cancel()
        found = Results(loading = true, asked = true)
        searchJob = viewModelScope.launch { collect(Archive.search(query)) { found = it } }
    }

    private suspend fun collect(f: Flow<List<Song>>, set: (Results) -> Unit) {
        var last = emptyList<Song>()
        try {
            f.collect { l -> last = l.distinctBy { it.id }; set(Results(last, loading = true, asked = true)) }
            set(Results(last, asked = true))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            set(Results(last, error = last.isEmpty(), asked = true))
        }
    }

    fun play(list: List<Song>, song: Song) {
        val p = player ?: return
        viewModelScope.launch {
            val at = list.indexOf(song).coerceAtLeast(0)
            val from = (at - 50).coerceAtLeast(0)
            val part = list.drop(from).take(150)
            dao.add(part)
            p.setMediaItems(part.map { it.toMediaItem() }, at - from, 0)
            p.prepare()
            p.play()
        }
    }

    fun shuffleAll(list: List<Song>) {
        if (list.isEmpty()) return
        player?.shuffleModeEnabled = true
        play(list, list.random())
    }

    fun toggle() {
        val p = player ?: return
        if (now.playing) p.pause() else {
            if (p.playbackState == Player.STATE_IDLE) p.prepare()
            if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition()
            p.play()
        }
    }

    fun next() { player?.seekToNext() }
    fun previous() { player?.seekToPrevious() }
    fun seek(ms: Long) { player?.seekTo(ms); now = now.copy(position = ms) }
    fun toggleShuffle() { player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        player?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    private fun readVolume() = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    fun changeVolume(v: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(v * max), 0) } catch (_: SecurityException) { }
        volume = readVolume()
    }

    fun download(s: Song) = viewModelScope.launch { Downloads.start(getApplication(), s) }
    fun remove(s: Song) = viewModelScope.launch { Downloads.remove(getApplication(), s) }
    fun import(uris: List<Uri>) = viewModelScope.launch {
        var bad = 0
        uris.forEach { try { Downloads.import(getApplication(), it) } catch (e: CancellationException) { throw e } catch (_: Exception) { bad++ } }
        if (uris.isNotEmpty()) message = if (bad == 0) "Audios agregados" else "$bad archivos no se pudieron agregar"
    }

    fun createPlaylist(name: String, first: Song?) = viewModelScope.launch {
        val id = dao.addPlaylist(Playlist(name = name.trim()))
        if (first != null) addTo(id, first)
    }
    fun addTo(playlist: Long, s: Song) = viewModelScope.launch {
        dao.add(listOf(s))
        dao.addToPlaylist(PlaylistSong(playlist, s.id, System.currentTimeMillis()))
        message = "Agregada a la lista"
    }
    fun removeFrom(playlist: Long, s: Song) = viewModelScope.launch { dao.removeFromPlaylist(playlist, s.id) }
    fun deletePlaylist(id: Long) = viewModelScope.launch { dao.emptyPlaylist(id); dao.deletePlaylistRow(id) }

    override fun onCleared() { MediaController.releaseFuture(future) }
}
