package mx.musicoffline.app

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

const val AGENTE = "MusicOffline/1.0 (Android)"

/** Catálogo de Internet Archive: solo audios publicados con licencia Creative Commons o dominio público. */
object Archive {
    private const val LIBRE = "mediatype:audio AND licenseurl:*creativecommons* AND NOT collection:(librivoxaudio OR podcasts OR audio_bookspoetry OR radioprograms)"

    /** Busca por título, artista o álbum. Va entregando la lista completa conforme llegan resultados. */
    fun search(text: String): Flow<List<Song>> {
        val words = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() && it !in listOf("and", "or", "not") }.take(8)
        if (words.isEmpty()) return channelFlow { send(emptyList()) }
        val q = words.joinToString(" AND ")
        return tracks("(title:($q) OR creator:($q)) AND creator:[* TO *] AND $LIBRE", "downloads desc", 16, 1, 6)
    }

    fun genre(subject: String, page: Int): Flow<List<Song>> =
        tracks("collection:netlabels AND subject:($subject) AND $LIBRE", "downloads desc", 10, page, 2)

    fun recommended(page: Int): Flow<List<Song>> =
        tracks("collection:netlabels AND $LIBRE", "downloads desc", 12, page, 2)

    private fun tracks(q: String, sort: String, rows: Int, page: Int, perItem: Int): Flow<List<Song>> = channelFlow {
        val url = Uri.parse("https://archive.org/advancedsearch.php").buildUpon()
            .appendQueryParameter("q", q)
            .appendQueryParameter("fl[]", "identifier")
            .appendQueryParameter("rows", "$rows")
            .appendQueryParameter("page", "$page")
            .appendQueryParameter("output", "json")
            .apply { if (sort.isNotEmpty()) appendQueryParameter("sort[]", sort) }
            .build().toString()
        val docs = JSONObject(getText(url)).getJSONObject("response").getJSONArray("docs")
        val slots = arrayOfNulls<List<Song>>(docs.length())
        val gate = Semaphore(4)
        val ready = Channel<Unit>(Channel.UNLIMITED)
        repeat(docs.length()) { i ->
            launch {
                gate.withPermit {
                    slots[i] = try {
                        item(docs.getJSONObject(i).getString("identifier"), perItem)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
                ready.send(Unit)
            }
        }
        repeat(docs.length()) {
            ready.receive()
            send(slots.filterNotNull().flatten())
        }
        if (docs.length() == 0) send(emptyList())
    }.flowOn(Dispatchers.IO)

    private fun item(id: String, max: Int): List<Song> {
        val root = JSONObject(getText("https://archive.org/metadata/" + Uri.encode(id)))
        val meta = root.optJSONObject("metadata") ?: return emptyList()
        val license = meta.text("licenseurl")
        if ("creativecommons.org" !in license) return emptyList()
        val album = meta.text("title").ifBlank { id }
        val artist = meta.text("creator").ifBlank { "Artista desconocido" }
        val files = root.optJSONArray("files") ?: return emptyList()
        val best = LinkedHashMap<String, JSONObject>()
        val titles = HashMap<String, JSONObject>()
        for (i in 0 until files.length()) {
            val f = files.getJSONObject(i)
            val name = f.optString("name")
            if (f.optString("source") == "original") titles[name] = f
            if (!name.endsWith(".mp3", true) || f.optString("private") == "true") continue
            val key = f.optString("original").ifBlank { name }
            val old = best[key]
            if (old == null || f.optString("format") == "VBR MP3") best[key] = f
        }
        return best.entries.sortedBy { it.key }.mapNotNull { (key, f) ->
            val name = f.getString("name")
            val from = titles[key] ?: f
            val ms = duration(f.optString("length").ifBlank { from.optString("length") })
            // Fuera efectos de sonido y grabaciones muy largas (mezclas, programas).
            if (ms != 0L && ms !in 45_000..1_200_000) return@mapNotNull null
            Song(
                id = "$id/$name",
                title = noNumber(from.text("title").ifBlank { f.text("title") }).ifBlank { clean(name) },
                artist = from.text("artist").ifBlank { from.text("creator") }.ifBlank { artist },
                album = album,
                cover = "https://archive.org/services/img/" + Uri.encode(id),
                url = "https://archive.org/download/" + Uri.encode(id) + "/" + Uri.encode(name, "/"),
                durationMs = ms,
                license = license,
            )
        }.take(max)
    }

    private fun noNumber(s: String) = s.replace(Regex("^\\d{1,2}\\s*[.\\-)]\\s*"), "")

    private fun clean(name: String) = name.substringAfterLast('/').substringBeforeLast('.')
        .replace('_', ' ').replace(Regex("^\\d{1,3}[\\s.\\-]+"), "").trim().ifBlank { name }

    internal fun duration(s: String): Long = when {
        s.isBlank() -> 0
        ':' in s -> s.split(':').fold(0L) { a, p -> a * 60 + (p.toDoubleOrNull()?.toLong() ?: 0) } * 1000
        else -> ((s.toDoubleOrNull() ?: 0.0) * 1000).toLong()
    }

    private fun JSONObject.text(key: String): String = when (val v = opt(key)) {
        null, JSONObject.NULL -> ""
        is JSONArray -> (0 until v.length()).joinToString(", ") { v.optString(it) }
        else -> v.toString()
    }.trim()

    private fun getText(url: String): String {
        val c = open(url)
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 25_000
        setRequestProperty("User-Agent", AGENTE)
    }

    fun licenseName(url: String): String {
        if ("publicdomain" in url || "/zero/" in url) return "Dominio público"
        val m = Regex("licenses/([a-z-]+)").find(url) ?: return "Licencia libre"
        return "CC " + m.groupValues[1].uppercase()
    }
}
