@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package de.electribesim.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import de.electribesim.firmware.Limits
import de.electribesim.firmware.Param
import de.electribesim.firmware.Tables
import de.electribesim.firmware.fx
import de.electribesim.firmware.nowMillis
import de.electribesim.firmware.zp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.random.Random

@Composable
fun ExtendedPane(ctrl: AppController, modifier: Modifier = Modifier) {
    Column(modifier.background(Ui.bg)) {
        FlowRow(Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (s in ExtScreen.values()) {
                val key = s.name.lowercase().let { if (it == "samples") "samples" else it }
                Btn(S[key], selected = ctrl.screen == s) { ctrl.screen = s }
            }
        }
        Box(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
            when (ctrl.screen ?: ExtScreen.MIXER) {
                ExtScreen.MIXER -> MixerScreen(ctrl)
                ExtScreen.SAMPLES -> SampleScreen(ctrl)
                ExtScreen.SONG -> SongScreen(ctrl)
                ExtScreen.PROJECTS -> ProjectScreen(ctrl)
                ExtScreen.EXPORT -> ExportScreen(ctrl)
                ExtScreen.KICK -> KickScreen(ctrl)
                ExtScreen.SYNTH -> SynthScreen(ctrl)
                ExtScreen.TRAINING -> TrainingScreen(ctrl)
                ExtScreen.MIDI -> MidiScreen(ctrl)
                ExtScreen.SETTINGS -> SettingsScreen(ctrl)
            }
        }
    }
}

// ------------------------------------------------------------------ mixer

@Composable
fun MixerScreen(ctrl: AppController) {
    val fw = ctrl.fw
    @Suppress("UNUSED_VARIABLE") val tick = ctrl.frame
    LazyColumn(Modifier.fillMaxSize()) {
        items((0 until 16).toList()) { p ->
            val part = fw.pattern.parts[p]
            Column(Modifier.fillMaxWidth().padding(vertical = 3.dp).background(if (p == fw.part) Ui.surface2 else Ui.surface, RoundedCornerShape(6.dp)).padding(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Txt((p + 1).zp(2), 13, bold = true, modifier = Modifier.width(24.dp))
                    Txt(ctrl.sampleName(part[Param.SAMPLE]), 12, Ui.dim, modifier = Modifier.weight(1f))
                    // meter
                    val peak = ctrl.engine?.partPeak(p) ?: 0f
                    Canvas(Modifier.width(60.dp).height(8.dp)) {
                        drawRect(Ui.line, Offset.Zero, size)
                        val db = if (peak > 1e-5f) 20 * log10(peak) else -60f
                        drawRect(if (db > -3) Ui.warn else Ui.ok, Offset.Zero, Size(size.width * ((db + 60) / 60).coerceIn(0f, 1f), size.height))
                    }
                    Btn(S["mute"], selected = fw.isMuted(p)) { fw.setMuted(p, !fw.isMuted(p)) }
                    Btn(S["solo"]) { for (q in 0 until 16) fw.setMuted(q, q != p) }
                    Btn(S["part"], selected = p == fw.part) { fw.selectPart(p) }
                }
                SliderRow("Level", part[Param.LEVEL].toFloat(), 0f, 127f, { "${it.toInt()}" }, { fw.setParamOf(p, Param.LEVEL, it.toInt()) })
                SliderRow("Pan", part[Param.PAN].toFloat(), -63f, 63f, { fw.formatParam(Param.PAN, it.toInt()) }, { fw.setParamOf(p, Param.PAN, it.toInt()) })
                SliderRow("Cutoff", part[Param.CUTOFF].toFloat(), 0f, 127f, { "${it.toInt()}" }, { fw.setParamOf(p, Param.CUTOFF, it.toInt()) })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Btn("IFX " + Tables.IFX_NAMES[part[Param.IFX_TYPE] - 1], selected = part[Param.IFX_ON] == 1) {
                        fw.setParamOf(p, Param.IFX_ON, 1 - part[Param.IFX_ON])
                    }
                    Btn("MFX Send", selected = part[Param.MFX_SEND] == 1) { fw.setParamOf(p, Param.MFX_SEND, 1 - part[Param.MFX_SEND]) }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ samples

@Composable
fun SampleScreen(ctrl: AppController) {
    val fw = ctrl.fw
    var category by remember { mutableStateOf("kick") }
    var selected by remember { mutableIntStateOf(fw.pattern.parts[fw.part][Param.SAMPLE]) }
    val rev = ctrl.revision
    Column(Modifier.fillMaxSize()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (c in listOf("kick", "bass", "drum", "synth", "fx", "user")) Btn(c, selected = c == category) { category = c }
            Btn(S["import"]) {
                ctrl.platform.pickWav { f -> if (f != null) { val slot = ctrl.nextFreeUserSlot(); if (ctrl.importWav(f, slot)) { selected = slot; category = "user" } } }
            }
        }
        // waveform + start point of the selected sample
        val wf = remember(selected, rev) { ctrl.engine?.sampleWaveform(selected, 200) }
        val start = fw.pattern.parts[fw.part][Param.START]
        Canvas(Modifier.fillMaxWidth().height(70.dp).padding(vertical = 6.dp).background(Ui.surface)) {
            if (wf != null) {
                val n = wf.size / 2
                for (i in 0 until n) {
                    val x = size.width * i / n
                    drawLine(Ui.accent, Offset(x, size.height / 2 * (1 - wf[2 * i + 1])), Offset(x, size.height / 2 * (1 - wf[2 * i])), 1.5f)
                }
            }
            val sx = size.width * start / 1023f
            drawLine(Ui.warn, Offset(sx, 0f), Offset(sx, size.height), 2f)
        }
        Txt("${selected.zp(3)} ${ctrl.sampleName(selected)} → Part ${fw.part + 1}", 12)
        SliderRow(S["start"], start.toFloat(), 0f, 1023f, { "${it.toInt()}" }, { fw.setParamOf(fw.part, Param.START, it.toInt()) })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Btn(S["preview"]) { ctrl.preview(selected) }
            Btn(S["assign"]) { ctrl.assignSample(selected) }
            Btn("Reverse", selected = fw.pattern.parts[fw.part][Param.REVERSE] == 1) {
                fw.setParamOf(fw.part, Param.REVERSE, 1 - fw.pattern.parts[fw.part][Param.REVERSE])
            }
        }
        val list = remember(category, rev) {
            if (category == "user") ctrl.userSampleNames.entries.sortedBy { it.key }.map { SampleEntry(it.key, it.value, "user", "", 60) }
            else ctrl.samples.filter { it.category == category }
        }
        LazyColumn(Modifier.fillMaxSize().padding(top = 6.dp)) {
            items(list) { s ->
                ListRow(s.number == selected, { selected = s.number; ctrl.preview(s.number) }) {
                    Txt(s.number.zp(3), 12, Ui.dim, modifier = Modifier.width(40.dp))
                    Txt(s.name, 13, modifier = Modifier.weight(1f))
                    Txt(s.subcategory.replace('_', ' '), 11, Ui.dim)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ song mode

@Composable
fun SongScreen(ctrl: AppController) {
    @Suppress("UNUSED_VARIABLE") val tick = ctrl.frame
    Column(Modifier.fillMaxSize()) {
        Txt(S["demo_songs"], 14, bold = true)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            Btn(S["play"], enabled = ctrl.songName != null) { ctrl.playSong() }
            Btn(S["stop"]) { ctrl.fw.tap(de.electribesim.hardware.ControlId.STOP) }
        }
        ctrl.songName?.let { name ->
            Txt(name, 13, Ui.accent, bold = true)
            val cur = ctrl.songSection()
            ctrl.songSections.forEachIndexed { i, s -> Txt((if (i == cur) "▶ " else "   ") + s, 12, if (i == cur) Ui.text else Ui.dim) }
        }
        LazyColumn(Modifier.fillMaxSize().padding(top = 6.dp)) {
            items(ctrl.demoSongs) { d ->
                ListRow(d.name == ctrl.songName, { ctrl.loadSong(d) }) {
                    Txt(d.name, 13, modifier = Modifier.weight(1f))
                    Txt("${d.style} · ${d.tempo.toInt()} BPM", 11, Ui.dim)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ projects

@Composable
fun ProjectScreen(ctrl: AppController) {
    var name by remember { mutableStateOf(ctrl.fw.project.name) }
    var slot by remember { mutableIntStateOf(ctrl.fw.slot) }
    val rev = ctrl.revision
    val projects = remember(rev) { ctrl.listProjects() }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Section(S["projects"]) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextInput(name, { name = it.take(32) }, Modifier.weight(1f))
                    Btn(S["save"]) { ctrl.saveProject(name) }
                    Btn(S["new"]) { ctrl.newProject(); name = ctrl.fw.project.name }
                }
            }
        }
        items(projects) { p ->
            ListRow(false, { ctrl.loadProject(p); name = p }) {
                Txt(p, 13, modifier = Modifier.weight(1f))
                Btn(S["load"]) { ctrl.loadProject(p); name = p }
                Spacer(Modifier.width(6.dp))
                Btn(S["delete"]) { ctrl.deleteProject(p) }
            }
        }
        item {
            Section(S["demo_patterns"]) {
                Stepper(S["slot"], slot + 1, 1, Limits.PATTERNS) { slot = it - 1 }
                Btn("${S["demo_patterns"]} → 1–${ctrl.demoPatterns.size}") { ctrl.loadAllDemoPatterns() }
            }
        }
        items(ctrl.demoPatterns) { d ->
            ListRow(false, { ctrl.loadDemoPattern(d, slot); ctrl.showToast("${d.name} → P${(slot + 1).zp(3)}") }) {
                Txt(d.name, 13, modifier = Modifier.weight(1f))
                Txt("${d.style} · ${d.tempo.toInt()}", 11, Ui.dim)
            }
        }
    }
}

// ------------------------------------------------------------------ export

@Composable
fun ExportScreen(ctrl: AppController) {
    var loops by remember { mutableIntStateOf(4) }
    var format by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Section(S["export"]) {
            Txt("P${(ctrl.fw.slot + 1).zp(3)} ${ctrl.fw.pattern.name} · ${ctrl.fw.pattern.tempo.fx(1)} BPM", 13)
            Stepper(S["loops"], loops, 1, 64) { loops = it }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt(S["format"], 12, Ui.dim, modifier = Modifier.width(92.dp))
                listOf("16 bit", "24 bit", "32 float").forEachIndexed { i, f -> Btn(f, selected = format == i) { format = i } }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Btn(S["export_pattern"]) { result = ctrl.exportPattern(loops, format)?.let { "${S["exported"]}: $it" } ?: S["failed"] }
            Btn(S["export_stems"]) { val n = ctrl.exportStems(loops, format); result = if (n > 0) "${S["exported"]}: $n stems → ${ctrl.exportDir}" else S["failed"] }
            Btn(S["export_song"], enabled = ctrl.songName != null) { result = ctrl.exportSong(format)?.let { "${S["exported"]}: $it" } ?: S["failed"] }
            Btn(S["export_midi"]) { result = ctrl.exportMidi(loops)?.let { "${S["exported"]}: $it" } ?: S["failed"] }
        }
        Txt(result, 12, Ui.ok, modifier = Modifier.padding(top = 8.dp), maxLines = 4)
    }
}

// ------------------------------------------------------------------ kick designer

/** Same table as e2::kKickParamDesc (audio-engine/src/KickDesigner.cpp). */
val KICK_PARAMS: List<Triple<String, ClosedFloatingPointRange<Float>, String>> = listOf(
    Triple("length", 0.1f..2f, "s"), Triple("start_freq", 60f..3000f, "Hz"), Triple("end_freq", 25f..120f, "Hz"),
    Triple("pitch_decay", 0.003f..0.3f, "s"), Triple("pitch_curve", 0.3f..3f, ""), Triple("attack", 0f..20f, "ms"),
    Triple("click", 0f..1f, ""), Triple("click_tone", 500f..12000f, "Hz"), Triple("punch", 0f..1f, ""),
    Triple("body", 0f..1f, ""), Triple("body_decay", 0.02f..1.5f, "s"), Triple("tail", 0f..1f, ""),
    Triple("tail_pitch", 25f..120f, "Hz"), Triple("tail_length", 0.05f..1.5f, "s"), Triple("tail_delay", 0f..0.2f, "s"),
    Triple("distortion", 0f..1f, ""), Triple("saturation", 0f..1f, ""), Triple("drive", 1f..20f, "x"),
    Triple("hard_clip", 0f..1f, ""), Triple("soft_clip", 0f..1f, ""), Triple("fold", 0f..1f, ""),
    Triple("compression", 0f..1f, ""), Triple("eq_low", -12f..12f, "dB"), Triple("eq_mid", -12f..12f, "dB"),
    Triple("eq_high", -12f..12f, "dB"), Triple("bass_boost", 0f..12f, "dB"), Triple("lowpass", 1000f..16000f, "Hz"),
    Triple("stereo_width", 0f..1f, ""), Triple("volume", -24f..6f, "dB"),
)

private fun fmt(v: Float, unit: String) = when {
    unit == "Hz" && v >= 1000 -> (v / 1000).fx(1) + "k"
    unit == "Hz" -> v.fx(0)
    unit == "s" -> v.fx(3)
    else -> v.fx(2)
} + unit

@Composable
fun KickScreen(ctrl: AppController) {
    var presetIdx by remember { mutableIntStateOf(0) }
    val params = remember { mutableStateMapOf<String, Float>() }
    var slot by remember { mutableIntStateOf(ctrl.nextFreeUserSlot()) }
    var seed by remember { mutableIntStateOf(1) }
    fun loadPreset(i: Int) {
        presetIdx = i
        params.clear()
        ctrl.kickPresets[i].data.forEach { (k, v) -> (v as? Number)?.let { params[k] = it.toFloat() } }
    }
    if (params.isEmpty() && ctrl.kickPresets.isNotEmpty()) loadPreset(0)
    fun render(assign: Boolean) {
        val name = ctrl.kickPresets.getOrNull(presetIdx)?.name ?: "Kick"
        if (ctrl.renderKick(params.toMap(), slot, "$name K$slot", seed)) {
            ctrl.preview(slot)
            if (assign) ctrl.assignSample(slot)
        } else ctrl.showToast(S["failed"])
    }
    Row(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.width(150.dp).fillMaxSize()) {
            itemsIndexed(ctrl.kickPresets) { i, p ->
                ListRow(i == presetIdx, { loadPreset(i) }) {
                    Column { Txt(p.name, 12); Txt(p.category.replace('_', ' '), 10, Ui.dim) }
                }
            }
        }
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(S["preview"]) { render(false) }
                Btn(S["render"] + " + " + S["assign"]) { render(true) }
                Btn(S["random"]) {
                    // musically constrained: blend two presets of the same style and jitter a little
                    val cat = ctrl.kickPresets[presetIdx].category
                    val pool = ctrl.kickPresets.filter { it.category == cat }
                    val r = Random(nowMillis() xor Random.Default.nextLong())
                    val a = pool.random(r).data; val b = pool.random(r).data
                    val t = r.nextFloat()
                    for ((k, range, _) in KICK_PARAMS) {
                        val va = (a[k] as? Number)?.toFloat() ?: continue
                        val vb = (b[k] as? Number)?.toFloat() ?: va
                        val j = 1f + (r.nextFloat() - 0.5f) * 0.15f
                        params[k] = ((va + (vb - va) * t) * j).coerceIn(range.start, range.endInclusive)
                    }
                    seed = r.nextInt(1, 100000)
                    render(false)
                }
            }
            Stepper(S["user_slot"], slot, Limits.USER_SAMPLE_START, 999) { slot = it }
            LazyColumn(Modifier.fillMaxSize()) {
                items(KICK_PARAMS) { (k, range, unit) ->
                    val v = params[k] ?: range.start
                    // frequencies and times on a log scale feel natural
                    val log = unit == "Hz" || (unit == "s" && range.start > 0f)
                    if (log) {
                        val lo = log10(range.start); val hi = log10(range.endInclusive)
                        SliderRow(k.replace('_', ' '), log10(max(v, range.start)), lo, hi, { fmt(10f.pow(it), unit) }, { params[k] = 10f.pow(it) }, 100)
                    } else SliderRow(k.replace('_', ' '), v, range.start, range.endInclusive, { fmt(it, unit) }, { params[k] = it }, 100)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ synthesizer

private val SYNTH_SLIDERS = listOf(
    Triple("cutoff", 40f..18000f, "Hz"), Triple("resonance", 0f..0.98f, ""), Triple("filterEnv", 0f..10000f, "Hz"),
    Triple("filterDecay", 0.01f..2f, "s"), Triple("attack", 0.001f..2f, "s"), Triple("decay", 0.01f..3f, "s"),
    Triple("sustain", 0f..1f, ""), Triple("release", 0.01f..3f, "s"), Triple("drive", 0f..1f, ""),
    Triple("oscMix", 0f..1f, ""), Triple("osc2Semis", -24f..24f, "st"), Triple("osc2Cents", -50f..50f, "ct"),
    Triple("unison", 1f..7f, ""), Triple("unisonDetune", 0f..1f, "st"), Triple("subLevel", 0f..1f, ""),
    Triple("noiseLevel", 0f..1f, ""), Triple("fmAmount", 0f..10f, ""), Triple("glide", 0f..0.5f, "s"),
    Triple("lfoRate", 0.1f..20f, "Hz"), Triple("lfoDepth", 0f..1f, ""), Triple("pitchEnv", -24f..48f, "st"),
    Triple("volume", -24f..6f, "dB"),
)

@Composable
fun SynthScreen(ctrl: AppController) {
    var presetIdx by remember { mutableIntStateOf(0) }
    val patch = remember { mutableStateMapOf<String, Any?>() }
    var slot by remember { mutableIntStateOf(ctrl.nextFreeUserSlot()) }
    var note by remember { mutableIntStateOf(48) }
    var gate by remember { mutableFloatStateOf(0.4f) }
    fun loadPreset(i: Int) { presetIdx = i; patch.clear(); patch.putAll(ctrl.synthPresets[i].data) }
    if (patch.isEmpty() && ctrl.synthPresets.isNotEmpty()) loadPreset(0)
    fun render(assign: Boolean) {
        val name = ctrl.synthPresets.getOrNull(presetIdx)?.name ?: "Synth"
        if (ctrl.renderSynth(patch.toMap(), note, gate, slot, "$name ${Tables.noteName(note)}")) {
            ctrl.preview(slot, 60)
            if (assign) ctrl.assignSample(slot)
        } else ctrl.showToast(S["failed"])
    }
    Row(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.width(150.dp).fillMaxSize()) {
            itemsIndexed(ctrl.synthPresets) { i, p -> ListRow(i == presetIdx, { loadPreset(i) }) { Txt(p.name, 12) } }
        }
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Btn(S["preview"]) { render(false) }
                Btn(S["render"] + " + " + S["assign"]) { render(true) }
            }
            Stepper(S["note"], note, 24, 96, { Tables.noteName(it) }) { note = it }
            SliderRow(S["length"], gate, 0.05f, 4f, { it.fx(2) + "s" }, { gate = it })
            Stepper(S["user_slot"], slot, Limits.USER_SAMPLE_START, 999) { slot = it }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Normal", "Acid", "Screech", "Bass", "Lead").forEachIndexed { i, m ->
                    Btn(m, selected = (patch["mode"] as? Number)?.toInt() == i) { patch["mode"] = i }
                }
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(SYNTH_SLIDERS) { (k, range, unit) ->
                    val v = (patch[k] as? Number)?.toFloat() ?: range.start
                    if (unit == "Hz") {
                        val lo = log10(range.start.coerceAtLeast(1f)); val hi = log10(range.endInclusive)
                        SliderRow(k, log10(max(v, 1f)), lo, hi, { fmt(10f.pow(it), unit) }, { patch[k] = 10f.pow(it).toDouble() }, 100)
                    } else SliderRow(k, v, range.start, range.endInclusive, { fmt(it, unit) },
                        { patch[k] = if (k == "unison") it.toInt() else it.toDouble() }, 100)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ training

@Composable
fun TrainingScreen(ctrl: AppController) {
    val lang = S.lang
    @Suppress("UNUSED_VARIABLE") val tick = ctrl.frame
    val r = ctrl.runner
    Column(Modifier.fillMaxSize()) {
        if (r != null) {
            Column(Modifier.fillMaxWidth().background(Ui.surface, RoundedCornerShape(8.dp)).padding(10.dp)) {
                Txt("${S["lesson"]} ${r.lesson.id}: ${r.lesson.title(lang)}", 15, bold = true)
                Txt(r.lesson.text(lang), 12, Ui.dim, maxLines = 6, modifier = Modifier.padding(vertical = 6.dp))
                if (r.finished) Txt(S["done"], 16, Ui.ok, bold = true)
                else {
                    Txt("${S["step"]} ${r.stepIndex + 1}/${r.lesson.steps.size}: ${r.current!!.instruction(lang)}", 14, maxLines = 3)
                    if (r.lastFeedback == de.electribesim.firmware.LessonRunner.Feedback.WRONG) Txt(S["wrong"], 12, Ui.warn)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                    Btn(S["close"]) { ctrl.stopLesson() }
                    val next = ctrl.lessons.indexOfFirst { it.id == r.lesson.id } + 1
                    if (r.finished && next < ctrl.lessons.size) Btn(S["next"]) { ctrl.startLesson(ctrl.lessons[next]) }
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize().padding(top = 6.dp)) {
            items(ctrl.lessons) { l ->
                ListRow(r?.lesson?.id == l.id, { ctrl.startLesson(l) }) {
                    Txt(l.id.zp(2), 12, Ui.dim, modifier = Modifier.width(28.dp))
                    Txt(l.title(lang), 13, modifier = Modifier.weight(1f))
                    Txt("${l.steps.size}", 11, Ui.dim)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ MIDI

@Composable
fun MidiScreen(ctrl: AppController) {
    val rev = ctrl.revision
    val inputs = remember(rev) { ctrl.platform.midiInputs() }
    var connected by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        Txt(S["midi_info"], 12, Ui.dim, maxLines = 3)
        if (inputs.isEmpty()) Txt(S["no_midi"], 13, modifier = Modifier.padding(top = 10.dp))
        inputs.forEach { name ->
            ListRow(name == connected, {
                if (ctrl.platform.openMidiInput(name) { ctrl.onMidi(it) }) connected = name else ctrl.showToast(S["failed"])
            }) { Txt(name, 13) }
        }
    }
}

// ------------------------------------------------------------------ settings

@Composable
fun SettingsScreen(ctrl: AppController) {
    val g = ctrl.fw.project.global
    var refresh by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE") val r = refresh + ctrl.revision
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Section(S["language"]) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Btn("Deutsch", selected = S.lang == "de") { ctrl.setLanguage("de") }
                Btn("English", selected = S.lang == "en") { ctrl.setLanguage("en") }
            }
        }
        Section("Firmware") {
            Toggle(S["chain"], g.patternChain) { g.patternChain = it; ctrl.engine?.setChainEnabled(it); refresh++ }
            Toggle(S["metronome"], g.metronome) { g.metronome = it; refresh++ }
        }
        Section("Touch") {
            Toggle(S["shift_lock"], g.shiftLock) { g.shiftLock = it; refresh++ }
            Toggle(S["haptics"], g.haptics) { g.haptics = it; refresh++ }
            SliderRow(S["knob_sens"], g.knobSensitivity, 0.3f, 3f, { it.fx(1) + "×" }, { g.knobSensitivity = it; refresh++ }, 130)
        }
        Section(S["audio"]) {
            Toggle(S["voices48"], g.performancePolyphony) {
                g.performancePolyphony = it
                ctrl.engine?.setPolyphony(if (it) Limits.EXT_POLYPHONY else Limits.HW_POLYPHONY); refresh++
            }
            Toggle(S["low_latency"], ctrl.settings.lowLatency) { ctrl.settings.lowLatency = it; ctrl.saveSettings(); ctrl.pauseAudio(); ctrl.resumeAudio(); refresh++ }
            Stepper(S["buffer"], ctrl.settings.bufferBursts, 1, 8) { ctrl.settings.bufferBursts = it; ctrl.saveSettings(); ctrl.pauseAudio(); ctrl.resumeAudio(); refresh++ }
            val info = ctrl.engine?.outputInfo()
            if (info != null && info[0] > 0) Txt("${info[0]} Hz · burst ${info[1]} · xruns ${info[2]} · ${(info[3] / 10f).fx(1)} ms", 12, Ui.dim)
            Txt("Samples: ${ctrl.samplesLoaded} · " + (if (ctrl.audioRunning) "Audio OK" else "Audio off"), 12, Ui.dim)
        }
        Section(S["about"]) { Txt(S["about_text"], 12, Ui.dim, maxLines = 5) }
        Spacer(Modifier.height(20.dp))
    }
}

