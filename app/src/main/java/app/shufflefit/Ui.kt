package app.shufflefit

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.clickable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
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
    val labels = listOf("▶" to "Plan", "☰" to "Library", "◷" to "History", "⚙" to "Settings")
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

    Column(
        Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("KFi - Shuffle Fitness", fontSize = 24.sp, fontWeight = FontWeight.Bold)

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
                listOf("mixed" to "Mixed", "core" to "Core & back", "upper" to "Upper", "lower" to "Lower", "cardio" to "Full body & cardio").forEach { (k, l) ->
                    FilterChip(selected = cfg.focus == k, onClick = { st.update { it.copy(focus = k) } }, label = { Text(l) })
                }
            }
        }

        SectionCard("EQUIPMENT & IMPACT") {
            SwitchRow("Dumbbells", checked = cfg.dumbbells) { v -> st.update { it.copy(dumbbells = v) } }
            SwitchRow("45° back-extension bench", checked = cfg.bench) { v -> st.update { it.copy(bench = v) } }
            SwitchRow("Low impact only", "No jumping", cfg.lowImpact) { v -> st.update { it.copy(lowImpact = v) } }
        }

        Button(onClick = { onPreview(Planner.plan(eff, st.lastIds)) }, Modifier.fillMaxWidth().height(56.dp)) {
            Text("Build session · about ${fmtMin(estimate)}", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ------------------------------------------------------------------------------------- preview
@Composable
private fun PreviewScreen(plan: List<PlanItem>, onItems: (List<PlanItem>) -> Unit, onClose: () -> Unit) {
    val st = App.state
    val cfg = effectiveConfig(st.cfg, st.back)
    val session = remember(plan, cfg) { Planner.build(cfg, plan) }
    val needs = remember(session) { Planner.needs(session.items, session.steps) }
    val ticked = remember { mutableStateMapOf<String, Boolean>() }
    var askStart by remember { mutableStateOf(false) }
    val missing = needs.filter { ticked[it.label] != true }
    val ctx = LocalContext.current
    val start = { WorkoutEngine.start(ctx, session.steps, cfg) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> start() }
    val go = {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else start()
    }
    BackHandler { onClose() }

    if (askStart) {
        AlertDialog(
            onDismissRequest = { askStart = false },
            title = { Text("Everything ready?") },
            text = { Text("Not ticked yet: ${missing.joinToString(", ") { it.label }}. Fetching gear mid-workout eats into your time.") },
            confirmButton = { TextButton(onClick = { askStart = false; go() }) { Text("Start anyway") } },
            dismissButton = { TextButton(onClick = { askStart = false }) { Text("Go back") } },
        )
    }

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
                                val on = ticked[n.label] == true
                                Row(
                                    Modifier.fillMaxWidth().clickable { ticked[n.label] = !on },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = on, onCheckedChange = { ticked[n.label] = it })
                                    Column(Modifier.weight(1f)) {
                                        Text(n.label, fontWeight = FontWeight.SemiBold)
                                        val shown = n.usedIn.take(3).joinToString(", ") + if (n.usedIn.size > 3) " +${n.usedIn.size - 3}" else ""
                                        Text(shown, color = ColMuted, fontSize = 12.sp)
                                    }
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
                onClick = { if (missing.isNotEmpty()) askStart = true else go() },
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
        TextButton(onClick = { confirm = true }) { Text("End workout", color = ColMuted) }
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
    val done = if (run.endedEarly) run.steps.take(run.index).count { it.kind == Kind.WORK } else run.steps.count { it.kind == Kind.WORK }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (run.endedEarly) "Workout ended" else "Nice work!", fontSize = 36.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("${fmt(run.elapsedTotal)} · $done exercises", color = ColMuted, fontSize = 18.sp)
        Spacer(Modifier.height(4.dp))
        val streak = App.state.streakDays()
        if (streak > 0) Text("$streak day streak", color = ColAccent, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(32.dp))
        Button(onClick = { WorkoutEngine.clear() }, Modifier.fillMaxWidth().height(56.dp)) { Text("Done", fontWeight = FontWeight.Bold) }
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

// ------------------------------------------------------------------------------------- history
@Composable
private fun HistoryScreen(pad: PaddingValues) {
    val st = App.state
    val fmtDate = remember { DateTimeFormatter.ofPattern("EEE d MMM · HH:mm") }
    val zone = remember { ZoneId.systemDefault() }
    val list = st.history.reversed()
    LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("History", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            SectionCard("STREAK") {
                Text("${st.streakDays()} days", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("${st.history.size} sessions · ${st.history.sumOf { it.seconds } / 60} min in total", color = ColMuted)
            }
        }
        if (list.isEmpty()) item { Text("No sessions yet. Go build one.", color = ColMuted, modifier = Modifier.padding(top = 12.dp)) }
        items(list, key = { it.ts }) { h ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = ColCard)) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(fmtDate.format(Instant.ofEpochMilli(h.ts).atZone(zone)), fontWeight = FontWeight.SemiBold)
                        Text(
                            (if (h.kind == "mobility") "Mobility" else "Workout") + (if (h.early) " · ended early" else ""),
                            color = ColMuted, fontSize = 12.sp,
                        )
                    }
                    Text("${h.seconds / 60} min · ${h.exercises} ex", color = ColAccent)
                }
            }
        }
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
            SwitchRow("Spoken announcements", "\"Next: Squat\", \"Switch sides\"", cfg.speech) { v -> st.update { it.copy(speech = v) } }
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

        SectionCard("ABOUT") {
            Text(
                "KFi - Shuffle Fitness is a personal workout timer, not medical advice. Move within comfortable limits and stop if something hurts.",
                color = ColMuted, fontSize = 13.sp,
            )
        }
    }
}
