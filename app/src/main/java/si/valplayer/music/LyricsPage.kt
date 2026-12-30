package si.valplayer.music

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

@Composable
internal fun LyricsPage(app: ValApp, player: MusicService, song: Song, active: Boolean,
                       saved: Version?, ready: Boolean, onSaved: (Version) -> Unit) {
    var local by remember { mutableStateOf<Version?>(null) }
    var opened by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(active,ready) {
        if (active && ready && !opened) {
            opened = true
            show = saved == null
        }
    }
    LaunchedEffect(song.lyrics) {
        if (song.lyrics.isNotBlank()) local = withContext(Dispatchers.IO) {
            runCatching {
                val text = app.readLocal(song.lyrics)
                if (text.isBlank()) null else Version("Na napravi",song.title,song.artist,
                    song.album,song.duration,text,song.albumLyrics)
            }.getOrNull()
        }
    }
    val version = saved ?: local
    Column(Modifier.fillMaxSize().padding(horizontal=6.dp)) {
        Text(song.title,Modifier.basicMarquee(),fontSize=28.sp,lineHeight=34.sp,
            fontWeight=FontWeight.Bold,maxLines=1)
        Text(song.artist,Modifier.basicMarquee(),fontSize=18.sp,maxLines=1,color=Color.White.copy(alpha=.68f))
        Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
            if (version != null) Text(version.source,Modifier.background(Color.White.copy(alpha=.12f),
                RoundedCornerShape(8.dp)).padding(horizontal=10.dp,vertical=6.dp),fontSize=14.sp)
            Spacer(Modifier.weight(1f))
            TextButton({ show=true },enabled=ready) {
                Icon(Icons.Rounded.Search,null,tint=Color.White)
                Text(if (version==null) " Poišči besedilo" else " Zamenjaj",color=Color.White)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (version == null) Text("Besedilo še ni izbrano.",Modifier.align(Alignment.Center))
            else key(version) {
                val state = rememberLazyListState()
                val lines = version.lines
                val time = player.position + if (version.albumTime) song.start else 0
                val selected = if (!version.synced) -1 else
                    lines.binarySearch { it.ms!!.compareTo(time) }.let { if (it>=0) it else -it-2 }
                LaunchedEffect(selected) {
                    if (selected>=0 && !state.isScrollInProgress)
                        state.animateScrollToItem((selected-1).coerceAtLeast(0))
                }
                LazyColumn(Modifier.fillMaxSize(),state=state) {
                    itemsIndexed(lines) { i,line ->
                        Text(line.words,Modifier.padding(vertical=6.dp),fontSize=22.sp,lineHeight=30.sp,
                            fontWeight=FontWeight.Bold,color=when {
                                selected==i -> Color(0xff92f3c8)
                                version.synced -> Color.White.copy(alpha=.62f)
                                else -> Color.White.copy(alpha=.92f)
                            })
                    }
                }
            }
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            IconButton(player::toggle,Modifier.background(Color.White.copy(alpha=.16f),RoundedCornerShape(50))) {
                Icon(if (player.active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (player.active) "Premor" else "Predvajaj",tint=Color.White)
            }
            Box(Modifier.weight(1f)) { Progress(player,song) }
        }
    }
    if (show && active) VersionPicker(song,saved,local,saving,{ if (!saving) show=false }) { choice ->
        saving = true
        app.scope.launch {
            try {
                withContext(Dispatchers.IO) { app.lyricStore.save(song,choice) }
                onSaved(choice)
                show = false
            } catch (_: Exception) {
                app.message("Besedila ni bilo mogoče shraniti.")
            } finally { saving=false }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VersionPicker(song: Song, saved: Version?, local: Version?, saving: Boolean,
                          dismiss: () -> Unit, select: (Version) -> Unit) {
    var query by remember { mutableStateOf(listOf(song.title,song.artist)
        .filter { it.isNotBlank() && it!="Neznan izvajalec" }.joinToString(" ")) }
    var request by remember { mutableIntStateOf(0) }
    var matches by remember { mutableStateOf<List<Version>>(emptyList()) }
    var selected by remember { mutableStateOf(saved) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    val results = remember(saved,local,matches) { (listOfNotNull(saved,local)+matches).distinctBy { it.text to it.albumTime } }
    val state = rememberLazyListState()
    LaunchedEffect(request) {
        loading=true
        error=false
        matches=emptyList()
        selected=saved
        val term = query.trim()
        try {
            matches = if (term.isEmpty()) emptyList() else withContext(Dispatchers.IO) {
                searchVersions(term,song.duration)
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error=true }
        loading=false
        state.scrollToItem(0)
    }
    ModalBottomSheet(onDismissRequest=dismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        containerColor=Color(0xff24252d),contentColor=Color.White) {
        Column(Modifier.fillMaxWidth().padding(horizontal=18.dp).imePadding()) {
            Text("Izberi različico besedila",fontWeight=FontWeight.Bold,fontSize=22.sp)
            OutlinedTextField(query,{ query=it },Modifier.fillMaxWidth().padding(vertical=10.dp),
                singleLine=true,label={ Text("Išči v LRCLIB") },
                colors=OutlinedTextFieldDefaults.colors(focusedTextColor=Color.White,unfocusedTextColor=Color.White,
                    focusedLabelColor=Color.White,unfocusedLabelColor=Color.LightGray,
                    focusedBorderColor=Color.White,cursorColor=Color.White),
                trailingIcon={ IconButton({ request++ },enabled=query.isNotBlank() && !saving) {
                    Icon(Icons.Rounded.Search,"Poišči",tint=Color.White)
                } })
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (error) Text("LRCLIB ni dosegljiv. Preveri povezavo in poskusi znova.",color=Color(0xffffc19a))
            else if (matches.isEmpty()) Text("Ni spletnih zadetkov. Poskusi s krajšim naslovom.")
            LazyColumn(Modifier.weight(1f,fill=false).fillMaxWidth(),state=state) {
                items(results) { item ->
                    val checked = selected==item
                    Row(Modifier.fillMaxWidth().selectable(checked,role=Role.RadioButton) { selected=item }
                        .padding(vertical=14.dp)) {
                        RadioButton(checked,null,colors=RadioButtonDefaults.colors(
                            selectedColor=Color(0xffffbd59),unselectedColor=Color.LightGray))
                        Column(Modifier.padding(start=14.dp)) {
                            Text(item.title,color=Color(0xffffbd59),fontWeight=FontWeight.Bold)
                            Text(listOf(item.artist,item.album).filter { it.isNotBlank() }.joinToString(" · "),
                                fontSize=14.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                            Text(listOfNotNull(item.source,if (item.synced) "S časom" else "Brez časa",
                                if (item.duration>0) clock(item.duration) else null).joinToString(" · "),
                                fontSize=13.sp,color=Color.LightGray)
                            Text(item.lines.asSequence().map { it.words }.filter { it.isNotBlank() }
                                .take(if (checked) 8 else 2).joinToString("\n"),
                                Modifier.padding(top=6.dp),maxLines=if (checked) 8 else 2,overflow=TextOverflow.Ellipsis)
                        }
                    }
                    HorizontalDivider(color=Color.White.copy(alpha=.12f))
                }
            }
            Row(Modifier.padding(vertical=12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                TextButton(dismiss,Modifier.weight(1f),enabled=!saving) { Text("Prekliči",color=Color.White) }
                Button({ selected?.let(select) },Modifier.weight(1f),enabled=selected!=null && !saving,
                    colors=ButtonDefaults.buttonColors(containerColor=Color(0xffffbd59),contentColor=Color.Black,
                        disabledContentColor=Color.LightGray)) { Text("Izberi") }
            }
        }
    }
}
