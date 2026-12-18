package com.example.mistri

import java.util.Locale

enum class Lang(val label: String, val locale: Locale) {
    ENGLISH("English", Locale.forLanguageTag("en-IN")),
    HINDI("हिंदी", Locale.forLanguageTag("hi-IN")),
    TAMIL("தமிழ்", Locale.forLanguageTag("ta-IN")),
}

enum class Event { LEARNING, LEARNED, LEARN_FAILED, SHAKING, DIFFERENT, RECOVERED, MOVED, IMBALANCE, LOOSENESS, MISALIGNMENT, SOUND }

/** The events that warn about the machine. */
val ALERT_EVENTS = setOf(Event.SHAKING, Event.DIFFERENT, Event.IMBALANCE, Event.LOOSENESS, Event.MISALIGNMENT, Event.SOUND)

/** What, if anything, Mistri should say when the status changes. */
fun eventFor(before: Status, after: Status, strengthRatio: Float): Event? = when {
    after == Status.MOVED && before != Status.MOVED -> Event.MOVED
    after == Status.ALERT && before != Status.ALERT ->
        if (strengthRatio > 1.3f) Event.SHAKING else Event.DIFFERENT
    before == Status.ALERT && after == Status.NORMAL -> Event.RECOVERED
    else -> null
}

// Fixed, pre-written sentences: a safety message should never be generated on the fly.
fun spoken(lang: Lang, event: Event): String = when (lang) {
    Lang.ENGLISH -> when (event) {
        Event.LEARNING -> "I am learning your machine. Keep it running."
        Event.LEARNED -> "Got it. I will tell you if anything changes."
        Event.LEARN_FAILED -> "I could not learn your machine. Please try again."
        Event.SHAKING -> "Your machine is shaking more than usual. Switch it off and check if it is balanced."
        Event.DIFFERENT -> "Your machine is not running like it usually does. Please get it checked."
        Event.RECOVERED -> "Your machine is running normally again."
        Event.MOVED -> "The phone has moved. Put it back on the machine and press Learn again."
        Event.IMBALANCE -> "Your machine is shaking more than usual, probably because it is out of balance. Switch it off and check that it stands level and its load is even."
        Event.LOOSENESS -> "Your machine is rattling in a new way, probably because something is loose. Switch it off and check that it stands firmly. If it continues, call a mechanic."
        Event.MISALIGNMENT -> "Your machine is vibrating at twice its running speed, probably because the motor and what it drives are out of line. Switch it off and check the coupling or belt alignment, or call a mechanic."
        Event.SOUND -> "Your machine sounds different from usual. Switch it off and check it, or call a mechanic if the sound continues."
    }
    Lang.HINDI -> when (event) {
        Event.LEARNING -> "मैं आपकी मशीन को समझ रहा हूँ। इसे चलने दीजिए।"
        Event.LEARNED -> "समझ गया। कुछ बदला तो मैं बता दूँगा।"
        Event.LEARN_FAILED -> "मैं मशीन को समझ नहीं पाया। एक बार फिर कोशिश कीजिए।"
        Event.SHAKING -> "आपकी मशीन रोज़ से ज़्यादा हिल रही है। इसे बंद करके देखिए कि बैलेंस ठीक है या नहीं।"
        Event.DIFFERENT -> "आपकी मशीन रोज़ जैसी नहीं चल रही। एक बार इसे चेक करवा लीजिए।"
        Event.RECOVERED -> "आपकी मशीन फिर से ठीक चल रही है।"
        Event.MOVED -> "फ़ोन अपनी जगह से हिल गया है। इसे वापस मशीन पर रखें और फिर से सीखो दबाएँ।"
        Event.IMBALANCE -> "आपकी मशीन रोज़ से ज़्यादा हिल रही है, शायद उसका संतुलन बिगड़ गया है। इसे बंद करें और देखें कि मशीन सीधी खड़ी है और अंदर का भार बराबर है।"
        Event.LOOSENESS -> "आपकी मशीन नए तरीके से खड़खड़ा रही है, शायद कुछ ढीला है। इसे बंद करें और देखें कि मशीन मज़बूती से टिकी है। ऐसा चलता रहे तो मिस्त्री को बुलाएँ।"
        Event.MISALIGNMENT -> "आपकी मशीन अपनी रफ़्तार से दुगनी रफ़्तार पर काँप रही है, शायद मोटर और जो वह चलाती है वे सीध में नहीं हैं। इसे बंद करें और कपलिंग या बेल्ट की सीध देखें, या मिस्त्री को बुलाएँ।"
        Event.SOUND -> "आपकी मशीन की आवाज़ रोज़ से अलग है। इसे बंद करके देखें, आवाज़ बनी रहे तो मिस्त्री को बुलाएँ।"
    }
    Lang.TAMIL -> when (event) {
        Event.LEARNING -> "உங்க மெஷினை கவனிச்சுக்கிட்டு இருக்கேன். அது ஓடட்டும்."
        Event.LEARNED -> "புரிஞ்சுது. ஏதாவது மாறினா நான் சொல்றேன்."
        Event.LEARN_FAILED -> "மெஷினை புரிஞ்சுக்க முடியல. இன்னொரு தடவை முயற்சி பண்ணுங்க."
        Event.SHAKING -> "உங்க மெஷின் வழக்கத்தை விட அதிகமா ஆடுது. அதை ஆஃப் பண்ணி, பேலன்ஸ் சரியா இருக்கான்னு பாருங்க."
        Event.DIFFERENT -> "உங்க மெஷின் வழக்கம் போல ஓடல. ஒரு தடவை செக் பண்ணுங்க."
        Event.RECOVERED -> "உங்க மெஷின் மறுபடியும் நல்லா ஓடுது."
        Event.MOVED -> "போன் இடம் மாறிடுச்சு. மெஷின் மேல திரும்ப வைச்சு, மறுபடி கத்துக்கோ அழுத்துங்க."
        Event.IMBALANCE -> "உங்க மெஷின் வழக்கத்தை விட அதிகமா ஆடுது, பேலன்ஸ் சரியில்லாம இருக்கலாம். அதை ஆஃப் பண்ணி, மெஷின் நேரா நிக்குதா, உள்ள இருக்கிற லோடு சமமா இருக்கான்னு பாருங்க."
        Event.LOOSENESS -> "உங்க மெஷின் புதுசா கடகடக்குது, ஏதோ லூஸா இருக்கலாம். அதை ஆஃப் பண்ணி, உறுதியா நிக்குதான்னு பாருங்க. தொடர்ந்தா மெக்கானிக்கை கூப்பிடுங்க."
        Event.MISALIGNMENT -> "உங்க மெஷின் ஓடுற வேகத்தோட ரெண்டு மடங்கில அதிருது, மோட்டாரும் அது ஓட்டுறதும் நேர் கோட்டில இல்லாம இருக்கலாம். அதை ஆஃப் பண்ணி coupling அல்லது belt சரியா இருக்கான்னு பாருங்க, இல்லன்னா மெக்கானிக்கை கூப்பிடுங்க."
        Event.SOUND -> "உங்க மெஷின் சத்தம் வழக்கத்தை விட வித்தியாசமா இருக்கு. அதை ஆஃப் பண்ணி பாருங்க, சத்தம் தொடர்ந்தா மெக்கானிக்கை கூப்பிடுங்க."
    }
}

/** A short message under the status, for things that went wrong around the detection. */
sealed interface Note {
    data object None : Note
    data object NoAccelerometer : Note
    data object VoiceNotReady : Note
    data object NoVoice : Note
    data class VoiceFailed(val code: Int) : Note
    data object CameraFailed : Note
    data object GalleryFailed : Note
    data object PhotoFailed : Note
    data object NoNotifications : Note
    data object MicDenied : Note
    /** The microphone heard a change the accelerometer did not feel, so it was treated as background noise. */
    data object AmbientSound : Note
}
