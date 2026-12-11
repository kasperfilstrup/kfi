package app.shufflefit

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

enum class Kind { GET_READY, WORK, REST, HYDRATE }

class PlanItem(val exercise: Exercise, val phase: String)

/**
 * One timed step. For WORK, [exercise] is the exercise being done. For REST / HYDRATE / GET_READY it
 * is the exercise coming next, so the pause screen can show what is up.
 */
class Step(
    val kind: Kind,
    val seconds: Int,
    val exercise: Exercise,
    val phase: String,
    val switchAt: Int = -1,
    val note: String? = null,
    val index: Int = 0,
)

/** One piece of gear to have ready, and the exercises that use it. */
class Need(val label: String, val usedIn: List<String>)

class Session(val items: List<PlanItem>, val steps: List<Step>) {
    val totalSeconds: Int get() = steps.sumOf { it.seconds }
    val exerciseCount: Int get() = items.size
}

object Planner {
    const val GET_READY_SEC = 10
    const val WARM_WORK = 30
    const val WARM_REST = 5
    const val STRETCH_REST = 8
    const val PHASE_BREAK = 10

    val phaseName = mapOf("warmup" to "Warm-up", "main" to "Workout", "cooldown" to "Stretching")

    private fun focusOk(focus: String, e: Exercise) = when (focus) {
        "core" -> e.group == "core" || e.group == "back"
        "upper" -> e.group == "upper"
        "lower" -> e.group == "lower"
        "cardio" -> e.group == "full" || e.group == "cardio"
        else -> true
    }

    fun pool(cfg: Config, phase: String): List<Exercise> = Library.all.filter { e ->
        phase in e.phases &&
            e.id !in cfg.blocked &&
            (cfg.dumbbells || "dumbbell" !in e.equip) &&
            (cfg.bench || "bench" !in e.equip) &&
            (cfg.kettlebell || "kettlebell" !in e.equip) &&
            (cfg.sandbag || "sandbag" !in e.equip) &&
            (!cfg.lowImpact || e.impact <= 1) &&
            e.spine.none { it in cfg.avoidSpine } &&
            (phase != "main" || focusOk(cfg.focus, e))
    }

    private fun mainSlots(cfg: Config): Int {
        if (cfg.mainMin <= 0) return 0
        val budget = cfg.mainMin * 60
        val slot = cfg.workSec + cfg.restSec
        var t = 0
        var n = 0
        var since = 0
        while (t + slot / 2 <= budget) {
            t += cfg.workSec
            since += cfg.workSec
            n++
            if (cfg.hydrateEvery > 0 && since >= cfg.hydrateEvery * 60) {
                t += cfg.hydrateSec
                since = 0
            } else {
                t += cfg.restSec
                since += cfg.restSec
            }
        }
        return max(1, n)
    }

    /** Next exercise from [bag], preferring variety: different group from the last two, not in the last session. */
    private fun pickNext(bag: List<Exercise>, history: List<Exercise>, lastIds: Set<String>, rnd: Random): Exercise {
        val prev = history.lastOrNull()
        val prev2 = history.getOrNull(history.size - 2)
        return bag.minByOrNull { e ->
            var s = rnd.nextFloat() * 0.6f
            if (prev != null) {
                if (e.id == prev.id) s += 10f
                if (e.group == prev.group) s += 3f
                if (e.floor == prev.floor) s -= 0.5f
            }
            if (prev2 != null && e.group == prev2.group) s += 1.5f
            if (e.id in lastIds) s += 2f
            s
        }!!
    }

    private fun pickVaried(pool: List<Exercise>, n: Int, lastIds: Set<String>, rnd: Random): List<Exercise> {
        if (pool.isEmpty() || n <= 0) return emptyList()
        val out = mutableListOf<Exercise>()
        var bag = mutableListOf<Exercise>()
        repeat(n) {
            if (bag.isEmpty()) bag = pool.toMutableList()
            val e = pickNext(bag, out, lastIds, rnd)
            bag.remove(e)
            out += e
        }
        return out
    }

    fun plan(cfg: Config, lastIds: Set<String>, rnd: Random = Random.Default): List<PlanItem> {
        val out = mutableListOf<PlanItem>()

        if (cfg.warmMin > 0) {
            val pool = pool(cfg, "warmup")
            val n = min(pool.size, max(1, cfg.warmMin * 60 / (WARM_WORK + WARM_REST)))
            val picked = pickVaried(pool, n, emptySet(), rnd)
            val ordered = picked.sortedWith(compareBy({ if (it.id == "marchwarm") 0 else 1 }, { it.posRank }))
            ordered.forEach { out += PlanItem(it, "warmup") }
        }

        val mainN = mainSlots(cfg)
        if (mainN > 0) {
            pickVaried(pool(cfg, "main"), mainN, lastIds, rnd).forEach { out += PlanItem(it, "main") }
        }

        if (cfg.coolMin > 0) {
            val bag = pool(cfg, "cooldown").toMutableList()
            val budget = cfg.coolMin * 60
            val picked = mutableListOf<Exercise>()
            var t = 0
            while (bag.isNotEmpty() && t < budget) {
                val e = pickNext(bag, picked, emptySet(), rnd)
                val dur = cfg.holdSec * (if (e.sides) 2 else 1) + STRETCH_REST
                if (picked.isNotEmpty() && t + dur - budget > dur / 2) break
                picked += e
                t += dur
                bag.remove(e)
            }
            // stand -> kneel -> floor, so you get down once and finish lying on the floor
            picked.sortedBy { it.posRank }.forEach { out += PlanItem(it, "cooldown") }
        }
        return out
    }

    /** A different exercise for the same slot, or null when nothing else qualifies. */
    fun replacement(cfg: Config, item: PlanItem, items: List<PlanItem>, rnd: Random = Random.Default): Exercise? {
        val used = items.filter { it.phase == item.phase }.map { it.exercise.id }.toSet()
        val options = pool(cfg, item.phase).filter { it.id !in used }
        return options.randomOrNull(rnd)
    }

    fun steps(cfg: Config, items: List<PlanItem>): List<Step> {
        if (items.isEmpty()) return emptyList()
        val steps = mutableListOf<Step>()
        steps += Step(Kind.GET_READY, GET_READY_SEC, items[0].exercise, items[0].phase, note = "Get ready", index = 0)
        var since = 0
        for ((i, item) in items.withIndex()) {
            val e = item.exercise
            val work = workSeconds(cfg, item)
            steps += Step(Kind.WORK, work, e, item.phase, switchAt = if (e.sides) work / 2 else -1, index = i)
            if (item.phase == "main") since += work

            val next = items.getOrNull(i + 1) ?: break
            val phaseChange = next.phase != item.phase
            val rest = when {
                phaseChange -> PHASE_BREAK
                item.phase == "warmup" -> WARM_REST
                item.phase == "main" -> cfg.restSec
                else -> STRETCH_REST
            }
            val hydrate = !phaseChange && item.phase == "main" && cfg.hydrateEvery > 0 && since >= cfg.hydrateEvery * 60
            val note = if (phaseChange) "${phaseName[item.phase]} done. ${phaseName[next.phase]} next" else null
            if (hydrate) {
                steps += Step(Kind.HYDRATE, cfg.hydrateSec, next.exercise, next.phase, note = "Water break", index = i + 1)
                since = 0
            } else {
                steps += Step(Kind.REST, rest, next.exercise, next.phase, note = note, index = i + 1)
                if (item.phase == "main") since += rest
            }
        }
        return steps
    }

    fun workSeconds(cfg: Config, item: PlanItem): Int = when (item.phase) {
        "warmup" -> WARM_WORK
        "main" -> cfg.workSec
        else -> cfg.holdSec * (if (item.exercise.sides) 2 else 1)
    }

    fun build(cfg: Config, items: List<PlanItem>) = Session(items, steps(cfg, items))

    fun refs(items: List<PlanItem>) = items.map { ItemRef(it.exercise.id, it.phase) }

    /**
     * Turns a stored plan back into items. Exercises that were removed from the library or that you have
     * hidden since are dropped. [skipMain] leaves out the workout block (a flaring back day).
     */
    fun fromRefs(refs: List<ItemRef>, cfg: Config, skipMain: Boolean = false): List<PlanItem> =
        refs.mapNotNull { r ->
            if (r.id in cfg.blocked || (skipMain && r.phase == "main")) return@mapNotNull null
            Library.byId(r.id)?.let { PlanItem(it, r.phase) }
        }

    /** Gear needed anywhere in the session, so nothing has to be fetched mid-workout. */
    fun needs(items: List<PlanItem>, steps: List<Step>): List<Need> {
        val order = listOf("Exercise mat", "Dumbbells", "Kettlebell (8–10 kg)", "Sandbag (12–15 kg)", "Back extension bench", "Strap or towel", "Free wall space", "Water bottle")
        val used = order.associateWith { mutableListOf<String>() }
        fun add(label: String, e: Exercise) {
            val l = used.getValue(label)
            if (e.name !in l) l += e.name
        }
        for (item in items) {
            val e = item.exercise
            if (e.floor || e.anim.props.any { it.k == "mat" }) add("Exercise mat", e)
            if ("dumbbell" in e.equip) add("Dumbbells", e)
            if ("kettlebell" in e.equip) add("Kettlebell (8–10 kg)", e)
            if ("sandbag" in e.equip) add("Sandbag (12–15 kg)", e)
            if ("bench" in e.equip || e.anim.props.any { it.k == "bench" }) add("Back extension bench", e)
            if (e.anim.strap) add("Strap or towel", e)
            if (e.anim.props.any { it.k == "wall" }) add("Free wall space", e)
        }
        if (steps.any { it.kind == Kind.HYDRATE }) used.getValue("Water bottle") += "Water breaks"
        return order.mapNotNull { label -> used.getValue(label).takeIf { it.isNotEmpty() }?.let { Need(label, it) } }
    }
}
