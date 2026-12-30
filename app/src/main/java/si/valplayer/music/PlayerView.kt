package si.valplayer.music

import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

import androidx.compose.ui.text.style.TextAlign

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
fun Now(app: ValApp, player: MusicService, song: Song, menu: () -> Unit) {
    var lyrics by rememberSaveable { mutableStateOf(false) }
    var timer by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val size = minOf(maxWidth-52.dp,(maxHeight-320.dp).coerceIn(138.dp,420.dp))
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=22.dp),
            horizontalAlignment=Alignment.CenterHorizontally) {
            Spacer(Modifier.height(8.dp))
            if (lyrics) Lyrics(app,player,song,Modifier.height(size).fillMaxWidth())
            else Cover(song,Modifier.size(size),true)
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(song.title,style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold,
                        maxLines=2,overflow=TextOverflow.Ellipsis)
                    Text(song.artist+"  ·  "+song.album,color=MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines=1,overflow=TextOverflow.Ellipsis)
                }
                Tool(Icons.Rounded.MoreVert,"Možnosti",action=menu)
            }
            Progress(player,song)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,
                verticalAlignment=Alignment.CenterVertically) {
                Tool(Icons.Rounded.Shuffle,if (player.shuffle) "Izklopi mešanje" else "Naključno",player.shuffle,player::random)
                Tool(Icons.Rounded.SkipPrevious,"Prejšnja") { player.step(false) }
                FilledIconButton(player::toggle,Modifier.size(70.dp)) {
                    Icon(if (player.active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (player.active) "Premor" else "Predvajaj",Modifier.size(40.dp))
                }
                Tool(Icons.Rounded.SkipNext,"Naslednja") { player.step(true) }
                val mode = player.repeatMode
                Tool(if (mode==1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    "Ponavljanje · "+listOf("izklopljeno","ena","vse")[mode],mode!=0) {
                    val next = player.cycle()
                    app.message(listOf("Brez ponavljanja","Ponovi skladbo","Ponovi vrsto")[next])
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical=10.dp),horizontalArrangement=Arrangement.SpaceEvenly) {
                TextButton({ lyrics=!lyrics }) {
                    Icon(if (lyrics) Icons.Rounded.Album else Icons.Rounded.Lyrics,null)
                    Text(if (lyrics) " Album" else " Besedilo")
                }
                TextButton({ timer=true }) {
                    Icon(Icons.Rounded.Bedtime,null)
                    Text(if (player.secondsLeft>0) " "+clock(player.secondsLeft*1000) else " Časovnik")
                }
            }
        }
    }
    if (timer) Options("Ustavi čez",{ timer=false }) {
        listOf(5,10,15,30,45,60,90).forEach {
            Option("$it min",Icons.Rounded.Timer) { player.timer(it); timer=false }
        }
        Option("Izklopi časovnik",Icons.Rounded.Close) { player.timer(0); timer=false }
    }
}

@Composable
private fun Progress(player: MusicService, song: Song) {
    var preview by remember(song,player.index) { mutableStateOf<Float?>(null) }
    val total = player.duration
    val current = preview ?: player.position.toFloat()
    Slider(current,{ preview=it },valueRange=0f..total.coerceAtLeast(1).toFloat(),enabled=total>0,
        onValueChangeFinished={ preview?.let { player.seek(it.toLong()) }; preview=null })
    Row(Modifier.fillMaxWidth().padding(bottom=12.dp),horizontalArrangement=Arrangement.SpaceBetween) {
        Text(clock(current.toLong()),style=MaterialTheme.typography.labelMedium)
        Text(clock(total),style=MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Lyrics(app: ValApp, player: MusicService, song: Song, modifier: Modifier) {
    val lines by produceState<List<Lyric>>(emptyList(),song) {
        value=emptyList()
        if (song.lyrics.isNotEmpty()) value=withContext(Dispatchers.IO) {
            runCatching { parseLyrics(app.readLocal(song.lyrics)) }.getOrDefault(emptyList())
        }
    }
    val state = rememberLazyListState()
    val time = player.position + if (song.albumLyrics) song.start else 0
    val selected = if (lines.firstOrNull()?.ms==null) -1 else
        lines.binarySearch { it.ms!!.compareTo(time) }.let { if (it>=0) it else -it-2 }
    LaunchedEffect(selected,song) { state.animateScrollToItem((selected-1).coerceAtLeast(0)) }
    if (lines.isEmpty()) Box(modifier,contentAlignment=Alignment.Center) {
        Text("Besedilo ni dosegljivo. V nastavitvah izberi mapo z datoteko LRC ali TXT.",textAlign=TextAlign.Center)
    } else LazyColumn(modifier,state=state) {
        itemsIndexed(lines) { i,l ->
            Text(l.words,Modifier.padding(vertical=7.dp),style=MaterialTheme.typography.titleLarge,
                color=if (selected==i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight=if (selected==i) FontWeight.Bold else FontWeight.Normal)
        }
    }
}
