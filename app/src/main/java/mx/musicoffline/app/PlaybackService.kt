package mx.musicoffline.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.content.edit
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.io.File

fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(url)
    .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(url)).build())
    .setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album)
            .setArtworkUri(coverFile?.let { Uri.fromFile(File(it)) } ?: cover.takeIf { it.isNotEmpty() }?.let(Uri::parse))
            .build()
    )
    .build()

/** Última cola reproducida, para retomarla al abrir la app. */
object LastQueue {
    private fun prefs(c: Context) = c.getSharedPreferences("cola", Context.MODE_PRIVATE)
    data class Saved(val ids: List<String>, val index: Int, val position: Long, val shuffle: Boolean, val repeat: Int)

    fun save(c: Context, p: Player) {
        if (p.mediaItemCount == 0) return
        val ids = (0 until p.mediaItemCount).joinToString("\n") { p.getMediaItemAt(it).mediaId }
        prefs(c).edit {
            putString("ids", ids); putInt("i", p.currentMediaItemIndex); putLong("pos", p.currentPosition)
            putBoolean("azar", p.shuffleModeEnabled); putInt("repetir", p.repeatMode)
        }
    }

    fun load(c: Context): Saved? = prefs(c).run {
        val ids = getString("ids", null)?.split("\n")?.filter { it.isNotEmpty() } ?: return null
        Saved(ids, getInt("i", 0), getLong("pos", 0), getBoolean("azar", false), getInt("repetir", 0))
    }
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())
    private val saver = object : Runnable {
        override fun run() {
            session?.player?.let { if (it.isPlaying) LastQueue.save(this@PlaybackService, it) }
            handler.postDelayed(this, 5_000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val dao = Db.get(this).songs()
        val http = DefaultHttpDataSource.Factory().setUserAgent(AGENTE)
        // Si la canción está descargada se lee del teléfono; si no, se escucha en línea.
        val source = ResolvingDataSource.Factory(DefaultDataSource.Factory(this, http)) { spec ->
            val file = if (spec.uri.scheme == "https") dao.fileFor(spec.uri.toString())?.let(::File)?.takeIf { it.exists() } else null
            if (file != null) spec.withUri(Uri.fromFile(file)) else spec
        }
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(source))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(object : Player.Listener {
            override fun onEvents(p: Player, e: Player.Events) {
                if (e.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED))
                    LastQueue.save(this@PlaybackService, p)
            }
        })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this, player).setSessionActivity(open).setCallback(object : MediaSession.Callback {
            override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, items: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
                Futures.immediateFuture(items.map { it.buildUpon().setUri(it.requestMetadata.mediaUri).build() }.toMutableList())
        }).build()
        handler.postDelayed(saver, 5_000)
    }

    override fun onGetSession(info: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(saver)
        session?.run { LastQueue.save(this@PlaybackService, player); player.release(); release() }
        session = null
        super.onDestroy()
    }
}
