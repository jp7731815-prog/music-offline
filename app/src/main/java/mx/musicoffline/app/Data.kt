package mx.musicoffline.app

import android.app.Application
import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

object Estado { const val NADA = 0; const val EN_COLA = 1; const val BAJANDO = 2; const val LISTA = 3; const val ERROR = 4 }

@Entity(indices = [Index("url")])
data class Song(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val cover: String,
    val url: String,
    val durationMs: Long,
    val license: String,
    val state: Int = Estado.NADA,
    val file: String? = null,
    val coverFile: String? = null,
    val size: Long = 0,
    val addedAt: Long = 0,
) {
    val art: String get() = coverFile ?: cover
    val local: Boolean get() = id.startsWith("local:")
}

@Entity
data class Playlist(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String)

@Entity(primaryKeys = ["playlistId", "songId"])
data class PlaylistSong(val playlistId: Long, val songId: String, val addedAt: Long)

data class PlaylistInfo(val id: Long, val name: String, val total: Int)

@Dao
interface SongDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(songs: List<Song>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(song: Song)
    @Query("SELECT * FROM Song WHERE id = :id") suspend fun get(id: String): Song?
    @Query("SELECT * FROM Song WHERE id IN (:ids)") suspend fun byIds(ids: List<String>): List<Song>
    @Query("SELECT * FROM Song WHERE state > 0 ORDER BY addedAt DESC, title") fun downloads(): Flow<List<Song>>
    @Query("SELECT file FROM Song WHERE url = :url AND state = 3 LIMIT 1") fun fileFor(url: String): String?
    @Query("UPDATE Song SET state = :state WHERE id = :id") suspend fun setState(id: String, state: Int)
    @Query("UPDATE Song SET state = 1, addedAt = :t WHERE id = :id AND state != 3") suspend fun queue(id: String, t: Long)
    @Query("UPDATE Song SET state = 3, file = :file, coverFile = :cover, size = :size WHERE id = :id")
    suspend fun done(id: String, file: String, cover: String?, size: Long)
    @Query("UPDATE Song SET state = 0, file = NULL, coverFile = NULL, size = 0 WHERE id = :id") suspend fun clear(id: String)
    @Query("DELETE FROM Song WHERE id = :id") suspend fun delete(id: String)

    @Insert suspend fun addPlaylist(p: Playlist): Long
    @Query("DELETE FROM Playlist WHERE id = :id") suspend fun deletePlaylistRow(id: Long)
    @Query("DELETE FROM PlaylistSong WHERE playlistId = :id") suspend fun emptyPlaylist(id: Long)
    @Query("DELETE FROM PlaylistSong WHERE songId = :id") suspend fun removeEverywhere(id: String)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun addToPlaylist(p: PlaylistSong)
    @Query("DELETE FROM PlaylistSong WHERE playlistId = :p AND songId = :s") suspend fun removeFromPlaylist(p: Long, s: String)
    @Query("SELECT p.id, p.name, COUNT(s.songId) AS total FROM Playlist p LEFT JOIN PlaylistSong s ON s.playlistId = p.id GROUP BY p.id ORDER BY p.name")
    fun playlists(): Flow<List<PlaylistInfo>>
    @Query("SELECT s.* FROM Song s JOIN PlaylistSong p ON p.songId = s.id WHERE p.playlistId = :id ORDER BY p.addedAt")
    fun songsOf(id: Long): Flow<List<Song>>
}

@Database(entities = [Song::class, Playlist::class, PlaylistSong::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun songs(): SongDao

    companion object {
        @Volatile private var db: Db? = null
        fun get(c: Context): Db = db ?: synchronized(this) {
            db ?: Room.databaseBuilder(c.applicationContext, Db::class.java, "musica.db").build().also { db = it }
        }
    }
}

class App : Application()
