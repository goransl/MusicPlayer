package si.valplayer.music

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

internal fun Song.item(): MediaItem {
    val builder = MediaItem.Builder().setMediaId(key).setUri(uri).setTag(this)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setArtist(artist)
            .setAlbumTitle(album).setAlbumArtist(albumArtist).setTrackNumber(number).build())
    if (cue) {
        val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start)
        end?.let { clip.setEndPositionMs(it) }
        builder.setClippingConfiguration(clip.build())
    }
    return builder.build()
}

@androidx.annotation.OptIn(UnstableApi::class)
class MusicService : MediaSessionService(), Player.Listener {
    private val app get() = application as ValApp
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private var loaded = false
    private var deadline = 0L
    var secondsLeft by mutableLongStateOf(0)
        private set
    var queue by mutableStateOf<List<Song>>(emptyList())
        private set
    var index by mutableIntStateOf(0)
        private set
    var active by mutableStateOf(false)
        private set
    var position by mutableLongStateOf(0)
        private set
    var duration by mutableLongStateOf(0)
        private set
    var repeatMode by mutableIntStateOf(0)
        private set
    var shuffle by mutableStateOf(false)
        private set
    val current get() = queue.getOrNull(index)
    val tone by lazy { ToneControl(this) }

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        tone.attach(audioSessionId)
    }

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL).build()
        val open = PendingIntent.getActivity(this,0,Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this,player).setSessionActivity(open).build()
        scope.launch {
            snapshotFlow { app.ready }.first { it }
            val saved = app.resume
            player.repeatMode = saved.repeat.coerceIn(0,2)
            player.shuffleModeEnabled = saved.shuffle
            if (saved.queue.isNotEmpty()) {
                val i = saved.index.coerceIn(saved.queue.indices)
                player.setMediaItems(saved.queue.map { it.item() },i,saved.queue[i].position(saved.position))
            }
            loaded = true
            player.addListener(this@MusicService)
            tone.attach(player.audioSessionId)
            update(true)
            app.engine = this@MusicService
            var last = SystemClock.elapsedRealtime()
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                if (deadline > 0) {
                    secondsLeft = (deadline - now + 999).coerceAtLeast(0) / 1000
                    if (now >= deadline) {
                        deadline = 0
                        player.pause()
                    }
                }
                if (player.isPlaying) position = player.currentPosition.coerceAtLeast(0)
                if (now - last >= 5000) { persist(); last = now }
                delay(if (player.isPlaying) 300 else 800)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onEvents(player: Player, events: Player.Events) {
        update(events.contains(Player.EVENT_TIMELINE_CHANGED))
        persist()
    }

    private fun update(timelineChanged: Boolean) {
        if (timelineChanged) queue = List(player.mediaItemCount) {
            player.getMediaItemAt(it).localConfiguration!!.tag as Song
        }
        index = player.currentMediaItemIndex
        position = player.currentPosition.coerceAtLeast(0)
        duration = player.duration.takeIf { it > 0 } ?: current?.duration ?: 0
        repeatMode = player.repeatMode
        shuffle = player.shuffleModeEnabled
        active = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playerError == null
    }

    private fun persist() {
        if (loaded) app.rememberPlayback(Resume(queue,index,current?.position(position) ?: 0,repeatMode,shuffle))
    }

    override fun onPlayerError(error: PlaybackException) {
        player.pause()
        app.message("Posnetka ni mogoče predvajati. Preveri datoteko, obliko, dovoljenja ali kartico SD.")
    }

    fun play(songs: List<Song>, i: Int = 0) {
        if (i !in songs.indices) return
        player.setMediaItems(songs.map { it.item() }, i, 0)
        player.prepare()
        player.play()
    }

    fun toggle() {
        if (active) player.pause() else if (current != null) {
            if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition(index)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
    }

    fun select(i: Int) {
        if (i !in queue.indices) return
        player.seekToDefaultPosition(i)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }
    fun step(forward: Boolean) {
        val target = if (forward) player.nextMediaItemIndex else player.previousMediaItemIndex
        if (target != C.INDEX_UNSET) select(target)
        else if (!forward) seek(0)
    }
    fun seek(ms: Long) = player.seekTo(ms.coerceIn(0,(duration-1).coerceAtLeast(0)))
    fun cycle(): Int {
        val next = (player.repeatMode + 1) % 3
        player.repeatMode = next
        return next
    }
    fun random() { player.shuffleModeEnabled = !shuffle }
    fun remove(i: Int) { if (i in queue.indices) player.removeMediaItem(i) }
    fun move(i: Int, to: Int) { if (i in queue.indices && to in queue.indices) player.moveMediaItem(i,to) }

    fun insert(songs: List<Song>, next: Boolean) {
        if (songs.isEmpty()) return
        val at = if (next && queue.isNotEmpty()) index + 1 else queue.size
        val randomNext = next && shuffle && queue.isNotEmpty()
        val previousOrder = mutableListOf<Int>()
        if (randomNext) {
            val timeline = player.currentTimeline
            var i = timeline.getFirstWindowIndex(true)
            while (i != C.INDEX_UNSET) {
                previousOrder.add(if (i >= at) i + songs.size else i)
                i = timeline.getNextWindowIndex(i,Player.REPEAT_MODE_OFF,true)
            }
        }
        player.addMediaItems(at,songs.map { it.item() })
        if (randomNext) {
            previousOrder.addAll(previousOrder.indexOf(at-1)+1,List(songs.size) { at+it })
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(previousOrder.toIntArray(),System.nanoTime()))
        }
        app.message(if (next) "Dodano za trenutno skladbo." else "Dodano v čakalno vrsto.")
    }

    fun timer(minutes: Int) {
        secondsLeft = minutes * 60L
        deadline = if (minutes > 0) SystemClock.elapsedRealtime() + secondsLeft*1000 else 0
    }

    override fun onDestroy() {
        if (loaded) { update(false); persist() }
        scope.cancel()
        if (app.engine === this) app.engine = null
        player.removeListener(this)
        tone.attach(0)
        session.release()
        player.release()
        super.onDestroy()
    }
}
