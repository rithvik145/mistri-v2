package com.example.mistri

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFF0B0F14)
private val Card = Color(0xFF141B25)
private val Muted = Color(0xFF9CA3AF)
private val Yellow = Color(0xFFEAB308)
private val Green = Color(0xFF22C55E)

enum class HelpTab { MECHANIC, PARTS, MINE }

/** Why a search found nothing to show. */
enum class HelpProblem { NO_PERMISSION, NO_LOCATION, OFFLINE }

class HelpWords(
    val title: String,
    val because: (String) -> String,
    val tabs: (HelpTab) -> String,
    val find: String,
    val searching: String,
    val partsFor: (String) -> String,
    val nothing: String,
    val problem: (HelpProblem) -> String,
    val km: (Double) -> String,
    val call: String,
    val directions: String,
    val save: String,
    val saved: String,
    val matches: String,
    val source: String,
    val mineEmpty: String,
    val add: String,
    val name: String,
    val phone: String,
    val note: String,
    val mechanic: String,
    val parts: String,
    val cancel: String,
    val favourite: String,
    val delete: String,
    val back: String,
    val locationWhy: String,
)

fun helpWords(lang: Lang) = when (lang) {
    Lang.ENGLISH -> HelpWords(
        "Get help", { "For: $it" },
        { when (it) { HelpTab.MECHANIC -> "Mechanics"; HelpTab.PARTS -> "Spare parts"; HelpTab.MINE -> "My list" } },
        "Find near me", "Searching nearby...", { "Showing dealers likely to stock parts for: $it" },
        "Nothing found nearby on the map. Try My list, or ask a local motor-rewinding shop.",
        { when (it) { HelpProblem.NO_PERMISSION -> "Location permission was not given, so nearby places can't be found. Your own list still works."; HelpProblem.NO_LOCATION -> "Could not get your location. Turn on location and try again."; HelpProblem.OFFLINE -> "No internet. Showing your own list instead." } },
        { "%.1f km".format(it) }, "Call", "Directions", "☆ Save", "★ Saved", "Matches the problem",
        "Map data © OpenStreetMap contributors. Small shops may be missing; phone numbers may be out of date.",
        "Your list is empty. Add a mechanic or dealer you trust so they are here even without internet.",
        "+ Add to my list", "Name", "Phone", "Note (optional)", "Mechanic", "Parts dealer", "Cancel", "Favourite", "Delete", "Back",
        "Your location is used only for this search and is not saved.",
    )
    Lang.HINDI -> HelpWords(
        "मदद लें", { "किसके लिए: $it" },
        { when (it) { HelpTab.MECHANIC -> "मिस्त्री"; HelpTab.PARTS -> "स्पेयर पार्ट्स"; HelpTab.MINE -> "मेरी सूची" } },
        "मेरे पास खोजें", "पास में खोज रहा हूँ...", { "इसके पुर्ज़े रखने वाली दुकानें: $it" },
        "नक्शे पर पास में कुछ नहीं मिला। मेरी सूची देखें, या पास की मोटर-वाइंडिंग दुकान से पूछें।",
        { when (it) { HelpProblem.NO_PERMISSION -> "लोकेशन की अनुमति नहीं मिली, इसलिए पास की जगहें नहीं मिल सकतीं। आपकी अपनी सूची फिर भी चलेगी।"; HelpProblem.NO_LOCATION -> "आपकी लोकेशन नहीं मिली। लोकेशन चालू करके फिर कोशिश करें।"; HelpProblem.OFFLINE -> "इंटरनेट नहीं है। आपकी अपनी सूची दिखा रहे हैं।" } },
        { "%.1f किमी".format(it) }, "कॉल करें", "रास्ता", "☆ सेव", "★ सेव है", "इस खराबी से मेल",
        "नक्शे का डेटा © OpenStreetMap योगदानकर्ता। छोटी दुकानें छूट सकती हैं; फ़ोन नंबर पुराने हो सकते हैं।",
        "आपकी सूची खाली है। भरोसे के मिस्त्री या दुकान जोड़ें ताकि बिना इंटरनेट भी मिलें।",
        "+ मेरी सूची में जोड़ें", "नाम", "फ़ोन", "नोट (ज़रूरी नहीं)", "मिस्त्री", "पुर्ज़े की दुकान", "रद्द करें", "पसंदीदा", "हटाएँ", "वापस",
        "आपकी लोकेशन सिर्फ़ इस खोज के लिए है और सेव नहीं होती।",
    )
    Lang.TAMIL -> HelpWords(
        "உதவி தேடுங்க", { "எதுக்கு: $it" },
        { when (it) { HelpTab.MECHANIC -> "மெக்கானிக்"; HelpTab.PARTS -> "ஸ்பேர் பார்ட்ஸ்"; HelpTab.MINE -> "என் லிஸ்ட்" } },
        "பக்கத்தில தேடு", "பக்கத்தில தேடுறேன்...", { "இதுக்கு பாகம் வைச்சிருக்கக்கூடிய கடைகள்: $it" },
        "Map-ல பக்கத்தில எதுவும் கிடைக்கல. என் லிஸ்ட் பாருங்க, இல்ல பக்கத்து மோட்டார் rewinding கடையில கேளுங்க.",
        { when (it) { HelpProblem.NO_PERMISSION -> "Location அனுமதி கிடைக்கல, அதனால பக்கத்து இடங்களை தேட முடியாது. உங்க லிஸ்ட் வேலை செய்யும்."; HelpProblem.NO_LOCATION -> "உங்க location கிடைக்கல. Location on பண்ணி மறுபடி முயற்சி பண்ணுங்க."; HelpProblem.OFFLINE -> "இன்டர்நெட் இல்ல. உங்க லிஸ்ட் காட்டுறேன்." } },
        { "%.1f கி.மீ".format(it) }, "Call", "வழி", "☆ Save", "★ Saved", "பிரச்சனைக்கு பொருந்துது",
        "Map data © OpenStreetMap contributors. சின்ன கடைகள் இல்லாம இருக்கலாம்; போன் நம்பர் பழசா இருக்கலாம்.",
        "உங்க லிஸ்ட் காலியா இருக்கு. நம்பிக்கையான மெக்கானிக் அல்லது கடையை சேருங்க, இன்டர்நெட் இல்லாமலும் கிடைக்கும்.",
        "+ என் லிஸ்ட்ல சேரு", "பெயர்", "போன்", "குறிப்பு (விருப்பம்)", "மெக்கானிக்", "பார்ட்ஸ் கடை", "வேண்டாம்", "பிடித்தது", "நீக்கு", "பின்னாடி",
        "உங்க location இந்த தேடலுக்கு மட்டும், save ஆகாது.",
    )
}

@Composable
fun HelpScreen(
    lang: Lang,
    defect: Defect?,
    loading: Boolean,
    problem: HelpProblem?,
    results: Map<PlaceKind, List<Place>?>,
    contacts: List<Contact>,
    onFind: (PlaceKind) -> Unit,
    onCall: (String) -> Unit,
    onDirections: (Double, Double, String) -> Unit,
    onSavePlace: (Place) -> Unit,
    onAdd: (Contact) -> Unit,
    onFavourite: (Contact) -> Unit,
    onDelete: (Contact) -> Unit,
    onBack: () -> Unit,
) {
    val w = helpWords(lang)
    var tab by rememberSaveable { mutableStateOf(HelpTab.MECHANIC) }
    Column(
        Modifier.fillMaxSize().background(Bg).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(w.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        defect?.let { Text(w.because(defectName(lang, it)), color = Color(0xFFFCA5A5), fontSize = 15.sp) }
        Row(Modifier.fillMaxWidth().background(Card, CircleShape).padding(4.dp)) {
            for (t in HelpTab.entries) {
                val selected = t == tab
                Box(
                    Modifier.weight(1f).height(40.dp).clip(CircleShape).background(if (selected) Yellow else Color.Transparent).clickable { tab = t },
                    contentAlignment = Alignment.Center,
                ) { Text(w.tabs(t), color = if (selected) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
            }
        }
        val saved = contacts.map { it.name.lowercase() to it.phone }.toSet()
        if (tab == HelpTab.MINE) {
            MyList(w, contacts, onCall, onDirections, onFavourite, onDelete, onAdd)
        } else {
            val kind = if (tab == HelpTab.MECHANIC) PlaceKind.MECHANIC else PlaceKind.PARTS
            if (kind == PlaceKind.PARTS) Text(w.partsFor(defectKeywords(defect).joinToString(", ")), color = Muted, fontSize = 13.sp)
            // Favourites of this kind are always shown first, even offline.
            contacts.filter { it.favourite && it.kind == kind }.forEach { c ->
                PlaceCard(w, c.name, c.note.ifBlank { null }, c.phone.ifBlank { null }, null, c.lat, c.lon, matches = false, isSaved = true, onCall, onDirections) {}
            }
            Action(if (loading) w.searching else w.find, Yellow, Color.Black) { if (!loading) onFind(kind) }
            Text(w.locationWhy, color = Muted, fontSize = 12.sp)
            problem?.let { Text(w.problem(it), color = Color(0xFFFCA5A5), fontSize = 14.sp) }
            val list = results[kind]
            if (list != null) {
                if (list.isEmpty()) Text(w.nothing, color = Color(0xFFD1D5DB), fontSize = 15.sp)
                for (p in list) {
                    PlaceCard(w, p.name, p.address, p.phone, p.distanceKm, p.lat, p.lon, p.matchesDefect, (p.name.lowercase() to (p.phone ?: "")) in saved, onCall, onDirections) { onSavePlace(p) }
                }
                Text(w.source, color = Muted, fontSize = 11.sp)
            }
        }
        Action(w.back, Card, Color.White, onBack)
    }
}

@Composable
private fun PlaceCard(
    w: HelpWords, name: String, detail: String?, phone: String?, km: Double?, lat: Double?, lon: Double?,
    matches: Boolean, isSaved: Boolean,
    onCall: (String) -> Unit, onDirections: (Double, Double, String) -> Unit, onSave: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            km?.let { Text(w.km(it), color = Muted, fontSize = 13.sp) }
        }
        if (matches) Text(w.matches, color = Green, fontSize = 12.sp)
        detail?.let { Text(it, color = Muted, fontSize = 13.sp) }
        phone?.let { Text(it, color = Color(0xFFD1D5DB), fontSize = 14.sp) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (phone != null) Chip(w.call, Yellow, Color.Black) { onCall(phone) }
            if (lat != null && lon != null) Chip(w.directions, Color(0xFF1F2937), Color.White) { onDirections(lat, lon, name) }
            Chip(if (isSaved) w.saved else w.save, Color(0xFF1F2937), if (isSaved) Yellow else Color.White) { if (!isSaved) onSave() }
        }
    }
}

@Composable
private fun Chip(label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(CircleShape).background(bg).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp))
}

@Composable
private fun MyList(
    w: HelpWords, contacts: List<Contact>,
    onCall: (String) -> Unit, onDirections: (Double, Double, String) -> Unit,
    onFavourite: (Contact) -> Unit, onDelete: (Contact) -> Unit, onAdd: (Contact) -> Unit,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    if (contacts.isEmpty() && !adding) Text(w.mineEmpty, color = Color(0xFFD1D5DB), fontSize = 15.sp, lineHeight = 21.sp)
    for (c in contacts.sortedWith(compareByDescending<Contact> { it.favourite }.thenBy { it.name.lowercase() })) {
        Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (c.favourite) "★ " else "") + c.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(if (c.kind == PlaceKind.MECHANIC) w.mechanic else w.parts, color = Muted, fontSize = 12.sp)
            }
            if (c.note.isNotBlank()) Text(c.note, color = Muted, fontSize = 13.sp)
            if (c.phone.isNotBlank()) Text(c.phone, color = Color(0xFFD1D5DB), fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (c.phone.isNotBlank()) Chip(w.call, Yellow, Color.Black) { onCall(c.phone) }
                if (c.lat != null && c.lon != null) Chip(w.directions, Color(0xFF1F2937), Color.White) { onDirections(c.lat, c.lon, c.name) }
                Chip(if (c.favourite) "★" else "☆", Color(0xFF1F2937), Yellow) { onFavourite(c) }
                Chip(w.delete, Color(0xFF1F2937), Color(0xFFFCA5A5)) { onDelete(c) }
            }
        }
    }
    if (adding) {
        var name by rememberSaveable { mutableStateOf("") }
        var phone by rememberSaveable { mutableStateOf("") }
        var note by rememberSaveable { mutableStateOf("") }
        var mechanic by rememberSaveable { mutableStateOf(true) }
        val colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = Yellow, unfocusedBorderColor = Muted, focusedLabelColor = Yellow, unfocusedLabelColor = Muted, cursorColor = Yellow)
        Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(16.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text(w.name) }, singleLine = true, colors = colors, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(phone, { phone = it }, label = { Text(w.phone) }, singleLine = true, colors = colors, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(note, { note = it }, label = { Text(w.note) }, singleLine = true, colors = colors, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(w.mechanic, if (mechanic) Yellow else Color(0xFF1F2937), if (mechanic) Color.Black else Color.White) { mechanic = true }
                Chip(w.parts, if (!mechanic) Yellow else Color(0xFF1F2937), if (!mechanic) Color.Black else Color.White) { mechanic = false }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(w.save.removePrefix("☆ "), Yellow, Color.Black) {
                    if (name.isNotBlank()) {
                        onAdd(newContact(name, phone, if (mechanic) PlaceKind.MECHANIC else PlaceKind.PARTS, note))
                        adding = false
                    }
                }
                Chip(w.cancel, Color(0xFF1F2937), Color.White) { adding = false }
            }
        }
    } else {
        Action(w.add, Card, Color.White) { adding = true }
    }
}
