package app.shufflefit

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

class RunState(
    val steps: List<Step>,
    val index: Int,
    val remaining: Float,
    val paused: Boolean,
    val finished: Boolean,
    val endedEarly: Boolean,
    val elapsedTotal: Float,
    val totalSeconds: Int,
) {
    val step: Step get() = steps[index.coerceIn(0, steps.lastIndex)]
}

/** Process-wide handle between the UI and the foreground service that actually runs the timer. */
object WorkoutEngine {
    val state = MutableStateFlow<RunState?>(null)
    internal var runner: Runner? = null
    internal var pending: Pair<List<Step>, Config>? = null

    internal var pendingStart = 0

    /** Starts a workout, or with [startIndex] picks up a saved one at that step. */
    fun start(ctx: Context, steps: List<Step>, cfg: Config, startIndex: Int = 0) {
        if (steps.isEmpty()) return
        val from = startIndex.coerceIn(0, steps.lastIndex)
        if (startIndex == 0) {
            App.state.saveLastPlan(steps.filter { it.kind == Kind.WORK }.map { ItemRef(it.exercise.id, it.phase) })
            App.state.beginRun(steps)
        }
        pending = steps to cfg
        pendingStart = from
        state.value = RunState(
            steps, from, steps[from].seconds.toFloat(), false, false, false,
            steps.take(from).sumOf { it.seconds }.toFloat(), steps.sumOf { it.seconds },
        )
        ContextCompat.startForegroundService(ctx, Intent(ctx, WorkoutService::class.java))
    }

    fun togglePause() = runner?.togglePause()
    fun skip() = runner?.skip()
    fun back() = runner?.back()
    fun stop() = runner?.stop()

    /** Drops the exercise the screen is showing (the current one, or the one coming up during a break) and moves on. */
    fun skipExercise() = runner?.skipExercise()

    fun clear() {
        runner?.release()
        runner = null
        state.value = null
    }
}

/** Plays the cue sounds, speaks announcements and vibrates. Ducks other audio briefly instead of pausing it. */
class Cues(private val ctx: Context, private val cfg: Config) {
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(attrs).build()
    private val ids = HashMap<String, Int>()
    private val ready = HashSet<Int>()

    private val am = ctx.getSystemService(AudioManager::class.java)
    private var focusReq: AudioFocusRequest? = null
    private val handler = Handler(Looper.getMainLooper())
    private val abandon = Runnable {
        focusReq?.let { am?.abandonAudioFocusRequest(it) }
        focusReq = null
    }

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    @Suppress("DEPRECATION")
    private val vib: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    init {
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready += id }
        ids["start"] = pool.load(ctx, R.raw.start, 1)
        ids["end"] = pool.load(ctx, R.raw.end, 1)
        ids["tick"] = pool.load(ctx, R.raw.tick, 1)
        ids["hydrate"] = pool.load(ctx, R.raw.hydrate, 1)
        ids["switch"] = pool.load(ctx, R.raw.switch_side, 1)
        ids["done"] = pool.load(ctx, R.raw.done, 1)
        if (cfg.speech) {
            tts = TextToSpeech(ctx) { status ->
                val t = tts
                if (status == TextToSpeech.SUCCESS && t != null) {
                    // The announcements are English, so always use an English voice, whatever the phone's language is.
                    // If no English voice data is installed, stay silent rather than read English with a Danish voice.
                    val english = listOf(Locale.US, Locale.UK, Locale.ENGLISH).firstOrNull {
                        val r = t.isLanguageAvailable(it)
                        r >= TextToSpeech.LANG_AVAILABLE && t.setLanguage(it) >= TextToSpeech.LANG_AVAILABLE
                    }
                    if (english != null) {
                        t.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build(),
                        )
                        ttsReady = true
                    }
                }
            }
        }
    }

    private fun focus() {
        handler.removeCallbacks(abandon)
        if (focusReq == null && am != null) {
            val r = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener { _ -> }
                .build()
            am.requestAudioFocus(r)
            focusReq = r
        }
        handler.postDelayed(abandon, 3000)
    }

    private fun play(name: String, volume: Float = 1f) {
        if (!cfg.sound) return
        val id = ids[name] ?: return
        if (id !in ready) return
        focus()
        pool.play(id, volume, volume, 1, 0, 1f)
    }

    private fun buzz(vararg pattern: Long) {
        if (!cfg.vibrate) return
        vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, *pattern), -1))
    }

    fun start(soft: Boolean) { play("start", if (soft) 0.45f else 1f); buzz(70) }
    fun end(soft: Boolean) { play("end", if (soft) 0.45f else 1f); buzz(40, 60, 40) }
    fun tick() = play("tick", 0.8f)
    fun hydrate() { play("hydrate"); buzz(120) }
    fun switchSides() { play("switch"); buzz(60, 80, 60) }
    fun done() { play("done"); buzz(200, 100, 200) }

    fun speak(text: String) {
        if (!cfg.speech || !ttsReady) return
        focus()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cue")
    }

    fun release() {
        handler.removeCallbacks(abandon)
        abandon.run()
        tts?.stop()
        tts?.shutdown()
        tts = null
        pool.release()
    }
}

/** Walks through the steps using the monotonic clock, so it stays accurate in the background. */
class Runner(
    ctx: Context,
    private val steps: List<Step>,
    private val cfg: Config,
    private val scope: CoroutineScope,
    private val onDone: () -> Unit,
) {
    private val cues = Cues(ctx, cfg)
    private val starts = IntArray(steps.size).also {
        var s = 0
        for (i in steps.indices) { it[i] = s; s += steps[i].seconds }
    }
    private val total = steps.sumOf { it.seconds }

    private var index = 0
    private var stepStart = 0L
    private var pausedAt = 0L
    private var paused = false
    private var finished = false
    private var job: Job? = null
    private val fired = BooleanArray(4)
    private var switched = false
    private var lastPublish = 0L

    private fun now() = SystemClock.elapsedRealtime()

    fun begin(from: Int = 0) {
        enter(from.coerceIn(0, steps.lastIndex))
        job = scope.launch {
            while (isActive) {
                tick()
                delay(50)
            }
        }
    }

    /** [trim] seconds are treated as already used up, so a break after a skipped exercise doesn't run in full. */
    private fun enter(i: Int, trim: Int = 0) {
        index = i
        stepStart = now() - trim * 1000L
        App.state.markRun(i)
        if (paused) pausedAt = stepStart
        fired.fill(false)
        switched = false
        val s = steps[i]
        val soft = s.phase == "cooldown"
        when (s.kind) {
            Kind.GET_READY -> cues.speak("Get ready. First up: ${s.exercise.name}")
            Kind.WORK -> cues.start(soft)
            Kind.REST -> {
                cues.end(soft)
                cues.speak((s.note?.let { "$it. " } ?: "") + "Next: ${s.exercise.name}")
            }
            Kind.HYDRATE -> {
                cues.hydrate()
                cues.speak("Water break. Next: ${s.exercise.name}")
            }
        }
        publish(true)
    }

    private fun elapsedInStep(): Float = ((if (paused) pausedAt else now()) - stepStart) / 1000f

    private fun tick() {
        if (paused || finished) return
        val st = steps[index]
        val el = elapsedInStep()
        val rem = st.seconds - el
        if (st.kind != Kind.WORK) {
            for (n in 3 downTo 1) {
                if (rem <= n && !fired[n]) {
                    fired[n] = true
                    if (st.seconds > n) cues.tick()
                }
            }
        }
        if (st.switchAt > 0 && !switched && el >= st.switchAt) {
            switched = true
            cues.switchSides()
            cues.speak("Switch sides")
        }
        if (rem <= 0f) {
            if (index >= steps.lastIndex) finish(false) else enter(index + 1)
        } else {
            publish(false)
        }
    }

    private fun publish(force: Boolean) {
        val t = now()
        if (!force && t - lastPublish < 100) return
        lastPublish = t
        val st = steps[index]
        val el = min(elapsedInStep(), st.seconds.toFloat())
        WorkoutEngine.state.value = RunState(
            steps, index, max(0f, st.seconds - el), paused, false, false, starts[index] + el, total,
        )
    }

    fun togglePause() {
        if (finished) return
        if (paused) {
            stepStart += now() - pausedAt
            paused = false
        } else {
            paused = true
            pausedAt = now()
        }
        publish(true)
    }

    fun skip() {
        if (finished) return
        if (index >= steps.lastIndex) finish(false) else enter(index + 1)
    }

    fun back() {
        if (finished) return
        if (elapsedInStep() > 3f || index == 0) {
            enter(index)
        } else {
            var j = index - 1
            while (j > 0 && steps[j].kind != Kind.WORK) j--
            enter(max(0, j))
        }
    }

    fun stop() = finish(true)

    private val skipped = HashSet<Int>()

    fun skipExercise() {
        if (finished) return
        // During get-ready, rest and water breaks the exercise on screen is the next one, i.e. the WORK step after this one.
        val work = if (steps[index].kind == Kind.WORK) index else index + 1
        if (work > steps.lastIndex) return
        skipped += work
        val after = work + 1
        if (after > steps.lastIndex) { finish(false); return }
        val s = steps[after]
        // Keep a few seconds to take in "Next: ..." but don't make the user wait out a full rest, and never shorten a water break.
        enter(after, if (s.kind == Kind.REST) max(0, s.seconds - 6) else 0)
    }

    private fun finish(early: Boolean) {
        if (finished) return
        val el = starts[index] + min(elapsedInStep(), steps[index].seconds.toFloat())
        finished = true
        job?.cancel()
        val done = steps.withIndex()
            .filter { (i, st) -> st.kind == Kind.WORK && i !in skipped && (!early || i < index) }
            .map { it.value }
        val doneIds = done.map { it.exercise.id }
        val kind = if (steps.any { it.phase == "main" }) "full" else "mobility"
        App.state.addHistory(HistoryEntry(System.currentTimeMillis(), if (early) el.toInt() else total, doneIds.size, kind, early, doneIds, phases = done.map { it.phase },
            back = if (App.state.backAnsweredToday()) App.state.back else "", skipped = skipped.sorted().map { steps[it].exercise.id }))
        App.state.clearRun()
        if (!early) {
            App.state.lastIds = steps.filter { it.kind == Kind.WORK && it.phase == "main" }.map { it.exercise.id }.toSet()
            cues.done()
            cues.speak("Workout complete. Nice work.")
        }
        WorkoutEngine.state.value = RunState(steps, index, 0f, false, true, early, if (early) el else total.toFloat(), total)
        scope.launch {
            delay(if (early) 300 else 4500)
            release()
            onDone()
        }
    }

    fun release() {
        job?.cancel()
        cues.release()
    }
}
