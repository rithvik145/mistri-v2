package com.example.mistri

/** How often the background watch listens when the phone is on battery. */
const val LISTEN_MS = 20_000L
const val REST_MS = 100_000L
/** When paused, how long to wait before checking the phone again. */
const val PAUSE_RECHECK_MS = 180_000L

/** What the phone itself is like right now. */
data class PhoneState(
    val batteryPercent: Int,
    val charging: Boolean,
    val batteryCelsius: Float,
    val thermalSevere: Boolean,
)

/** What the background watch is doing, shown in its notification and on the home screen. */
enum class Watch { ON_BATTERY, CHARGING, HOT, LOW_BATTERY, MOVED, NOT_LEARNED }

/**
 * Battery and heat rules for background monitoring. A phone left on a machine all day must not
 * overheat or run flat: pause when the system says the phone is hot, the battery is above 45 °C,
 * or the battery is below 15 % and not charging. There is nothing to watch without a baseline or
 * after the phone has moved.
 */
fun watchFor(status: Status, phone: PhoneState): Watch = when {
    phone.thermalSevere || phone.batteryCelsius >= 45f -> Watch.HOT
    phone.batteryPercent in 0 until 15 && !phone.charging -> Watch.LOW_BATTERY
    status == Status.MOVED -> Watch.MOVED
    status == Status.NO_BASELINE -> Watch.NOT_LEARNED
    phone.charging -> Watch.CHARGING
    else -> Watch.ON_BATTERY
}

val Watch.listens get() = this == Watch.ON_BATTERY || this == Watch.CHARGING

class BackgroundWords(
    val toggle: String,
    val explain: String,
    val watching: (String) -> String,
    val state: (Watch) -> String,
    val stop: String,
    val channelWatch: String,
    val channelAlerts: String,
    val noNotifications: String,
)

fun backgroundWords(lang: Lang): BackgroundWords = when (lang) {
    Lang.ENGLISH -> BackgroundWords(
        toggle = "Keep watching when I close the app",
        explain = "Checks for 20 seconds every 2 minutes, or all the time while charging. Pauses if the phone gets hot or the battery is low.",
        watching = { "Watching $it" },
        state = {
            when (it) {
                Watch.ON_BATTERY -> "Checks every 2 minutes"
                Watch.CHARGING -> "Listening all the time while charging"
                Watch.HOT -> "Paused: the phone is hot"
                Watch.LOW_BATTERY -> "Paused: the battery is low"
                Watch.MOVED -> "Phone moved. Open Mistri and learn again."
                Watch.NOT_LEARNED -> "Nothing learned yet. Open Mistri."
            }
        },
        stop = "Stop watching",
        channelWatch = "Background watch",
        channelAlerts = "Machine alerts",
        noNotifications = "Notifications are off, so background alerts can only beep and speak.",
    )
    Lang.HINDI -> BackgroundWords(
        toggle = "ऐप बंद होने पर भी नज़र रखें",
        explain = "हर 2 मिनट में 20 सेकंड जाँचता है, चार्जिंग पर लगातार। फ़ोन गरम हो या बैटरी कम हो तो रुक जाता है।",
        watching = { "$it पर नज़र है" },
        state = {
            when (it) {
                Watch.ON_BATTERY -> "हर 2 मिनट में जाँच"
                Watch.CHARGING -> "चार्जिंग पर लगातार सुन रहा हूँ"
                Watch.HOT -> "रुका है: फ़ोन गरम है"
                Watch.LOW_BATTERY -> "रुका है: बैटरी कम है"
                Watch.MOVED -> "फ़ोन हिल गया। Mistri खोलें और फिर से सीखो दबाएँ।"
                Watch.NOT_LEARNED -> "अभी कुछ सीखा नहीं। Mistri खोलें।"
            }
        },
        stop = "नज़र रखना बंद करें",
        channelWatch = "बैकग्राउंड निगरानी",
        channelAlerts = "मशीन की चेतावनी",
        noNotifications = "नोटिफ़िकेशन बंद हैं, इसलिए बैकग्राउंड में सिर्फ़ बीप और आवाज़ से चेतावनी मिलेगी।",
    )
    Lang.TAMIL -> BackgroundWords(
        toggle = "App-ஐ மூடினாலும் கவனிச்சுக்கோ",
        explain = "ஒவ்வொரு 2 நிமிஷத்துக்கும் 20 வினாடி பாக்கும், charging-ல இருந்தா எப்பவும். போன் சூடானாலோ battery குறைஞ்சாலோ நிறுத்திடும்.",
        watching = { "$it-ஐ கவனிக்கிறேன்" },
        state = {
            when (it) {
                Watch.ON_BATTERY -> "ஒவ்வொரு 2 நிமிஷமும் பாக்குறேன்"
                Watch.CHARGING -> "Charging-ல எப்பவும் கவனிக்கிறேன்"
                Watch.HOT -> "நிறுத்தியிருக்கேன்: போன் சூடா இருக்கு"
                Watch.LOW_BATTERY -> "நிறுத்தியிருக்கேன்: battery குறைவா இருக்கு"
                Watch.MOVED -> "போன் நகர்ந்துடுச்சு. Mistri-ஐ திறந்து மறுபடி கத்துக்கோ அழுத்துங்க."
                Watch.NOT_LEARNED -> "இன்னும் எதுவும் கத்துக்கல. Mistri-ஐ திறங்க."
            }
        },
        stop = "கவனிக்கிறதை நிறுத்து",
        channelWatch = "Background கவனிப்பு",
        channelAlerts = "மெஷின் எச்சரிக்கை",
        noNotifications = "Notifications off-ல இருக்கு, அதனால background-ல beep, voice மட்டும் வரும்.",
    )
}
