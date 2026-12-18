package com.example.mistri

import androidx.compose.foundation.Image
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

/** Where reading a nameplate photo has got to. */
sealed interface PlateReading {
    data object Idle : PlateReading
    data object Working : PlateReading
    data class Done(val text: String, val plate: Nameplate) : PlateReading
    data object Failed : PlateReading
}

private val Surface = Color(0xFF141B25)
private val Muted = Color(0xFF9CA3AF)
private val Yellow = Color(0xFFEAB308)

@Composable
fun NameplateScreen(
    lang: Lang,
    machine: String,
    saved: Nameplate?,
    photo: File,
    hasPhoto: Boolean,
    photoVersion: Int,
    reading: PlateReading,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onSave: (Nameplate) -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit,
) {
    val w = nameplateWords(lang)
    val preview = remember(hasPhoto, photoVersion) {
        if (hasPhoto) runCatching { uprightBitmap(photo, 720).asImageBitmap() }.getOrNull() else null
    }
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
        Text(w.hint, color = Color(0xFFD1D5DB), fontSize = 16.sp, lineHeight = 23.sp)

        if (saved != null && reading !is PlateReading.Done) {
            PlateTable(lang, saved)
            TextButton(onClick = onRemove) { Text(w.remove, color = Color(0xFFFCA5A5)) }
        }
        if (preview != null) {
            Image(
                preview,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .clip(RoundedCornerShape(20.dp)),
            )
        }
        when (reading) {
            PlateReading.Idle -> Unit
            PlateReading.Working -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(color = Yellow)
                Text(w.reading, color = Color.White, fontSize = 17.sp, modifier = Modifier.padding(top = 8.dp))
            }
            PlateReading.Failed -> Text(w.failed, color = Color(0xFFFCA5A5), fontSize = 16.sp)
            is PlateReading.Done -> {
                if (reading.plate.isEmpty) {
                    Text(w.nothing, color = Color(0xFFFCA5A5), fontSize = 16.sp, lineHeight = 23.sp)
                } else {
                    PlateTable(lang, reading.plate)
                    BigButton(w.save, Yellow, Color.Black) { onSave(reading.plate) }
                }
                if (reading.text.isNotBlank()) {
                    Text(w.textFound, color = Muted, fontSize = 13.sp)
                    Text(reading.text, color = Muted, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
        }
        BigButton(w.take, if (reading is PlateReading.Done && !reading.plate.isEmpty) Surface else Yellow,
            if (reading is PlateReading.Done && !reading.plate.isEmpty) Color.White else Color.Black, onCamera)
        BigButton(w.gallery, Surface, Color.White, onGallery)
        BigButton(words(lang).back, Surface, Color.White, onBack)
    }
}

@Composable
private fun PlateTable(lang: Lang, plate: Nameplate) {
    val w = nameplateWords(lang)
    Column(
        Modifier
            .fillMaxWidth()
            .background(Surface, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        fun f(v: Float) = if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString()
        plate.rpm?.let { rpm -> Field(w.speed, "$rpm rpm" + (plate.runningHz?.let { " (${w.turns(it)})" } ?: "")) }
        val power = listOfNotNull(plate.kw?.let { "${f(it)} kW" }, plate.hp?.let { "${f(it)} HP" }).joinToString(" / ")
        if (power.isNotEmpty()) Field(w.power, power)
        plate.volts?.let { Field(w.voltage, "$it V") }
        plate.amps?.let { Field(w.current, "${f(it)} A") }
        plate.hz?.let { Field(w.supply, "$it Hz") }
        plate.phase?.let { Field(w.phase, "$it~") }
    }
}

@Composable
private fun Field(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted, fontSize = 16.sp)
        Text(value, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}
