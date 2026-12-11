package app.shufflefit

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.random.Random

private val ColBg = Color(0xFF0F1420)
private val ColCard = Color(0xFF161D2E)
private val ColTrack = Color(0xFF1D2536)
private val ColAccent = Color(0xFFFFB020)
private val ColMuted = Color(0xFF8A94AB)
private val ColRest = Color(0xFF4FC3F7)
private val ColWater = Color(0xFF5EEAD4)
private val ColReady = Color(0xFFB794F6)

@Composable
fun ShuffleFitTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = ColAccent, onPrimary = Color.Black,
            background = ColBg, onBackground = Color(0xFFF3F5F9),
            surface = ColCard, onSurface = Color(0xFFF3F5F9),
            surfaceVariant = ColTrack, secondaryContainer = Color(0xFF2A3144),
        ),
        content = content,
    )
}

fun fmt(sec: Float): String {
    val s = ceil(sec).toInt().coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

private fun fmtMin(sec: Int): String = "${(sec + 30) / 60} min"

private val FocusLabels = listOf("mixed" to "Mixed", "core" to "Core & back", "upper" to "Upper", "lower" to "Lower", "cardio" to "Full body & cardio")

/** Runs [go] straight away, or after asking once for the notification permission the workout service needs. */
@Composable
private fun rememberNotifGate(): (() -> Unit) -> Unit {
    val ctx = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        pending?.invoke()
        pending = null
    }
    return { go ->
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pending = go
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else go()
    }
}

private fun plural(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

private fun fmtHm(sec: Int): String {
    val m = (sec + 30) / 60
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
}

private fun ago(ms: Long): String {
    val m = (System.currentTimeMillis() - ms) / 60000
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        else -> "${m / 60} h ago"
    }
}

// ------------------------------------------------------------------------------------------ root
@Composable
fun Root() {
    val run by WorkoutEngine.state.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<List<PlanItem>?>(null) }
    val r = run
    LaunchedEffect(r != null) { if (r != null) preview = null }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val p = preview
        when {
            r != null -> WorkoutScreen(r)
            p != null -> PreviewScreen(p, onItems = { preview = it }, onClose = { preview = null })
            else -> MainTabs(tab, { tab = it }) { preview = it }
        }
    }
}

@Composable
private fun MainTabs(tab: Int, onTab: (Int) -> Unit, onPreview: (List<PlanItem>) -> Unit) {
    val labels = listOf("▶" to "Plan", "☰" to "Library", "◷" to "Progress", "⚙" to "Settings")
    Scaffold(
        containerColor = ColBg,
        bottomBar = {
            NavigationBar(containerColor = ColCard) {
                labels.forEachIndexed { i, (glyph, label) ->
                    NavigationBarItem(selected = tab == i, onClick = { onTab(i) }, icon = { Text(glyph, fontSize = 18.sp) }, label = { Text(label) })
                }
            }
        },
    ) { pad ->
        when (tab) {
            0 -> PlanScreen(pad, onPreview)
            1 -> LibraryScreen(pad)
            2 -> HistoryScreen(pad)
            else -> SettingsScreen(pad)
        }
    }
}

// ------------------------------------------------------------------------------------- shared bits
@Composable
private fun FigureView(ex: Exercise, modifier: Modifier = Modifier, playing: Boolean = true) {
    var t by remember(ex.id) { mutableFloatStateOf(0f) }
    LaunchedEffect(ex.id, playing) {
        if (!playing) return@LaunchedEffect
        var last = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { n ->
                if (last != 0L) t += (n - last) / 1e9f
                last = n
            }
        }
    }
    Canvas(modifier) {
        drawFigure(ex.anim, evalAnim(ex.anim, t))
    }
}

@Composable
private fun SwitchRow(label: String, desc: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label)
            if (desc != null) Text(desc, color = ColMuted, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun StepSlider(label: String, value: Int, min: Int, max: Int, step: Int, unit: String, zeroLabel: String? = null, onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f))
            Text(if (value == 0 && zeroLabel != null) zeroLabel else "$value $unit", color = ColAccent, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(((it / step).roundToInt() * step).coerceIn(min, max)) },
            valueRange = min.toFloat()..max.toFloat(),
            steps = (max - min) / step - 1,
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = ColCard)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = ColAccent, fontSize = 13.sp)
            content()
        }
    }
}

// ---------------------------------------------------------------------------------------- plan tab
@Composable
private fun PlanScreen(pad: PaddingValues, onPreview: (List<PlanItem>) -> Unit) {
    val st = App.state
    val cfg = st.cfg
    val eff = effectiveConfig(cfg, st.back)
    val estimate = remember(eff) { Planner.build(eff, Planner.plan(eff, emptySet(), Random(1))).totalSeconds }
    val flare = st.back == "flare"
    val lastItems = remember(st.lastPlan, eff) { Planner.fromRefs(st.lastPlan, eff, flare) }
    var deleting by remember { mutableStateOf<Favourite?>(null) }

    Column(
        Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("KFi - Shuffle Fitness", fontSize = 24.sp, fontWeight = FontWeight.Bold)

        st.savedRun?.let { ResumeCard(it) }

        if (lastItems.isNotEmpty() || st.favourites.isNotEmpty()) {
            SectionCard("QUICK START") {
                if (lastItems.isNotEmpty()) {
                    val secs = remember(lastItems, eff) { Planner.build(eff, lastItems).totalSeconds }
                    Button(onClick = { onPreview(lastItems) }, Modifier.fillMaxWidth().height(48.dp)) {
                        Text("Repeat last workout · ${fmtMin(secs)}", fontWeight = FontWeight.Bold)
                    }
                }
                st.favourites.forEach { f ->
                    val items = remember(f, eff) { Planner.fromRefs(f.items, eff, flare) }
                    if (items.isNotEmpty()) {
                        val secs = remember(items, eff) { Planner.build(eff, items).totalSeconds }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = { onPreview(items) }, Modifier.weight(1f).height(48.dp)) {
                                Text("★ ${f.name} · ${fmtMin(secs)}", maxLines = 1)
                            }
                            TextButton(onClick = { deleting = f }) { Text("✕", color = ColMuted) }
                        }
                    }
                }
                if (flare) Text("Gentle day: the workout block is left out.", color = ColMuted, fontSize = 12.sp)
            }
        }

        SoreFlagsCard()

        SectionCard("HOW'S YOUR BACK TODAY?") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("good" to "Good", "stiff" to "Stiff", "flare" to "Flaring").forEach { (k, l) ->
                    FilterChip(selected = st.back == k, onClick = { st.chooseBack(k) }, label = { Text(l) })
                }
            }
            Text(
                when (st.back) {
                    "stiff" -> "Longer warm-up and stretching today, low impact only."
                    "flare" -> "Gentle day: mobility and stretching only, no workout block."
                    else -> "Your normal plan."
                },
                color = ColMuted, fontSize = 12.sp,
            )
        }

        SectionCard("DURATION") {
            StepSlider("Warm-up", cfg.warmMin, 0, 10, 1, "min", "Off") { v -> st.update { it.copy(warmMin = v) } }
            StepSlider("Workout", cfg.mainMin, 0, 60, 5, "min", "Off") { v -> st.update { it.copy(mainMin = v) } }
            StepSlider("Stretching", cfg.coolMin, 0, 15, 1, "min", "Off") { v -> st.update { it.copy(coolMin = v) } }
        }

        SectionCard("INTERVALS") {
            StepSlider("Work per exercise", cfg.workSec, 20, 90, 5, "sec") { v -> st.update { it.copy(workSec = v) } }
            StepSlider("Rest between", cfg.restSec, 10, 45, 5, "sec") { v -> st.update { it.copy(restSec = v) } }
            StepSlider("Water break every", cfg.hydrateEvery, 0, 10, 5, "min", "Off") { v -> st.update { it.copy(hydrateEvery = v) } }
            StepSlider("Stretch hold (per side)", cfg.holdSec, 20, 60, 5, "sec") { v -> st.update { it.copy(holdSec = v) } }
        }

        SectionCard("FOCUS") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FocusLabels.forEach { (k, l) ->
                    FilterChip(selected = cfg.focus == k, onClick = { st.update { it.copy(focus = k) } }, label = { Text(l) })
                }
            }
        }

        SectionCard("EQUIPMENT & IMPACT") {
            SwitchRow("Dumbbells", checked = cfg.dumbbells) { v -> st.update { it.copy(dumbbells = v) } }
            SwitchRow("Kettlebell (8–10 kg)", checked = cfg.kettlebell) { v -> st.update { it.copy(kettlebell = v) } }
            SwitchRow("Sandbag (12–15 kg)", checked = cfg.sandbag) { v -> st.update { it.copy(sandbag = v) } }
            SwitchRow("45° back-extension bench", checked = cfg.bench) { v -> st.update { it.copy(bench = v) } }
            SwitchRow("Low impact only", "No jumping", cfg.lowImpact) { v -> st.update { it.copy(lowImpact = v) } }
        }

        Button(onClick = { onPreview(Planner.plan(eff, st.lastIds)) }, Modifier.fillMaxWidth().height(56.dp)) {
            Text("Build session · about ${fmtMin(estimate)}", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
    }

    deleting?.let { f ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete \"${f.name}\"?") },
            confirmButton = { TextButton(onClick = { st.deleteFavourite(f.id); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep") } },
        )
    }
}

@Composable
private fun ResumeCard(saved: SavedRun) {
    val st = App.state
    val ctx = LocalContext.current
    val gate = rememberNotifGate()
    // Restart the break before the exercise that was running, so there is time to get back in position.
    val at = if (saved.steps[saved.index].kind == Kind.WORK && saved.index > 0) saved.index - 1 else saved.index
    val cur = saved.steps[saved.index]
    val total = saved.steps.count { it.kind == Kind.WORK }
    val done = saved.steps.take(saved.index).count { it.kind == Kind.WORK }
    val left = saved.steps.drop(at).sumOf { it.seconds }
    SectionCard("UNFINISHED WORKOUT") {
        Text("${Planner.phaseName[cur.phase]} · exercise ${(done + 1).coerceAtMost(total)} of $total", fontWeight = FontWeight.SemiBold)
        Text("About ${fmtMin(left)} left · last active ${ago(saved.savedAt)}", color = ColMuted, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { gate { WorkoutEngine.start(ctx, saved.steps, st.cfg, at) } },
                Modifier.weight(1f).height(48.dp),
            ) { Text("Resume", fontWeight = FontWeight.Bold) }
            OutlinedButton(onClick = { st.clearRun() }, Modifier.weight(1f).height(48.dp)) { Text("Discard") }
        }
    }
}

@Composable
private fun SoreFlagsCard() {
    val st = App.state
    val flags = st.soreFlags()
    if (flags.isEmpty()) return
    SectionCard("MAYBE HIDE THESE") {
        Text("Your back was sore after most of the rated sessions that included these. Could be coincidence, so it's your call.", color = ColMuted, fontSize = 12.sp)
        flags.forEach { f ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(f.exercise.name, fontWeight = FontWeight.SemiBold)
                    Text("sore after ${f.sore} of ${f.rated} sessions", color = ColMuted, fontSize = 12.sp)
                }
                TextButton(onClick = { st.dismissFlag(f.exercise.id) }) { Text("Keep", color = ColMuted) }
                TextButton(onClick = { st.update { c -> c.copy(blocked = c.blocked + f.exercise.id) } }) { Text("Hide") }
            }
        }
    }
}

// ------------------------------------------------------------------------------------- preview
@Composable
private fun PreviewScreen(plan: List<PlanItem>, onItems: (List<PlanItem>) -> Unit, onClose: () -> Unit) {
    val st = App.state
    val cfg = effectiveConfig(st.cfg, st.back)
    val session = remember(plan, cfg) { Planner.build(cfg, plan) }
    val needs = remember(session) { Planner.needs(session.items, session.steps) }
    val ctx = LocalContext.current
    val gate = rememberNotifGate()
    BackHandler { onClose() }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("‹ Back") }
            Spacer(Modifier.weight(1f))
            Text("${plan.size} exercises · ${fmtMin(session.totalSeconds)}", color = ColMuted)
        }
        if (plan.isEmpty()) {
            Text("Nothing matches your filters. Loosen the equipment, focus or spine settings.", color = ColMuted, modifier = Modifier.padding(24.dp))
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (needs.isNotEmpty()) {
                item(key = "needs") {
                    Card(Modifier.fillMaxWidth().padding(top = 4.dp), colors = CardDefaults.cardColors(containerColor = ColCard)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("HAVE READY", color = ColAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            needs.forEach { n ->
                                Column {
                                    Text(n.label, fontWeight = FontWeight.SemiBold)
                                    val shown = n.usedIn.take(3).joinToString(", ") + if (n.usedIn.size > 3) " +${n.usedIn.size - 3}" else ""
                                    Text(shown, color = ColMuted, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
            val groups = plan.withIndex().groupBy { it.value.phase }
            groups.forEach { (phase, list) ->
                item(key = "h-$phase") {
                    Text(Planner.phaseName[phase]?.uppercase() ?: phase, color = ColAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
                }
                items(list, key = { "${it.index}-${it.value.exercise.id}" }) { iv ->
                    val e = iv.value.exercise
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = ColCard)) {
                        Row(Modifier.padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(e.name, fontWeight = FontWeight.SemiBold)
                                val tags = buildList {
                                    add("${Planner.workSeconds(cfg, iv.value)}s")
                                    if (e.sides) add("both sides")
                                    if (e.equip.isNotEmpty()) add(e.equip.joinToString(" + "))
                                }
                                Text(tags.joinToString(" · "), color = ColMuted, fontSize = 12.sp)
                            }
                            TextButton(onClick = {
                                val repl = Planner.replacement(cfg, iv.value, plan)
                                if (repl != null) onItems(plan.toMutableList().also { it[iv.index] = PlanItem(repl, iv.value.phase) })
                            }) { Text("Swap") }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { onItems(Planner.plan(cfg, st.lastIds)) }, Modifier.weight(1f).height(52.dp)) { Text("Shuffle again") }
            Button(
                onClick = { gate { WorkoutEngine.start(ctx, session.steps, cfg) } },
                Modifier.weight(1f).height(52.dp),
                enabled = plan.isNotEmpty(),
            ) { Text("Start", fontWeight = FontWeight.Bold) }
        }
    }
}

// ------------------------------------------------------------------------------------- workout
@Composable
private fun WorkoutScreen(run: RunState) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    var confirm by remember { mutableStateOf(false) }
    val app = App.state
    var hidden by remember { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(hidden) { if (hidden != null) { delay(6000); hidden = null } }
    BackHandler(enabled = !run.finished) { confirm = true }

    if (run.finished) {
        FinishView(run)
        return
    }

    val st = run.step
    val color = when (st.kind) { Kind.WORK -> ColAccent; Kind.REST -> ColRest; Kind.HYDRATE -> ColWater; Kind.GET_READY -> ColReady }
    val title = when (st.kind) { Kind.WORK -> "WORK"; Kind.REST -> "REST"; Kind.HYDRATE -> "WATER BREAK"; Kind.GET_READY -> "GET READY" }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text(Planner.phaseName[st.phase]?.uppercase() ?: "", color = ColMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("${fmt(run.totalSeconds - run.elapsedTotal)} left", color = ColMuted, fontSize = 12.sp)
        }
        LinearProgressIndicator(
            progress = { (run.elapsedTotal / run.totalSeconds).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            color = ColAccent, trackColor = ColTrack,
        )
        Text(title, color = color, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 3.sp)
        Text(fmt(run.remaining), color = color, fontWeight = FontWeight.Bold, fontSize = 84.sp)
        if (st.kind != Kind.WORK) {
            Text(st.note ?: "UP NEXT", color = ColMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Card(Modifier.fillMaxWidth().weight(1f).padding(vertical = 6.dp), colors = CardDefaults.cardColors(containerColor = ColCard)) {
            Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
                FigureView(st.exercise, Modifier.fillMaxSize(), playing = !run.paused)
            }
        }
        Text(st.exercise.name, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(st.exercise.cue, color = ColMuted, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp))
        if (st.exercise.sides && st.kind == Kind.WORK) {
            Text("Switch sides at the chime", color = ColWater, fontSize = 13.sp)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { WorkoutEngine.back() }, Modifier.weight(1f).height(52.dp)) { Text("◀◀") }
            Button(onClick = { WorkoutEngine.togglePause() }, Modifier.weight(2f).height(52.dp)) {
                Text(if (run.paused) "Resume" else "Pause", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = { WorkoutEngine.skip() }, Modifier.weight(1f).height(52.dp)) { Text("▶▶") }
        }
        hidden?.let { (id, name) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Hidden: $name", color = ColWater, fontSize = 13.sp)
                TextButton(onClick = { app.update { c -> c.copy(blocked = c.blocked - id) }; hidden = null }) { Text("Undo") }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { WorkoutEngine.skipExercise() }) {
                Text(if (st.kind == Kind.WORK) "Skip exercise" else "Skip next one", color = ColMuted, fontSize = 13.sp)
            }
            TextButton(onClick = {
                val e = st.exercise
                app.update { c -> c.copy(blocked = c.blocked + e.id) }
                hidden = e.id to e.name
                WorkoutEngine.skipExercise()
            }) { Text("Never show again", color = ColMuted, fontSize = 13.sp) }
            TextButton(onClick = { confirm = true }) { Text("End workout", color = ColMuted, fontSize = 13.sp) }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("End workout?") },
            text = { Text("Your progress so far will be saved.") },
            confirmButton = { TextButton(onClick = { confirm = false; WorkoutEngine.stop() }) { Text("End") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Keep going") } },
        )
    }
}

@Composable
private fun FinishView(run: RunState) {
    val st = App.state
    val entry = st.history.lastOrNull()
    val done = entry?.exercises ?: run.steps.count { it.kind == Kind.WORK }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (run.endedEarly) "Workout ended" else "Nice work!", fontSize = 36.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("${fmt(run.elapsedTotal)} · $done ${if (done == 1) "exercise" else "exercises"}", color = ColMuted, fontSize = 18.sp)
        Spacer(Modifier.height(4.dp))
        val week = StatsCalc.compute(st.history).thisWeek
        if (week > 0) Text("${plural(week, "session")} this week", color = ColAccent, fontWeight = FontWeight.SemiBold)
        if (entry != null && entry.ids.isNotEmpty()) {
            Spacer(Modifier.height(28.dp))
            Text("How did your back feel?", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            FeltChips(entry)
            Text("Optional. You can also answer later in Progress.", color = ColMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            SaveFavouriteButton(entry, "Save this workout as a favourite")
        }
        Spacer(Modifier.height(28.dp))
        Button(onClick = { WorkoutEngine.clear() }, Modifier.fillMaxWidth().height(56.dp)) { Text("Done", fontWeight = FontWeight.Bold) }
    }
}

/** Star button for a finished workout; opens a name dialog and saves the exercises that were actually done. */
@Composable
private fun SaveFavouriteButton(h: HistoryEntry, label: String) {
    val st = App.state
    val refs = remember(h) { h.refs() }
    if (refs.isEmpty()) return
    val saved = st.favourites.any { it.items == refs }
    var naming by remember { mutableStateOf(false) }
    TextButton(onClick = { naming = true }, enabled = !saved) { Text(if (saved) "★ Saved as favourite" else "☆ $label") }
    if (naming) {
        val fmtDay = remember { DateTimeFormatter.ofPattern("EEE d MMM") }
        var name by remember {
            mutableStateOf("${if (h.kind == "mobility") "Mobility" else "Workout"} · ${fmtDay.format(Instant.ofEpochMilli(h.ts).atZone(ZoneId.systemDefault()))}")
        }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Save as favourite") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { st.addFavourite(name, refs); naming = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun FeltChips(h: HistoryEntry) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("good" to "Good", "soso" to "So-so", "sore" to "Sore").forEach { (k, l) ->
            FilterChip(selected = h.felt == k, onClick = { App.state.setFelt(h.ts, k) }, label = { Text(l) })
        }
    }
}

// ------------------------------------------------------------------------------------- library
@Composable
private fun LibraryScreen(pad: PaddingValues) {
    val st = App.state
    var phase by remember { mutableStateOf("main") }
    Column(Modifier.padding(pad)) {
        Text("Library", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp))
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("main" to "Workout", "warmup" to "Warm-up", "cooldown" to "Stretching").forEach { (k, l) ->
                FilterChip(selected = phase == k, onClick = { phase = k }, label = { Text(l) })
            }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(Library.all.filter { phase in it.phases }, key = { it.id }) { e ->
                val blocked = e.id in st.cfg.blocked
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = ColCard)) {
                    Column(Modifier.padding(12.dp)) {
                        FigureView(e, Modifier.fillMaxWidth().aspectRatio(e.anim.cam[2] / e.anim.cam[3]), playing = !blocked)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(e.name, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                val tags = buildList {
                                    add(if (e.hold) "hold" else "reps")
                                    if (e.equip.isNotEmpty()) add(e.equip.joinToString(" + "))
                                    if (e.spine.isNotEmpty()) add("spine: " + e.spine.joinToString(", "))
                                }
                                Text(tags.joinToString(" · "), color = ColMuted, fontSize = 12.sp)
                            }
                            Text("Hide", color = ColMuted, fontSize = 12.sp)
                            Spacer(Modifier.padding(4.dp))
                            Switch(checked = blocked, onCheckedChange = { b ->
                                st.update { c -> c.copy(blocked = if (b) c.blocked + e.id else c.blocked - e.id) }
                            })
                        }
                        Text(e.cue, modifier = Modifier.padding(top = 6.dp))
                        e.tips.forEach { Text("• $it", color = ColMuted, fontSize = 13.sp) }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------- progress
private val ColSore = Color(0xFFE57373)

private const val PRIVACY_URL = "https://kasperfilstrup.github.io/kfi/docs/privacy.html"

@Composable
private fun WeekBars(values: List<Int>) {
    val max = maxOf(1, values.max())
    Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        values.forEach { v ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                if (v > 0) Text("$v", fontSize = 10.sp, color = ColMuted)
                Box(
                    Modifier.fillMaxWidth().height(if (v == 0) 3.dp else (64f * v / max).coerceAtLeast(8f).dp)
                        .clip(RoundedCornerShape(3.dp)).background(if (v == 0) ColTrack else ColAccent),
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Text("${values.size} weeks ago", color = ColMuted, fontSize = 11.sp)
        Spacer(Modifier.weight(1f))
        Text("this week", color = ColMuted, fontSize = 11.sp)
    }
}

@Composable
private fun FeelBar(m: MonthFeel) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(m.month.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH), Modifier.padding(end = 8.dp).width(36.dp), color = ColMuted, fontSize = 12.sp)
        Row(Modifier.weight(1f).height(16.dp).clip(RoundedCornerShape(4.dp))) {
            if (m.good > 0) Box(Modifier.weight(m.good.toFloat()).fillMaxSize().background(ColWater))
            if (m.soso > 0) Box(Modifier.weight(m.soso.toFloat()).fillMaxSize().background(ColAccent))
            if (m.sore > 0) Box(Modifier.weight(m.sore.toFloat()).fillMaxSize().background(ColSore))
        }
        Text("${m.total}", Modifier.padding(start = 8.dp).width(24.dp), color = ColMuted, fontSize = 12.sp, textAlign = TextAlign.End)
    }
}

@Composable
private fun StatsCards(x: Stats) {
    val fmtDay = remember { DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH) }
    SectionCard("SINCE YOU STARTED") {
        Text(plural(x.sessions, "session"), fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("${fmtHm(x.totalSeconds)} trained" + (x.first?.let { " · since ${fmtDay.format(it)}" } ?: ""), color = ColMuted)
        Text("Longest session: ${fmtHm(x.longestSeconds)}", color = ColMuted, fontSize = 13.sp)
    }
    Spacer(Modifier.height(0.dp))
    SectionCard("LAST ${StatsCalc.WEEKS} WEEKS") {
        WeekBars(x.weekly)
        Text("Active in ${x.activeWeeks} of ${StatsCalc.WEEKS} weeks · best week: ${plural(x.bestWeek, "session")}")
        Text(
            "This month: ${plural(x.monthSessions, "session")}, ${fmtHm(x.monthSeconds)}" +
                if (x.prevMonthSessions > 0) " (last month: ${x.prevMonthSessions}, ${fmtHm(x.prevMonthSeconds)})" else "",
            color = ColMuted, fontSize = 13.sp,
        )
    }
    SectionCard("YOUR BACK") {
        if (x.rated < 5) {
            Text("Rate how your back felt after your workouts and a trend will show up here.", color = ColMuted)
        } else {
            x.feel.forEach { FeelBar(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf("Good" to ColWater, "So-so" to ColAccent, "Sore" to ColSore).forEach { (l, c) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.height(10.dp).width(10.dp).clip(RoundedCornerShape(2.dp)).background(c))
                        Text(" $l", color = ColMuted, fontSize = 12.sp)
                    }
                }
            }
            if (x.goodRecent != null && x.goodBefore != null) {
                Text(
                    "Your back felt good after ${x.goodRecent}% of rated sessions in the last 30 days (${x.goodBefore}% in the 30 days before).",
                    fontSize = 13.sp,
                )
            }
        }
    }
    SectionCard("VARIETY") {
        Text("Tried ${x.tried} of ${x.triable} exercises", fontWeight = FontWeight.SemiBold)
        LinearProgressIndicator(progress = { x.tried / x.triable.toFloat() }, modifier = Modifier.fillMaxWidth(), color = ColAccent, trackColor = ColTrack)
        if (x.mostDone.isNotEmpty()) {
            Text("Most done: " + x.mostDone.joinToString(", ") { "${it.first.name} (${it.second}×)" }, color = ColMuted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun HistoryScreen(pad: PaddingValues) {
    val st = App.state
    val fmtDate = remember { DateTimeFormatter.ofPattern("EEE d MMM · HH:mm") }
    val zone = remember { ZoneId.systemDefault() }
    val stats = remember(st.history) { StatsCalc.compute(st.history) }
    val list = st.history.reversed()
    LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Progress", fontSize = 26.sp, fontWeight = FontWeight.Bold) }
        if (stats.sessions == 0) {
            item { SectionCard("YOUR PROGRESS") { Text("Your progress will show up here after your first workout.", color = ColMuted) } }
        } else {
            item { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { StatsCards(stats) } }
        }
        item { SoreFlagsCard() }
        if (list.isNotEmpty()) item { Text("Sessions", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp)) }
        items(list, key = { it.ts }) { h ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = ColCard)) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(fmtDate.format(Instant.ofEpochMilli(h.ts).atZone(zone)), fontWeight = FontWeight.SemiBold)
                            Text(
                                (if (h.kind == "mobility") "Mobility" else "Workout") + (if (h.early) " · ended early" else ""),
                                color = ColMuted, fontSize = 12.sp,
                            )
                        }
                        Text("${h.seconds / 60} min · ${h.exercises} ex", color = ColAccent)
                    }
                    if (h.ids.isNotEmpty()) {
                        Text("Back", color = ColMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                        FeltChips(h)
                        SaveFavouriteButton(h, "Save as favourite")
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------- backup
private fun describe(p: Backup.Parsed): String {
    val fmt = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", java.util.Locale.ENGLISH)
    val whenText = if (p.exportedAt > 0) fmt.format(Instant.ofEpochMilli(p.exportedAt).atZone(ZoneId.systemDefault())) else "an unknown date"
    return "from $whenText with ${plural(p.history.size, "session")} and ${plural(p.favourites.size, "favourite")}"
}

@Composable
private fun BackupCard() {
    val st = App.state
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    // A folder was just chosen and already holds a backup: ask what to do with it.
    var found by remember { mutableStateOf<Pair<Uri, Backup.Parsed?>?>(null) }
    // "Restore" tapped for the current folder: confirm before overwriting this phone's data.
    var restoring by remember { mutableStateOf<Backup.Parsed?>(null) }
    // The folder's existing backup is about to be overwritten with this phone's data: confirm separately.
    var overwriting by remember { mutableStateOf<Uri?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                Backup.keepAccess(ctx, uri)
                val text = withContext(Dispatchers.IO) { Backup.read(ctx, uri) }
                if (text == null) {
                    st.setBackupFolder(uri.toString())
                    Backup.backUpNow()
                    message = null
                } else {
                    found = uri to (try { Backup.parse(text) } catch (_: Backup.BackupException) { null })
                }
            } catch (e: Exception) {
                message = e.message ?: "Couldn't use that folder."
            }
        }
    }

    SectionCard("BACKUP") {
        val uriStr = st.backupUri
        if (uriStr == null) {
            Text(
                "Keeps a plain JSON copy of your history, favourites and settings in a folder you choose, for example a Google Drive folder. " +
                    "The app sends nothing anywhere itself; Drive does the syncing. On a new phone, choose the same folder to get everything back. " +
                    "Tip: make a folder just for this (like \"ShuffleFit\"), because the app gets access to everything in the folder you pick.",
                color = ColMuted, fontSize = 13.sp,
            )
            Button(onClick = { picker.launch(null) }, Modifier.fillMaxWidth()) { Text("Choose backup folder") }
        } else {
            val uri = remember(uriStr) { Uri.parse(uriStr) }
            val name by produceState("…", uriStr) { value = withContext(Dispatchers.IO) { Backup.folderName(ctx, uri) } }
            Text("Folder: $name", fontWeight = FontWeight.SemiBold)
            val err = st.backupError
            when {
                err != null -> Text(err, color = ColSore, fontSize = 13.sp)
                st.backupAt > 0 -> Text("Last backup: ${ago(st.backupAt)}. Updates automatically after each change.", color = ColMuted, fontSize = 13.sp)
                else -> Text("Not backed up yet.", color = ColMuted, fontSize = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { Backup.backUpNow() }, Modifier.weight(1f)) { Text("Back up now") }
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            try {
                                val text = withContext(Dispatchers.IO) { Backup.read(ctx, uri) }
                                if (text == null) message = "No backup file in that folder yet."
                                else { restoring = Backup.parse(text); message = null }
                            } catch (e: Exception) { message = e.message ?: "Couldn't read the backup." }
                        }
                    },
                    Modifier.weight(1f),
                ) { Text("Restore…") }
            }
            Row {
                TextButton(onClick = { picker.launch(null) }) { Text("Change folder") }
                TextButton(onClick = { st.setBackupFolder(null) }) { Text("Stop backing up", color = ColMuted) }
            }
        }
        message?.let { Text(it, color = ColSore, fontSize = 13.sp) }
    }

    found?.let { (uri, parsed) ->
        AlertDialog(
            onDismissRequest = { found = null },
            title = { Text(if (parsed != null) "Backup found" else "File can't be read") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (parsed != null) "That folder already has a backup ${describe(parsed)}. Restore it onto this phone?"
                        else "That folder has a ${Backup.FILE} that can't be read.",
                    )
                    TextButton(onClick = { overwriting = uri; found = null }) {
                        Text("Overwrite it with this phone's data instead", color = ColMuted, fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                if (parsed != null) TextButton(onClick = { st.replaceAll(parsed); st.setBackupFolder(uri.toString()); st.noteBackup(true, null); found = null }) { Text("Restore it") }
            },
            dismissButton = { TextButton(onClick = { found = null }) { Text("Cancel") } },
        )
    }

    overwriting?.let { uri ->
        AlertDialog(
            onDismissRequest = { overwriting = null },
            title = { Text("Overwrite the backup?") },
            text = { Text("The backup in that folder will be replaced by this phone's data, and the old backup can't be recovered from the app.") },
            confirmButton = { TextButton(onClick = { st.setBackupFolder(uri.toString()); Backup.backUpNow(); overwriting = null }) { Text("Overwrite") } },
            dismissButton = { TextButton(onClick = { overwriting = null }) { Text("Cancel") } },
        )
    }

    restoring?.let { parsed ->
        AlertDialog(
            onDismissRequest = { restoring = null },
            title = { Text("Restore this backup?") },
            text = { Text("This replaces the history, favourites and settings on this phone with the backup ${describe(parsed)}.") },
            confirmButton = { TextButton(onClick = { st.replaceAll(parsed); st.noteBackup(true, null); restoring = null }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { restoring = null }) { Text("Cancel") } },
        )
    }
}

// ------------------------------------------------------------------------------------- settings
@Composable
private fun SettingsScreen(pad: PaddingValues) {
    val st = App.state
    val cfg = st.cfg
    Column(
        Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Settings", fontSize = 26.sp, fontWeight = FontWeight.Bold)

        SectionCard("CUES") {
            SwitchRow("Sounds", "Start, end, 3-2-1 countdown, water break", cfg.sound) { v -> st.update { it.copy(sound = v) } }
            SwitchRow("Spoken announcements", "Always in English, whatever language the phone uses: \"Next: Squat\", \"Switch sides\". Needs an English voice installed (Android Settings, Text-to-speech).", cfg.speech) { v -> st.update { it.copy(speech = v) } }
            SwitchRow("Vibration", checked = cfg.vibrate) { v -> st.update { it.copy(vibrate = v) } }
        }

        SectionCard("AVOID THESE SPINE MOVEMENTS") {
            Text("Exercises tagged with a movement you switch off are never picked. Ask your physio which to avoid.", color = ColMuted, fontSize = 12.sp)
            listOf(
                "flex" to "Forward bending / curling (knees to chest, folds)",
                "ext" to "Back arching (back extensions, superman)",
                "hinge" to "Hip hinging (good morning, deadlift, rows)",
                "twist" to "Twisting",
            ).forEach { (k, l) ->
                SwitchRow(l, checked = k in cfg.avoidSpine) { v ->
                    st.update { c -> c.copy(avoidSpine = if (v) c.avoidSpine + k else c.avoidSpine - k) }
                }
            }
        }

        SectionCard("HIDDEN EXERCISES") {
            Text("${cfg.blocked.size} hidden. Hide or restore single exercises in the Library tab.", color = ColMuted)
            if (cfg.blocked.isNotEmpty()) OutlinedButton(onClick = { st.update { it.copy(blocked = emptySet()) } }) { Text("Restore all") }
        }

        BackupCard()

        SectionCard("ABOUT") {
            Text(
                "KFi - Shuffle Fitness is a personal workout timer. It is not a medical device and does not diagnose, treat, cure or prevent any medical condition. " +
                    "Talk to a doctor or physiotherapist before exercising, especially if you have a medical condition, and stop if something hurts.",
                color = ColMuted, fontSize = 13.sp,
            )
            val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
            TextButton(onClick = { uriHandler.openUri(PRIVACY_URL) }) { Text("Privacy policy") }
        }
    }
}
