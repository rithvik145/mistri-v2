package com.example.mistri

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

/** The health check's verdict. NO_REFERENCE: nothing healthy to compare with. NOT_RUNNING: the machine seems off. */
enum class Health { HEALTHY, WARNING, CRITICAL, NO_REFERENCE, NOT_RUNNING }

/** What may be wrong. BEARING only comes from a model trained on a dataset; the phone's own rules cannot see it. */
enum class Defect { IMBALANCE, MISALIGNMENT, LOOSENESS, BEARING, UNUSUAL }

/** Where the healthy reference came from. */
enum class Reference { OWN_BASELINE, TYPE_BASELINE, NONE }

/** Who named the defect: the built-in vibration rules or a model trained on labelled data. */
enum class DefectSource { RULES, MODEL }

fun Fault.toDefect() = when (this) {
    Fault.IMBALANCE -> Defect.IMBALANCE
    Fault.LOOSENESS -> Defect.LOOSENESS
    Fault.MISALIGNMENT -> Defect.MISALIGNMENT
}

/** A trained class name ("bearing_fault", "Misalignment", ...) as one of ours. "normal" means no defect. */
fun defectForClass(name: String): Defect? {
    val n = name.lowercase()
    return when {
        "normal" in n || "healthy" in n -> null
        "imbalance" in n || "unbalance" in n -> Defect.IMBALANCE
        "misalign" in n -> Defect.MISALIGNMENT
        "loose" in n -> Defect.LOOSENESS
        "bearing" in n || "ball" in n || "race" in n -> Defect.BEARING
        else -> Defect.UNUSUAL
    }
}

data class HealthResult(
    val health: Health,
    /** 0 to 100, higher is healthier. Null when there was nothing to compare with. */
    val score: Int?,
    val defect: Defect?,
    /** 0 to 1. For rules this is a rough margin, not a probability; the screen says which. */
    val defectConfidence: Float?,
    val defectSource: DefectSource,
    val strengthRatio: Float,
    val change: Float,
    val livePeakHz: Float,
    val normalPeakHz: Float,
    val sampleRate: Float,
    val seconds: Float,
    val reference: Reference,
    val hzPerBin: Float,
    val liveSpectrum: FloatArray,
    val normalSpectrum: FloatArray?,
    /** A problem the owner named earlier that this one looks like. */
    val taughtName: String? = null,
)

/** How healthy a score is. 75 and up is healthy; below 45 is critical. */
fun healthFor(score: Int) = when {
    score >= 75 -> Health.HEALTHY
    score >= 45 -> Health.WARNING
    else -> Health.CRITICAL
}

/**
 * The health score. [change] is the largest band difference in units of the healthy spread (the live detector
 * alerts at 4); [strengthRatio] is live RMS over healthy RMS. A change of 2 or less costs nothing; doubling the
 * overall vibration costs 60 points.
 */
fun healthScore(change: Float, strengthRatio: Float): Int {
    val penalty = 10f * (change - 2f).coerceAtLeast(0f) + 60f * (ln(strengthRatio.coerceAtLeast(1e-6f)) / ln(2f)).coerceAtLeast(0f)
    return (100f - penalty).roundToInt().coerceIn(0, 100)
}

/** Compares a recording with the healthy reference. */
fun assess(
    recorded: Learned,
    normal: Learned?,
    reference: Reference,
    sampleRate: Float,
    seconds: Float,
    runningHz: Float? = null,
    model: DefectModel? = null,
    taught: List<TaughtFault> = emptyList(),
): HealthResult {
    val live = recorded.baseline
    if (normal == null) {
        return HealthResult(Health.NO_REFERENCE, null, null, null, DefectSource.RULES, 1f, 0f, live.peakHz, 0f, sampleRate, seconds, Reference.NONE, live.hzPerBin, live.spectrum, null)
    }
    val strength = recorded.rms / normal.rms.coerceAtLeast(1e-6f)
    val change = live.features.indices.maxOf { abs(live.features[it] - normal.mean[it]) / normal.spread[it] }
    val base = HealthResult(Health.HEALTHY, 100, null, null, DefectSource.RULES, strength, change, live.peakHz, normal.baseline.peakHz, sampleRate, seconds, reference, live.hzPerBin, live.spectrum, matchSpectrum(normal.baseline, live))
    if (strength < 0.25f) return base.copy(health = Health.NOT_RUNNING, score = null)
    val score = healthScore(change, strength)
    val health = healthFor(score)
    if (health == Health.HEALTHY) return base.copy(score = score)
    val taughtName = bestMatch(signature(live, normal), taught)?.first?.name
    val predicted = model?.predict(live.features, normal.mean)
    val (defect, confidence, source) = if (predicted != null) {
        Triple(defectForClass(predicted.first) ?: Defect.UNUSUAL, predicted.second, DefectSource.MODEL)
    } else {
        val fault = classify(normal.baseline, live, strength, runningHz)
        if (fault != null) Triple(fault.toDefect(), ruleConfidence(normal.baseline, live, fault, runningHz), DefectSource.RULES)
        else Triple(Defect.UNUSUAL, null, DefectSource.RULES)
    }
    return base.copy(health = health, score = score, defect = defect, defectConfidence = confidence, defectSource = source, taughtName = taughtName)
}

/** The healthy spectrum on the live spectrum's frequency bins, so the two can be drawn on one chart. */
private fun matchSpectrum(normal: Analysis, live: Analysis): FloatArray = FloatArray(live.spectrum.size) { k ->
    val hz = k * live.hzPerBin
    val j = (hz / normal.hzPerBin).roundToInt()
    normal.spectrum.getOrElse(j) { 0f }
}

/**
 * A small classifier trained offline on a labelled vibration dataset (tools/train_defects.py): standardised
 * inputs, one linear layer, softmax. Inputs are the 9 vibration features of the recording followed by their
 * difference from healthy. [testAccuracy] is the accuracy on held-out recordings, as measured by the training script.
 */
class DefectModel(
    val classes: List<String>,
    private val mean: FloatArray,
    private val scale: FloatArray,
    private val weights: Array<FloatArray>,
    private val bias: FloatArray,
    val testAccuracy: Float?,
    val dataset: String,
) {
    fun predict(live: FloatArray, normal: FloatArray): Pair<String, Float> {
        val x = FloatArray(live.size * 2) { i -> if (i < live.size) live[i] else live[i - live.size] - normal[i - live.size] }
        for (i in x.indices) x[i] = (x[i] - mean[i]) / scale[i]
        val logits = FloatArray(classes.size) { c -> bias[c] + weights[c].indices.sumOf { (weights[c][it] * x[it]).toDouble() }.toFloat() }
        val top = logits.max()
        val e = logits.map { exp((it - top).toDouble()) }
        val sum = e.sum()
        val best = logits.indices.maxBy { logits[it] }
        return classes[best] to (e[best] / sum).toFloat()
    }

    companion object {
        fun fromJson(text: String): DefectModel {
            val o = JSONObject(text)
            fun floats(a: JSONArray) = FloatArray(a.length()) { a.getDouble(it).toFloat() }
            val w = o.getJSONArray("weights")
            return DefectModel(
                classes = o.getJSONArray("classes").let { a -> List(a.length()) { a.getString(it) } },
                mean = floats(o.getJSONArray("mean")),
                scale = floats(o.getJSONArray("scale")),
                weights = Array(w.length()) { floats(w.getJSONArray(it)) },
                bias = floats(o.getJSONArray("bias")),
                testAccuracy = o.optDouble("test_accuracy", Double.NaN).takeIf { !it.isNaN() }?.toFloat(),
                dataset = o.optString("dataset"),
            )
        }

        /** The trained model shipped in assets/ml/defect_model.json, or null if none was added yet. */
        fun load(context: Context): DefectModel? = runCatching {
            context.assets.open("ml/defect_model.json").bufferedReader().use { fromJson(it.readText()) }
        }.getOrNull()
    }
}

/** Healthy references per machine type, built from a dataset's NORMAL recordings (assets/ml/baselines.json). */
fun loadTypeBaselines(context: Context): Map<MachineType, Learned> = runCatching {
    val o = JSONObject(context.assets.open("ml/baselines.json").bufferedReader().use { it.readText() })
    MachineType.entries.mapNotNull { t -> o.optJSONObject(t.name)?.let { t to learnedFromJson(it) } }.toMap()
}.getOrDefault(emptyMap())

/** One saved health check. */
data class CheckRecord(
    val id: String,
    val machineId: String,
    val machineName: String,
    val time: Long,
    val type: MachineType?,
    val typeConfidence: Float?,
    val result: HealthResult,
)

fun newCheck(machine: Machine, machineName: String, type: MachineType?, typeConfidence: Float?, result: HealthResult, time: Long = System.currentTimeMillis()) =
    CheckRecord(UUID.randomUUID().toString(), machine.id, machineName, time, type, typeConfidence, result)

private fun FloatArray.json() = JSONArray().also { a -> forEach { a.put(it.toDouble()) } }
private fun JSONArray.floats() = FloatArray(length()) { getDouble(it).toFloat() }

fun checksToJson(records: List<CheckRecord>): String = JSONObject().put("version", 1).put("checks", JSONArray().apply {
    for (c in records) put(JSONObject().apply {
        put("id", c.id); put("machine", c.machineId); put("machineName", c.machineName); put("time", c.time)
        c.type?.let { put("type", it.name) }
        c.typeConfidence?.let { put("typeConfidence", it.toDouble()) }
        val r = c.result
        put("health", r.health.name)
        r.score?.let { put("score", it) }
        r.defect?.let { put("defect", it.name) }
        r.defectConfidence?.let { put("defectConfidence", it.toDouble()) }
        put("defectSource", r.defectSource.name)
        put("strength", r.strengthRatio.toDouble()); put("change", r.change.toDouble())
        put("livePeakHz", r.livePeakHz.toDouble()); put("normalPeakHz", r.normalPeakHz.toDouble())
        put("sampleRate", r.sampleRate.toDouble()); put("seconds", r.seconds.toDouble())
        put("reference", r.reference.name); put("hzPerBin", r.hzPerBin.toDouble())
        put("live", r.liveSpectrum.json())
        r.normalSpectrum?.let { put("normal", it.json()) }
        r.taughtName?.let { put("taught", it) }
    })
}).toString()

fun checksFromJson(text: String): List<CheckRecord> {
    val a = JSONObject(text).getJSONArray("checks")
    return (0 until a.length()).mapNotNull { i ->
        runCatching {
            val o = a.getJSONObject(i)
            CheckRecord(
                o.getString("id"), o.getString("machine"), o.optString("machineName"), o.getLong("time"),
                MachineType.entries.firstOrNull { it.name == o.optString("type") },
                o.optDouble("typeConfidence", Double.NaN).takeIf { !it.isNaN() }?.toFloat(),
                HealthResult(
                    Health.valueOf(o.getString("health")),
                    if (o.has("score")) o.getInt("score") else null,
                    o.optString("defect").takeIf { it.isNotEmpty() }?.let { Defect.valueOf(it) },
                    o.optDouble("defectConfidence", Double.NaN).takeIf { !it.isNaN() }?.toFloat(),
                    DefectSource.valueOf(o.optString("defectSource", "RULES")),
                    o.getDouble("strength").toFloat(), o.getDouble("change").toFloat(),
                    o.getDouble("livePeakHz").toFloat(), o.getDouble("normalPeakHz").toFloat(),
                    o.getDouble("sampleRate").toFloat(), o.getDouble("seconds").toFloat(),
                    Reference.valueOf(o.getString("reference")), o.getDouble("hzPerBin").toFloat(),
                    o.getJSONArray("live").floats(), o.optJSONArray("normal")?.floats(),
                    o.optString("taught").takeIf { it.isNotEmpty() },
                ),
            )
        }.getOrNull()
    }
}

/** Keeps the newest 200 checks in the app's private files. */
class CheckStore(private val file: File) {
    fun load(): List<CheckRecord> = runCatching { checksFromJson(file.readText()) }.getOrDefault(emptyList())

    fun save(records: List<CheckRecord>) {
        val temp = File(file.path + ".tmp")
        temp.writeText(checksToJson(records.sortedBy { it.time }.takeLast(200)))
        if (!temp.renameTo(file)) {
            file.writeText(temp.readText())
            temp.delete()
        }
    }
}
