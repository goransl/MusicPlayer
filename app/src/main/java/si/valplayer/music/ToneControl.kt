package si.valplayer.music

import android.content.Context
import android.media.audiofx.Equalizer
import androidx.compose.runtime.*

class ToneControl(context: Context) {
    private val prefs = context.getSharedPreferences("equalizer", Context.MODE_PRIVATE)
    private var effect: Equalizer? = null
    private var session = 0
    var bands by mutableStateOf<List<Int>>(emptyList())
        private set
    var levels by mutableStateOf<List<Int>>(emptyList())
        private set
    var enabled by mutableStateOf(false)
        private set
    var range = -1500f..1500f
        private set

    fun attach(id: Int) {
        release()
        session = id
        if (prefs.getBoolean("enabled",false)) prepare()
    }

    private fun release() {
        runCatching { effect?.release() }
        effect = null
        bands = emptyList()
        enabled = false
    }

    fun prepare() {
        if (session <= 0 || effect != null) return
        runCatching {
            val eq = Equalizer(0,session)
            effect = eq
            val limits = eq.bandLevelRange
            require(limits[0] < limits[1] && eq.numberOfBands > 0)
            range = limits[0].toFloat()..limits[1].toFloat()
            bands = List(eq.numberOfBands.toInt()) { eq.getCenterFreq(it.toShort()) / 1000 }
            levels = bands.mapIndexed { i,hz ->
                val level = prefs.getInt("hz$hz",0).coerceIn(limits[0].toInt(),limits[1].toInt())
                eq.setBandLevel(i.toShort(),level.toShort())
                level
            }
            enable(prefs.getBoolean("enabled",false))
        }.onFailure { release() }
    }

    fun enable(on: Boolean) {
        val eq = effect ?: return
        runCatching {
            check(eq.setEnabled(on) == 0)
            enabled = on
            prefs.edit().putBoolean("enabled",on).apply()
        }.onFailure { release() }
    }

    fun adjust(index: Int, level: Int) {
        val eq = effect ?: return
        runCatching {
            eq.setBandLevel(index.toShort(),level.toShort())
            levels = levels.toMutableList().apply { set(index,level) }
            prefs.edit().putInt("hz"+bands[index],level).apply()
        }.onFailure { release() }
    }
}
