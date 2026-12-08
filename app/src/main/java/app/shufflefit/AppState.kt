package app.shufflefit

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class Config(
    val mainMin: Int = 15,
    val warmMin: Int = 3,
    val coolMin: Int = 5,
    val workSec: Int = 40,
    val restSec: Int = 20,
    val hydrateEvery: Int = 5,   // minutes of main block between water breaks, 0 = off
    val hydrateSec: Int = 45,
    val holdSec: Int = 40,       // stretch hold per side
    val focus: String = "mixed", // mixed | core | upper | lower | cardio
    val dumbbells: Boolean = true,
    val bench: Boolean = true,
    val kettlebell: Boolean = true,
    val sandbag: Boolean = true,
    val lowImpact: Boolean = true,
    val avoidSpine: Set<String> = emptySet(), // flex | ext | twist | hinge
    val blocked: Set<String> = emptySet(),    // exercise ids the user never wants to see
    val sound: Boolean = true,
    val speech: Boolean = true,
    val vibrate: Boolean = true,
) {
    fun save(sp: SharedPreferences) {
        sp.edit()
            .putInt("mainMin", mainMin).putInt("warmMin", warmMin).putInt("coolMin", coolMin)
            .putInt("workSec", workSec).putInt("restSec", restSec)
            .putInt("hydrateEvery", hydrateEvery).putInt("hydrateSec", hydrateSec).putInt("holdSec", holdSec)
            .putString("focus", focus)
            .putBoolean("dumbbells", dumbbells).putBoolean("bench", bench).putBoolean("lowImpact", lowImpact)
            .putBoolean("kettlebell", kettlebell).putBoolean("sandbag", sandbag)
            .putStringSet("avoidSpine", avoidSpine).putStringSet("blocked", blocked)
            .putBoolean("sound", sound).putBoolean("speech", speech).putBoolean("vibrate", vibrate)
            .apply()
    }

    companion object {
        fun load(sp: SharedPreferences): Config {
            val d = Config()
            return Config(
                mainMin = sp.getInt("mainMin", d.mainMin), warmMin = sp.getInt("warmMin", d.warmMin),
                coolMin = sp.getInt("coolMin", d.coolMin), workSec = sp.getInt("workSec", d.workSec),
                restSec = sp.getInt("restSec", d.restSec), hydrateEvery = sp.getInt("hydrateEvery", d.hydrateEvery),
                hydrateSec = sp.getInt("hydrateSec", d.hydrateSec), holdSec = sp.getInt("holdSec", d.holdSec),
                focus = sp.getString("focus", d.focus) ?: d.focus,
                dumbbells = sp.getBoolean("dumbbells", d.dumbbells), bench = sp.getBoolean("bench", d.bench),
                kettlebell = sp.getBoolean("kettlebell", d.kettlebell), sandbag = sp.getBoolean("sandbag", d.sandbag),
                lowImpact = sp.getBoolean("lowImpact", d.lowImpact),
                avoidSpine = (sp.getStringSet("avoidSpine", emptySet()) ?: emptySet()).toSet(),
                blocked = (sp.getStringSet("blocked", emptySet()) ?: emptySet()).toSet(),
                sound = sp.getBoolean("sound", d.sound), speech = sp.getBoolean("speech", d.speech),
                vibrate = sp.getBoolean("vibrate", d.vibrate),
            )
        }
    }
}

data class HistoryEntry(val ts: Long, val seconds: Int, val exercises: Int, val kind: String, val early: Boolean)

class AppState(ctx: Context) {
    private val sp: SharedPreferences = ctx.getSharedPreferences("shufflefit", Context.MODE_PRIVATE)

    var cfg by mutableStateOf(Config.load(sp))
        private set
    var back by mutableStateOf(loadBack())
        private set
    var history by mutableStateOf(loadHistory())
        private set

    fun update(f: (Config) -> Config) {
        cfg = f(cfg)
        cfg.save(sp)
    }

    // ---- daily "how is your back" check-in: good | stiff | flare
    private fun today(): String = LocalDate.now().toString()

    private fun loadBack(): String =
        if (sp.getString("backDate", "") == today()) sp.getString("backVal", "good") ?: "good" else "good"

    fun chooseBack(v: String) {
        back = v
        sp.edit().putString("backDate", today()).putString("backVal", v).apply()
    }

    // ---- history
    private fun loadHistory(): List<HistoryEntry> {
        val raw = sp.getString("history", "[]") ?: "[]"
        val arr = JSONArray(raw)
        return List(arr.length()) {
            val o = arr.getJSONObject(it)
            HistoryEntry(o.getLong("ts"), o.getInt("sec"), o.getInt("n"), o.getString("kind"), o.optBoolean("early"))
        }
    }

    fun addHistory(e: HistoryEntry) {
        history = (history + e).takeLast(500)
        val arr = JSONArray()
        history.forEach {
            arr.put(JSONObject().put("ts", it.ts).put("sec", it.seconds).put("n", it.exercises).put("kind", it.kind).put("early", it.early))
        }
        sp.edit().putString("history", arr.toString()).apply()
    }

    var lastIds: Set<String>
        get() = (sp.getString("lastIds", "") ?: "").split(",").filter { it.isNotBlank() }.toSet()
        set(v) { sp.edit().putString("lastIds", v.joinToString(",")).apply() }

    fun streakDays(): Int {
        val zone = ZoneId.systemDefault()
        val days = history.map { Instant.ofEpochMilli(it.ts).atZone(zone).toLocalDate() }.toSet()
        var d = LocalDate.now()
        if (d !in days) d = d.minusDays(1)
        var n = 0
        while (d in days) { n++; d = d.minusDays(1) }
        return n
    }
}

object App {
    lateinit var state: AppState
        private set

    fun init(ctx: Context) {
        if (!::state.isInitialized) state = AppState(ctx.applicationContext)
        Library.load(ctx.applicationContext)
    }
}

/** Applies today's back check-in to the saved settings without changing them permanently. */
fun effectiveConfig(cfg: Config, back: String): Config = when (back) {
    "stiff" -> cfg.copy(warmMin = maxOf(cfg.warmMin, 5), coolMin = maxOf(cfg.coolMin, 7), lowImpact = true)
    "flare" -> cfg.copy(mainMin = 0, warmMin = 4, coolMin = 8, lowImpact = true)
    else -> cfg
}
