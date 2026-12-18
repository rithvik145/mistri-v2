package com.example.mistri

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.sqrt

/**
 * "Name a fault once" (the PDF's Teach step). When the owner names an alert ("loose bolt"), Mistri keeps the shape
 * of the change: how far each vibration band moved from healthy, in units of its normal spread. A later alert whose
 * change points the same way is shown with that name.
 */
class TaughtFault(val name: String, val signature: FloatArray)

/** How the live vibration differs from healthy, band by band. */
fun signature(live: Analysis, learned: Learned): FloatArray =
    FloatArray(minOf(live.features.size, learned.mean.size)) { i -> (live.features[i] - learned.mean[i]) / learned.spread[i] }

private fun cosine(a: FloatArray, b: FloatArray): Float {
    var dot = 0.0
    var na = 0.0
    var nb = 0.0
    for (i in 0 until minOf(a.size, b.size)) {
        dot += a[i] * b[i]
        na += a[i] * a[i]
        nb += b[i] * b[i]
    }
    if (na == 0.0 || nb == 0.0) return 0f
    return (dot / sqrt(na * nb)).toFloat()
}

private fun length(a: FloatArray) = sqrt(a.sumOf { it.toDouble() * it }).toFloat()

/** The taught fault that looks most like [sig], if one is close enough (cosine at least 0.85) and the change is real. */
fun bestMatch(sig: FloatArray, taught: List<TaughtFault>, minSimilarity: Float = 0.85f): Pair<TaughtFault, Float>? {
    if (length(sig) < 2f) return null
    return taught.map { it to cosine(sig, it.signature) }
        .filter { it.second >= minSimilarity }
        .maxByOrNull { it.second }
}

fun taughtToJson(list: List<TaughtFault>) = JSONArray().apply {
    for (t in list) put(JSONObject().put("name", t.name).put("signature", JSONArray().also { a -> t.signature.forEach { a.put(it.toDouble()) } }))
}

fun taughtFromJson(a: JSONArray?): List<TaughtFault> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
    runCatching {
        val o = a.getJSONObject(i)
        val s = o.getJSONArray("signature")
        TaughtFault(o.getString("name"), FloatArray(s.length()) { s.getDouble(it).toFloat() })
    }.getOrNull()
}

class TeachWords(val button: String, val title: String, val hint: String, val save: String, val cancel: String, val looksLike: (String) -> String, val spoken: (String) -> String, val saved: (String) -> String)

fun teachWords(lang: Lang) = when (lang) {
    Lang.ENGLISH -> TeachWords(
        "Name this problem", "What was wrong?", "For example: loose bolt", "Save", "Cancel",
        { "Looks like: $it (you named this before)" },
        { "This looks like $it, which you named before." },
        { "Saved. Next time I will say: $it" },
    )
    Lang.HINDI -> TeachWords(
        "इस दिक्कत को नाम दें", "क्या खराबी थी?", "जैसे: ढीला बोल्ट", "सेव करें", "रद्द करें",
        { "ऐसा लगता है: $it (आपने पहले यह नाम दिया था)" },
        { "यह $it जैसा लग रहा है, जो आपने पहले बताया था।" },
        { "सेव हो गया। अगली बार मैं बताऊँगा: $it" },
    )
    Lang.TAMIL -> TeachWords(
        "இந்த பிரச்சனைக்கு பேர் வைங்க", "என்ன பிரச்சனை இருந்தது?", "உதாரணம்: லூஸ் போல்ட்", "Save", "வேண்டாம்",
        { "இது மாதிரி தெரியுது: $it (நீங்க முன்னாடி பேர் வைச்சது)" },
        { "இது நீங்க முன்னாடி சொன்ன $it மாதிரி இருக்கு." },
        { "Save ஆச்சு. அடுத்த தடவை சொல்றேன்: $it" },
    )
}
