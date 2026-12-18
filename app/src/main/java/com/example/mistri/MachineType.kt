package com.example.mistri

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

/** The kinds of machine the health check knows. OTHER is always allowed. */
enum class MachineType { FAN, WATER_PUMP, MOTOR, COMPRESSOR, WASHING_MACHINE, SEWING_MACHINE, POWER_TOOL, OTHER }

fun machineTypeName(lang: Lang, type: MachineType): String = when (lang) {
    Lang.ENGLISH -> when (type) {
        MachineType.FAN -> "Fan"
        MachineType.WATER_PUMP -> "Water pump"
        MachineType.MOTOR -> "Electric motor"
        MachineType.COMPRESSOR -> "Compressor"
        MachineType.WASHING_MACHINE -> "Washing machine"
        MachineType.SEWING_MACHINE -> "Sewing machine"
        MachineType.POWER_TOOL -> "Power tool"
        MachineType.OTHER -> "Other machine"
    }
    Lang.HINDI -> when (type) {
        MachineType.FAN -> "पंखा"
        MachineType.WATER_PUMP -> "पानी का पंप"
        MachineType.MOTOR -> "बिजली की मोटर"
        MachineType.COMPRESSOR -> "कंप्रेसर"
        MachineType.WASHING_MACHINE -> "वॉशिंग मशीन"
        MachineType.SEWING_MACHINE -> "सिलाई मशीन"
        MachineType.POWER_TOOL -> "पावर टूल"
        MachineType.OTHER -> "दूसरी मशीन"
    }
    Lang.TAMIL -> when (type) {
        MachineType.FAN -> "ஃபேன்"
        MachineType.WATER_PUMP -> "தண்ணீர் பம்ப்"
        MachineType.MOTOR -> "மின் மோட்டார்"
        MachineType.COMPRESSOR -> "கம்ப்ரசர்"
        MachineType.WASHING_MACHINE -> "வாஷிங் மெஷின்"
        MachineType.SEWING_MACHINE -> "தையல் மெஷின்"
        MachineType.POWER_TOOL -> "பவர் டூல்"
        MachineType.OTHER -> "வேற மெஷின்"
    }
}

/**
 * The general ImageNet model only knows a few machines. These are its labels that mean one of ours.
 * It has no label for a pump, a bare motor or a compressor, so those are always picked by hand unless a model
 * trained on such photos is added (assets/ml/machine_type.tflite).
 */
val IMAGENET_TO_TYPE = mapOf(
    "electric fan" to MachineType.FAN,
    "washer" to MachineType.WASHING_MACHINE,
    "sewing machine" to MachineType.SEWING_MACHINE,
    "power drill" to MachineType.POWER_TOOL,
    "chain saw" to MachineType.POWER_TOOL,
    "lawn mower" to MachineType.POWER_TOOL,
)

/** The classifier's best answer. [model] tells the screen which model gave it, so it can say how much to trust it. */
data class TypeGuess(val type: MachineType, val confidence: Float, val model: TypeModel, val label: String)

enum class TypeModel { CUSTOM, GENERAL }

/** Below this the screen asks the owner to pick the type by hand. */
const val TYPE_CONFIDENT = 0.5f

/**
 * Turns per-label scores into a guess. Several labels can mean the same type (drill, chain saw), so their
 * scores are added. Labels that mean none of our types are ignored. Null when nothing matched.
 */
fun guessType(labels: List<String>, scores: FloatArray, mapping: (String) -> MachineType?, model: TypeModel): TypeGuess? {
    val sums = mutableMapOf<MachineType, Float>()
    val best = mutableMapOf<MachineType, Pair<String, Float>>()
    for (i in scores.indices) {
        val label = labels.getOrNull(i) ?: continue
        val type = mapping(label) ?: continue
        sums[type] = (sums[type] ?: 0f) + scores[i]
        if (scores[i] > (best[type]?.second ?: -1f)) best[type] = label to scores[i]
    }
    val top = sums.maxByOrNull { it.value } ?: return null
    return TypeGuess(top.key, top.value.coerceIn(0f, 1f), model, best[top.key]!!.first)
}

/** Recognises the machine in a photo, on the phone, with LiteRT (TensorFlow Lite). */
class MachineTypeClassifier private constructor(
    private val interpreter: Interpreter,
    private val labels: List<String>,
    val model: TypeModel,
) : AutoCloseable {
    private val input = interpreter.getInputTensor(0)
    private val side = input.shape()[1]
    private val quantized = input.dataType() == DataType.UINT8
    private val output = interpreter.getOutputTensor(0)

    fun classify(photo: Bitmap): TypeGuess? {
        val scaled = Bitmap.createScaledBitmap(photo, side, side, true)
        val pixels = IntArray(side * side)
        scaled.getPixels(pixels, 0, side, 0, 0, side, side)
        val buffer = ByteBuffer.allocateDirect(side * side * 3 * if (quantized) 1 else 4).order(ByteOrder.nativeOrder())
        for (p in pixels) {
            val rgb = intArrayOf((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)
            for (c in rgb) if (quantized) buffer.put(c.toByte()) else buffer.putFloat((c - 127.5f) / 127.5f)
        }
        buffer.rewind()
        val count = output.shape().last()
        val scores = FloatArray(count)
        if (output.dataType() == DataType.UINT8) {
            val raw = Array(1) { ByteArray(count) }
            interpreter.run(buffer, raw)
            val q = output.quantizationParams()
            for (i in 0 until count) scores[i] = ((raw[0][i].toInt() and 0xFF) - q.zeroPoint) * q.scale
        } else {
            val raw = Array(1) { FloatArray(count) }
            interpreter.run(buffer, raw)
            raw[0].copyInto(scores)
        }
        val mapping: (String) -> MachineType? = if (model == TypeModel.CUSTOM) {
            { label -> MachineType.entries.firstOrNull { it.name.equals(label.trim(), ignoreCase = true) } }
        } else {
            { label -> IMAGENET_TO_TYPE[label.trim()] }
        }
        return guessType(labels, scores, mapping, model)
    }

    override fun close() = interpreter.close()

    companion object {
        private const val CUSTOM = "ml/machine_type.tflite"
        private const val CUSTOM_LABELS = "ml/machine_type_labels.txt"
        private const val GENERAL = "ml/mobilenet_v1_1.0_224_quant.tflite"
        private const val GENERAL_LABELS = "ml/labels_mobilenet_quant_v1_224.txt"

        private fun map(context: Context, path: String): MappedByteBuffer = context.assets.openFd(path).use { fd ->
            FileInputStream(fd.fileDescriptor).channel.use { it.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength) }
        }

        private fun labels(context: Context, path: String) = context.assets.open(path).bufferedReader().readLines()

        /** A model trained on machine photos if one was added, else the general model. Null if neither loads. */
        fun load(context: Context): MachineTypeClassifier? {
            val assets = context.assets.list("ml")?.toSet() ?: emptySet()
            val (model, labels, kind) = if ("machine_type.tflite" in assets) Triple(CUSTOM, CUSTOM_LABELS, TypeModel.CUSTOM) else Triple(GENERAL, GENERAL_LABELS, TypeModel.GENERAL)
            return runCatching {
                MachineTypeClassifier(Interpreter(map(context, model), Interpreter.Options().setNumThreads(2)), labels(context, labels), kind)
            }.getOrNull()
        }
    }
}
