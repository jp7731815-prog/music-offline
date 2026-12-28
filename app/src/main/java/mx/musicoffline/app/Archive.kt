package mx.musicoffline.app

import android.net.Uri
import android.util.JsonReader
import android.util.JsonToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
        val gate = Semaphore(3)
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
                    } catch (_: OutOfMemoryError) {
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

    private class Archivo(val name: String, val original: String, val format: String, val length: String, val title: String, val artist: String)

    /** Lee la ficha por partes, sin cargarla completa, porque algunas pesan varios megas. */
    internal fun item(id: String, max: Int): List<Song> {
        val meta = HashMap<String, String>()
        val best = LinkedHashMap<String, Archivo>()
        val originals = HashMap<String, Archivo>()
        val c = open("https://archive.org/metadata/" + Uri.encode(id))
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            JsonReader(c.inputStream.bufferedReader()).use { r ->
                if (r.peek() != JsonToken.BEGIN_OBJECT) return emptyList()
                r.beginObject()
                while (r.hasNext()) when (r.nextName()) {
                    "metadata" -> meta.putAll(r.fields(setOf("title", "creator", "licenseurl")))
                    "files" -> {
                        r.beginArray()
                        while (r.hasNext()) {
                            val m = r.fields(setOf("name", "original", "format", "length", "title", "artist", "creator", "source", "private"))
                            val name = m["name"] ?: continue
                            if (best.size >= 60 || m["private"] == "true") continue
                            val f = Archivo(name, m["original"].orEmpty(), m["format"].orEmpty(), m["length"].orEmpty(), m["title"].orEmpty(), m["artist"].orEmpty().ifBlank { m["creator"].orEmpty() })
                            if (m["source"] == "original" && AUDIO.any { name.endsWith(it, true) } && originals.size < 300) originals[name] = f
                            if (!name.endsWith(".mp3", true)) continue
                            val key = f.original.ifBlank { name }
                            if (best[key] == null || f.format == "VBR MP3") best[key] = f
                        }
                        r.endArray()
                    }
                    else -> r.skipValue()
                }
                r.endObject()
            }
        } finally {
            c.disconnect()
        }
        val license = meta["licenseurl"].orEmpty()
        if ("creativecommons.org" !in license) return emptyList()
        val album = meta["title"].orEmpty().ifBlank { id }
        val artist = meta["creator"].orEmpty().ifBlank { "Artista desconocido" }
        return best.entries.sortedBy { it.key }.mapNotNull { (key, f) ->
            val from = originals[key] ?: f
            val ms = duration(f.length.ifBlank { from.length })
            // Fuera efectos de sonido y grabaciones muy largas (mezclas, programas).
            if (ms != 0L && ms !in 45_000..1_200_000) return@mapNotNull null
            Song(
                id = "$id/${f.name}",
                title = noNumber(from.title.ifBlank { f.title }).ifBlank { clean(f.name) },
                artist = from.artist.ifBlank { artist },
                album = album,
                cover = "https://archive.org/services/img/" + Uri.encode(id),
                url = "https://archive.org/download/" + Uri.encode(id) + "/" + Uri.encode(f.name, "/"),
                durationMs = ms,
                license = license,
            )
        }.take(max)
    }

    private val AUDIO = listOf(".mp3", ".wav", ".flac", ".ogg", ".aif", ".aiff", ".m4a")

    private fun JsonReader.fields(wanted: Set<String>): Map<String, String> {
        val out = HashMap<String, String>()
        beginObject()
        while (hasNext()) {
            val k = nextName()
            if (k in wanted) out[k] = text() else skipValue()
        }
        endObject()
        return out
    }

    private fun JsonReader.text(): String = when (peek()) {
        JsonToken.STRING, JsonToken.NUMBER -> nextString().trim()
        JsonToken.BOOLEAN -> nextBoolean().toString()
        JsonToken.BEGIN_ARRAY -> {
            val l = ArrayList<String>()
            beginArray(); while (hasNext()) l += text(); endArray()
            l.filter { it.isNotEmpty() }.joinToString(", ")
        }
        else -> { skipValue(); "" }
    }

    private fun noNumber(s: String) = s.replace(Regex("^\\d{1,2}\\s*[.\\-)]\\s*"), "")

    private fun clean(name: String) = name.substringAfterLast('/').substringBeforeLast('.')
        .replace('_', ' ').replace(Regex("^\\d{1,3}[\\s.\\-]+"), "").trim().ifBlank { name }

    internal fun duration(s: String): Long = when {
        s.isBlank() -> 0
        ':' in s -> s.split(':').fold(0L) { a, p -> a * 60 + (p.toDoubleOrNull()?.toLong() ?: 0) } * 1000
        else -> ((s.toDoubleOrNull() ?: 0.0) * 1000).toLong()
    }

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
