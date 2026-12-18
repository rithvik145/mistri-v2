package com.example.mistri

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlin.math.abs

private val Bg = Color(0xFF0B0F14)
private val Card = Color(0xFF141B25)
private val Muted = Color(0xFF9CA3AF)
private val Yellow = Color(0xFFEAB308)
private val Green = Color(0xFF22C55E)
private val Amber = Color(0xFFF59E0B)
private val Red = Color(0xFFEF4444)

enum class CheckStep { TYPE, PLACE, RECORD, RESULT }

/** Everything the health check screen shows. The activity owns it and does the work; the screen only draws it. */
class CheckState {
    var step by mutableStateOf(CheckStep.TYPE)
    var hasPhoto by mutableStateOf(false)
    var photoVersion by mutableIntStateOf(0)
    var guessing by mutableStateOf(false)
    var guess by mutableStateOf<TypeGuess?>(null)
    var modelMissing by mutableStateOf(false)
    var type by mutableStateOf<MachineType?>(null)
    var seconds by mutableIntStateOf(20)
    var mountSkipped by mutableStateOf(false)
    var tooShort by mutableStateOf(false)
    var result by mutableStateOf<CheckRecord?>(null)
    var savedAsNormal by mutableStateOf(false)
    var exporting by mutableStateOf(false)

    fun reset(knownType: MachineType?) {
        step = CheckStep.TYPE
        hasPhoto = false
        guessing = false
        guess = null
        modelMissing = false
        type = knownType
        mountSkipped = false
        tooShort = false
        result = null
        savedAsNormal = false
        exporting = false
    }
}

fun healthColor(h: Health) = when (h) {
    Health.HEALTHY -> Green
    Health.WARNING -> Amber
    Health.CRITICAL -> Red
    else -> Muted
}

@Composable
fun HealthCheckScreen(
    lang: Lang,
    machine: String,
    state: CheckState,
    photo: File,
    recorder: VibrationRecorder,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onPickType: (MachineType) -> Unit,
    onNext: () -> Unit,
    onRecord: () -> Unit,
    onSaveAsNormal: () -> Unit,
    onExport: (CheckRecord) -> Unit,
    onHelp: (CheckRecord) -> Unit,
    onAgain: () -> Unit,
    onBack: () -> Unit,
) {
    val w = checkWords(lang)
    Column(
        Modifier.fillMaxSize().background(Bg).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(w.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(machine, color = Muted, fontSize = 15.sp)
        when (state.step) {
            CheckStep.TYPE -> TypeStep(lang, w, state, photo, onCamera, onGallery, onPickType, onNext)
            CheckStep.PLACE -> PlaceStep(w, state, recorder, onNext)
            CheckStep.RECORD -> RecordStep(w, state, recorder, onRecord)
            CheckStep.RESULT -> state.result?.let {
                CheckResult(lang, it, savedAsNormal = state.savedAsNormal, exporting = state.exporting, onSaveAsNormal = onSaveAsNormal, onExport = onExport, onHelp = onHelp)
                Action(w.again, Card, Color.White, onAgain)
            }
        }
        Action(if (state.step == CheckStep.RESULT) w.done else w.back, Card, Color.White, onBack)
    }
}

@Composable
private fun TypeStep(
    lang: Lang, w: CheckWords, state: CheckState, photo: File,
    onCamera: () -> Unit, onGallery: () -> Unit, onPickType: (MachineType) -> Unit, onNext: () -> Unit,
) {
    Text(w.step1, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    Text(w.photoHint, color = Color(0xFFD1D5DB), fontSize = 15.sp)
    if (state.hasPhoto) {
        val bitmap = remember(state.photoVersion) { runCatching { uprightBitmap(photo, 800) }.getOrNull() ?: BitmapFactory.decodeFile(photo.path) }
        bitmap?.let {
            Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f)) { Action(w.camera, Yellow, Color.Black, onCamera) }
        Box(Modifier.weight(1f)) { Action(w.gallery, Card, Color.White, onGallery) }
    }
    when {
        state.guessing -> Text(w.thinking, color = Muted)
        state.modelMissing -> Text(w.noModel, color = Color(0xFFFCA5A5))
        state.hasPhoto -> {
            val g = state.guess
            if (g != null && g.confidence >= TYPE_CONFIDENT) {
                Text(w.topMatch(machineTypeName(lang, g.type), (g.confidence * 100).toInt()), color = Green, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            } else {
                g?.let { Text(w.topMatch(machineTypeName(lang, it.type), (it.confidence * 100).toInt()), color = Muted, fontSize = 14.sp) }
                Text(w.lowConfidence, color = Amber, fontSize = 15.sp)
            }
            Text(if (g?.model == TypeModel.CUSTOM) w.customModel else w.generalModel, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
    Text(w.pickType, color = Color.White, fontSize = 15.sp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (t in MachineType.entries) {
            val selected = t == state.type
            Text(
                machineTypeName(lang, t),
                color = if (selected) Color.Black else Color.White,
                fontSize = 14.sp,
                modifier = Modifier.clip(CircleShape).background(if (selected) Yellow else Card).clickable { onPickType(t) }.padding(horizontal = 14.dp, vertical = 9.dp),
            )
        }
    }
    if (state.type != null) Action(w.next, Yellow, Color.Black, onNext)
}

@Composable
private fun PlaceStep(w: CheckWords, state: CheckState, recorder: VibrationRecorder, onNext: () -> Unit) {
    Text(w.step2, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    Text(w.placeHint, color = Color(0xFFD1D5DB), fontSize = 15.sp, lineHeight = 21.sp)
    Waveform(recorder.waveform)
    Text(if (recorder.steady) w.steadyOk else w.steadyNo, color = if (recorder.steady) Green else Amber, fontSize = 15.sp)
    val tapped = recorder.taps >= 2
    Text(if (tapped) w.tapOk else w.tapHint, color = if (tapped) Green else Color.White, fontSize = 15.sp)
    if (!recorder.hasGyroscope) Text(w.noGyro, color = Muted, fontSize = 12.sp)
    if (recorder.steady && tapped) Action(w.next, Yellow, Color.Black, onNext)
    Text(w.skipMount, color = Muted, fontSize = 14.sp, modifier = Modifier.clip(CircleShape).clickable {
        state.mountSkipped = true
        onNext()
    }.padding(horizontal = 12.dp, vertical = 8.dp))
}

@Composable
private fun RecordStep(w: CheckWords, state: CheckState, recorder: VibrationRecorder, onRecord: () -> Unit) {
    Text(w.step3, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    Waveform(recorder.waveform)
    if (recorder.sampleRate > 0) {
        Text(w.rate(recorder.sampleRate.toInt(), (recorder.sampleRate / 2).toInt()), color = Muted, fontSize = 13.sp)
    }
    if (recorder.recording) {
        Text(w.recording(recorder.secondsLeft), color = Yellow, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(w.dontTouch, color = Color(0xFFD1D5DB), fontSize = 15.sp)
    } else {
        Text(w.duration, color = Color.White, fontSize = 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (s in listOf(10, 20, 30)) {
                val selected = s == state.seconds
                Text(
                    "$s s", color = if (selected) Color.Black else Color.White,
                    modifier = Modifier.clip(CircleShape).background(if (selected) Yellow else Card).clickable { state.seconds = s }.padding(horizontal = 18.dp, vertical = 10.dp),
                )
            }
        }
        if (state.tooShort) Text(w.tooShort, color = Color(0xFFFCA5A5))
        Action(w.record, Yellow, Color.Black, onRecord)
    }
}

/** The result of a check, used both right after recording and when opening a saved check. */
@Composable
fun CheckResult(
    lang: Lang,
    check: CheckRecord,
    savedAsNormal: Boolean = false,
    exporting: Boolean = false,
    onSaveAsNormal: (() -> Unit)? = null,
    onExport: (CheckRecord) -> Unit,
    onHelp: (CheckRecord) -> Unit,
) {
    val w = checkWords(lang)
    val r = check.result
    Column(
        Modifier.fillMaxWidth().background(Card, RoundedCornerShape(20.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(w.resultTitle + " · " + alertTime(lang, check.time), color = Muted, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(18.dp).background(healthColor(r.health), CircleShape))
            Text(w.health(r.health), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
        r.score?.let { Text(w.score(it), color = healthColor(r.health), fontSize = 34.sp, fontWeight = FontWeight.Bold) }
        check.type?.let { Text(machineTypeName(lang, it), color = Muted, fontSize = 14.sp) }
        r.defect?.let { d ->
            Text("${w.defect}: ${defectName(lang, d)}", color = Color(0xFFFCA5A5), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            r.defectConfidence?.let { p ->
                val pct = (p * 100).toInt()
                Text(if (r.defectSource == DefectSource.MODEL) w.modelConfidence(pct, "dataset") else w.ruleConfidence(pct), color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
        r.taughtName?.let { Text(teachWords(lang).looksLike(it), color = Yellow, fontSize = 15.sp) }
    }
    if (r.normalSpectrum != null || r.health == Health.NO_REFERENCE) {
        Text(w.chart, color = Muted, fontSize = 13.sp)
        CompareChart(r)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (r.normalSpectrum != null) Legend(Green, w.chartNormal)
            Legend(Yellow, w.chartLive)
            Text("0–${CHART_MAX_HZ.toInt()} Hz", color = Muted, fontSize = 12.sp)
        }
    }
    Section(w.whatItMeans, explanation(lang, r))
    Section(w.whatToDo, suggestedAction(lang, r))
    when (r.reference) {
        Reference.OWN_BASELINE -> Text(w.referenceOwn, color = Muted, fontSize = 12.sp)
        Reference.TYPE_BASELINE -> Text(w.referenceType, color = Muted, fontSize = 12.sp)
        Reference.NONE -> Unit
    }
    Text(w.rate(r.sampleRate.toInt(), (r.sampleRate / 2).toInt()), color = Muted, fontSize = 12.sp)
    Text(w.screening, color = Color(0xFFD1D5DB), fontSize = 12.sp, lineHeight = 17.sp)
    if (onSaveAsNormal != null && (r.health == Health.NO_REFERENCE || r.health == Health.HEALTHY)) {
        if (savedAsNormal) Text(w.savedAsNormal, color = Green, fontSize = 14.sp)
        else Action(w.saveAsNormal, if (r.health == Health.NO_REFERENCE) Yellow else Card, if (r.health == Health.NO_REFERENCE) Color.Black else Color.White, onSaveAsNormal)
    }
    if (r.health == Health.WARNING || r.health == Health.CRITICAL) Action(w.getHelp, Red, Color.White) { onHelp(check) }
    Action(if (exporting) "..." else w.exportPdf, Card, Color.White) { if (!exporting) onExport(check) }
}

@Composable
private fun Section(title: String, body: String) {
    Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(body, color = Color(0xFFD1D5DB), fontSize = 15.sp, lineHeight = 22.sp)
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(width = 16.dp, height = 3.dp).background(color))
        Text(label, color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun CompareChart(r: HealthResult) {
    Canvas(Modifier.fillMaxWidth().height(180.dp).background(Card, RoundedCornerShape(16.dp)).padding(10.dp)) {
        for (i in 1..3) drawLine(Color(0xFF1F2937), Offset(size.width * i / 4, 0f), Offset(size.width * i / 4, size.height))
        fun trace(s: FloatArray?, color: Color) {
            if (s == null) return
            val path = Path()
            var first = true
            for (k in s.indices) {
                val hz = k * r.hzPerBin
                if (hz > CHART_MAX_HZ) break
                val px = size.width * hz / CHART_MAX_HZ
                val py = size.height * (1f - chartLevel(s[k]))
                if (first) path.moveTo(px, py) else path.lineTo(px, py)
                first = false
            }
            drawPath(path, color, style = Stroke(2.dp.toPx()))
        }
        trace(r.normalSpectrum, Green)
        trace(r.liveSpectrum, Yellow)
    }
}

/** The live vibration over the last few seconds, scaled to its own largest swing. */
@Composable
fun Waveform(points: FloatArray) {
    Canvas(Modifier.fillMaxWidth().height(120.dp).background(Card, RoundedCornerShape(16.dp)).padding(8.dp)) {
        val mid = size.height / 2
        drawLine(Color(0xFF1F2937), Offset(0f, mid), Offset(size.width, mid))
        val peak = (points.maxOfOrNull { abs(it) } ?: 0f).coerceAtLeast(0.05f)
        val path = Path()
        for (i in points.indices) {
            val px = size.width * i / (points.size - 1).coerceAtLeast(1)
            val py = mid - mid * 0.9f * points[i] / peak
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawPath(path, Yellow, style = Stroke(1.5.dp.toPx()))
    }
}

@Composable
fun Action(label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(bg).clickable(onClick = onClick).padding(vertical = 16.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun ChecksScreen(lang: Lang, machine: String, checks: List<CheckRecord>, onOpen: (CheckRecord) -> Unit, onBack: () -> Unit) {
    val w = checkWords(lang)
    Column(
        Modifier.fillMaxSize().background(Bg).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(w.historyTitle, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(machine, color = Muted, fontSize = 15.sp)
        if (checks.isEmpty()) Text(w.historyEmpty, color = Color(0xFFD1D5DB), fontSize = 16.sp)
        for (c in checks.sortedByDescending { it.time }) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).clickable { onOpen(c) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(14.dp).background(healthColor(c.result.health), CircleShape))
                Column(Modifier.weight(1f)) {
                    Text(w.health(c.result.health) + (c.result.score?.let { " · ${w.score(it)}" } ?: ""), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(alertTime(lang, c.time) + (c.result.defect?.let { " · " + defectName(lang, it) } ?: ""), color = Muted, fontSize = 13.sp)
                }
                Text("›", color = Muted, fontSize = 22.sp)
            }
        }
        Action(w.back, Card, Color.White, onBack)
    }
}
