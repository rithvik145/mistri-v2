package com.example.mistri

/** Small messages that used to be English-only: notes, AI errors, the share message and technical labels. */

fun noteText(lang: Lang, note: Note): String = when (note) {
    Note.None -> ""
    Note.NoAccelerometer -> when (lang) {
        Lang.ENGLISH -> "This phone has no accelerometer."
        Lang.HINDI -> "इस फ़ोन में कंपन सेंसर (accelerometer) नहीं है।"
        Lang.TAMIL -> "இந்த போன்ல vibration sensor (accelerometer) இல்ல."
    }
    Note.VoiceNotReady -> when (lang) {
        Lang.ENGLISH -> "Voice is not ready on this phone yet."
        Lang.HINDI -> "इस फ़ोन पर आवाज़ अभी तैयार नहीं है।"
        Lang.TAMIL -> "இந்த போன்ல voice இன்னும் ready ஆகல."
    }
    Note.NoVoice -> when (lang) {
        Lang.ENGLISH -> "This phone has no English voice. Install it in Settings > Text-to-speech."
        Lang.HINDI -> "इस फ़ोन में हिंदी आवाज़ नहीं है। Settings > Text-to-speech में जाकर इंस्टॉल करें।"
        Lang.TAMIL -> "இந்த போன்ல தமிழ் voice இல்ல. Settings > Text-to-speech-ல install பண்ணுங்க."
    }
    is Note.VoiceFailed -> when (lang) {
        Lang.ENGLISH -> "The English voice could not play (error ${note.code}). It may need downloading."
        Lang.HINDI -> "हिंदी आवाज़ नहीं चल पाई (error ${note.code})। शायद इसे डाउनलोड करना होगा।"
        Lang.TAMIL -> "தமிழ் voice ஓடல (error ${note.code}). Download பண்ண வேண்டியிருக்கலாம்."
    }
    Note.CameraFailed -> when (lang) {
        Lang.ENGLISH -> "Could not open the camera."
        Lang.HINDI -> "कैमरा नहीं खुल पाया।"
        Lang.TAMIL -> "Camera திறக்க முடியல."
    }
    Note.GalleryFailed -> when (lang) {
        Lang.ENGLISH -> "Could not open the gallery."
        Lang.HINDI -> "गैलरी नहीं खुल पाई।"
        Lang.TAMIL -> "Gallery திறக்க முடியல."
    }
    Note.NoNotifications -> backgroundWords(lang).noNotifications
    Note.MicDenied -> soundWords(lang).denied
    Note.AmbientSound -> when (lang) {
        Lang.ENGLISH -> "A new sound was heard, but the machine does not feel different, so it was treated as background noise."
        Lang.HINDI -> "एक नई आवाज़ सुनाई दी, पर मशीन का कंपन नहीं बदला, इसलिए इसे बाहर का शोर माना।"
        Lang.TAMIL -> "புது சத்தம் கேட்டது, ஆனா மெஷின் அதிர்வு மாறல, அதனால வெளி சத்தம்னு எடுத்துக்கிட்டேன்."
    }
    Note.PhotoFailed -> when (lang) {
        Lang.ENGLISH -> "Could not open that photo."
        Lang.HINDI -> "यह फ़ोटो नहीं खुल पाई।"
        Lang.TAMIL -> "இந்த photo-வ திறக்க முடியல."
    }
}

enum class AiProblem { NOT_SET_UP, NO_CREDITS, DAILY_LIMIT, SERVER, OFFLINE, EMPTY, PHOTO, UNKNOWN }

fun aiProblemFor(httpCode: Int) = when (httpCode) {
    503 -> AiProblem.NOT_SET_UP
    402 -> AiProblem.NO_CREDITS
    429 -> AiProblem.DAILY_LIMIT
    else -> AiProblem.SERVER
}

fun aiErrorText(lang: Lang, problem: AiProblem, code: Int = 0): String = when (lang) {
    Lang.ENGLISH -> when (problem) {
        AiProblem.NOT_SET_UP -> "The AI service is not set up yet."
        AiProblem.NO_CREDITS -> "The AI credits have run out."
        AiProblem.DAILY_LIMIT -> "Mistri has reached today's limit for AI questions. Try again tomorrow."
        AiProblem.SERVER -> "The AI service returned error $code. Try again."
        AiProblem.OFFLINE -> "Could not reach the AI. Check your internet connection."
        AiProblem.EMPTY -> "The AI sent back an empty answer. Try again."
        AiProblem.PHOTO -> "Could not read the photo. Try taking it again."
        AiProblem.UNKNOWN -> "Something went wrong. Try again."
    }
    Lang.HINDI -> when (problem) {
        AiProblem.NOT_SET_UP -> "AI सेवा अभी चालू नहीं हुई है।"
        AiProblem.NO_CREDITS -> "AI के क्रेडिट खत्म हो गए हैं।"
        AiProblem.DAILY_LIMIT -> "आज के AI सवालों की सीमा पूरी हो गई। कल फिर कोशिश करें।"
        AiProblem.SERVER -> "AI सेवा से error $code आया। फिर कोशिश करें।"
        AiProblem.OFFLINE -> "AI तक नहीं पहुँच पाए। इंटरनेट कनेक्शन जाँचें।"
        AiProblem.EMPTY -> "AI ने खाली जवाब भेजा। फिर कोशिश करें।"
        AiProblem.PHOTO -> "फ़ोटो पढ़ी नहीं जा सकी। फिर से फ़ोटो लें।"
        AiProblem.UNKNOWN -> "कुछ गड़बड़ हो गई। फिर कोशिश करें।"
    }
    Lang.TAMIL -> when (problem) {
        AiProblem.NOT_SET_UP -> "AI service இன்னும் setup ஆகல."
        AiProblem.NO_CREDITS -> "AI credits தீர்ந்து போச்சு."
        AiProblem.DAILY_LIMIT -> "இன்னைக்கு AI கேள்விகளுக்கான limit முடிஞ்சுது. நாளைக்கு முயற்சி பண்ணுங்க."
        AiProblem.SERVER -> "AI service-ல error $code வந்துச்சு. மறுபடி முயற்சி பண்ணுங்க."
        AiProblem.OFFLINE -> "AI-ஐ அடைய முடியல. Internet connection-ஐ பாருங்க."
        AiProblem.EMPTY -> "AI காலியான பதில் அனுப்புச்சு. மறுபடி முயற்சி பண்ணுங்க."
        AiProblem.PHOTO -> "Photo-வ படிக்க முடியல. மறுபடி எடுங்க."
        AiProblem.UNKNOWN -> "ஏதோ தப்பா போச்சு. மறுபடி முயற்சி பண்ணுங்க."
    }
}

/** An AI request that failed, with a reason the screen can show in any language. */
class AiException(val problem: AiProblem, val code: Int = 0) :
    IllegalStateException(aiErrorText(Lang.ENGLISH, problem, code))

/** The message that goes to the mechanic with the photo. */
fun shareText(lang: Lang, machine: String, noticed: String, explanation: String): String {
    val (found, machineLabel, noticedLabel) = when (lang) {
        Lang.ENGLISH -> Triple("Mistri found a problem with my machine.", "Machine", "What I noticed")
        Lang.HINDI -> Triple("Mistri को मेरी मशीन में दिक्कत मिली है।", "मशीन", "मैंने यह देखा")
        Lang.TAMIL -> Triple("Mistri என் மெஷின்ல ஒரு பிரச்சனையை கண்டுபிடிச்சுது.", "மெஷின்", "நான் கவனிச்சது")
    }
    val mine = noticed.trim().takeIf { it.isNotEmpty() }?.let { "$noticedLabel: $it\n\n" }.orEmpty()
    return "$found\n$machineLabel: $machine\n\n$mine$explanation"
}

class TechWords(val strength: String, val peak: String, val change: String, val sensor: String, val spectrum: String, val sound: String)

fun techWords(lang: Lang): TechWords = when (lang) {
    Lang.ENGLISH -> TechWords("Strength", "Peak", "Change", "Sensor", "Live vibration (yellow) vs healthy (green), 0-100 Hz", "Sound")
    Lang.HINDI -> TechWords("ज़ोर", "पीक", "बदलाव", "सेंसर", "अभी का कंपन (पीला) और सही हालत (हरा), 0-100 Hz", "आवाज़")
    Lang.TAMIL -> TechWords("வலிமை", "Peak", "மாற்றம்", "Sensor", "இப்போதைய அதிர்வு (மஞ்சள்), சரியான நிலை (பச்சை), 0-100 Hz", "சத்தம்")
}

/** The PDF's "What Mistri does not do", shown on the home screen so nobody trusts it for the wrong thing. */
fun limitsTitle(lang: Lang) = when (lang) {
    Lang.ENGLISH -> "What Mistri can't do"
    Lang.HINDI -> "Mistri क्या नहीं कर सकता"
    Lang.TAMIL -> "Mistri என்ன செய்யாது"
}

fun limits(lang: Lang): List<String> = when (lang) {
    Lang.ENGLISH -> listOf(
        "It cannot find electrical problems, like low voltage.",
        "It cannot measure temperature.",
        "AI explanations can be wrong. Mistri tells you to go and check; it does not replace a mechanic.",
        "A normal change in speed or load can look like a problem. If the phone is moved, press Learn again.",
    )
    Lang.HINDI -> listOf(
        "यह बिजली की दिक्कतें, जैसे कम वोल्टेज, नहीं पकड़ सकता।",
        "यह तापमान नहीं नाप सकता।",
        "AI का जवाब गलत हो सकता है। Mistri बस जाँच करने को कहता है, यह मिस्त्री की जगह नहीं ले सकता।",
        "मशीन की रफ़्तार या लोड बदलने पर भी दिक्कत जैसा लग सकता है। फ़ोन हिल जाए तो 'फिर से सीखो' दबाएँ।",
    )
    Lang.TAMIL -> listOf(
        "Low voltage மாதிரி கரண்ட் பிரச்சனைகளை இது கண்டுபிடிக்காது.",
        "இது சூட்டை (temperature) அளக்காது.",
        "AI சொல்றது தப்பா இருக்கலாம். Mistri 'போய் பாருங்க'ன்னு மட்டும் சொல்லும், மெக்கானிக்குக்கு பதிலா ஆகாது.",
        "வேகம் அல்லது லோடு மாறினாலும் பிரச்சனை மாதிரி தெரியலாம். போன் நகர்ந்தா 'மறுபடி கத்துக்கோ' அழுத்துங்க.",
    )
}
