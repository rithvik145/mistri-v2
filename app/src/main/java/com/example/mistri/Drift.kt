package com.example.mistri

import org.json.JSONArray
import org.json.JSONObject

/**
 * Slow-drift detection for gradual wear (the PDF's anomaly layer). Each day keeps the average vibration strength
 * relative to the healthy baseline. A steady climb over days is wear that never trips the minute-to-minute alert.
 */
data class DayPoint(val day: Long, val windows: Int, val strengthRatio: Float, val score: Float)

/** The trend: how much stronger the vibration gets in 30 days at the current rate, in percent. */
data class Drift(val percentPer30Days: Float, val days: Int, val latestRatio: Float) {
    /** Worth telling the owner: at least 20% stronger a month, measured over at least five days. */
    val worsening get() = days >= DRIFT_MIN_DAYS && percentPer30Days >= 20f
}

const val DRIFT_MIN_DAYS = 5
private const val DRIFT_KEEP_DAYS = 60

/** Adds one running window to [day]'s average. Keeps the last 60 days. */
fun addToDay(points: List<DayPoint>, day: Long, strengthRatio: Float, score: Float): List<DayPoint> {
    val last = points.lastOrNull()
    val updated = if (last != null && last.day == day) {
        val n = last.windows + 1
        points.dropLast(1) + DayPoint(
            day, n,
            last.strengthRatio + (strengthRatio - last.strengthRatio) / n,
            last.score + (score - last.score) / n,
        )
    } else {
        points + DayPoint(day, 1, strengthRatio, score)
    }
    return updated.filter { it.day > day - DRIFT_KEEP_DAYS }
}

/** Least-squares slope of the daily strength. Days with very little running are left out. Null with too few days. */
fun driftOf(points: List<DayPoint>): Drift? {
    val use = points.filter { it.windows >= 20 }
    if (use.size < 2) return null
    val n = use.size.toDouble()
    val mx = use.sumOf { it.day.toDouble() } / n
    val my = use.sumOf { it.strengthRatio.toDouble() } / n
    val sxx = use.sumOf { (it.day - mx) * (it.day - mx) }
    if (sxx == 0.0) return null
    val slope = use.sumOf { (it.day - mx) * (it.strengthRatio - my) } / sxx
    val percent = (slope * 30 / my.coerceAtLeast(1e-6) * 100).toFloat()
    return Drift(percent, use.size, use.last().strengthRatio)
}

fun driftToJson(points: List<DayPoint>) = JSONArray().apply {
    for (p in points) put(JSONObject().put("day", p.day).put("n", p.windows).put("ratio", p.strengthRatio.toDouble()).put("score", p.score.toDouble()))
}

fun driftFromJson(a: JSONArray?): List<DayPoint> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
    runCatching {
        val o = a.getJSONObject(i)
        DayPoint(o.getLong("day"), o.getInt("n"), o.getDouble("ratio").toFloat(), o.getDouble("score").toFloat())
    }.getOrNull()
}

fun driftText(lang: Lang, drift: Drift): String {
    val pct = "%.0f".format(drift.percentPer30Days)
    return when (lang) {
        Lang.ENGLISH -> "Slowly getting worse: at this rate the vibration grows about $pct% a month (measured over ${drift.days} days). This is how wear often starts. Plan a check."
        Lang.HINDI -> "धीरे-धीरे बिगड़ रही है: इसी रफ़्तार से कंपन हर महीने लगभग $pct% बढ़ेगा (${drift.days} दिन में मापा)। घिसाव अक्सर ऐसे ही शुरू होता है। जाँच करवा लें।"
        Lang.TAMIL -> "மெதுவா மோசமாகுது: இதே வேகத்தில் அதிர்வு மாசம் சுமார் $pct% கூடும் (${drift.days} நாள்ல அளந்தது). தேய்மானம் இப்படித்தான் ஆரம்பிக்கும். ஒரு செக் பண்ணுங்க."
    }
}
