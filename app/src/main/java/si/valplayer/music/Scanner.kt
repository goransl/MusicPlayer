package si.valplayer.music

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever as Meta
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract as Docs
import android.provider.DocumentsContract.Document as Doc
import android.provider.MediaStore
import java.io.ByteArrayOutputStream

val audioPermission get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE
fun Context.allowed() = checkSelfPermission(audioPermission) == PackageManager.PERMISSION_GRANTED

fun Context.readLocal(uri: String): String {
    val stream = contentResolver.openInputStream(Uri.parse(uri)) ?: error("Datoteka ni dosegljiva.")
    return stream.use {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = it.read(buffer)
            if (n <= 0) break
            require(out.size() + n <= 2_097_152) { "Besedilo presega 2 MB." }
            out.write(buffer, 0, n)
        }
        decodeText(out.toByteArray())
    }
}

data class Library(val songs: List<Song> = emptyList(), val warnings: List<String> = emptyList())

private val formats = setOf("mp3","flac","m4a","aac","wav","ogg","opus","oga","mp4","amr","mka","webm")
private val imageTypes = setOf("jpg","jpeg","png","webp")

private fun pathKey(path: String): String {
    val full = canonical(path)
    return when {
        full.startsWith("storage/emulated/0/") -> "primary/" + full.removePrefix("storage/emulated/0/")
        full.startsWith("sdcard/") -> "primary/" + full.removePrefix("sdcard/")
        else -> full.removePrefix("storage/")
    }
}

class Scanner(private val ctx: Context) {
    private val resolver = ctx.contentResolver
    private val audio = linkedMapOf<String, Song>()
    private val companions = linkedMapOf<String, String>()
    private val warnings = mutableListOf<String>()

    fun scan(roots: Set<String>): Library {
        if (ctx.allowed()) {
            runCatching { mediaStore() }.onFailure { warnings.add("Sistemske knjižnice ni mogoče prebrati. Preveri dovoljenje za glasbo.") }
            runCatching { sidecars() }.onFailure { warnings.add("Za spremljevalne datoteke izberi mapo.") }
        }
        roots.forEach { tree ->
            runCatching { walk(Uri.parse(tree)) }.onFailure {
                warnings.add("Mapa ni dostopna. Preveri kartico ali znova izberi mapo "+Uri.parse(tree).lastPathSegment)
            }
        }
        val byName = audio.values.groupBy { canonical(it.file) }
        val replacements = mutableMapOf<String, List<Song>>()
        for ((key, uri) in companions.filterKeys { it.endsWith(".cue") }.toSortedMap()) {
            runCatching {
                val dir = key.substringBeforeLast('/')
                val tracks = Cue.split(ctx.readLocal(uri)) { name ->
                    val base = canonical(name).substringAfterLast('/')
                    audio[canonical("$dir/$name")] ?: audio[pathKey(name)] ?: audio["$dir/$base"]
                        ?: byName[base]?.singleOrNull()
                }
                val groups = tracks.groupBy { it.key.substringBeforeLast("#cue=") }
                require(groups.keys.none { it in replacements }) { "Drugi CUE že opisuje isti posnetek." }
                replacements.putAll(groups)
            }.onFailure { warnings.add("$key · "+(it.message ?: "CUE ni berljiv.")) }
        }
        val images = companions.keys.filter { it.substringAfterLast('.') in imageTypes }
            .groupBy { it.substringBeforeLast('/') }
        val artwork = mutableMapOf<Pair<String,String>,String>()
        val songs = audio.values.flatMap { replacements[it.key] ?: listOf(it) }.map { song ->
            val dir = song.key.substringBeforeLast('/')
            val cover = artwork.getOrPut(dir to song.album) {
                coverPath(dir, song.album, images)?.let { companions[it] }.orEmpty()
            }
            fun lyric(base: String) = listOf("lrc","txt").firstNotNullOfOrNull { companions[canonical("$dir/$base.$it")] }
            val local = if (song.cue) lyric(song.number.toString().padStart(2,'0')+" - "+song.title) ?: lyric(song.title) else null
            song.copy(art = cover, lyrics = local ?: lyric(song.file.substringBeforeLast('.')).orEmpty(),
                albumLyrics = song.cue && local == null)
        }.sortedBy { it.title.lowercase() }
        return Library(songs, warnings.distinct())
    }

    @Suppress("DEPRECATION")
    private fun mediaStore() {
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = mutableListOf("_id","_data","_display_name","title","artist","album","duration","track")
        if (Build.VERSION.SDK_INT >= 30) projection.addAll(listOf("album_artist","disc_number","cd_track_number"))
        resolver.query(uri, projection.toTypedArray(), null, null, null)?.use { c ->
            while (c.moveToNext()) {
                fun field(i: Int) = if (i >= c.columnCount) "" else c.getString(i).orEmpty().trim().takeUnless { it == "<unknown>" }.orEmpty()
                val address = ContentUris.withAppendedId(uri,c.getLong(0)).toString()
                val key = pathKey(field(1).ifBlank { address })
                val file = field(2).ifBlank { key.substringAfterLast('/') }
                val folder = field(1).substringBeforeLast('/', "Glasba")
                val track = c.getInt(7)
                val artist = field(4).ifBlank { "Neznan izvajalec" }
                audio[key] = Song(key,address,file,folder,field(3).ifBlank { file.substringBeforeLast('.') },
                    artist,field(5).ifBlank { folder.substringAfterLast('/').ifBlank { "Neznan album" } },
                    field(8).ifBlank { artist },field(9).number() ?: track/1000,
                    field(10).number() ?: track%1000,c.getLong(6).coerceAtLeast(0))
            }
        } ?: error("MediaStore")
    }

    private fun sidecars() {
        val uri = MediaStore.Files.getContentUri("external")
        val endings = listOf("cue","lrc","txt") + imageTypes
        val where = endings.joinToString(" OR ") { "_display_name LIKE ?" }
        val args = endings.map { "%.$it" }.toTypedArray()
        resolver.query(uri, arrayOf("_id","_data"),where,args,null)?.use { c ->
            while (c.moveToNext()) {
                val path = c.getString(1) ?: continue
                companions[pathKey(path)] = ContentUris.withAppendedId(uri,c.getLong(0)).toString()
            }
        }
    }

    private fun walk(tree: Uri) {
        val root = Docs.getTreeDocumentId(tree)
        val external = tree.authority == "com.android.externalstorage.documents"
        val prefix = if (external) root.replaceFirst(':','/') else tree.authority + "/" + root
        val pending = ArrayDeque<Pair<String,String>>()
        val seen = hashSetOf<String>()
        pending.add(root to prefix.trimEnd('/'))
        while (pending.isNotEmpty()) {
            val (id, folder) = pending.removeFirst()
            if (!seen.add(id)) continue
            val children = Docs.buildChildDocumentsUriUsingTree(tree,id)
            val columns = arrayOf(Doc.COLUMN_DOCUMENT_ID,Doc.COLUMN_DISPLAY_NAME,Doc.COLUMN_MIME_TYPE)
            try {
                resolver.query(children,columns,null,null,null)?.use { c ->
                    while(c.moveToNext()) {
                        val child = c.getString(0) ?: continue
                        val file = c.getString(1) ?: continue
                        val mime = c.getString(2).orEmpty()
                        val path = "$folder/$file"
                        if (mime == Doc.MIME_TYPE_DIR) {
                            pending.add(child to path)
                            continue
                        }
                        val key = canonical(path)
                        val uri = Docs.buildDocumentUriUsingTree(tree,child)
                        val ext = file.substringAfterLast('.').lowercase()
                        when {
                            ext in listOf("cue","lrc","txt") || ext in imageTypes -> companions[key] = uri.toString()
                            mime.startsWith("audio/") || (ext in formats && !mime.startsWith("video/")) -> {
                                val prior = audio[key]
                                val song = runCatching { metadata(uri, key, file, folder, prior) }.getOrElse {
                                    warnings.add("Ne morem prebrati oznak za $path.")
                                    prior ?: Song(key,uri.toString(),file,folder,file.substringBeforeLast('.'),
                                        "Neznan izvajalec",folder.substringAfterLast('/'),"Neznan izvajalec",0,0,0)
                                }
                                audio[key] = song
                            }
                        }
                    }
                } ?: error("Mapa ni dosegljiva")
            } catch (_: Exception) {
                warnings.add("Mapa $folder ni dostopna. Preveri dovoljenja in kartico.")
            }
        }
    }

    private fun String.number() = substringBefore('/').trim().toIntOrNull()

    private fun metadata(uri: Uri, key: String, file: String, folder: String, prior: Song?): Song {
        val meta = Meta()
        try {
            meta.setDataSource(ctx,uri)
            fun tag(id: Int) = meta.extractMetadata(id)?.trim()?.takeUnless { it.isBlank() || it == "<unknown>" }
            val artist = tag(Meta.METADATA_KEY_ARTIST) ?: prior?.artist ?: "Neznan izvajalec"
            return Song(key,uri.toString(),file,folder,tag(Meta.METADATA_KEY_TITLE) ?: prior?.title ?: file.substringBeforeLast('.'),
                artist,tag(Meta.METADATA_KEY_ALBUM) ?: prior?.album ?: folder.substringAfterLast('/'),
                tag(Meta.METADATA_KEY_ALBUMARTIST) ?: prior?.albumArtist ?: artist,
                tag(Meta.METADATA_KEY_DISC_NUMBER)?.number() ?: prior?.disc ?: 0,
                tag(Meta.METADATA_KEY_CD_TRACK_NUMBER)?.number() ?: prior?.number ?: 0,
                tag(Meta.METADATA_KEY_DURATION)?.toLongOrNull() ?: prior?.duration ?: 0)
        } finally { meta.release() }
    }
}
