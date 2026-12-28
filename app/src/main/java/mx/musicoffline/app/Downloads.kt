package mx.musicoffline.app

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.work.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object Downloads {
    /** Avance de 0 a 1 por canción; -1 cuando el servidor no informa el tamaño. */
    val progress = MutableStateFlow<Map<String, Float>>(emptyMap())

    fun dir(c: Context) = File(c.filesDir, "musica").apply { mkdirs() }
    fun key(id: String) = MessageDigest.getInstance("SHA-1").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }

    suspend fun start(c: Context, s: Song) {
        val dao = Db.get(c).songs()
        dao.add(listOf(s))
        dao.queue(s.id, System.currentTimeMillis())
        val work = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf("id" to s.id))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(c).enqueueUniqueWork("bajar-" + key(s.id), ExistingWorkPolicy.REPLACE, work)
    }

    suspend fun remove(c: Context, s: Song) = withContext(Dispatchers.IO) {
        WorkManager.getInstance(c).cancelUniqueWork("bajar-" + key(s.id))
        val dao = Db.get(c).songs()
        if (s.local) { dao.removeEverywhere(s.id); dao.delete(s.id) } else dao.clear(s.id)
        dir(c).listFiles()?.filter { it.name.startsWith(key(s.id)) }?.forEach { it.delete() }
        progress.update { it - s.id }
    }

    /** Copia a la app un audio que ya está en el teléfono. */
    suspend fun import(c: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val name = c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Audio"
        val id = "local:" + key(uri.toString())
        val f = File(dir(c), key(id) + ".audio")
        (c.contentResolver.openInputStream(uri) ?: throw IOException("sin acceso")).use { i -> f.outputStream().use { i.copyTo(it) } }
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.path)
            val cover = r.embeddedPicture?.let { b -> File(dir(c), key(id) + ".jpg").apply { writeBytes(b) } }
            fun tag(k: Int) = r.extractMetadata(k)?.takeIf { it.isNotBlank() }
            Db.get(c).songs().put(
                Song(
                    id = id, title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: name.substringBeforeLast('.'),
                    artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: "En tu teléfono",
                    album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: "", cover = "", url = Uri.fromFile(f).toString(),
                    durationMs = tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0, license = "",
                    state = Estado.LISTA, file = f.path, coverFile = cover?.path, size = f.length(), addedAt = System.currentTimeMillis(),
                )
            )
        } catch (e: RuntimeException) {
            f.delete()
            throw IOException("formato no compatible", e)
        } finally {
            r.release()
        }
    }
}

class DownloadWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString("id") ?: return@withContext Result.failure()
        val dao = Db.get(applicationContext).songs()
        val song = dao.get(id) ?: return@withContext Result.failure()
        val dir = Downloads.dir(applicationContext)
        val part = File(dir, Downloads.key(id) + ".part")
        try {
            dao.setState(id, Estado.BAJANDO)
            fetch(song.url, part) { p -> Downloads.progress.update { it + (id to p) } }
            val cover = File(dir, Downloads.key(id) + ".jpg")
            val hasCover = try { fetch(song.cover, cover) {}; true } catch (_: IOException) { cover.delete(); false }
            val done = File(dir, Downloads.key(id) + ".mp3")
            if (!part.renameTo(done)) throw IOException("no se pudo guardar")
            dao.done(id, done.path, if (hasCover) cover.path else null, done.length())
            Result.success()
        } catch (e: CancellationException) {
            part.delete()
            throw e
        } catch (e: Exception) {
            part.delete()
            if (runAttemptCount < 2 && e !is SinEspacio) { dao.setState(id, Estado.EN_COLA); Result.retry() }
            else { dao.setState(id, Estado.ERROR); Result.failure() }
        } finally {
            Downloads.progress.update { it - id }
        }
    }

    private class SinEspacio : IOException()

    private fun fetch(url: String, to: File, onProgress: (Float) -> Unit) {
        val c = Archive.open(url)
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val total = c.contentLengthLong
            if (total > 0 && to.parentFile!!.usableSpace < total + 20_000_000) throw SinEspacio()
            var n = 0L
            var last = 0L
            c.inputStream.use { input ->
                to.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (isStopped) throw CancellationException()
                        val k = input.read(buf)
                        if (k < 0) break
                        out.write(buf, 0, k)
                        n += k
                        val now = System.currentTimeMillis()
                        if (now - last > 250) { last = now; onProgress(if (total > 0) n.toFloat() / total else -1f) }
                    }
                }
            }
            if (n == 0L || (total > 0 && n != total)) throw IOException("descarga incompleta")
        } finally {
            c.disconnect()
        }
    }
}
