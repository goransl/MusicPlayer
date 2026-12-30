package si.valplayer.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

private val pictures = object : LruCache<String,Bitmap>(24*1024*1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}
private val artworkIO = Dispatchers.IO.limitedParallelism(2)
internal fun Context.cover(song: Song, px: Int): Bitmap? {
    val key = song.uri + "|" + song.art + "|" + px
    pictures[key]?.let { return it }
    fun scaled(decode: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outHeight,options.outWidth)/options.inSampleSize > px*2) options.inSampleSize *= 2
        return decode(options)
    }
    val image = runCatching {
        val meta = MediaMetadataRetriever()
        val bytes = try {
            meta.setDataSource(this, Uri.parse(song.uri))
            meta.embeddedPicture
        } finally { meta.release() }
        bytes?.let { scaled { opts -> BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts) } }
    }.getOrNull() ?: runCatching {
        if (song.art.isBlank()) null else scaled { opts ->
            contentResolver.openInputStream(Uri.parse(song.art))?.use { BitmapFactory.decodeStream(it,null,opts) }
        }
    }.getOrNull()
    image?.let { pictures.put(key,it) }
    return image
}

@Composable
fun Cover(song: Song?, modifier: Modifier, large: Boolean = false) {
    val ctx = LocalContext.current.applicationContext
    val px = if (large) 800 else 144
    val picture by produceState<Bitmap?>(null,song?.uri,song?.art,px) {
        value = null
        if (song != null) value = withContext(artworkIO) { ctx.cover(song,px) }
    }
    val variants = listOf(0xFF196858,0xFF614685,0xFF9D5035,0xFF30557B,0xFF8F4767)
    val color = Color(variants[(song?.album.hashCode() and Int.MAX_VALUE)%variants.size])
    Box(modifier.clip(RoundedCornerShape(if (large) 28.dp else 12.dp))
        .background(Brush.linearGradient(listOf(color,Color(0xFF102E34)))),contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.GraphicEq,null,Modifier.fillMaxSize(.56f),tint=Color(0xFFADFFDF))
        picture?.let { Image(it.asImageBitmap(),"Naslovnica",Modifier.fillMaxSize(),contentScale=ContentScale.Crop) }
    }
}

fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return (if (s >= 3600) "${s/3600}:" + (s/60%60).toString().padStart(2,'0') else (s/60).toString()) +
        ":" + (s%60).toString().padStart(2,'0')
}

@Composable
fun Tool(icon: ImageVector, label: String, selected: Boolean = false, action: () -> Unit) {
    IconButton(onClick=action) {
        Icon(icon,label,tint=if (selected) MaterialTheme.colorScheme.primary else LocalContentColor.current)
    }
}

@Composable
fun Label(title: String, subtitle: String, modifier: Modifier = Modifier, active: Boolean = false) {
    Column(modifier,verticalArrangement=Arrangement.spacedBy(3.dp)) {
        Text(title, fontWeight=FontWeight.SemiBold, maxLines=1, overflow=TextOverflow.Ellipsis,
            color=if (active) MaterialTheme.colorScheme.primary else LocalContentColor.current)
        Text(subtitle,style=MaterialTheme.typography.bodySmall, maxLines=1, overflow=TextOverflow.Ellipsis,
            color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun TrackRow(song: Song, selected: Boolean, click: () -> Unit, more: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=click).padding(start=18.dp,end=4.dp).padding(vertical=9.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Cover(song,Modifier.size(52.dp))
        Spacer(Modifier.width(13.dp))
        Label(song.title,(if (song.cue) "CUE  ·  " else "")+song.artist,Modifier.weight(1f),selected)
        Text(if (song.duration>0) clock(song.duration) else "–",style=MaterialTheme.typography.labelSmall)
        Tool(Icons.Rounded.MoreVert,"Možnosti skladbe",action=more)
    }
}

@Composable
fun Entry(title: String, detail: String, song: Song? = null, icon: ImageVector = Icons.Rounded.QueueMusic,
          action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=action).padding(horizontal=18.dp,vertical=10.dp),
        verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(14.dp)) {
        if (song != null) Cover(song,Modifier.size(56.dp)) else
            Icon(icon,null,Modifier.size(48.dp).background(MaterialTheme.colorScheme.secondaryContainer,
                RoundedCornerShape(14.dp)).padding(11.dp),tint=MaterialTheme.colorScheme.primary)
        Label(title,detail,Modifier.weight(1f))
        Icon(Icons.Rounded.ChevronRight,null)
    }
}

@Composable
fun Option(text: String, icon: ImageVector, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=action).padding(vertical=13.dp,horizontal=6.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
        Icon(icon,null,tint=MaterialTheme.colorScheme.primary)
        Text(text)
    }
}

@Composable
fun Options(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(onDismissRequest=close,title={ Text(title,maxLines=2,overflow=TextOverflow.Ellipsis) },
        text={ Column(Modifier.verticalScroll(rememberScrollState()),content=content) },
        confirmButton={ TextButton(onClick=close) { Text("Zapri") } })
}
