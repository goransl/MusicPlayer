package si.valplayer.music

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.text.Normalizer

data class Song(
    val key: String, val uri: String, val file: String, val folder: String,
    val title: String, val artist: String, val album: String, val albumArtist: String,
    val disc: Int, val number: Int, val duration: Long,
    val art: String = "", val lyrics: String = "", val start: Long = 0,
    val end: Long? = null, val cue: Boolean = false, val albumLyrics: Boolean = false
) {
    val albumKey get() = album + "\u0000" + albumArtist
    fun position(ms: Long) = ms.coerceIn(0, if (duration > 0) duration - 1 else Long.MAX_VALUE)
}

val albumOrder = compareBy<Song>({ it.disc.coerceAtLeast(1) },
    { if (it.number > 0) it.number else Int.MAX_VALUE }, { it.file.lowercase() }, { it.start })

fun canonical(path: String): String {
    val parts = mutableListOf<String>()
    for (part in path.replace('\\', '/').split('/')) when (part) {
        "", "." -> Unit
        ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
        else -> parts.add(part)
    }
    return Normalizer.normalize(parts.joinToString("/"), Normalizer.Form.NFC).lowercase()
}

fun decodeText(bytes: ByteArray): String {
    if (bytes.size >= 2) {
        val a = bytes[0].toInt() and 255
        val b = bytes[1].toInt() and 255
        if ((a == 255 && b == 254) || (a == 254 && b == 255)) return String(bytes, Charsets.UTF_16)
        if (b == 0) return String(bytes, Charsets.UTF_16LE)
        if (a == 0) return String(bytes, Charsets.UTF_16BE)
    }
    return runCatching { Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF") }
        .getOrElse { String(bytes, Charset.forName("windows-1250")) }
}

object Cue {
    private data class Entry(val source: Song, val number: Int, var title: String = "",
        var artist: String = "", var start: Long? = null)

    private val fileLine = Regex("""(?i)^FILE\s+(?:"(.+)"|(.+?))\s+\S+$""")
    private val trackLine = Regex("""(?i)^TRACK\s+(\d+)\s+AUDIO$""")
    private val index = Regex("""(?i)^INDEX\s+0?1\s+(\d{1,6}):(\d{1,2}):(\d{1,2})$""")

    // Validate the entire sheet before replacing any original file.
    fun split(text: String, resolve: (String) -> Song?): List<Song> {
        var album = ""
        var artist = ""
        var disc = 0
        var source: Song? = null
        var current: Entry? = null
        val entries = mutableListOf<Entry>()
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            val command = line.takeWhile { !it.isWhitespace() }
            val value = line.drop(command.length).trim().removeSurrounding("\"")
            when (command.uppercase()) {
                "REM" -> if (value.startsWith("DISCNUMBER ", true)) disc = value.substringAfter(' ').trim().toIntOrNull() ?: 0
                "FILE" -> {
                    require(source == null || current != null) { "Datoteka nima skladb." }
                    val match = fileLine.matchEntire(line) ?: error("Neveljaven zapis FILE.")
                    val name = match.groupValues[1].ifBlank { match.groupValues[2] }
                    source = resolve(name) ?: error("Manjka zvočna datoteka »$name«.")
                    current = null
                }
                "TRACK" -> {
                    val n = trackLine.matchEntire(line)?.groupValues?.get(1)?.toIntOrNull()
                        ?: error("Podprte so le skladbe TRACK AUDIO s številko.")
                    current = Entry(source ?: error("Pred skladbo manjka FILE."), n).also(entries::add)
                }
                "TITLE" -> if (current == null) album = value else current!!.title = value
                "PERFORMER" -> if (current == null) artist = value else current!!.artist = value
                "INDEX" -> if (value.takeWhile { !it.isWhitespace() }.toIntOrNull() == 1) {
                    val match = index.matchEntire(line) ?: error("Neveljaven čas INDEX 01.")
                    val (m, s, f) = match.groupValues.drop(1).map { it.toLong() }
                    require(s < 60 && f < 75) { "Čas INDEX 01 je zunaj območja." }
                    val entry = current ?: error("Manjka TRACK.")
                    require(entry.start == null) { "Podvojen INDEX 01." }
                    entry.start = (m * 60 + s) * 1000 + (f * 1000 + 37) / 75
                }
            }
        }
        require(entries.isNotEmpty() && current != null) { "Ni skladb AUDIO." }
        val next = mutableMapOf<String, Long>()
        val commonArtist = artist.ifBlank {
            entries.map { it.artist }.distinct().singleOrNull()?.takeIf { it.isNotBlank() }
                ?: entries.first().source.albumArtist
        }
        val commonAlbum = album.ifBlank { entries.first().source.album }
        return entries.asReversed().map { e ->
            val raw = e.source
            val start = e.start ?: error("Skladba "+e.number+" nima INDEX 01.")
            val end = next.put(raw.key, start)
            require(end == null || start < end) { "Začetki skladb niso naraščajoči." }
            require(raw.duration <= 0 || start < raw.duration) { "Začetek je za koncem posnetka." }
            raw.copy(key = raw.key + "#cue=" + start,
                title = e.title.ifBlank { "Skladba "+e.number },
                artist = e.artist.ifBlank { artist.ifBlank { raw.artist } },
                album = commonAlbum, albumArtist = commonArtist, number = e.number,
                disc = disc.takeIf { it > 0 } ?: raw.disc, start = start, end = end, cue = true,
                duration = ((end ?: raw.duration) - start).coerceAtLeast(0), albumLyrics = true)
        }.asReversed()
    }
}

data class Lyric(val ms: Long?, val words: String)
private val stamp = Regex("""\[(\d{1,4}):([0-5]\d)(?:[.:](\d{1,3}))?]""")
fun parseLyrics(text: String): List<Lyric> {
    val offset = Regex("""(?i)\[offset:\s*([+-]?\d+)]""").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0
    val timed = text.lines().flatMap { line ->
        val words = stamp.replace(line, "").trim()
        stamp.findAll(line).map {
            val (minutes, seconds, fraction) = it.destructured
            Lyric(minutes.toLong()*60000 + seconds.toLong()*1000 + fraction.padEnd(3,'0').toLong() + offset, words)
        }.toList()
    }
    return if (timed.isEmpty()) text.lines().map { Lyric(null, it) } else timed.sortedBy { it.ms }
}
