package com.example.mistri

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.log10

private val Background = Color(0xFF0B0F14)
private val Surface = Color(0xFF141B25)
private val Muted = Color(0xFF9CA3AF)
private val Yellow = Color(0xFFEAB308)

/** All on-screen text, so the whole app follows the language buttons. */
class Words(
    val tagline: String,
    val status: (Status) -> Pair<String, String>,
    val steps: List<String>,
    val learn: String,
    val learnAgain: String,
    val show: String,
    val details: String,
    val hideDetails: String,
    val says: String,
    val looking: String,
    val send: String,
    val listen: String,
    val canBeWrong: String,
    val retake: String,
    val back: String,
)

fun words(lang: Lang): Words = when (lang) {
    Lang.ENGLISH -> Words(
        tagline = "Your pocket machine doctor",
        status = {
            when (it) {
                Status.NO_BASELINE -> "Let's begin" to "Three easy steps"
                Status.LEARNING -> "Listening..." to "Keep the machine running. Don't touch the phone."
                Status.NORMAL -> "All good" to "Your machine feels normal"
                Status.CHECKING -> "One moment" to "Something feels different. Let me make sure."
                Status.ALERT -> "Problem found" to "Switch your machine off and check it"
                Status.STOPPED -> "Machine is off" to "I'll keep watching when it starts again"
                Status.MOVED -> "Phone moved" to "Put it back on the machine and press Learn again"
            }
        },
        steps = listOf("Keep the phone on your machine", "Switch the machine on", "Press the yellow button"),
        learn = "Check my machine", learnAgain = "Learn again", show = "Show Mistri the problem",
        details = "Show technical details", hideDetails = "Hide technical details",
        says = "Mistri says", looking = "Looking at your machine...",
        send = "Send to mechanic", listen = "Listen again",
        canBeWrong = "AI can be wrong. When in doubt, ask a mechanic.",
        retake = "Take another photo", back = "Back",
    )
    Lang.HINDI -> Words(
        tagline = "आपकी जेब में मशीन का डॉक्टर",
        status = {
            when (it) {
                Status.NO_BASELINE -> "शुरू करें" to "तीन आसान कदम"
                Status.LEARNING -> "सुन रहा हूँ..." to "मशीन चलने दें। फ़ोन को न छुएँ।"
                Status.NORMAL -> "सब ठीक है" to "आपकी मशीन सही चल रही है"
                Status.CHECKING -> "एक मिनट" to "कुछ अलग लग रहा है। मैं देखता हूँ।"
                Status.ALERT -> "दिक्कत मिली" to "मशीन बंद करें और जाँच करें"
                Status.STOPPED -> "मशीन बंद है" to "चालू होने पर मैं फिर देखूँगा"
                Status.MOVED -> "फ़ोन हिल गया" to "फ़ोन वापस मशीन पर रखें और 'फिर से सीखो' दबाएँ"
            }
        },
        steps = listOf("फ़ोन मशीन पर रखें", "मशीन चालू करें", "पीला बटन दबाएँ"),
        learn = "मेरी मशीन जाँचो", learnAgain = "फिर से सीखो", show = "Mistri को दिक्कत दिखाएँ",
        details = "तकनीकी जानकारी देखें", hideDetails = "तकनीकी जानकारी छुपाएँ",
        says = "Mistri कहता है", looking = "आपकी मशीन देख रहा हूँ...",
        send = "मिस्त्री को भेजें", listen = "फिर से सुनें",
        canBeWrong = "AI गलत हो सकता है। शक हो तो मिस्त्री से पूछें।",
        retake = "दूसरी फ़ोटो लें", back = "वापस",
    )
    Lang.TAMIL -> Words(
        tagline = "உங்க மெஷினுக்கு ஒரு டாக்டர்",
        status = {
            when (it) {
                Status.NO_BASELINE -> "ஆரம்பிக்கலாம்" to "மூணு ஈஸியான steps"
                Status.LEARNING -> "கேக்குறேன்..." to "மெஷின் ஓடட்டும். போனை தொடாதீங்க."
                Status.NORMAL -> "எல்லாம் நல்லா இருக்கு" to "உங்க மெஷின் சரியா ஓடுது"
                Status.CHECKING -> "ஒரு நிமிஷம்" to "ஏதோ வித்தியாசமா இருக்கு. பாக்குறேன்."
                Status.ALERT -> "பிரச்சனை இருக்கு" to "மெஷினை off பண்ணி பாருங்க"
                Status.STOPPED -> "மெஷின் off-ல இருக்கு" to "திரும்ப ஓடும்போது பாக்குறேன்"
                Status.MOVED -> "போன் நகர்ந்துடுச்சு" to "போனை மெஷின் மேல திரும்ப வைச்சு 'மறுபடி கத்துக்கோ' அழுத்துங்க"
            }
        },
        steps = listOf("போனை மெஷின் மேல வைங்க", "மெஷினை on பண்ணுங்க", "மஞ்சள் button-ஐ அழுத்துங்க"),
        learn = "என் மெஷினை check பண்ணு", learnAgain = "மறுபடி கத்துக்கோ", show = "Mistri-க்கு காட்டுங்க",
        details = "Technical details பாருங்க", hideDetails = "Technical details மறைங்க",
        says = "Mistri சொல்றது", looking = "உங்க மெஷினை பாக்குறேன்...",
        send = "மெக்கானிக்குக்கு அனுப்புங்க", listen = "மறுபடி கேளுங்க",
        canBeWrong = "AI தப்பா சொல்லலாம். சந்தேகம் இருந்தா மெக்கானிக்கை கேளுங்க.",
        retake = "இன்னொரு photo எடுங்க", back = "பின்னாடி",
    )
}

@Composable
fun MistriScreen(
    status: Status,
    live: Analysis?,
    baseline: Analysis?,
    score: Float,
    sampleRate: Float,
    secondsLeft: Int,
    learnSeconds: Int,
    note: String,
    onLearn: () -> Unit,
    onShow: () -> Unit,
    lang: Lang,
    onLang: (Lang) -> Unit,
    machine: Machine,
    onMachines: () -> Unit,
    fault: Fault? = null,
    alertCount: Int = 0,
    onHistory: () -> Unit = {},
    backgroundOn: Boolean = false,
    watch: Watch? = null,
    onBackground: (Boolean) -> Unit = {},
    soundAlert: Boolean = false,
    micOn: Boolean = false,
    soundScore: Float? = null,
    needsSoundLearning: Boolean = false,
    onMic: (Boolean) -> Unit = {},
    drift: Drift? = null,
    taughtMatch: String? = null,
    canTeach: Boolean = false,
    onTeach: (String) -> Unit = {},
    onCheck: () -> Unit = {},
    checkCount: Int = 0,
    onChecks: () -> Unit = {},
    onHelp: () -> Unit = {},
) {
    val w = words(lang)
    val (title, message) = w.status(status)
    val target = when (status) {
        Status.NO_BASELINE -> Yellow
        Status.LEARNING -> Color(0xFF3B82F6)
        Status.NORMAL -> Color(0xFF22C55E)
        Status.CHECKING -> Color(0xFFF59E0B)
        Status.ALERT -> Color(0xFFEF4444)
        Status.STOPPED -> Color(0xFF6B7280)
        Status.MOVED -> Color(0xFFF97316)
    }
    val color by animateColorAsState(target, tween(500), label = "status")
    var details by rememberSaveable { mutableStateOf(false) }
    var showLimits by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .background(Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), Background, Background)))
            .background(Brush.verticalGradient(listOf(Color.Transparent, Background.copy(alpha = 0.6f))))
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Mistri", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text(w.tagline, color = Muted, fontSize = 13.sp)
        }
        LanguagePicker(lang, onLang)
        MachineChip(lang, machine, onMachines)
        StatusOrb(status, color, secondsLeft, learnSeconds)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = Color.White, fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(message, color = Color(0xFFD1D5DB), fontSize = 17.sp, lineHeight = 25.sp, textAlign = TextAlign.Center)
            if (status == Status.ALERT && (fault != null || soundAlert)) {
                Text(if (soundAlert) soundWords(lang).alertLine else faultText(lang, fault!!), color = Color(0xFFFCA5A5), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
            if (status == Status.ALERT && taughtMatch != null) {
                Text(teachWords(lang).looksLike(taughtMatch), color = Yellow, fontSize = 16.sp, textAlign = TextAlign.Center)
            }
        }
        if (drift != null && drift.worsening && status != Status.LEARNING) {
            Text(
                driftText(lang, drift),
                color = Color(0xFFFDE68A), fontSize = 15.sp, lineHeight = 21.sp,
                modifier = Modifier.fillMaxWidth().background(Color(0xFF3B2F0B), RoundedCornerShape(16.dp)).padding(14.dp),
            )
        }
        if (note.isNotEmpty()) Text(note, color = Color(0xFFFCA5A5), textAlign = TextAlign.Center)

        if (status == Status.NO_BASELINE) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Surface, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                w.steps.forEachIndexed { i, step ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(30.dp).background(Yellow, CircleShape), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                        Text(step, color = Color.White, fontSize = 16.sp)
                    }
                }
            }
        }

        when (status) {
            Status.LEARNING -> Unit
            Status.NO_BASELINE -> {
                BigButton(w.learn, Yellow, Color.Black, onLearn)
                BigButton(w.show, Surface, Color.White, onShow)
            }
            Status.ALERT -> {
                BigButton(w.show, Color(0xFFEF4444), Color.White, onShow)
                BigButton(checkWords(lang).getHelp, Surface, Color.White, onHelp)
                if (canTeach) TeachBox(lang, onTeach)
                BigButton(w.learnAgain, Surface, Color.White, onLearn)
            }
            Status.MOVED -> {
                BigButton(w.learnAgain, Yellow, Color.Black, onLearn)
                BigButton(w.show, Surface, Color.White, onShow)
            }
            else -> {
                BigButton(w.show, Surface, Color.White, onShow)
                BigButton(w.learnAgain, Surface, Color.White, onLearn)
            }
        }

        if (status != Status.LEARNING) BigButton(checkWords(lang).title, Color(0xFF1E3A5F), Color.White, onCheck)

        BackgroundSwitch(lang, backgroundOn, watch, onBackground)
        val sw = soundWords(lang)
        SettingSwitch(sw.toggle, if (micOn && needsSoundLearning) sw.learnAgain else sw.explain, micOn, micOn && needsSoundLearning, onMic)
        Text(
            historyWords(lang).link + if (alertCount > 0) " ($alertCount)" else "",
            color = Muted,
            fontSize = 14.sp,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onHistory)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
        Text(
            checkWords(lang).historyTitle + if (checkCount > 0) " ($checkCount)" else "",
            color = Muted,
            fontSize = 14.sp,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onChecks)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
        Text(
            helpWords(lang).title + " · " + helpWords(lang).tabs(HelpTab.MECHANIC) + " / " + helpWords(lang).tabs(HelpTab.PARTS),
            color = Muted,
            fontSize = 14.sp,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onHelp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
        Text(
            if (details) w.hideDetails else w.details,
            color = Muted,
            fontSize = 14.sp,
            modifier = Modifier
                .clip(CircleShape)
                .clickable { details = !details }
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
        if (details) {
            val tech = techWords(lang)
            Spectrum(live, baseline, tech.spectrum)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Stat(tech.strength, live?.let { "%.3f".format(it.rms) } ?: "-")
                Stat(tech.peak, live?.let { "%.0f Hz".format(it.peakHz) } ?: "-")
                Stat(tech.change, if (baseline != null) "%.1f".format(score) else "-")
                Stat(tech.sensor, if (sampleRate > 0) "%.0f Hz".format(sampleRate) else "-")
                if (soundScore != null) Stat(tech.sound, "%.1f".format(soundScore))
            }
        }

        Text(
            limitsTitle(lang) + if (showLimits) " ▲" else " ▼",
            color = Muted,
            fontSize = 14.sp,
            modifier = Modifier
                .clip(CircleShape)
                .clickable { showLimits = !showLimits }
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )
        if (showLimits) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Surface, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (limit in limits(lang)) {
                    Text("•  $limit", color = Color(0xFFD1D5DB), fontSize = 15.sp, lineHeight = 22.sp)
                }
            }
        }
    }
}

@Composable
private fun LanguagePicker(lang: Lang, onLang: (Lang) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Surface, CircleShape)
            .padding(4.dp),
    ) {
        for (option in Lang.entries) {
            val selected = option == lang
            Box(
                Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(CircleShape)
                    .background(if (selected) Yellow else Color.Transparent)
                    .clickable { onLang(option) },
                contentAlignment = Alignment.Center,
            ) {
                Text(option.label, color = if (selected) Color.Black else Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

/** The big circle. It breathes faster as things get worse, and fills up while learning. */
@Composable
private fun StatusOrb(status: Status, color: Color, secondsLeft: Int, learnSeconds: Int) {
    val period = when (status) {
        Status.ALERT -> 900
        Status.CHECKING -> 1300
        else -> 2400
    }
    val wave by rememberInfiniteTransition(label = "orb").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(period, easing = LinearEasing), RepeatMode.Restart),
        label = "wave",
    )
    val progress by animateFloatAsState(
        1f - secondsLeft / learnSeconds.toFloat(),
        tween(1000, easing = LinearEasing),
        label = "progress",
    )
    Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val core = size.minDimension * 0.34f
            val room = size.minDimension / 2 - core
            if (status != Status.STOPPED) {
                for (i in 0..1) {
                    val p = (wave + i * 0.5f) % 1f
                    drawCircle(color.copy(alpha = 0.35f * (1f - p)), radius = core + room * p)
                }
            }
            drawCircle(Brush.radialGradient(listOf(color, color.copy(alpha = 0.7f))), radius = core)
            if (status == Status.LEARNING) {
                val r = core + 10.dp.toPx()
                drawArc(
                    Color.White, startAngle = -90f, sweepAngle = 360f * progress, useCenter = false,
                    topLeft = center - Offset(r, r), size = Size(r * 2, r * 2),
                    style = Stroke(6.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        val symbol = when (status) {
            Status.NO_BASELINE -> "▶"
            Status.LEARNING -> "$secondsLeft"
            Status.NORMAL -> "✓"
            Status.CHECKING -> "?"
            Status.ALERT -> "!"
            Status.STOPPED -> "■"
            Status.MOVED -> "↻"
        }
        Text(symbol, color = Color.White, fontSize = if (status == Status.STOPPED) 54.sp else 72.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        Text(label, color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun Spectrum(live: Analysis?, baseline: Analysis?, caption: String) {
    Text(caption, color = Muted, fontSize = 13.sp)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(200.dp)
            .background(Surface, RoundedCornerShape(16.dp))
            .padding(10.dp)
    ) {
        for (i in 1..3) {
            val gx = size.width * i / 4
            drawLine(Color(0xFF1F2937), Offset(gx, 0f), Offset(gx, size.height))
        }
        fun trace(a: Analysis?, color: Color) {
            if (a == null) return
            val path = Path()
            var first = true
            for (k in a.spectrum.indices) {
                val hz = k * a.hzPerBin
                if (hz > 100f) break
                // Log scale from 1e-6 to 10 so small and large vibrations both show.
                val level = ((log10(a.spectrum[k] + 1e-6f) + 6f) / 7f).coerceIn(0f, 1f)
                val px = size.width * hz / 100f
                val py = size.height * (1f - level)
                if (first) path.moveTo(px, py) else path.lineTo(px, py)
                first = false
            }
            drawPath(path, color, style = Stroke(width = 2.dp.toPx()))
        }
        trace(baseline, Color(0xFF22C55E))
        trace(live, Color(0xFFEAB308))
    }
}

@Composable
private fun BackgroundSwitch(lang: Lang, on: Boolean, watch: Watch?, onChange: (Boolean) -> Unit) {
    val b = backgroundWords(lang)
    SettingSwitch(
        b.toggle,
        if (on && watch != null) b.state(watch) else b.explain,
        on,
        on && (watch == Watch.HOT || watch == Watch.LOW_BATTERY || watch == Watch.MOVED),
        onChange,
    )
}

/** A card with a title, an on/off switch, and one line of explanation (red when it needs attention). */
@Composable
private fun SettingSwitch(title: String, explain: String, on: Boolean, warn: Boolean, onChange: (Boolean) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Surface, RoundedCornerShape(20.dp))
            .clickable { onChange(!on) }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Switch(
                checked = on,
                onCheckedChange = onChange,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Yellow),
            )
        }
        Text(
            explain,
            color = if (warn) Color(0xFFFCA5A5) else Muted,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
    }
}

/** "Name this problem": a button that opens a one-line box for the owner's own name for the current alert. */
@Composable
private fun TeachBox(lang: Lang, onTeach: (String) -> Unit) {
    val t = teachWords(lang)
    var open by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    if (!open) {
        BigButton(t.button, Surface, Color.White) { open = true }
        return
    }
    Column(
        Modifier.fillMaxWidth().background(Surface, RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(t.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        androidx.compose.material3.OutlinedTextField(
            name, { name = it.take(40) }, placeholder = { Text(t.hint) }, singleLine = true,
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Yellow, unfocusedBorderColor = Muted, cursorColor = Yellow,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { BigButton(t.save, Yellow, Color.Black) { if (name.isNotBlank()) { onTeach(name); open = false; name = "" } } }
            Box(Modifier.weight(1f)) { BigButton(t.cancel, Surface, Color.White) { open = false } }
        }
    }
}
