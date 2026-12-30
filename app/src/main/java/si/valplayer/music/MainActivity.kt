package si.valplayer.music

import android.content.ComponentName
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private val app get() = application as ValApp
    private var disconnect: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = when (app.appearance) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
            val colors = if (dark) darkColorScheme(primary = Color(0xFF91F1C9),
                onPrimary = Color(0xFF073C31), primaryContainer = Color(0xFF194E44),
                onPrimaryContainer = Color(0xFFB3FFE1), surface = Color(0xFF101A1C),
                background = Color(0xFF101A1C), surfaceContainer = Color(0xFF1B292B),
                secondaryContainer = Color(0xFF314946), onSecondaryContainer = Color(0xFFBCFADE))
            else lightColorScheme(primary = Color(0xFF006B55), onPrimary = Color.White,
                primaryContainer = Color(0xFFB4F5DB), onPrimaryContainer = Color(0xFF073D31),
                surface = Color(0xFFF7FAF7), background = Color(0xFFF7FAF7),
                surfaceContainer = Color(0xFFE9F2EE), secondaryContainer = Color(0xFFD4EEE4),
                onSecondaryContainer = Color(0xFF174E42))
            MaterialTheme(colorScheme = colors) {
                Surface { Home(app) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.checkAccess()
        val token = SessionToken(this,ComponentName(this,MusicService::class.java))
        val future = MediaController.Builder(this,token).buildAsync()
        future.addListener({
            if (!future.isCancelled) runCatching { future.get() }.onFailure {
                app.message("Povezava s predvajalnikom ni uspela. Znova odpri aplikacijo.")
            }
        },ContextCompat.getMainExecutor(this))
        disconnect = { MediaController.releaseFuture(future) }
    }

    override fun onStop() {
        disconnect?.invoke()
        disconnect = null
        super.onStop()
    }
}
