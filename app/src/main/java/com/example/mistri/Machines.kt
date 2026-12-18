package com.example.mistri

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** One machine the phone watches. A blank [name] shows as "My machine" in the chosen language. */
data class Machine(
    val id: String,
    val name: String = "",
    val learned: Learned? = null,
    /** How the machine sounds when healthy, if it was learned with the microphone on. */
    val sound: Learned? = null,
    /** How the machine sounds to the pretrained sound model when healthy. Learned with [sound]. */
    val soundEmbedding: EmbeddingBaseline? = null,
    /** What the motor's nameplate says, if it was read. */
    val nameplate: Nameplate? = null,
    /** What kind of machine it is, from the photo check or picked by hand. */
    val type: MachineType? = null,
    /** Daily averages since the baseline was learned, for spotting slow wear. */
    val drift: List<DayPoint> = emptyList(),
    /** Problems the owner has named, so Mistri can recognise them next time. */
    val taught: List<TaughtFault> = emptyList(),
)

/** All machines and which one is being watched. */
data class Machines(val list: List<Machine>, val selectedId: String) {
    val selected: Machine get() = list.firstOrNull { it.id == selectedId } ?: list.first()

    fun select(id: String) = if (list.any { it.id == id }) copy(selectedId = id) else this

    fun add(name: String): Machines {
        val machine = Machine(newId(), name.trim())
        return Machines(list + machine, machine.id)
    }

    fun rename(id: String, name: String) = update(id) { it.copy(name = name.trim()) }

    fun update(id: String, change: (Machine) -> Machine) =
        copy(list = list.map { if (it.id == id) change(it) else it })

    /** The last machine cannot be deleted: there is always one to watch. */
    fun delete(id: String): Machines {
        if (list.size <= 1) return this
        val left = list.filterNot { it.id == id }
        return Machines(left, if (selectedId == id) left.first().id else selectedId)
    }

    companion object {
        fun firstTime(): Machines {
            val machine = Machine(newId())
            return Machines(listOf(machine), machine.id)
        }

        private fun newId() = UUID.randomUUID().toString()
    }
}

/** Saves the machines as JSON in the app's private files. Nothing leaves the phone. */
class MachineStore(private val file: File) {
    fun load(): Machines = runCatching { machinesFromJson(file.readText()) }.getOrNull() ?: Machines.firstTime()

    fun save(machines: Machines) {
        val temp = File(file.path + ".tmp")
        temp.writeText(machinesToJson(machines))
        if (!temp.renameTo(file)) {
            file.writeText(temp.readText())
            temp.delete()
        }
    }
}

fun machinesToJson(machines: Machines): String = JSONObject()
    .put("version", 1)
    .put("selected", machines.selectedId)
    .put("machines", JSONArray().apply {
        for (m in machines.list) {
            put(JSONObject().apply {
                put("id", m.id)
                put("name", m.name)
                m.learned?.let { put("learned", learnedToJson(it)) }
                m.sound?.let { put("sound", learnedToJson(it)) }
                m.soundEmbedding?.let { put("soundEmbedding", embeddingToJson(it)) }
                m.nameplate?.let { put("nameplate", nameplateToJson(it)) }
                m.type?.let { put("type", it.name) }
                if (m.drift.isNotEmpty()) put("drift", driftToJson(m.drift))
                if (m.taught.isNotEmpty()) put("taught", taughtToJson(m.taught))
            })
        }
    })
    .toString()

fun machinesFromJson(text: String): Machines? {
    val root = JSONObject(text)
    val array = root.getJSONArray("machines")
    val list = (0 until array.length()).map { i ->
        val o = array.getJSONObject(i)
        Machine(
            id = o.getString("id"),
            name = o.optString("name"),
            learned = o.optJSONObject("learned")?.let(::learnedFromJson),
            sound = o.optJSONObject("sound")?.let(::learnedFromJson),
            soundEmbedding = embeddingFromJson(o.optJSONObject("soundEmbedding")),
            nameplate = o.optJSONObject("nameplate")?.let(::nameplateFromJson),
            type = MachineType.entries.firstOrNull { it.name == o.optString("type") },
            drift = driftFromJson(o.optJSONArray("drift")),
            taught = taughtFromJson(o.optJSONArray("taught")),
        )
    }
    if (list.isEmpty()) return null
    return Machines(list, root.optString("selected", list.first().id)).let { it.select(it.selectedId) }
}

private fun FloatArray.toJson() = JSONArray().also { a -> forEach { a.put(it.toDouble()) } }

private fun JSONArray.toFloats() = FloatArray(length()) { getDouble(it).toFloat() }

fun learnedToJson(l: Learned): JSONObject = JSONObject()
    .put("mean", l.mean.toJson())
    .put("spread", l.spread.toJson())
    .put("rms", l.rms.toDouble())
    .put("baseline", JSONObject()
        .put("rms", l.baseline.rms.toDouble())
        .put("peakHz", l.baseline.peakHz.toDouble())
        .put("hzPerBin", l.baseline.hzPerBin.toDouble())
        .put("spectrum", l.baseline.spectrum.toJson())
        .put("features", l.baseline.features.toJson())
        .put("gravity", l.baseline.gravity.toJson()))

fun learnedFromJson(o: JSONObject): Learned {
    val b = o.getJSONObject("baseline")
    return Learned(
        mean = o.getJSONArray("mean").toFloats(),
        spread = o.getJSONArray("spread").toFloats(),
        rms = o.getDouble("rms").toFloat(),
        baseline = Analysis(
            rms = b.getDouble("rms").toFloat(),
            peakHz = b.getDouble("peakHz").toFloat(),
            spectrum = b.getJSONArray("spectrum").toFloats(),
            hzPerBin = b.getDouble("hzPerBin").toFloat(),
            features = b.getJSONArray("features").toFloats(),
            gravity = b.optJSONArray("gravity")?.toFloats() ?: FloatArray(3),
        ),
    )
}
