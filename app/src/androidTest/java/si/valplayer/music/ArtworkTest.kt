package si.valplayer.music

import android.graphics.Bitmap
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ArtworkTest {
    @Test fun coverInScansLoadsAtBothSizes() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("front",".jpg",ctx.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(1200,1200,Bitmap.Config.ARGB_8888)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG,90,it) }
            bitmap.recycle()
            val paths = listOf("album/covers/00 - back.jpg","album/covers/01 - front.jpg")
            assertEquals(paths.last(),coverPath("album","Test",mapOf("album/covers" to paths)))
            val song = Song("test","file:///missing.flac","test.flac","album","Test","A","Test","A",
                1,1,1000,art=Uri.fromFile(file).toString())
            assertEquals(150,ctx.cover(song,144)?.width)
            assertEquals(1200,ctx.cover(song,800)?.width)
        } finally { file.delete() }
    }
}
