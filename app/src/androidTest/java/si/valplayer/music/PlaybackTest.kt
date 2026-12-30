package si.valplayer.music

import android.net.Uri
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class PlaybackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    // Eight seconds of zero-filled PCM. No external files or storage permission.
    private fun silence(): File {
        val size = 8000 * 8 * 2
        val wav = ByteBuffer.allocate(44+size).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray()).putInt(36+size).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(size)
        return File(context.cacheDir,"cue-silence.wav").apply { writeBytes(wav.array()) }
    }

    @Test fun clippedPlaybackRepeatAndNext() {
        val file = silence()
        val src = Song("fixture",Uri.fromFile(file).toString(),file.name,"Test","A","B","C","B",1,1,8000)
        val tracks = Cue.split("""
            FILE "cue-silence.wav" WAVE
            TRACK 01 AUDIO
            INDEX 01 00:00:00
            TRACK 02 AUDIO
            INDEX 01 00:02:00
            TRACK 03 AUDIO
            INDEX 01 00:04:00
        """.trimIndent()) { src }
        lateinit var player: ExoPlayer
        val ready = CountDownLatch(1)
        val loop = CountDownLatch(1)
        val next = CountDownLatch(1)
        val failure = AtomicReference<String>()
        fun main(block: () -> Unit) {
            var thrown: Throwable? = null
            instrumentation.runOnMainSync { try { block() } catch (e: Throwable) { thrown = e } }
            thrown?.let { throw it }
        }
        try {
            main {
                player = ExoPlayer.Builder(context).build()
                player.addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        failure.set(error.errorCodeName)
                        ready.countDown()
                        loop.countDown()
                        next.countDown()
                    }
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_READY) ready.countDown()
                    }
                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT && player.currentMediaItemIndex == 1)
                            loop.countDown()
                        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && player.currentMediaItemIndex == 2)
                            next.countDown()
                    }
                })
                player.setMediaItems(tracks.map { it.item() },1,650L)
                player.prepare()
            }
            assertTrue("Priprava", ready.await(20,TimeUnit.SECONDS))
            assertNull(failure.get())
            main {
                assertFalse(player.playWhenReady)
                assertEquals(1,player.currentMediaItemIndex)
                assertEquals(2000L,player.duration)
                assertEquals(650L,player.currentPosition)
                player.seekToPreviousMediaItem()
                assertEquals(0,player.currentMediaItemIndex)
                player.seekToNextMediaItem()
                assertEquals(1,player.currentMediaItemIndex)
                player.seekTo(1200)
                assertEquals(1200L,player.currentPosition)
                player.repeatMode = Player.REPEAT_MODE_ONE
                player.play()
            }
            assertTrue("Ponovitev druge skladbe",loop.await(15,TimeUnit.SECONDS))
            assertNull(failure.get())
            main { player.repeatMode = Player.REPEAT_MODE_OFF }
            assertTrue("Prehod na zadnjo skladbo",next.await(15,TimeUnit.SECONDS))
            assertNull(failure.get())
            main { assertEquals(4000L,player.duration) }
        } finally {
            main { player.release() }
            file.delete()
        }
    }
}
