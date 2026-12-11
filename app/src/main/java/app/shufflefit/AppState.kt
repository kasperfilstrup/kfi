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

/** felt: "" (not answered) | good | soso | sore. ids: the exercises actually done, in order. */
data class HistoryEntry(
    val ts: Long, val seconds: Int, val exercises: Int, val kind: String, val early: Boolean,
    val ids: List<String> = emptyList(), val felt: String = "",
    val phases: List<String> = emptyList(), // parallel to ids; empty on entries saved by older versions
) {
    /** The exercises done, with their part of the session, ready to be saved as a favourite. */
    fun refs(): List<ItemRef> = ids.mapIndexedNotNull { i, id ->
        val e = Library.byId(id) ?: return@mapIndexedNotNull null
        val phase = phases.getOrNull(i) ?: if ("main" in e.phases) "main" else e.phases.firstOrNull() ?: return@mapIndexedNotNull null
        ItemRef(id, phase)
    }
}

/** An exercise in a stored plan: just its id and which part of the session it belongs to. */
data class ItemRef(val id: String, val phase: String)

data class Favourite(val id: Long, val name: String, val items: List<ItemRef>)

/** A workout that was running when the app or phone was killed. [index] is the step it was on. */
class SavedRun(val steps: List<Step>, val index: Int, val savedAt: Long)

/** An exercise that keeps showing up in sessions that ended with a sore back. */
class SoreFlag(val exercise: Exercise, val sore: Int, val rated: Int)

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
            val ids = o.optJSONArray("ids")
            HistoryEntry(
                o.getLong("ts"), o.getInt("sec"), o.getInt("n"), o.getString("kind"), o.optBoolean("early"),
                ids = if (ids == null) emptyList() else List(ids.length()) { i -> ids.getString(i) },
                felt = o.optString("felt", ""),
                phases = o.optJSONArray("ph")?.let { a -> List(a.length()) { i -> a.getString(i) } } ?: emptyList(),
            )
        }
    }

    private fun saveHistory() {
        val arr = JSONArray()
        history.forEach {
            arr.put(
                JSONObject().put("ts", it.ts).put("sec", it.seconds).put("n", it.exercises).put("kind", it.kind)
                    .put("early", it.early).put("ids", JSONArray(it.ids)).put("felt", it.felt).put("ph", JSONArray(it.phases)),
            )
        }
        sp.edit().putString("history", arr.toString()).apply()
    }

    fun addHistory(e: HistoryEntry) {
        history = (history + e).takeLast(500)
        saveHistory()
    }

    /** "How did your back feel?" - can be answered right after a workout or later from the History tab. Tapping the same answer again clears it. */
    fun setFelt(ts: Long, felt: String) {
        history = history.map { if (it.ts == ts) it.copy(felt = if (it.felt == felt) "" else felt) else it }
        saveHistory()
    }

    /**
     * Main-block exercises that appear in at least two sore sessions and in most of the rated sessions they were part of.
     * Needs a few rated sessions before it says anything.
     */
    fun soreFlags(): List<SoreFlag> {
        val rated = history.filter { it.felt.isNotEmpty() && it.ids.isNotEmpty() }
        if (rated.size < 3) return emptyList()
        val soreCount = HashMap<String, Int>()
        val ratedCount = HashMap<String, Int>()
        for (h in rated) for (id in h.ids.toSet()) {
            ratedCount[id] = (ratedCount[id] ?: 0) + 1
            if (h.felt == "sore") soreCount[id] = (soreCount[id] ?: 0) + 1
        }
        return soreCount.mapNotNull { (id, sore) ->
            val e = Library.byId(id) ?: return@mapNotNull null
            val n = ratedCount.getValue(id)
            if ("main" !in e.phases || sore < 2 || sore * 10 < n * 6) return@mapNotNull null
            if (id in cfg.blocked || id in dismissedFlags) return@mapNotNull null
            SoreFlag(e, sore, n)
        }.sortedWith(compareByDescending<SoreFlag> { it.sore.toFloat() / it.rated }.thenByDescending { it.sore }).take(3)
    }

    var dismissedFlags by mutableStateOf((sp.getStringSet("dismissedFlags", emptySet()) ?: emptySet()).toSet())
        private set

    fun dismissFlag(id: String) {
        dismissedFlags = dismissedFlags + id
        sp.edit().putStringSet("dismissedFlags", dismissedFlags).apply()
    }

    // ---- last workout and favourites
    private fun refsToJson(items: List<ItemRef>) = JSONArray().also { a ->
        items.forEach { a.put(JSONObject().put("id", it.id).put("p", it.phase)) }
    }

    private fun refsFromJson(a: JSONArray?): List<ItemRef> =
        if (a == null) emptyList() else List(a.length()) { ItemRef(a.getJSONObject(it).getString("id"), a.getJSONObject(it).getString("p")) }

    var lastPlan by mutableStateOf(refsFromJson(sp.getString("lastPlan", null)?.let { JSONArray(it) }))
        private set

    fun saveLastPlan(items: List<ItemRef>) {
        lastPlan = items
        sp.edit().putString("lastPlan", refsToJson(items).toString()).apply()
    }

    var favourites by mutableStateOf(loadFavourites())
        private set

    private fun loadFavourites(): List<Favourite> {
        val arr = JSONArray(sp.getString("favs", "[]") ?: "[]")
        return List(arr.length()) {
            val o = arr.getJSONObject(it)
            Favourite(o.getLong("id"), o.getString("name"), refsFromJson(o.getJSONArray("items")))
        }
    }

    private fun saveFavourites() {
        val arr = JSONArray()
        favourites.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("items", refsToJson(it.items))) }
        sp.edit().putString("favs", arr.toString()).apply()
    }

    fun addFavourite(name: String, items: List<ItemRef>) {
        favourites = favourites + Favourite(System.currentTimeMillis(), name.trim().ifEmpty { "My workout" }, items)
        saveFavourites()
    }

    fun deleteFavourite(id: Long) {
        favourites = favourites.filter { it.id != id }
        saveFavourites()
    }

    // ---- resume an interrupted workout
    var savedRun by mutableStateOf<SavedRun?>(loadRun())
        private set

    private fun loadRun(): SavedRun? {
        val raw = sp.getString("runSteps", null) ?: return null
        val savedAt = sp.getLong("runTs", 0L)
        if (System.currentTimeMillis() - savedAt > RUN_EXPIRY_MS) { clearRun(); return null }
        return try {
            val arr = JSONArray(raw)
            val steps = List(arr.length()) {
                val o = arr.getJSONObject(it)
                Step(
                    Kind.valueOf(o.getString("k")), o.getInt("s"), Library.byId(o.getString("e")) ?: error("gone"),
                    o.getString("p"), o.getInt("sw"), if (o.has("n")) o.getString("n") else null, o.getInt("i"),
                )
            }
            if (steps.isEmpty()) null else SavedRun(steps, sp.getInt("runIdx", 0).coerceIn(0, steps.lastIndex), savedAt)
        } catch (_: Exception) {
            clearRun(); null
        }
    }

    fun beginRun(steps: List<Step>) {
        val arr = JSONArray()
        steps.forEach {
            val o = JSONObject().put("k", it.kind.name).put("s", it.seconds).put("e", it.exercise.id).put("p", it.phase)
                .put("sw", it.switchAt).put("i", it.index)
            if (it.note != null) o.put("n", it.note)
            arr.put(o)
        }
        sp.edit().putString("runSteps", arr.toString()).putInt("runIdx", 0).putLong("runTs", System.currentTimeMillis()).apply()
        savedRun = null
    }

    fun markRun(index: Int) {
        if (sp.contains("runSteps")) sp.edit().putInt("runIdx", index).putLong("runTs", System.currentTimeMillis()).apply()
    }

    fun clearRun() {
        sp.edit().remove("runSteps").remove("runIdx").remove("runTs").apply()
        savedRun = null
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

private const val RUN_EXPIRY_MS = 6 * 60 * 60 * 1000L

object App {
    lateinit var state: AppState
        private set

    fun init(ctx: Context) {
        Library.load(ctx.applicationContext) // before AppState: a saved workout is rebuilt from library ids
        if (!::state.isInitialized) state = AppState(ctx.applicationContext)
    }
}

/** Applies today's back check-in to the saved settings without changing them permanently. */
fun effectiveConfig(cfg: Config, back: String): Config = when (back) {
    "stiff" -> cfg.copy(warmMin = maxOf(cfg.warmMin, 5), coolMin = maxOf(cfg.coolMin, 7), lowImpact = true)
    "flare" -> cfg.copy(mainMin = 0, warmMin = 4, coolMin = 8, lowImpact = true)
    else -> cfg
}
