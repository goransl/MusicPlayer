package si.valplayer.music

import org.junit.Assert.*
import org.junit.Test
import java.nio.charset.Charset

class TracksTest {
    private val source = Song("1", "uri", "Čez polje.flac", "Glasba", "Posnetek", "A", "B", "A", 0, 0, 240000)
    private val sheet = """
        REM DISCNUMBER 2
        TITLE "Čas"
        PERFORMER "Živa"
        FILE "Čez polje.flac" WAVE
          TRACK 01 AUDIO
            TITLE "Začetek"
            INDEX 01 00:00:00
          TRACK 02 AUDIO
            PERFORMER "Špela"
            TITLE "Večer"
            INDEX 00 01:00:00
            INDEX 01 01:02:37
          TRACK 03 AUDIO
            INDEX 01 02:00:74
    """.trimIndent()
    private fun split(text: String = sheet) = Cue.split(text) { if (it == source.file) source else null }

    @Test fun performerOnEveryTrackIdentifiesAlbum() {
        val text = """
            TITLE "Album"
            FILE "Čez polje.flac" WAVE
              TRACK 01 AUDIO
                PERFORMER "Živa"
                FLAGS DCP
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                PERFORMER "Živa"
                INDEX 01 03:36:48
        """.trimIndent()
        val tracks = split(text)
        assertEquals(listOf(0L, 216640L), tracks.map { it.start })
        assertTrue(tracks.all { it.albumArtist == "Živa" && it.artist == "Živa" })
        assertTrue(split(text.replaceFirst("Živa", "Ana")).all { it.albumArtist == source.albumArtist })
    }

    @Test fun contiguousBoundaries() {
        val songs = split()
        assertEquals(listOf(0L, 62493L, 120987L), songs.map { it.start })
        assertEquals(listOf(62493L, 120987L, null), songs.map { it.end })
        assertEquals(240000L, songs.sumOf { it.duration })
        assertEquals(3, songs.distinctBy { it.key }.size)
        assertTrue(songs.all { it.cue && it.album == "Čas" && it.albumArtist == "Živa" && it.disc == 2 })
        assertEquals("Špela", songs[1].artist)
        assertEquals("Večer", songs[1].title)
        assertEquals(2, songs[1].number)
        assertEquals("Živa", songs.last().artist)
    }

    @Test fun relativeResumeAndSeek() {
        val t = split()[1]
        assertEquals(0L, t.position(-1))
        assertEquals(17000L, t.position(17000))
        assertEquals(79493L, t.start + t.position(17000))
        assertEquals(t.end!! - 1, t.start + t.position(Long.MAX_VALUE))
    }

    @Test fun multipleFilesResetClock() {
        val songs = Cue.split(sheet + "\nFILE Disk 2.mp3 MP3\n TRACK 04 AUDIO\n INDEX 01 00:00:00") {
            if (it == "Disk 2.mp3") source.copy(key = "2", duration = 5000) else source
        }
        assertNull(songs[2].end)
        assertEquals(119013L, songs[2].duration)
        assertEquals(5000L, songs[3].duration)
        assertEquals(0L, songs.last().start)
    }

    @Test fun malformedOrMissing() {
        for (invalid in listOf("", "garbage", sheet.replace("Čez", "Nad"),
            sheet.replace("01:02:37","01:60:00"), sheet.replace("02:00:74","02:00:75"),
            sheet.replace("02:00:74","01:02:37"), sheet.replace("02:00:74","00:01:00"),
            sheet.replace("02:00:74","04:00:00"), sheet.substringBeforeLast("INDEX 01"),
            sheet + "\nINDEX 01 03:00:00")) {
            assertThrows(Exception::class.java) { split(invalid) }
        }
    }

    @Test fun encodingsAndPaths() {
        listOf(Charsets.UTF_8, Charsets.UTF_16, Charset.forName("windows-1250")).forEach {
            assertEquals(split(), split(decodeText(sheet.toByteArray(it))))
        }
        assertEquals(split(), split(decodeText(("\uFEFF" + sheet).toByteArray())))
        assertEquals("glasba/čez polje.flac", canonical("Glasba/CD/..\\ČEZ polje.FLAC"))
    }

    @Test fun discAndTrackOrder() {
        assertEquals(listOf(1,3,2), listOf(source.copy(disc=2, number=2), source.copy(disc=1,number=3),
            source.copy(disc=1,number=1)).sortedWith(albumOrder).map { it.number })
    }

    @Test fun synchronizedAndPlainLyrics() {
        assertEquals(listOf(950L, 2225L, 3010L),
            parseLyrics("[offset:-50]\n[00:01][00:03.06]A\n[00:02.275]B").map { it.ms })
        assertEquals(listOf(Lyric(null,"A")), parseLyrics("A"))
    }
}
