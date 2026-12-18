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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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

class AskWords(
    val title: String,
    val hint: String,
    val takePhoto: String,
    val retakePhoto: String,
    val gallery: String,
    val removePhoto: String,
    val describe: String,
    val ask: String,
    val askAgain: String,
)

fun askWords(lang: Lang): AskWords = when (lang) {
    Lang.ENGLISH -> AskWords(
        title = "Tell Mistri",
        hint = "Add a photo, describe the problem, or both.",
        takePhoto = "Take a photo",
        retakePhoto = "Take another photo",
        gallery = "Choose from gallery",
        removePhoto = "Remove photo",
        describe = "What's wrong? For example: it makes a loud noise and smells like burning",
        ask = "Ask Mistri",
        askAgain = "Ask again",
    )
    Lang.HINDI -> AskWords(
        title = "Mistri को बताएँ",
        hint = "फ़ोटो लें, दिक्कत लिखें, या दोनों।",
        takePhoto = "फ़ोटो लें",
        retakePhoto = "दूसरी फ़ोटो लें",
        gallery = "गैलरी से चुनें",
        removePhoto = "फ़ोटो हटाएँ",
        describe = "क्या दिक्कत है? जैसे: बहुत आवाज़ करती है और जलने की बदबू आती है",
        ask = "Mistri से पूछें",
        askAgain = "फिर से पूछें",
    )
    Lang.TAMIL -> AskWords(
        title = "Mistri-கிட்ட சொல்லுங்க",
        hint = "Photo எடுங்க, பிரச்சனையை எழுதுங்க, இல்ல ரெண்டும்.",
        takePhoto = "Photo எடுங்க",
        retakePhoto = "இன்னொரு photo எடுங்க",
        gallery = "Gallery-ல இருந்து எடுங்க",
        removePhoto = "Photo-வ எடுத்துருங்க",
        describe = "என்ன பிரச்சனை? உதாரணம்: ரொம்ப சத்தம் போடுது, கருகுன வாசனை வருது",
        ask = "Mistri-கிட்ட கேளுங்க",
        askAgain = "மறுபடி கேளுங்க",
    )
}

@Composable
fun AskScreen(
    lang: Lang,
    photo: File,
    hasPhoto: Boolean,
    photoVersion: Int,
    question: String,
    onQuestion: (String) -> Unit,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onRemovePhoto: () -> Unit,
    onAsk: () -> Unit,
    onBack: () -> Unit,
) {
    val a = askWords(lang)
    val yellow = Color(0xFFEAB308)
    val surface = Color(0xFF141B25)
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
        Text(a.title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(a.hint, color = Color(0xFF9CA3AF), fontSize = 16.sp)

        if (preview != null) {
            Image(
                preview,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(20.dp)),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallButton(if (hasPhoto) a.retakePhoto else a.takePhoto, surface, Modifier.weight(1f), onCamera)
            SmallButton(a.gallery, surface, Modifier.weight(1f), onGallery)
        }
        if (hasPhoto) {
            TextButton(onClick = onRemovePhoto) { Text(a.removePhoto, color = Color(0xFF9CA3AF)) }
        }

        OutlinedTextField(
            value = question,
            onValueChange = { onQuestion(it.take(500)) },
            placeholder = { Text(a.describe, color = Color(0xFF6B7280)) },
            minLines = 3,
            maxLines = 6,
            shape = RoundedCornerShape(16.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 17.sp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = yellow,
                unfocusedBorderColor = Color(0xFF374151),
                cursorColor = yellow,
                focusedContainerColor = surface,
                unfocusedContainerColor = surface,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        val ready = hasPhoto || question.isNotBlank()
        Button(
            onClick = onAsk,
            enabled = ready,
            colors = ButtonDefaults.buttonColors(
                containerColor = yellow,
                contentColor = Color.Black,
                disabledContainerColor = Color(0xFF374151),
                disabledContentColor = Color(0xFF9CA3AF),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp),
        ) {
            Text(a.ask, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        BigButton(words(lang).back, surface, Color.White, onBack)
    }
}

@Composable
private fun SmallButton(label: String, container: Color, modifier: Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = Color.White),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.height(64.dp),
    ) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
    }
}
