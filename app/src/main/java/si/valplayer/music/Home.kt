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
import androidx.activity.result.contract.ActivityResultContracts

private data class Choice(val tracks: List<Song>, val title: String, val mix: Int = -1,
    val index: Int = -1, val queue: Boolean = false)
private data class Naming(val index: Int = -1, val add: List<Song> = emptyList())

@Composable
fun Home(app: ValApp) {
    val player = app.engine
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var group by rememberSaveable { mutableIntStateOf(0) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var mixId by rememberSaveable { mutableIntStateOf(-1) }
    var search by rememberSaveable { mutableStateOf("") }
    var settings by rememberSaveable { mutableStateOf(false) }
    var full by rememberSaveable { mutableStateOf(false) }
    var action by remember { mutableStateOf<Choice?>(null) }
    var add by remember { mutableStateOf<List<Song>?>(null) }
    var naming by remember { mutableStateOf<Naming?>(null) }
    var deleting by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        app.refresh()
        if (!it) app.message("Glasbo lahko dodaš tudi z izbiro mape.")
    }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) app.tree(uri,true)
    }
    // Keep both launchers registered while the system picker owns the screen.
    if (!app.ready || player == null) {
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val grant = { permission.launch(audioPermission) }
    val folder = { tree.launch(null) }
    val mix = app.mixes.getOrNull(mixId)
    val current = player.current
    val tabs = listOf("Knjižnica","Seznami","Vrsta")
    val inside = detail != null || mix != null
    fun back() {
        when {
            settings -> settings = false
            full -> full = false
            inside -> { detail = null; mixId = -1 }
            tab != 0 -> tab = 0
            else -> search = ""
        }
    }
    BackHandler(settings || full || inside || tab != 0 || search.isNotEmpty()) { back() }
    fun switch(i: Int) { full=false; mixId=-1; detail=null; tab=i }
    fun single(song: Song, pos: Int = -1) {
        action = Choice(listOf(song),song.title,mixId,pos,tab==2 && !full)
    }
    fun listOptions(songs: List<Song>, title: String) { action = Choice(songs,title) }
    Scaffold(bottomBar={
        if (!settings && !full) Column {
            if (current != null) Mini(player,current) { full=true }
            NavigationBar {
                val icons = listOf(Icons.Rounded.LibraryMusic,Icons.Rounded.PlaylistPlay,Icons.Rounded.QueueMusic)
                tabs.forEachIndexed { i,name ->
                    NavigationBarItem(tab==i,{ switch(i) },{ Icon(icons[i],null) },label={ Text(name) })
                }
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=6.dp),
                verticalAlignment=Alignment.CenterVertically) {
                when {
                    full -> Tool(Icons.Rounded.KeyboardArrowDown,"Pomanjšaj") { full=false }
                    settings || inside -> Tool(Icons.Rounded.ArrowBack,"Nazaj") { back() }
                    else -> Icon(Icons.Rounded.GraphicEq,null,Modifier.padding(horizontal=9.dp).size(28.dp),
                        tint=MaterialTheme.colorScheme.primary)
                }
                val heading = when {
                    settings -> "Nastavitve"
                    full -> "Predvajalnik"
                    mix != null -> mix.name
                    detail != null -> detail.orEmpty().substringBefore('\u0000').substringAfterLast('/')
                    tab == 0 -> "Val"
                    tab == 2 -> "Čakalna vrsta"
                    else -> "Seznami"
                }
                Text(heading,Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall,
                    fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                when {
                    full -> Tool(Icons.Rounded.QueueMusic,"Čakalna vrsta") { switch(2) }
                    settings -> Tool(Icons.Rounded.Refresh,"Ponovi pregled") { app.refresh() }
                    mix != null -> {
                        Tool(Icons.Rounded.Edit,"Preimenuj") { naming=Naming(mixId) }
                        Tool(Icons.Rounded.DeleteOutline,"Izbriši seznam") { deleting=true }
                    }
                    else -> {
                        if (tab == 0) Tool(Icons.Rounded.Refresh,"Ponovi pregled") { app.refresh() }
                        Tool(Icons.Rounded.Settings,"Nastavitve",app.library.warnings.isNotEmpty()) { settings=true }
                    }
                }
            }
            if (app.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            when {
                settings -> Settings(app,grant,folder)
                full && current != null -> Now(app,player,current) { single(current) }
                full -> LaunchedEffect(Unit) { full = false }
                tab == 0 -> LibraryView(app,player,group,detail,search,
                    { group=it; detail=null },{ detail=it },{ search=it },grant,folder,
                    { single(it) },::listOptions)
                tab == 1 && mix == null -> LazyColumn {
                    item {
                        Button({ naming=Naming() },Modifier.padding(horizontal=18.dp,vertical=12.dp)) {
                            Icon(Icons.Rounded.Add,null); Text(" Nov seznam")
                        }
                    }
                    itemsIndexed(app.mixes) { i,m ->
                        Entry(m.name,"Skladbe · "+m.songs.size,m.songs.firstOrNull()) { mixId=i }
                    }
                }
                else -> {
                    val tracks = mix?.songs ?: player.queue
                    if (tracks.isEmpty()) Hint(if (mix == null) "Vrsta je prazna. Izberi skladbo v knjižnici."
                        else "Pri skladbi ali albumu odpri meni in izberi Dodaj na seznam.")
                    val state = rememberLazyListState(if (mix == null) player.index else 0)
                    LazyColumn(state=state) {
                        if (mix != null && tracks.isNotEmpty()) item {
                            GroupButtons({ player.play(tracks) },{ listOptions(tracks,mix.name) })
                        }
                        itemsIndexed(tracks) { i,s ->
                            TrackRow(s, if (mix == null) player.index==i else s.key==current?.key,
                                { if (mix==null) player.select(i) else player.play(tracks,i) },{ single(s,i) })
                        }
                    }
                }
            }
        }
    }

    action?.let { choice ->
        fun done(block: () -> Unit) { action=null; block() }
        val i = choice.index
        val list = app.mixes.getOrNull(choice.mix)
        val count = if (choice.queue) player.queue.size else list?.songs?.size ?: 0
        fun change(to: Int?) = done {
            if (choice.queue) {
                if (to == null) player.remove(i) else player.move(i,to)
            } else if (list != null && i in list.songs.indices) {
                val next = list.songs.toMutableList()
                val track = next.removeAt(i)
                if (to != null) next.add(to,track)
                app.editLists(app.mixes.toMutableList().apply { set(choice.mix,Mix(list.name,next)) })
            }
        }
        Options(choice.title,{ action=null }) {
            if (i in 0 until count) {
                if (i>0) Option("Premakni gor",Icons.Rounded.ArrowUpward) { change(i-1) }
                if (i<count-1) Option("Premakni dol",Icons.Rounded.ArrowDownward) { change(i+1) }
                Option(if (choice.queue) "Odstrani iz vrste" else "Odstrani s seznama",
                    Icons.Rounded.RemoveCircleOutline) { change(null) }
                HorizontalDivider()
            }
            if (!choice.queue) {
                Option("Predvajaj naslednje",Icons.Rounded.SkipNext) { done { player.insert(choice.tracks,true) } }
                Option("Dodaj v čakalno vrsto",Icons.Rounded.QueueMusic) { done { player.insert(choice.tracks,false) } }
            }
            Option("Dodaj na seznam",Icons.Rounded.PlaylistAdd) { done { add=choice.tracks } }
        }
    }

    add?.let { tracks ->
        Options("Dodaj na seznam",{ add=null }) {
            Option("Nov seznam",Icons.Rounded.Add) { add=null; naming=Naming(add=tracks) }
            app.mixes.forEachIndexed { i,m ->
                Option(m.name,Icons.Rounded.PlaylistPlay) {
                    app.editLists(app.mixes.toMutableList().apply { set(i,Mix(m.name,m.songs+tracks)) })
                    add=null
                    app.message("Dodano na seznam »"+m.name+"«.")
                }
            }
        }
    }
    naming?.let { n ->
        var name by remember { mutableStateOf(app.mixes.getOrNull(n.index)?.name.orEmpty()) }
        val duplicate = app.mixes.withIndex().any { it.index!=n.index && it.value.name.equals(name.trim(),true) }
        AlertDialog(onDismissRequest={ naming=null },title={ Text(if (n.index<0) "Nov seznam" else "Preimenuj") },
            text={ OutlinedTextField(name,{ name=it },singleLine=true,isError=duplicate,
                label={ Text(if (duplicate) "Ime je že v uporabi" else "Ime seznama") }) },
            confirmButton={ Button({
                val next = app.mixes.toMutableList()
                if (n.index<0) next.add(Mix(name.trim(),n.add)) else next[n.index]=next[n.index].copy(name=name.trim())
                app.editLists(next)
                naming=null
            },enabled=name.isNotBlank() && !duplicate) { Text("Shrani") } },
            dismissButton={ TextButton({ naming=null }) { Text("Prekliči") } })
    }
    if (deleting && mix != null) AlertDialog(onDismissRequest={ deleting=false },
        title={ Text("Izbrišem »"+mix.name+"«?") },text={ Text("Glasbene datoteke bodo ostale na napravi.") },
        confirmButton={ TextButton({
            app.editLists(app.mixes.toMutableList().apply { removeAt(mixId) })
            mixId=-1; deleting=false
        }) { Text("Izbriši") } },dismissButton={ TextButton({ deleting=false }) { Text("Prekliči") } })
}
