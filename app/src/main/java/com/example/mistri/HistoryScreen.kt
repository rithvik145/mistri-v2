package com.example.mistri

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Surface = Color(0xFF141B25)
private val Muted = Color(0xFF9CA3AF)

@Composable
fun HistoryScreen(
    lang: Lang,
    machine: String,
    records: List<AlertRecord>,
    onMark: (String, Verdict?) -> Unit,
    onShare: () -> Unit,
    onBack: () -> Unit,
) {
    val w = historyWords(lang)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F14))
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(w.title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(machine, color = Muted, fontSize = 16.sp)
        if (records.isEmpty()) {
            Text(w.empty, color = Color(0xFFD1D5DB), fontSize = 17.sp, lineHeight = 25.sp)
        } else {
            Text(w.tally(tally(records)), color = Color(0xFFEAB308), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            for (record in records.sortedByDescending { it.time }) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Surface, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(alertTime(lang, record.time), color = Muted, fontSize = 14.sp)
                    Text(alertCause(lang, record), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text(w.question, color = Color(0xFFD1D5DB), fontSize = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        VerdictButton(w.real, record.verdict == Verdict.REAL, Color(0xFFDC2626), Modifier.weight(1f)) {
                            onMark(record.id, if (record.verdict == Verdict.REAL) null else Verdict.REAL)
                        }
                        VerdictButton(w.falseAlarm, record.verdict == Verdict.FALSE_ALARM, Color(0xFF4B5563), Modifier.weight(1f)) {
                            onMark(record.id, if (record.verdict == Verdict.FALSE_ALARM) null else Verdict.FALSE_ALARM)
                        }
                    }
                }
            }
            BigButton(w.share, Color(0xFF16A34A), Color.White, onShare)
        }
        BigButton(words(lang).back, Surface, Color.White, onBack)
    }
}

/** Tapping a chosen answer again clears it. */
@Composable
private fun VerdictButton(label: String, chosen: Boolean, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (chosen) color else Color(0xFF1F2937),
            contentColor = Color.White,
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.height(52.dp),
    ) {
        Text((if (chosen) "✓ " else "") + label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
    }
}
