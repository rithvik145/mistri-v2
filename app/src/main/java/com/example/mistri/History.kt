package com.example.mistri

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.UUID

/** The owner's answer to "was it a real problem?". It is how faults caught and false alarms get counted. */
enum class Verdict { REAL, FALSE_ALARM }

/** What raised the alert. */
enum class AlertSource { VIBRATION, SOUND }

/** One warning Mistri gave. */
data class AlertRecord(
    val id: String,
    val machineId: String,
    val time: Long,
    val source: AlertSource,
    val fault: Fault?,
    val change: Float,
    val strengthRatio: Float,
    val peakHz: Float,
    val verdict: Verdict? = null,
)

data class Tally(val alerts: Int, val real: Int, val falseAlarms: Int, val unmarked: Int)

fun tally(records: List<AlertRecord>) = Tally(
    alerts = records.size,
    real = records.count { it.verdict == Verdict.REAL },
    falseAlarms = records.count { it.verdict == Verdict.FALSE_ALARM },
    unmarked = records.count { it.verdict == null },
)

fun newAlert(machineId: String, source: AlertSource, readings: Readings, time: Long = System.currentTimeMillis()) = AlertRecord(
    id = UUID.randomUUID().toString(),
    machineId = machineId,
    time = time,
    source = source,
    fault = readings.fault,
    change = readings.change,
    strengthRatio = readings.strengthRatio,
    peakHz = readings.peakHz,
)

private const val KEEP = 500

/** Keeps the newest alerts, in the app's private files. */
class HistoryStore(private val file: File) {
    fun load(): List<AlertRecord> = runCatching { historyFromJson(file.readText()) }.getOrDefault(emptyList())

    fun save(records: List<AlertRecord>) {
        val temp = File(file.path + ".tmp")
        temp.writeText(historyToJson(records.takeLast(KEEP)))
        if (!temp.renameTo(file)) {
            file.writeText(temp.readText())
            temp.delete()
        }
    }
}

fun historyToJson(records: List<AlertRecord>): String = JSONObject()
    .put("version", 1)
    .put("alerts", JSONArray().apply {
        for (r in records) put(JSONObject().apply {
            put("id", r.id)
            put("machine", r.machineId)
            put("time", r.time)
            put("source", r.source.name)
            r.fault?.let { put("fault", it.name) }
            put("change", r.change.toDouble())
            put("strength", r.strengthRatio.toDouble())
            put("peakHz", r.peakHz.toDouble())
            r.verdict?.let { put("verdict", it.name) }
        })
    })
    .toString()

fun historyFromJson(text: String): List<AlertRecord> {
    val array = JSONObject(text).getJSONArray("alerts")
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            val o = array.getJSONObject(i)
            AlertRecord(
                id = o.getString("id"),
                machineId = o.getString("machine"),
                time = o.getLong("time"),
                source = AlertSource.valueOf(o.optString("source", AlertSource.VIBRATION.name)),
                fault = o.optString("fault").takeIf { it.isNotEmpty() }?.let { Fault.valueOf(it) },
                change = o.optDouble("change", 0.0).toFloat(),
                strengthRatio = o.optDouble("strength", 0.0).toFloat(),
                peakHz = o.optDouble("peakHz", 0.0).toFloat(),
                verdict = o.optString("verdict").takeIf { it.isNotEmpty() }?.let { Verdict.valueOf(it) },
            )
        }.getOrNull()
    }
}

class HistoryWords(
    val title: String,
    val link: String,
    val empty: String,
    val question: String,
    val real: String,
    val falseAlarm: String,
    val general: String,
    val sound: String,
    val share: String,
    val tally: (Tally) -> String,
)

fun historyWords(lang: Lang): HistoryWords = when (lang) {
    Lang.ENGLISH -> HistoryWords(
        title = "Alert history",
        link = "Alert history",
        empty = "No alerts yet. Every warning Mistri gives will be listed here.",
        question = "Was it a real problem?",
        real = "Real problem",
        falseAlarm = "False alarm",
        general = "Not running like usual",
        sound = "Sounded different",
        share = "Share history",
        tally = { "${it.alerts} alerts · ${it.real} real · ${it.falseAlarms} false alarms · ${it.unmarked} not marked" },
    )
    Lang.HINDI -> HistoryWords(
        title = "चेतावनियों का रिकॉर्ड",
        link = "चेतावनियों का रिकॉर्ड",
        empty = "अभी कोई चेतावनी नहीं। Mistri की हर चेतावनी यहाँ दिखेगी।",
        question = "क्या सच में दिक्कत थी?",
        real = "सच में दिक्कत थी",
        falseAlarm = "झूठी चेतावनी",
        general = "रोज़ जैसी नहीं चल रही थी",
        sound = "आवाज़ अलग थी",
        share = "रिकॉर्ड भेजें",
        tally = { "${it.alerts} चेतावनी · ${it.real} सही · ${it.falseAlarms} झूठी · ${it.unmarked} बाकी" },
    )
    Lang.TAMIL -> HistoryWords(
        title = "எச்சரிக்கை பதிவு",
        link = "எச்சரிக்கை பதிவு",
        empty = "இன்னும் எச்சரிக்கை எதுவும் இல்ல. Mistri கொடுக்கிற ஒவ்வொன்னும் இங்க வரும்.",
        question = "நிஜமாவே பிரச்சனையா?",
        real = "நிஜ பிரச்சனை",
        falseAlarm = "தவறான எச்சரிக்கை",
        general = "வழக்கம் போல ஓடல",
        sound = "சத்தம் வித்தியாசமா இருந்தது",
        share = "பதிவை அனுப்புங்க",
        tally = { "${it.alerts} எச்சரிக்கை · ${it.real} நிஜம் · ${it.falseAlarms} தவறு · ${it.unmarked} குறிக்கல" },
    )
}

fun alertTime(lang: Lang, time: Long): String = SimpleDateFormat("d MMM yyyy, h:mm a", lang.locale).format(Date(time))

/** What the alert was about, in words. */
fun alertCause(lang: Lang, record: AlertRecord): String {
    val w = historyWords(lang)
    return when {
        record.fault != null -> faultText(lang, record.fault)
        record.source == AlertSource.SOUND -> w.sound
        else -> w.general
    }
}

/** The history as plain text, to share for test results or with a mechanic. */
fun historyText(lang: Lang, machine: String, records: List<AlertRecord>): String {
    val w = historyWords(lang)
    val lines = records.sortedBy { it.time }.map { r ->
        val verdict = when (r.verdict) {
            Verdict.REAL -> w.real
            Verdict.FALSE_ALARM -> w.falseAlarm
            null -> "?"
        }
        "${alertTime(lang, r.time)} — ${alertCause(lang, r)} — $verdict"
    }
    return (listOf("Mistri · ${w.title} · $machine", w.tally(tally(records)), "") + lines).joinToString("\n")
}
