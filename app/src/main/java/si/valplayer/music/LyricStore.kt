package si.valplayer.music

import android.net.Uri
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.math.abs
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class Version(val source: String, val title: String, val artist: String,
    val album: String, val duration: Long, val text: String, val albumTime: Boolean = false) {
    val lines = parseLyrics(text)
    val synced get() = lines.firstOrNull()?.ms != null
}

internal class LyricStore(private val root: File) {
    private val lock = Mutex()

    // Song.key includes the start position of each CUE track.
    private fun file(song: Song): AtomicFile {
        val digest = MessageDigest.getInstance("SHA-256").digest(song.key.toByteArray())
        val name = digest.joinToString("") { "%02x".format(it) }
        return AtomicFile(File(root,"lyrics/$name.json"))
    }

    suspend fun read(song: Song): Version? = lock.withLock {
        val target = file(song)
        if (!target.baseFile.exists()) return@withLock null
        val data = JSONObject(target.readFully().toString(Charsets.UTF_8))
        Version(data.getString("source"),data.getString("title"),data.getString("artist"),
            data.getString("album"),data.getLong("duration"),data.getString("text"),data.getBoolean("albumTime"))
    }

    suspend fun save(song: Song, version: Version) = lock.withLock {
        val target = file(song)
        val data = with(version) {
            JSONObject().put("source",source).put("title",title).put("artist",artist)
                .put("album",album).put("duration",duration).put("text",text).put("albumTime",albumTime)
        }
        val stream = target.startWrite()
        try {
            stream.write(data.toString().toByteArray())
            target.finishWrite(stream)
        } catch (e: Exception) {
            target.failWrite(stream)
            throw e
        }
    }
}

internal fun searchVersions(query: String, duration: Long): List<Version> {
    val url = URL("https://lrclib.net/api/search?q="+Uri.encode(query))
    val request = url.openConnection() as HttpURLConnection
    try {
        request.connectTimeout = 7000
        request.readTimeout = 10000
        request.instanceFollowRedirects = false
        request.setRequestProperty("User-Agent","Val/1.0 (Android; si.valplayer.music)")
        check(request.responseCode == 200)
        val body = request.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            val buffer = CharArray(8192)
            buildString {
                while (true) {
                    val n = reader.read(buffer)
                    if (n < 0) break
                    require(length+n <= 4_194_304)
                    append(buffer,0,n)
                }
            }
        }
        return decodeVersions(body,duration)
    } finally { request.disconnect() }
}

internal fun decodeVersions(body: String, duration: Long): List<Version> {
    val results = JSONArray(body)
    return (0 until results.length()).mapNotNull { i ->
        val item = results.optJSONObject(i) ?: return@mapNotNull null
        fun field(name: String) = if (item.isNull(name)) "" else item.optString(name).trim()
        val words = field("syncedLyrics").ifBlank { field("plainLyrics") }
        if (words.isBlank() || words.length > 200_000) return@mapNotNull null
        Version("LRCLIB",field("trackName"),field("artistName"),field("albumName"),
            (item.optDouble("duration",0.0)*1000).toLong(),words)
    }.sortedWith(compareBy<Version> { duration>0 && abs(it.duration-duration)>3000 }
        .thenByDescending { it.synced }.thenBy { abs(it.duration-duration) })
        .distinctBy { it.text }
}
