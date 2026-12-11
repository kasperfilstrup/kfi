package app.shufflefit

import android.content.Context
import android.content.SharedPreferences
import java.io.File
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

    fun toJson(): JSONObject = JSONObject()
        .put("mainMin", mainMin).put("warmMin", warmMin).put("coolMin", coolMin)
        .put("workSec", workSec).put("restSec", restSec)
        .put("hydrateEvery", hydrateEvery).put("hydrateSec", hydrateSec).put("holdSec", holdSec)
        .put("focus", focus)
        .put("dumbbells", dumbbells).put("bench", bench).put("kettlebell", kettlebell).put("sandbag", sandbag)
        .put("lowImpact", lowImpact)
        .put("avoidSpine", JSONArray(avoidSpine.toList())).put("blocked", JSONArray(blocked.toList()))
        .put("sound", sound).put("speech", speech).put("vibrate", vibrate)

    companion object {
        /** Reads settings from a backup. Missing keys fall back to defaults and values are clamped to the ranges the sliders allow. */
        fun fromJson(o: JSONObject): Config {
            val d = Config()
            fun strs(k: String): Set<String> = o.optJSONArray(k)?.let { a -> (0 until minOf(a.length(), 2000)).map { a.optString(it) }.filter { it.isNotBlank() && it.length <= 64 }.toSet() } ?: emptySet()
            val focus = o.optString("focus", d.focus).takeIf { it in setOf("mixed", "core", "upper", "lower", "cardio") } ?: d.focus
            return Config(
                mainMin = o.optInt("mainMin", d.mainMin).coerceIn(0, 60), warmMin = o.optInt("warmMin", d.warmMin).coerceIn(0, 10),
                coolMin = o.optInt("coolMin", d.coolMin).coerceIn(0, 15), workSec = o.optInt("workSec", d.workSec).coerceIn(20, 90),
                restSec = o.optInt("restSec", d.restSec).coerceIn(10, 45), hydrateEvery = o.optInt("hydrateEvery", d.hydrateEvery).coerceIn(0, 10),
                hydrateSec = o.optInt("hydrateSec", d.hydrateSec).coerceIn(10, 120), holdSec = o.optInt("holdSec", d.holdSec).coerceIn(20, 60),
                focus = focus,
                dumbbells = o.optBoolean("dumbbells", d.dumbbells), bench = o.optBoolean("bench", d.bench),
                kettlebell = o.optBoolean("kettlebell", d.kettlebell), sandbag = o.optBoolean("sandbag", d.sandbag),
                lowImpact = o.optBoolean("lowImpact", d.lowImpact),
                avoidSpine = strs("avoidSpine").filter { it in setOf("flex", "ext", "twist", "hinge") }.toSet(),
                blocked = strs("blocked"),
                sound = o.optBoolean("sound", d.sound), speech = o.optBoolean("speech", d.speech), vibrate = o.optBoolean("vibrate", d.vibrate),
            )
        }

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
    val back: String = "",                  // the day's check-in when the workout ran: good | stiff | flare, "" on older entries
    val skipped: List<String> = emptyList(), // exercises skipped during the session
) {
    fun toJson(): JSONObject = JSONObject().put("ts", ts).put("sec", seconds).put("n", exercises).put("kind", kind)
        .put("early", early).put("ids", JSONArray(ids)).put("felt", felt).put("ph", JSONArray(phases))
        .put("back", back).put("skip", JSONArray(skipped))

    /** The exercises done, with their part of the session, ready to be saved as a favourite. */
    fun refs(): List<ItemRef> = ids.mapIndexedNotNull { i, id ->
        val e = Library.byId(id) ?: return@mapIndexedNotNull null
        val phase = phases.getOrNull(i) ?: if ("main" in e.phases) "main" else e.phases.firstOrNull() ?: return@mapIndexedNotNull null
        ItemRef(id, phase)
    }
}

private fun JSONArray?.strings(max: Int = 500): List<String> =
    if (this == null) emptyList() else (0 until minOf(length(), max)).map { optString(it) }.filter { it.isNotBlank() && it.length <= 64 }

/** Reads one history entry, or null if it makes no sense. Older versions stored fewer fields; those get defaults. */
fun historyFromJson(o: JSONObject): HistoryEntry? {
    val ts = o.optLong("ts", 0L)
    if (ts <= 0L) return null
    val ids = o.optJSONArray("ids").strings()
    val ph = o.optJSONArray("ph").strings()
    return HistoryEntry(
        ts, o.optInt("sec", 0).coerceIn(0, 86400), o.optInt("n", 0).coerceIn(0, 1000),
        o.optString("kind", "full").takeIf { it == "full" || it == "mobility" } ?: "full", o.optBoolean("early"),
        ids = ids, felt = o.optString("felt", "").takeIf { it in setOf("good", "soso", "sore") } ?: "",
        phases = if (ph.size == ids.size) ph else emptyList(),
        back = o.optString("back", "").takeIf { it in setOf("good", "stiff", "flare") } ?: "",
        skipped = o.optJSONArray("skip").strings(),
    )
}

fun refsToJson(items: List<ItemRef>) = JSONArray().also { a ->
    items.forEach { a.put(JSONObject().put("id", it.id).put("p", it.phase)) }
}

fun refsFromJson(a: JSONArray?): List<ItemRef> =
    if (a == null) emptyList() else (0 until minOf(a.length(), 500)).mapNotNull {
        val o = a.optJSONObject(it) ?: return@mapNotNull null
        val id = o.optString("id"); val p = o.optString("p")
        if (id.isBlank() || id.length > 64 || p !in setOf("warmup", "main", "cooldown")) null else ItemRef(id, p)
    }

/** An exercise in a stored plan: just its id and which part of the session it belongs to. */
data class ItemRef(val id: String, val phase: String)

data class Favourite(val id: Long, val name: String, val items: List<ItemRef>)

/** A workout that was running when the app or phone was killed. [index] is the step it was on. */
class SavedRun(val steps: List<Step>, val index: Int, val savedAt: Long)

/** An exercise that keeps showing up in sessions that ended with a sore back. */
class SoreFlag(val exercise: Exercise, val sore: Int, val rated: Int)

class AppState(ctx: Context) {
    internal val appCtx: Context = ctx.applicationContext
    private val sp: SharedPreferences = ctx.getSharedPreferences("shufflefit", Context.MODE_PRIVATE)
    private val historyFile = File(appCtx.filesDir, "history.json") // must come before `history` below, which reads it

    var cfg by mutableStateOf(Config.load(sp))
        private set
    var back by mutableStateOf(loadBack())
        private set
    var history by mutableStateOf(loadHistory())
        private set

    fun update(f: (Config) -> Config) {
        cfg = f(cfg)
        cfg.save(sp)
        Backup.markDirty()
    }

    // ---- daily "how is your back" check-in: good | stiff | flare
    private fun today(): String = LocalDate.now().toString()

    private fun loadBack(): String =
        if (sp.getString("backDate", "") == today()) sp.getString("backVal", "good") ?: "good" else "good"

    /** True when today's check-in was actually answered (otherwise [back] is just the default). */
    fun backAnsweredToday(): Boolean = sp.getString("backDate", "") == today()

    fun chooseBack(v: String) {
        back = v
        sp.edit().putString("backDate", today()).putString("backVal", v).apply()
    }

    // ---- history: one JSON file, no size cap (a session is a few hundred bytes)
    private fun loadHistory(): List<HistoryEntry> {
        try {
            if (historyFile.exists()) {
                val arr = JSONArray(historyFile.readText())
                return (0 until arr.length()).mapNotNull { historyFromJson(arr.getJSONObject(it)) }
            }
            // Versions up to 0.1.4 kept history in the preferences (capped at 500 entries): move it over once.
            val legacy = sp.getString("history", null) ?: return emptyList()
            val arr = JSONArray(legacy)
            val list = (0 until arr.length()).mapNotNull { historyFromJson(arr.getJSONObject(it)) }
            writeHistory(list)
            sp.edit().remove("history").apply()
            return list
        } catch (_: Exception) {
            return emptyList()
        }
    }

    private fun writeHistory(list: List<HistoryEntry>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        val tmp = File(appCtx.filesDir, "history.json.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(historyFile)) { historyFile.delete(); tmp.renameTo(historyFile) }
    }

    private fun saveHistory() {
        writeHistory(history)
        Backup.markDirty()
    }

    fun addHistory(e: HistoryEntry) {
        history = history + e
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
        Backup.markDirty()
    }

    // ---- last workout and favourites
    var lastPlan by mutableStateOf(refsFromJson(sp.getString("lastPlan", null)?.let { JSONArray(it) }))
        private set

    fun saveLastPlan(items: List<ItemRef>) {
        lastPlan = items
        sp.edit().putString("lastPlan", refsToJson(items).toString()).apply()
        Backup.markDirty()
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
        Backup.markDirty()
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

    // ---- backup folder (see Backup.kt)
    var backupUri by mutableStateOf(sp.getString("backupUri", null))
        private set
    var backupAt by mutableStateOf(sp.getLong("backupAt", 0L))
        private set
    var backupError by mutableStateOf<String?>(null)
        private set

    fun setBackupFolder(uri: String?) {
        backupUri = uri
        backupError = null
        sp.edit().apply { if (uri == null) remove("backupUri").remove("backupAt") else putString("backupUri", uri) }.apply()
        if (uri == null) backupAt = 0L
    }

    fun noteBackup(ok: Boolean, error: String?) {
        if (ok) { backupAt = System.currentTimeMillis(); sp.edit().putLong("backupAt", backupAt).apply() }
        backupError = if (ok) null else error
    }

    /** Replaces everything on this phone with the contents of a backup. */
    fun replaceAll(p: Backup.Parsed) {
        cfg = p.settings
        cfg.save(sp)
        history = p.history
        writeHistory(history)
        favourites = p.favourites
        val favArr = JSONArray()
        favourites.forEach { favArr.put(JSONObject().put("id", it.id).put("name", it.name).put("items", refsToJson(it.items))) }
        sp.edit().putString("favs", favArr.toString()).apply()
        lastPlan = p.lastPlan
        sp.edit().putString("lastPlan", refsToJson(lastPlan).toString()).apply()
        dismissedFlags = p.dismissedFlags
        sp.edit().putStringSet("dismissedFlags", dismissedFlags).apply()
        clearRun()
    }

    fun favouritesJson(): JSONArray = JSONArray().also { a ->
        favourites.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("items", refsToJson(it.items))) }
    }

}

private const val RUN_EXPIRY_MS = 6 * 60 * 60 * 1000L

object App {
    lateinit var state: AppState
        private set

    fun stateOrNull(): AppState? = if (::state.isInitialized) state else null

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
