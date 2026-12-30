package si.valplayer.music

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.AtomicFile
import android.widget.Toast
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Mix(val name: String, val songs: List<Song>)
data class Resume(val queue: List<Song> = emptyList(), val index: Int = 0, val position: Long = 0,
    val repeat: Int = 0, val shuffle: Boolean = false)

private fun List<Song>.encode() = JSONArray().also { a ->
    for (s in this) a.put(JSONArray(listOf(s.key,s.uri,s.file,s.folder,s.title,s.artist,s.album,
        s.albumArtist,s.disc,s.number,s.duration,s.art,s.lyrics,s.start,s.end ?: -1L,s.cue,s.albumLyrics)))
}
private fun JSONArray.songs() = List(length()) { i ->
    with(getJSONArray(i)) {
        Song(getString(0),getString(1),getString(2),getString(3),getString(4),getString(5),
            getString(6),getString(7),getInt(8),getInt(9),getLong(10),getString(11),getString(12),
            getLong(13),getLong(14).takeIf { it >= 0 },getBoolean(15),getBoolean(16))
    }
}

class ValApp : Application() {
    internal val lyricStore by lazy { LyricStore(filesDir) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val disk = Dispatchers.IO.limitedParallelism(1)
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    var ready by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var library by mutableStateOf(Library())
    var mixes by mutableStateOf<List<Mix>>(emptyList())
    var roots by mutableStateOf<Set<String>>(emptySet())
    var appearance by mutableIntStateOf(0)
    var backdrop by mutableIntStateOf(0)
        private set
    fun backgroundStyle(style: Int) {
        backdrop = style
        prefs.edit().putInt("backdrop",style).apply()
    }

    val favorites get() = mixes.firstOrNull { it.name.equals("Priljubljene",true) }

    fun toggleFavorite(song: Song) {
        val list = favorites
        if (list == null) {
            editLists(mixes + Mix("Priljubljene",listOf(song)))
            return
        }
        val songs = if (list.songs.any { it.key == song.key }) list.songs.filterNot { it.key == song.key }
            else list.songs + song
        editLists(mixes.map { if (it === list) it.copy(songs=songs) else it })
    }
    var minimum by mutableIntStateOf(0)
    var engine by mutableStateOf<MusicService?>(null)
    var resume = Resume()
    private var again = false
    private var permission = false

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            withContext(disk) {
                appearance = prefs.getInt("appearance",0)
                backdrop = prefs.getInt("backdrop",0)
                minimum = prefs.getInt("seconds",0)
                roots = prefs.getStringSet("trees",emptySet()).orEmpty().toSet()
                read("lists") { data ->
                    val all = JSONArray(data)
                    mixes = List(all.length()) { i ->
                        val item = all.getJSONArray(i)
                        Mix(item.getString(0),item.getJSONArray(1).songs())
                    }
                }
                read("resume") {
                    val obj = JSONObject(it)
                    queueVersion = obj.optString("version")
                    resume = Resume(obj.getJSONArray("q").songs(),obj.getInt("index"),obj.getLong("ms"),
                        obj.getInt("mode"),obj.getBoolean("random"))
                }
                read("position") {
                    val obj = JSONObject(it)
                    if (queueVersion.isNotEmpty() && obj.getString("version") == queueVersion) {
                        resume = resume.copy(index=obj.getInt("index"),position=obj.getLong("ms"),
                            repeat=obj.getInt("mode"),shuffle=obj.getBoolean("random"))
                    }
                }
                read("songs") { library = Library(JSONArray(it).songs()) }
            }
            ready = true
            refresh()
        }
    }

    private fun file(name: String) = AtomicFile(File(filesDir,"$name.json"))
    private fun read(name: String, parse: (String) -> Unit) {
        try {
            parse(file(name).readFully().toString(Charsets.UTF_8))
        } catch (_: java.io.FileNotFoundException) {
            // First launch.
        } catch (_: Exception) {
            scope.launch { message("Shranjeni podatki ($name) niso berljivi.") }
        }
    }

    private fun write(name: String, data: () -> JSONArray) = save(name) { data().toString() }

    private fun save(name: String, data: () -> String) {
        scope.launch(disk) {
            val f = file(name)
            runCatching {
                val bytes = data().toByteArray()
                val stream = f.startWrite()
                try {
                    stream.write(bytes)
                    f.finishWrite(stream)
                } catch (e: Exception) {
                    f.failWrite(stream)
                    throw e
                }
            }.onFailure { withContext(Dispatchers.Main) { message("Shranjevanje ni uspelo. Preveri prosti prostor.") } }
        }
    }

    private var queueVersion = ""
    fun rememberPlayback(state: Resume) {
        if (state == resume) return
        val changed = queueVersion.isEmpty() || state.queue != resume.queue
        if (changed) queueVersion = UUID.randomUUID().toString()
        val version = queueVersion
        resume = state
        // A checkpoint for the previous queue must never move a newly saved queue.
        save(if (changed) "resume" else "position") {
            val obj = JSONObject().put("version",version).put("index",state.index)
                .put("ms",state.position).put("mode",state.repeat).put("random",state.shuffle)
            if (changed) obj.put("q",state.queue.encode())
            obj.toString()
        }
    }

    fun editLists(next: List<Mix>) {
        mixes = next
        write("lists") { JSONArray().also { a ->
            next.forEach { a.put(JSONArray().put(it.name).put(it.songs.encode())) }
        } }
    }

    fun settings(mode: Int = appearance, seconds: Int = minimum) {
        appearance = mode
        minimum = seconds
        prefs.edit().putInt("appearance",mode).putInt("seconds",seconds).apply()
    }

    fun tree(uri: Uri, add: Boolean) {
        if (!ready) {
            scope.launch {
                snapshotFlow { ready }.first { it }
                tree(uri,add)
            }
            return
        }
        try {
            if (add) contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            else runCatching { contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            roots = if (add) roots + uri.toString() else roots - uri.toString()
            prefs.edit().putStringSet("trees",roots).apply()
            refresh()
        } catch (_: SecurityException) { message("Dostopa do mape ni bilo mogoče shraniti.") }
    }

    fun checkAccess() {
        if (ready && allowed() != permission) refresh()
    }

    fun refresh() {
        if (!ready) return
        if (busy) { again = true; return }
        busy = true
        permission = allowed()
        val folders = roots
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { Scanner(this@ValApp).scan(folders) }
                if (!again) {
                    library = result
                    write("songs") { result.songs.encode() }
                    val current = withContext(Dispatchers.Default) { result.songs.associateBy { it.key } }
                    val updated = mixes.map { mix -> Mix(mix.name,mix.songs.map { current[it.key] ?: it }) }
                    if (updated != mixes) editLists(updated)
                    if (result.warnings.isNotEmpty()) message("Pregled je končan z opozorili. Glej nastavitve.")
                }
            } catch (_: Exception) { message("Pregled ni uspel. Preveri dostop do datotek.") }
            finally {
                busy = false
                if (again) { again = false; refresh() }
            }
        }
    }

    fun message(text: String) = Toast.makeText(this,text,Toast.LENGTH_LONG).show()
}
