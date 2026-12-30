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

import android.net.Uri

@Composable
fun Hint(text: String) {
    Text(text,Modifier.padding(horizontal=20.dp,vertical=12.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun GroupButtons(play: () -> Unit, more: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=12.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Button(play,Modifier.weight(1f)) { Icon(Icons.Rounded.PlayArrow,null); Text(" Predvajaj vse") }
        FilledTonalIconButton(more) { Icon(Icons.Rounded.MoreHoriz,"Možnosti zbirke") }
    }
}

private data class Results(val songs: List<Song> = emptyList(),
    val groups: List<Pair<String,List<Song>>> = emptyList())

@Composable
fun LibraryView(app: ValApp, player: MusicService, group: Int, detail: String?, search: String,
                grouping: (Int) -> Unit, open: (String) -> Unit, query: (String) -> Unit,
                grant: () -> Unit, folder: () -> Unit, menu: (Song) -> Unit,
                more: (List<Song>,String) -> Unit) {
    val songs = app.library.songs
    val minimum = app.minimum
    val result by produceState(Results(),songs,minimum,group,detail,search) {
        value = Results()
        value = withContext(Dispatchers.Default) {
            val term = search.trim()
            fun Song.matches() = title.contains(term,true) || album.contains(term,true) ||
                artist.contains(term,true) || albumArtist.contains(term,true)
            val all = songs.filter { it.duration==0L || it.duration>=minimum*1000L }
            if (group==0) Results(all.filter { it.matches() }) else {
                val map = all.groupBy { when (group) { 1 -> it.albumKey; 2 -> it.artist; else -> it.folder } }
                if (detail == null) Results(groups=map.filter { (name,list) ->
                    name.contains(term,true) || list.any { it.matches() }
                }.toList().sortedBy { it.first.lowercase() })
                else Results(map[detail].orEmpty().sortedWith(compareBy<Song> { it.album }.then(albumOrder)))
            }
        }
    }
    if (detail == null) {
        OutlinedTextField(search,query,Modifier.fillMaxWidth().padding(horizontal=18.dp),singleLine=true,
            shape=RoundedCornerShape(20.dp),placeholder={ Text("Skladba, album ali izvajalec") },
            leadingIcon={ Icon(Icons.Rounded.Search,"Išči") },
            trailingIcon={ if (search.isNotEmpty()) Tool(Icons.Rounded.Close,"Počisti") { query("") } })
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=18.dp,vertical=8.dp),
            horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            listOf("Pesmi","Albumi","Izvajalci","Mape").forEachIndexed { i,label ->
                FilterChip(group==i,{ grouping(i) },{ Text(label) },shape=RoundedCornerShape(20.dp))
            }
        }
    }
    val tracks = result.songs
    // A CUE can change both parts of the album key during a rescan.
    var sourceKey by rememberSaveable(group, detail) { mutableStateOf<String?>(null) }
    LaunchedEffect(tracks, songs, detail, group) {
        if (group == 1 && detail != null) {
            val source = tracks.singleOrNull()?.takeUnless { it.cue }
            if (source != null) sourceKey = source.key
            val key = sourceKey ?: return@LaunchedEffect
            val album = withContext(Dispatchers.Default) {
                songs.firstOrNull { it.cue && it.key.substringBeforeLast("#cue=") == key }?.albumKey
            }
            if (album != null && album != detail) open(album)
        }
    }
    val groups = result.groups
    val mainState = rememberLazyListState()
    LaunchedEffect(group,search) { mainState.scrollToItem(0) }
    LazyColumn(state=if (detail==null) mainState else rememberLazyListState()) {
        if (tracks.isEmpty() && groups.isEmpty() && !app.busy) item {
            if (songs.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    Cover(null,Modifier.size(112.dp),true)
                    Text("Tvoja glasba",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                    Text("Dovoli pregled glasbe na napravi ali izberi mapo. Za CUE, naslovnice in besedila izberi mapo albuma ali nadrejeno mapo.")
                    if (!app.allowed()) Button(grant,Modifier.fillMaxWidth()) { Text("Dovoli dostop do glasbe") }
                    OutlinedButton(folder,Modifier.fillMaxWidth()) { Text("Izberi mapo") }
                }
            } else Hint("Ni zadetkov. Preveri iskanje in najmanjše trajanje.")
        }
        if (detail != null && tracks.isNotEmpty()) item {
            val first = tracks.first()
            Row(Modifier.padding(18.dp),horizontalArrangement=Arrangement.spacedBy(16.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Cover(first,Modifier.size(100.dp))
                Label(when(group) { 1 -> first.albumArtist; 2 -> first.artist; else -> first.folder },
                    "Skladbe · "+tracks.size+"   /   "+clock(tracks.sumOf { it.duration }))
            }
            GroupButtons({ player.play(tracks) },{ more(tracks,detail.substringBefore('\u0000')) })
            if (group == 1 && tracks.size == 1 && !first.cue && !app.busy &&
                (first.duration >= 15 * 60_000L || first.artist == "Neznan izvajalec")) {
                Hint("Če je v tej datoteki več skladb, izberi mapo albuma z datoteko .cue. Val bo iz nje prebral skladbe in izvajalce.")
                OutlinedButton(folder, Modifier.padding(horizontal=18.dp).fillMaxWidth()) {
                    Text("Izberi mapo za CUE")
                }
            }
        }
        items(groups) { (key,list) ->
            val s = list.first()
            val title = if (group==3) key.substringAfterLast('/') else key.substringBefore('\u0000')
            val info = when(group) { 1 -> s.albumArtist+"  ·  "; 3 -> key.substringBeforeLast('/')+"  ·  "; else -> "" }
            Entry(title,info+"Skladbe "+list.size,if (group==1) s else null,
                if (group==2) Icons.Rounded.Person else Icons.Rounded.Folder) { open(key) }
        }
        itemsIndexed(tracks,key={ _,s -> s.key }) { i,s ->
            TrackRow(s,s.key==player.current?.key,{ player.play(tracks,i) },{ menu(s) })
        }
    }
}

@Composable
fun Settings(app: ValApp, grant: () -> Unit, folder: () -> Unit) {
    var seconds by remember { mutableStateOf(app.minimum.toString()) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal=20.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text("Viri glasbe",style=MaterialTheme.typography.titleLarge)
        if (!app.allowed()) Option("Dovoli dostop do glasbe",Icons.Rounded.LibraryMusic,grant)
        else Text("Sistemska knjižnica je vključena.")
        Text("Za datoteke CUE, lokalna besedila in slike izberi tudi mapo z glasbo.")
        Option("Dodaj mapo",Icons.Rounded.CreateNewFolder,folder)
        app.roots.forEach { path ->
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(Uri.parse(path).lastPathSegment ?: path,Modifier.weight(1f))
                Tool(Icons.Rounded.Close,"Odstrani vir") { app.tree(Uri.parse(path),false) }
            }
        }
        Text("Skladbe pred filtriranjem · "+app.library.songs.size)
        Option("Ponovi pregled",Icons.Rounded.Refresh,app::refresh)
        HorizontalDivider()
        Text("Najmanjše trajanje",style=MaterialTheme.typography.titleMedium)
        Row(verticalAlignment=Alignment.CenterVertically) {
            OutlinedTextField(seconds,{ value -> seconds=value.filter { it in '0'..'9' }.take(5) },
                Modifier.weight(1f),label={ Text("Sekunde") },singleLine=true,
                keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType=androidx.compose.ui.text.input.KeyboardType.Number))
            TextButton({ app.settings(seconds=seconds.toIntOrNull() ?: 0) },
                enabled=(seconds.toIntOrNull() ?: 0)!=app.minimum) { Text("Uporabi") }
        }
        Text("Videz",style=MaterialTheme.typography.titleMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf("Sistem","Svetlo","Temno").forEachIndexed { i,s ->
                FilterChip(app.appearance==i,{ app.settings(mode=i) },{ Text(s) })
            }
        }
        if (app.library.warnings.isNotEmpty()) {
            HorizontalDivider()
            Text("Opozorila · "+app.library.warnings.size,style=MaterialTheme.typography.titleMedium)
            app.library.warnings.take(100).forEach { Text(it,color=MaterialTheme.colorScheme.error) }
        }
        Spacer(Modifier.height(20.dp))
    }
}
