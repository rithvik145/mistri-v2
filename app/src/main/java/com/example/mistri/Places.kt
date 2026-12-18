package com.example.mistri

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class PlaceKind { MECHANIC, PARTS }

/** A shop or mechanic, from OpenStreetMap or from the owner's own list. */
data class Place(
    val name: String,
    val kind: PlaceKind,
    val lat: Double?,
    val lon: Double?,
    val phone: String?,
    val address: String?,
    val distanceKm: Double?,
    /** True when the name mentions the part the defect needs ("bearing" for a bearing fault). */
    val matchesDefect: Boolean = false,
    val osmId: String? = null,
)

/** Great-circle distance in km. */
fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * r * asin(sqrt(a))
}

/** Words in a parts dealer's name that suggest it stocks what the defect needs. Lowercase. */
fun defectKeywords(defect: Defect?): List<String> = when (defect) {
    Defect.BEARING -> listOf("bearing")
    Defect.IMBALANCE -> listOf("motor", "fan", "rewinding", "pump")
    Defect.MISALIGNMENT -> listOf("coupling", "belt", "bearing", "pulley")
    Defect.LOOSENESS -> listOf("bolt", "fastener", "nut", "hardware")
    Defect.UNUSUAL, null -> listOf("motor", "pump", "bearing")
}

/**
 * OpenStreetMap tags for each kind. Repair shops that fix motors and pumps are usually mapped as electricians,
 * electrical shops or general repair; parts dealers as hardware, electrical, tools or vehicle parts shops.
 */
private val TAGS = mapOf(
    PlaceKind.MECHANIC to listOf("craft" to "electrician", "shop" to "repair", "craft" to "electronics_repair", "shop" to "car_repair", "shop" to "motorcycle_repair", "craft" to "metal_construction", "craft" to "mechanic"),
    PlaceKind.PARTS to listOf("shop" to "hardware", "shop" to "electrical", "shop" to "tools", "shop" to "trade", "shop" to "doityourself", "shop" to "car_parts", "shop" to "motorcycle_parts"),
)

/** The Overpass API query for places of [kind] within [radiusM] metres. */
fun overpassQuery(lat: Double, lon: Double, radiusM: Int, kind: PlaceKind, keywords: List<String> = emptyList()): String {
    val around = "around:$radiusM,$lat,$lon"
    val parts = TAGS.getValue(kind).joinToString("") { (k, v) -> "nwr[\"$k\"=\"$v\"]($around);" }
    // Parts dealers are also found by name, so a "Sri Murugan Bearings" with no shop tag still shows up.
    val named = if (kind == PlaceKind.PARTS && keywords.isNotEmpty()) "nwr[\"name\"~\"${keywords.joinToString("|")}\",i]($around);" else ""
    return "[out:json][timeout:25];($parts$named);out center 60;"
}

/** Reads an Overpass answer. Unnamed places are dropped; matches for the defect come first, then the nearest. */
fun parseOverpass(json: String, hereLat: Double, hereLon: Double, kind: PlaceKind, keywords: List<String>): List<Place> {
    val elements = JSONObject(json).optJSONArray("elements") ?: return emptyList()
    val places = (0 until elements.length()).mapNotNull { i ->
        val e = elements.getJSONObject(i)
        val tags = e.optJSONObject("tags") ?: return@mapNotNull null
        val name = tags.optString("name").ifBlank { tags.optString("name:en") }.ifBlank { return@mapNotNull null }
        val lat = if (e.has("lat")) e.getDouble("lat") else e.optJSONObject("center")?.optDouble("lat")
        val lon = if (e.has("lon")) e.getDouble("lon") else e.optJSONObject("center")?.optDouble("lon")
        val phone = listOf("phone", "contact:phone", "contact:mobile", "mobile").firstNotNullOfOrNull { k -> tags.optString(k).takeIf { it.isNotBlank() } }
            ?.split(';')?.first()?.trim()
        val address = listOf(tags.optString("addr:housenumber"), tags.optString("addr:street"), tags.optString("addr:city"))
            .filter { it.isNotBlank() }.joinToString(", ").ifBlank { null }
        val text = (name + " " + tags.optString("description")).lowercase()
        Place(
            name, kind, lat, lon, phone, address,
            if (lat != null && lon != null) distanceKm(hereLat, hereLon, lat, lon) else null,
            matchesDefect = keywords.any { it in text },
            osmId = "${e.optString("type")}/${e.optLong("id")}",
        )
    }
    return places.distinctBy { it.osmId }.sortedWith(compareByDescending<Place> { it.matchesDefect }.thenBy { it.distanceKm ?: Double.MAX_VALUE })
}

const val OVERPASS_URL = "https://overpass-api.de/api/interpreter"

/** Blocking network call: run off the main thread. Tries 10 km, then 30 km if fewer than 3 places came back. */
fun findPlaces(lat: Double, lon: Double, kind: PlaceKind, defect: Defect?): List<Place> {
    val keywords = defectKeywords(defect)
    var found = emptyList<Place>()
    for (radius in listOf(10_000, 30_000)) {
        val body = "data=" + URLEncoder.encode(overpassQuery(lat, lon, radius, kind, keywords), "UTF-8")
        val conn = (URL(OVERPASS_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("User-Agent", "Mistri-Android/3.0")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray()) }
            if (conn.responseCode != 200) throw java.io.IOException("Overpass ${conn.responseCode}")
            found = parseOverpass(conn.inputStream.bufferedReader().use { it.readText() }, lat, lon, kind, keywords)
        } finally {
            conn.disconnect()
        }
        if (found.size >= 3) break
    }
    return found
}

/**
 * One location fix, from the network or GPS, without Google Play services. Calls [done] on the main thread with
 * null if no location came within 20 seconds. The caller has already been granted location permission.
 */
@SuppressLint("MissingPermission")
fun currentLocation(context: Context, done: (Location?) -> Unit) {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
    val recent = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        .filter { System.currentTimeMillis() - it.time < 10 * 60_000L }
        .maxByOrNull { it.time }
    if (recent != null) return done(recent)
    if (providers.isEmpty()) return done(null)
    val main = Handler(Looper.getMainLooper())
    var finished = false
    val finish = { l: Location? -> if (!finished) { finished = true; done(l) } }
    main.postDelayed({ finish(null) }, 20_000L)
    if (Build.VERSION.SDK_INT >= 30) {
        val signal = CancellationSignal()
        lm.getCurrentLocation(providers.first(), signal, context.mainExecutor) { finish(it) }
    } else {
        @Suppress("DEPRECATION")
        lm.requestSingleUpdate(providers.first(), { l: Location -> finish(l) }, Looper.getMainLooper())
    }
}

/** A mechanic or dealer the owner saved, so help is there without internet. */
data class Contact(
    val id: String,
    val name: String,
    val phone: String,
    val kind: PlaceKind,
    val note: String = "",
    val favourite: Boolean = false,
    val lat: Double? = null,
    val lon: Double? = null,
)

fun newContact(name: String, phone: String, kind: PlaceKind, note: String = "", favourite: Boolean = false, lat: Double? = null, lon: Double? = null) =
    Contact(UUID.randomUUID().toString(), name.trim(), phone.trim(), kind, note.trim(), favourite, lat, lon)

fun Place.toContact(favourite: Boolean = true) = newContact(name, phone ?: "", kind, address ?: "", favourite, lat, lon)

fun contactsToJson(list: List<Contact>): String = JSONObject().put("version", 1).put("contacts", JSONArray().apply {
    for (c in list) put(JSONObject().apply {
        put("id", c.id); put("name", c.name); put("phone", c.phone); put("kind", c.kind.name); put("note", c.note); put("favourite", c.favourite)
        c.lat?.let { put("lat", it) }
        c.lon?.let { put("lon", it) }
    })
}).toString()

fun contactsFromJson(text: String): List<Contact> {
    val a = JSONObject(text).getJSONArray("contacts")
    return (0 until a.length()).mapNotNull { i ->
        runCatching {
            val o = a.getJSONObject(i)
            Contact(
                o.getString("id"), o.getString("name"), o.optString("phone"), PlaceKind.valueOf(o.optString("kind", "MECHANIC")),
                o.optString("note"), o.optBoolean("favourite"),
                if (o.has("lat")) o.getDouble("lat") else null, if (o.has("lon")) o.getDouble("lon") else null,
            )
        }.getOrNull()
    }
}

/** The owner's own list of mechanics and dealers, in the app's private files. */
class ContactStore(private val file: File) {
    fun load(): List<Contact> = runCatching { contactsFromJson(file.readText()) }.getOrDefault(emptyList())

    fun save(list: List<Contact>) {
        val temp = File(file.path + ".tmp")
        temp.writeText(contactsToJson(list))
        if (!temp.renameTo(file)) {
            file.writeText(temp.readText())
            temp.delete()
        }
    }
}
