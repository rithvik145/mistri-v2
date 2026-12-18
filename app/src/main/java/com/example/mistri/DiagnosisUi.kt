package com.example.mistri

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

sealed interface Diagnosis {
    data object Working : Diagnosis
    data class Ready(val text: String) : Diagnosis
    data class Failed(val problem: AiProblem, val code: Int = 0) : Diagnosis
}

@Composable
fun DiagnosisScreen(
    state: Diagnosis,
    lang: Lang,
    onSend: (String) -> Unit,
    onListen: (String) -> Unit,
    onRetake: () -> Unit,
    onClose: () -> Unit,
) {
    val w = words(lang)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F14))
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(w.says, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF111827), RoundedCornerShape(24.dp))
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (state) {
                Diagnosis.Working -> {
                    CircularProgressIndicator(color = Color(0xFFEAB308))
                    Text(w.looking, color = Color.White, fontSize = 18.sp)
                }
                is Diagnosis.Ready -> Text(state.text, color = Color.White, fontSize = 20.sp, lineHeight = 31.sp)
                is Diagnosis.Failed -> Text(aiErrorText(lang, state.problem, state.code), color = Color(0xFFFCA5A5), fontSize = 18.sp)
            }
        }
        if (state is Diagnosis.Ready) {
            BigButton(w.send, Color(0xFF16A34A), Color.White) { onSend(state.text) }
            BigButton(w.listen, Color(0xFF1F2937), Color.White) { onListen(state.text) }
            Text(w.canBeWrong, color = Color(0xFF9CA3AF), fontSize = 13.sp)
        }
        if (state != Diagnosis.Working) {
            BigButton(askWords(lang).askAgain, Color(0xFFEAB308), Color.Black, onRetake)
        }
        BigButton(w.back, Color(0xFF1F2937), Color.White, onClose)
    }
}

@Composable
fun BigButton(label: String, container: Color, content: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp),
    ) {
        Text(label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

