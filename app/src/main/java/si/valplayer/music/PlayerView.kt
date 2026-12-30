package si.valplayer.music

import android.graphics.Bitmap
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import kotlin.math.roundToInt
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*


@Composable
fun Mini(player: MusicService, song: Song, expand: () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=4.dp).clickable(onClick=expand),
        color=MaterialTheme.colorScheme.primaryContainer,shape=RoundedCornerShape(20.dp)) {
        Row(Modifier.padding(9.dp),verticalAlignment=Alignment.CenterVertically) {
            Cover(song,Modifier.size(46.dp))
            Spacer(Modifier.width(10.dp))
            Label(song.title,song.artist,Modifier.weight(1f))
            Tool(if (player.active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (player.active) "Premor" else "Predvajaj") { player.toggle() }
            Tool(Icons.Rounded.SkipNext,"Naslednja") { player.step(true) }
        }
    }
}

@Composable
fun Now(app: ValApp, player: MusicService, song: Song, close: () -> Unit,
        queue: () -> Unit, add: () -> Unit, menu: () -> Unit) {
    val pager = rememberPagerState(pageCount={ 2 })
    val scope = rememberCoroutineScope()
    var saved by remember(song.key) { mutableStateOf<Version?>(null) }
    var ready by remember(song.key) { mutableStateOf(false) }
    LaunchedEffect(song.key) {
        saved = withContext(Dispatchers.IO) { runCatching { app.lyricStore.read(song) }.getOrNull() }
        ready = true
    }
    var dialog by remember { mutableStateOf("") }
    val favorite = app.favorites?.songs?.any { it.key == song.key } == true
    val style = app.backdrop
    val backdrop by produceState<ImageBitmap?>(null,song.uri,song.art,style) {
        value = null
        if (style == 0) value = withContext(Dispatchers.IO) {
            app.cover(song,800)?.let { Bitmap.createScaledBitmap(it,5,5,true).asImageBitmap() }
        }
    }
    val white = Color.White
    val muted = white.copy(alpha=.65f)
    val colors = when (style) {
        1 -> listOf(0xff285655,0xff142e39,0xff183c40)
        2 -> listOf(0xff453950,0xff211d30,0xff383249)
        3 -> listOf(0xff111111,0xff000000,0xff000000)
        else -> listOf(0xff746e78,0xff343840,0xff656f7a)
    }
    CompositionLocalProvider(LocalContentColor provides white) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(colors.map { Color(it) }))) {
            backdrop?.let {
                Image(it,null,Modifier.matchParentSize(),contentScale=ContentScale.FillBounds,
                    filterQuality=FilterQuality.High,alpha=.52f)
            }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(
                Color.Black.copy(alpha=.32f),Color.Black.copy(alpha=.12f),Color.Black.copy(alpha=.45f)))))
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
                val height = maxOf(540.dp,maxHeight)
                val width = minOf(maxWidth,560.dp)
                val size = minOf(width-48.dp,(height-335.dp).coerceIn(175.dp,440.dp))
                Column(Modifier.align(Alignment.TopCenter).width(width).verticalScroll(rememberScrollState())
                    .heightIn(min=height).padding(horizontal=10.dp,vertical=4.dp),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                        Control(Icons.Rounded.KeyboardArrowDown,"Pomanjšaj",close,32)
                        Spacer(Modifier.weight(1f))
                        listOf("Pesem","Besedilo").forEachIndexed { i,name ->
                            if (i==1) Text("|",color=muted)
                            val chosen = pager.currentPage == i
                            Row(Modifier.height(48.dp).selectable(chosen,role=Role.Tab) {
                                scope.launch { pager.animateScrollToPage(i) }
                            }
                                .padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
                                Text(name,fontSize=17.sp,color=if (chosen) white else muted,
                                    fontWeight=if (chosen) FontWeight.Bold else FontWeight.Normal)
                                if (i==1 && (saved != null || song.lyrics.isNotBlank()))
                                    Icon(Icons.Rounded.CheckCircle,"Besedilo na voljo",Modifier.size(15.dp),tint=muted)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Control(Icons.Rounded.Checkroom,"Videz",{ dialog="style" })
                        Control(Icons.Rounded.MoreVert,"Možnosti",menu)
                    }
                    HorizontalPager(pager,Modifier.fillMaxWidth().height(height-56.dp),
                        verticalAlignment=Alignment.Top) { page ->
                        if (page == 1) key(song.key) {
                            LyricsPage(app,player,song,pager.settledPage == 1,saved,ready,
                                onSaved={ saved=it })
                        } else {
                            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                                .heightIn(min=height-56.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                                Spacer(Modifier.weight(1f))
                                Box(Modifier.size(size).background(white.copy(alpha=.15f),RoundedCornerShape(31.dp))
                                    .padding(3.dp)) { Cover(song,Modifier.fillMaxSize(),true) }
                                Spacer(Modifier.height(20.dp))
                                Text(song.title,Modifier.padding(horizontal=12.dp).basicMarquee(iterations=Int.MAX_VALUE),
                                    fontSize=26.sp,lineHeight=32.sp,fontWeight=FontWeight.Bold,maxLines=1)
                                Text(song.artist,Modifier.padding(top=4.dp).basicMarquee(),fontSize=17.sp,color=white.copy(alpha=.76f),
                                    maxLines=1)
                                Spacer(Modifier.weight(1f))
                                Row(Modifier.fillMaxWidth().padding(horizontal=4.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                                    Control(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        if (favorite) "Odstrani iz priljubljenih" else "Dodaj med priljubljene",
                                        { app.toggleFavorite(song) },tint=if (favorite) Color(0xffff8094) else white)
                                    Control(Icons.Rounded.PlaylistAdd,"Dodaj na seznam",add,31)
                                    Control(Icons.Rounded.Tune,"Izenačevalnik",{ player.tone.prepare(); dialog="eq" },
                                        tint=if (player.tone.enabled) Mint else white)
                                    Box(contentAlignment=Alignment.BottomCenter) {
                                        Control(Icons.Rounded.Alarm,"Časovnik",{ dialog="timer" },
                                            tint=if (player.secondsLeft>0) Mint else white)
                                        if (player.secondsLeft>0) Text(clock(player.secondsLeft*1000),fontSize=10.sp,
                                            lineHeight=11.sp,color=Mint)
                                    }
                                    Control(Icons.Rounded.PlaylistPlay,"Čakalna vrsta",queue,31)
                                }
                                Progress(player,song)
                                Row(Modifier.fillMaxWidth().padding(horizontal=6.dp,vertical=10.dp),
                                    horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                                    Control(Icons.Rounded.Shuffle,if (player.shuffle) "Izklopi mešanje" else "Naključno",
                                        player::random,tint=if (player.shuffle) white else white.copy(alpha=.42f))
                                    Control(Icons.Rounded.SkipPrevious,"Prejšnja",{ player.step(false) },40)
                                    IconButton(player::toggle,Modifier.size(68.dp).background(white.copy(alpha=.22f),CircleShape)) {
                                        Icon(if (player.active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            if (player.active) "Premor" else "Predvajaj",Modifier.size(42.dp),tint=white)
                                    }
                                    Control(Icons.Rounded.SkipNext,"Naslednja",{ player.step(true) },40)
                                    val mode = player.repeatMode
                                    Control(if (mode==1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                        "Ponavljanje · "+listOf("izklopljeno","ena","vse")[mode],{
                                            app.message(listOf("Brez ponavljanja","Ponovi skladbo","Ponovi vrsto")[player.cycle()])
                                        },tint=if (mode==0) white.copy(alpha=.42f) else white)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    val dismiss = { dialog="" }
    when (dialog) {
        "timer" -> Options("Ustavi čez",dismiss) {
            listOf(5,10,15,30,45,60,90).forEach {
                Option("$it min",Icons.Rounded.Timer) { player.timer(it); dismiss() }
            }
            Option("Izklopi časovnik",Icons.Rounded.Close) { player.timer(0); dismiss() }
        }
        "style" -> Options("Ozadje predvajalnika",dismiss) {
            listOf("Barve naslovnice","Ocean","Somrak","Črna").forEachIndexed { i,title ->
                Option(title,if (i==style) Icons.Rounded.CheckCircle else Icons.Rounded.Circle) {
                    app.backgroundStyle(i)
                    dismiss()
                }
            }
        }
        "eq" -> EqualizerDialog(player.tone,dismiss)
    }
}

private val Mint = Color(0xff92f3c8)

@Composable
private fun Control(icon: ImageVector, label: String, action: () -> Unit, size: Int = 26, tint: Color = Color.White) {
    IconButton(action) { Icon(icon,label,Modifier.size(size.dp),tint=tint) }
}

@Composable
private fun EqualizerDialog(tone: ToneControl, dismiss: () -> Unit) {
    Options("Izenačevalnik",dismiss) {
        if (tone.bands.isEmpty()) Text("Izenačevalnik ni na voljo. Poskusi med predvajanjem.")
        else {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Vključen",Modifier.weight(1f))
                Switch(tone.enabled,tone::enable)
            }
            tone.bands.forEachIndexed { index,hz ->
                val level = tone.levels[index]
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    Text("$hz Hz")
                    Text("${level/100f} dB")
                }
                Slider(level.toFloat(),{ tone.adjust(index,it.roundToInt()) },
                    enabled=tone.enabled,valueRange=tone.range)
            }
            Option("Ponastavi",Icons.Rounded.RestartAlt) { tone.bands.indices.forEach { tone.adjust(it,0) } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Progress(player: MusicService, song: Song) {
    var preview by remember(song,player.index) { mutableStateOf<Float?>(null) }
    val total = player.duration
    val current = preview ?: player.position.toFloat()
    Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
        Control(Icons.Rounded.Replay10,"10 sekund nazaj",{ player.seek(player.position-10000) })
        Box(Modifier.weight(1f),contentAlignment=Alignment.Center) {
            val fraction = (current/total.coerceAtLeast(1)).coerceIn(0f,1f)
            Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha=.24f),CircleShape)) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Color.White,CircleShape))
            }
            Slider(current,{ preview=it },valueRange=0f..total.coerceAtLeast(1).toFloat(),enabled=total>0,
                onValueChangeFinished={ preview?.let { player.seek(it.toLong()) }; preview=null },
                thumb={
                    Text(clock(current.toLong())+" / "+clock(total),
                        Modifier.background(Color.White,CircleShape).padding(horizontal=6.dp,vertical=3.dp),
                        fontSize=12.sp,lineHeight=15.sp,color=Color(0xff38393e),fontWeight=FontWeight.Bold,maxLines=1)
                }, track={ Spacer(Modifier.fillMaxWidth().height(3.dp)) })
        }
        Control(Icons.Rounded.Forward10,"10 sekund naprej",{ player.seek(player.position+10000) })
    }
}

