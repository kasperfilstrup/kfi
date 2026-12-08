package app.shufflefit

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Pose(
    val h: FloatArray, val t: Float, val hd: Float,
    val hn: FloatArray, val hf: FloatArray,
    val fn: FloatArray, val ff: FloatArray,
    val sp: Float, val d: Float,
)

class Prop(val k: String, val x: Float, val x0: Float, val x1: Float)

class Anim(
    val period: Float, val bendArm: Int, val bendLeg: Int, val db: Boolean, val strap: Boolean,
    val props: List<Prop>, val cam: FloatArray, val poses: List<Pose>,
    val load: String = "", val lo: FloatArray? = null,
)

class Exercise(
    val id: String, val name: String, val phases: Set<String>, val group: String,
    val equip: Set<String>, val impact: Int, val spine: Set<String>,
    val hold: Boolean, val sides: Boolean, val level: Int, val floor: Boolean, val pos: String,
    val cue: String, val tips: List<String>, val anim: Anim,
) {
    val posRank: Int get() = when (pos) { "stand" -> 0; "kneel" -> 1; else -> 2 }
}

private fun JSONArray.floats(n: Int): FloatArray =
    FloatArray(n) { i -> if (i < length()) getDouble(i).toFloat() else 0f }

private fun JSONArray.strings(): List<String> = List(length()) { getString(it) }

private fun parsePose(o: JSONObject): Pose {
    val t = o.getDouble("t").toFloat()
    val hn = o.getJSONArray("hn").floats(2)
    val fn = o.getJSONArray("fn").floats(3)
    return Pose(
        h = o.getJSONArray("h").floats(2),
        t = t,
        hd = if (o.has("hd")) o.getDouble("hd").toFloat() else t,
        hn = hn,
        hf = if (o.has("hf")) o.getJSONArray("hf").floats(2) else hn,
        fn = fn,
        ff = if (o.has("ff")) o.getJSONArray("ff").floats(3) else fn,
        sp = o.optDouble("sp", 0.0).toFloat(),
        d = o.optDouble("d", 1.0).toFloat(),
    )
}

private fun parseAnim(o: JSONObject): Anim {
    val props = o.getJSONArray("props")
    val poses = o.getJSONArray("poses")
    return Anim(
        period = o.getDouble("period").toFloat(),
        bendArm = o.getInt("bendArm"),
        bendLeg = o.getInt("bendLeg"),
        db = o.getBoolean("db"),
        strap = o.getBoolean("strap"),
        props = List(props.length()) {
            val p = props.getJSONObject(it)
            Prop(p.getString("k"), p.optDouble("x", 0.0).toFloat(), p.optDouble("x0", -1.0).toFloat(), p.optDouble("x1", 1.0).toFloat())
        },
        cam = o.getJSONArray("cam").floats(4),
        poses = List(poses.length()) { parsePose(poses.getJSONObject(it)) },
        load = o.optString("load", ""),
        lo = if (o.has("lo")) o.getJSONArray("lo").floats(2) else null,
    )
}

private fun parseExercise(o: JSONObject) = Exercise(
    id = o.getString("id"),
    name = o.getString("name"),
    phases = o.getJSONArray("phases").strings().toSet(),
    group = o.getString("group"),
    equip = o.getJSONArray("equip").strings().toSet(),
    impact = o.getInt("impact"),
    spine = o.getJSONArray("spine").strings().toSet(),
    hold = o.getString("mode") == "hold",
    sides = o.getBoolean("sides"),
    level = o.getInt("level"),
    floor = o.getBoolean("floor"),
    pos = o.getString("pos"),
    cue = o.getString("cue"),
    tips = o.getJSONArray("tips").strings(),
    anim = parseAnim(o.getJSONObject("anim")),
)

object Library {
    var all: List<Exercise> = emptyList()
        private set

    fun load(ctx: Context) {
        if (all.isNotEmpty()) return
        val text = ctx.assets.open("exercises.json").bufferedReader().use { it.readText() }
        val arr = JSONObject(text).getJSONArray("exercises")
        all = List(arr.length()) { parseExercise(arr.getJSONObject(it)) }
    }

    fun byId(id: String): Exercise? = all.firstOrNull { it.id == id }
}
