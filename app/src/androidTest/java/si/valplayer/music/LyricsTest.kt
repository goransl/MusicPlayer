package si.valplayer.music

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class LyricsTest {
    @Test fun selectAndReopenCueTracksIndependently() = runBlocking {
        val root = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "test-" + UUID.randomUUID())
        val source = Song("album","uri","album.flac","Test","Test","A","B","A",1,1,120000)
        val (first,second) = Cue.split("""
            FILE "album.flac" WAVE
            TRACK 01 AUDIO
            INDEX 01 00:00:00
            TRACK 02 AUDIO
            INDEX 01 01:00:00
        """.trimIndent()) { source }
        val response = """[
            {"plainLyrics":null,"syncedLyrics":null},
            {"duration":60,"plainLyrics":"Test A","syncedLyrics":null},
            {"duration":60,"syncedLyrics":"[00:02.30]Test B","plainLyrics":"Test B"},
            {"duration":88,"plainLyrics":"Test A"}
        ]"""
        try {
            val versions = decodeVersions(response,second.duration)
            assertEquals(2,versions.size)
            assertEquals(2300L,versions.first().lines.single().ms)
            val store = LyricStore(root)
            store.save(second,versions.first())
            assertNull(store.read(first))
            assertFalse(store.read(second)!!.albumTime)
            store.save(first,versions.last())
            assertEquals(versions.first(),LyricStore(root).read(second))
            store.save(second,versions.last())
            assertEquals(versions.last(),LyricStore(root).read(second))
        } finally { root.deleteRecursively() }
    }
}
