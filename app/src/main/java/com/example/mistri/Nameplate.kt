package com.example.mistri

import org.json.JSONObject

/** What the motor's nameplate says. Every field is optional: plates differ and photos are imperfect. */
data class Nameplate(
    val rpm: Int? = null,
    val kw: Float? = null,
    val hp: Float? = null,
    val volts: String? = null,
    val amps: Float? = null,
    val hz: Int? = null,
    val phase: Int? = null,
) {
    val isEmpty get() = this == Nameplate()

    /** Turns per second, which is where an out-of-balance motor vibrates most. */
    val runningHz: Float? get() = rpm?.let { it / 60f }
}

private fun String.number() = replace(',', '.').toFloatOrNull()

private val LABEL_BEFORE = Regex("\\b(?:kw|hp|h\\.p|v|volts?|a|amps?|hz|rpm|r/min|speed)\\s*[:=]?\\s*$", RegexOption.IGNORE_CASE)

/**
 * Finds a value written either as "0.75 kW" ([after]) or "kW 0.75" ([before]), whichever comes first in the text
 * and passes [ok]. A number that directly follows another label ("kW 0.75 HP 1.0") belongs to that label, so it is
 * not taken as a value written before its unit.
 */
private fun pick(text: String, after: String, before: String, ok: (String) -> Boolean): String? {
    val unitAfter = Regex(after, RegexOption.IGNORE_CASE).findAll(text).filterNot { m ->
        val start = m.groups[1]!!.range.first
        LABEL_BEFORE.containsMatchIn(text.substring(maxOf(0, start - 10), start))
    }
    val labelFirst = Regex(before, RegexOption.IGNORE_CASE).findAll(text)
    return (unitAfter + labelFirst)
        .sortedBy { it.range.first }
        .map { it.groupValues[1].replace(" ", "") }
        .firstOrNull(ok)
}

private fun String.leadingInt() = Regex("\\d+").find(this)?.value?.toIntOrNull()

/**
 * Pulls the useful numbers out of the text read from a nameplate. Handles both "1440 RPM" and "RPM 1440",
 * commas as decimal points, and common ways of writing speed (r/min, min-1) and phase (3~, 3 PH).
 */
fun parseNameplate(raw: String): Nameplate {
    // OCR often reads O for 0 inside numbers.
    val text = raw.replace(Regex("(?<=\\d)[oO]|[oO](?=\\d)"), "0").replace('\n', ' ')
    val num = "(\\d+(?:[.,]\\d+)?)"
    fun decimal(range: ClosedFloatingPointRange<Float>) = { v: String -> v.number()?.let { it in range } == true }
    val rpm = pick(
        text,
        "(\\d{3,4})\\s*(?:rpm|r\\.p\\.m|r/min|rev/min|min-1|min⁻¹|1/min)",
        "(?:rpm|r\\.p\\.m|r/min|speed)\\s*[:=]?\\s*(\\d{3,4})",
    ) { (it.toIntOrNull() ?: 0) in 100..10_000 }?.toIntOrNull()
    val kw = pick(text, "$num\\s*kw\\b", "\\bkw\\s*[:=]?\\s*$num", decimal(0.01f..1000f))?.number()
    val hp = pick(text, "$num\\s*(?:hp|h\\.p)\\b", "\\b(?:hp|h\\.p)\\s*[:=]?\\s*$num", decimal(0.01f..2000f))?.number()
    val voltage = "(\\d{2,3}(?:\\s*[-/]\\s*\\d{2,3})?)"
    // A "voltage" below 100 is more likely another number standing next to a V.
    val volts = pick(text, "$voltage\\s*v(?:olts?)?\\b", "\\b(?:v|volts?)\\s*[:=]?\\s*$voltage") { (it.leadingInt() ?: 0) in 100..1000 }
    val amps = pick(text, "$num\\s*(?:a|amps?)\\b", "\\b(?:a|amps?)\\s*[:=]?\\s*$num", decimal(0.01f..2000f))?.number()
    val hz = pick(text, "\\b(50|60)\\s*hz\\b", "\\bhz\\s*[:=]?\\s*(50|60)\\b") { true }?.toIntOrNull()
    val phase = Regex("\\b([13])\\s*(?:~|ph\\b|phase)|\\b(single|three)\\s*phase", RegexOption.IGNORE_CASE).find(text)?.let { m ->
        when (m.groupValues[2].lowercase()) {
            "single" -> 1
            "three" -> 3
            else -> m.groupValues[1].toIntOrNull()
        }
    }
    return Nameplate(rpm, kw, hp, volts, amps, hz, phase)
}

fun nameplateToJson(n: Nameplate): JSONObject = JSONObject().apply {
    n.rpm?.let { put("rpm", it) }
    n.kw?.let { put("kw", it.toDouble()) }
    n.hp?.let { put("hp", it.toDouble()) }
    n.volts?.let { put("volts", it) }
    n.amps?.let { put("amps", it.toDouble()) }
    n.hz?.let { put("hz", it) }
    n.phase?.let { put("phase", it) }
}

fun nameplateFromJson(o: JSONObject) = Nameplate(
    rpm = if (o.has("rpm")) o.getInt("rpm") else null,
    kw = if (o.has("kw")) o.getDouble("kw").toFloat() else null,
    hp = if (o.has("hp")) o.getDouble("hp").toFloat() else null,
    volts = o.optString("volts").takeIf { it.isNotEmpty() },
    amps = if (o.has("amps")) o.getDouble("amps").toFloat() else null,
    hz = if (o.has("hz")) o.getInt("hz") else null,
    phase = if (o.has("phase")) o.getInt("phase") else null,
)

/** A one-line summary such as "1440 rpm · 0.75 kW · 230 V". */
fun nameplateSummary(n: Nameplate): String = listOfNotNull(
    n.rpm?.let { "$it rpm" },
    n.kw?.let { "${trim(it)} kW" },
    n.hp?.let { "${trim(it)} HP" },
    n.volts?.let { "$it V" },
    n.amps?.let { "${trim(it)} A" },
    n.hz?.let { "$it Hz" },
    n.phase?.let { "$it~" },
).joinToString(" · ")

private fun trim(f: Float) = if (f == f.toInt().toFloat()) f.toInt().toString() else f.toString()

class NameplateWords(
    val title: String,
    val hint: String,
    val take: String,
    val gallery: String,
    val reading: String,
    val nothing: String,
    val failed: String,
    val save: String,
    val remove: String,
    val link: String,
    val speed: String,
    val power: String,
    val voltage: String,
    val current: String,
    val supply: String,
    val phase: String,
    val textFound: String,
    val turns: (Float) -> String,
)

fun nameplateWords(lang: Lang): NameplateWords = when (lang) {
    Lang.ENGLISH -> NameplateWords(
        title = "Motor nameplate",
        hint = "Take a clear photo of the metal plate on the motor. Mistri reads it on the phone and adds it to what the AI knows.",
        take = "Take a photo of the nameplate",
        gallery = "Choose from gallery",
        reading = "Reading the plate...",
        nothing = "Could not find any numbers. Try a closer, sharper photo without glare.",
        failed = "Could not read the photo. Try again.",
        save = "Save to this machine",
        remove = "Remove nameplate",
        link = "Nameplate",
        speed = "Speed", power = "Power", voltage = "Voltage", current = "Current", supply = "Supply", phase = "Phase",
        textFound = "Text found",
        turns = { "about %.0f turns a second".format(it) },
    )
    Lang.HINDI -> NameplateWords(
        title = "मोटर की नेमप्लेट",
        hint = "मोटर पर लगी धातु की प्लेट की साफ़ फ़ोटो लें। Mistri इसे फ़ोन पर ही पढ़ता है और AI को भी बताता है।",
        take = "नेमप्लेट की फ़ोटो लें",
        gallery = "गैलरी से चुनें",
        reading = "प्लेट पढ़ रहा हूँ...",
        nothing = "कोई नंबर नहीं मिला। पास से, साफ़ और बिना चमक वाली फ़ोटो लें।",
        failed = "फ़ोटो पढ़ी नहीं जा सकी। फिर कोशिश करें।",
        save = "इस मशीन में सेव करें",
        remove = "नेमप्लेट हटाएँ",
        link = "नेमप्लेट",
        speed = "रफ़्तार", power = "पावर", voltage = "वोल्टेज", current = "करंट", supply = "सप्लाई", phase = "फ़ेज़",
        textFound = "मिला हुआ टेक्स्ट",
        turns = { "लगभग %.0f चक्कर हर सेकंड".format(it) },
    )
    Lang.TAMIL -> NameplateWords(
        title = "மோட்டார் nameplate",
        hint = "மோட்டார் மேல இருக்கிற உலோக plate-ஐ தெளிவா photo எடுங்க. Mistri அதை போன்லயே படிச்சு, AI-க்கும் சொல்லும்.",
        take = "Nameplate photo எடுங்க",
        gallery = "Gallery-ல இருந்து எடுங்க",
        reading = "Plate-ஐ படிக்கிறேன்...",
        nothing = "எந்த நம்பரும் கிடைக்கல. பக்கத்துல, தெளிவா, வெளிச்சம் பிரதிபலிக்காம photo எடுங்க.",
        failed = "Photo-வ படிக்க முடியல. மறுபடி முயற்சி பண்ணுங்க.",
        save = "இந்த மெஷின்ல save பண்ணுங்க",
        remove = "Nameplate-ஐ நீக்குங்க",
        link = "Nameplate",
        speed = "வேகம்", power = "Power", voltage = "Voltage", current = "Current", supply = "Supply", phase = "Phase",
        textFound = "கிடைச்ச எழுத்து",
        turns = { "ஒரு வினாடிக்கு சுமார் %.0f சுற்று".format(it) },
    )
}
