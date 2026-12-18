package com.example.mistri

/** Words for the health check, its result and the saved checks. */
class CheckWords(
    val link: String,
    val title: String,
    val step1: String,
    val photoHint: String,
    val camera: String,
    val gallery: String,
    val thinking: String,
    val topMatch: (String, Int) -> String,
    val lowConfidence: String,
    val generalModel: String,
    val customModel: String,
    val noModel: String,
    val pickType: String,
    val next: String,
    val step2: String,
    val placeHint: String,
    val steadyOk: String,
    val steadyNo: String,
    val tapHint: String,
    val tapOk: String,
    val noGyro: String,
    val skipMount: String,
    val step3: String,
    val duration: String,
    val record: String,
    val recording: (Int) -> String,
    val dontTouch: String,
    val tooShort: String,
    val resultTitle: String,
    val health: (Health) -> String,
    val score: (Int) -> String,
    val defect: String,
    val ruleConfidence: (Int) -> String,
    val modelConfidence: (Int, String) -> String,
    val chart: String,
    val chartLive: String,
    val chartNormal: String,
    val whatItMeans: String,
    val whatToDo: String,
    val referenceOwn: String,
    val referenceType: String,
    val saveAsNormal: String,
    val savedAsNormal: String,
    val exportPdf: String,
    val getHelp: String,
    val done: String,
    val again: String,
    val historyTitle: String,
    val historyEmpty: String,
    val back: String,
    val rate: (Int, Int) -> String,
    val screening: String,
)

fun checkWords(lang: Lang): CheckWords = when (lang) {
    Lang.ENGLISH -> CheckWords(
        link = "Health check", title = "Machine health check",
        step1 = "1. Which machine is it?", photoHint = "Take or pick a photo of the machine.",
        camera = "Take photo", gallery = "Pick from gallery", thinking = "Looking at the photo...",
        topMatch = { t, p -> "Looks like: $t ($p% sure)" },
        lowConfidence = "Not sure from the photo. Please pick the type below.",
        generalModel = "Uses a general image model that knows fans, washing machines, sewing machines and power tools, but not pumps, motors or compressors.",
        customModel = "Uses a model trained on machine photos.",
        noModel = "The image model could not load. Please pick the type below.",
        pickType = "Or pick the type:", next = "Next",
        step2 = "2. Put the phone on the machine",
        placeHint = "Lay the phone flat on the machine body, near the motor, and switch the machine on.",
        steadyOk = "✓ Phone is lying still", steadyNo = "Phone is moving. Let it rest on the machine.",
        tapHint = "Tap the machine twice, right next to the phone.", tapOk = "✓ Tap felt: the phone is touching the machine",
        noGyro = "This phone has no gyroscope, so only gravity is used to check it is still.",
        skipMount = "Skip this check",
        step3 = "3. Record the vibration", duration = "How long:", record = "Start recording",
        recording = { "Recording... $it s left" }, dontTouch = "Don't touch the phone or the machine.",
        tooShort = "The recording was too short. Try again for longer.",
        resultTitle = "Result",
        health = {
            when (it) {
                Health.HEALTHY -> "Healthy"
                Health.WARNING -> "Warning"
                Health.CRITICAL -> "Critical"
                Health.NO_REFERENCE -> "No normal reference yet"
                Health.NOT_RUNNING -> "Machine seems off"
            }
        },
        score = { "$it / 100" }, defect = "Possible problem",
        ruleConfidence = { "Rule match strength: $it% (from vibration rules, not a trained probability)" },
        modelConfidence = { p, d -> "Model confidence: $p% (model trained on $d)" },
        chart = "Vibration: now vs normal", chartLive = "Now", chartNormal = "Normal",
        whatItMeans = "What this means", whatToDo = "What to do",
        referenceOwn = "Compared with this machine's own healthy recording.",
        referenceType = "Compared with typical healthy machines of this type from the dataset.",
        saveAsNormal = "Save this as normal for this machine", savedAsNormal = "Saved. Future checks will compare with this recording.",
        exportPdf = "Export PDF report", getHelp = "Get help", done = "Done", again = "Check again",
        historyTitle = "Health checks", historyEmpty = "No checks yet.", back = "Back",
        rate = { r, n -> "This phone sampled at $r Hz, so it can see vibration only up to $n Hz." },
        screening = "Screening tool, not a certified diagnosis. Phone sensors sample slowly and can miss high-frequency faults such as early bearing wear. When in doubt, ask a mechanic.",
    )
    Lang.HINDI -> CheckWords(
        link = "मशीन की जाँच", title = "मशीन की सेहत जाँच",
        step1 = "1. यह कौन सी मशीन है?", photoHint = "मशीन की फ़ोटो लें या चुनें।",
        camera = "फ़ोटो लें", gallery = "गैलरी से चुनें", thinking = "फ़ोटो देख रहा हूँ...",
        topMatch = { t, p -> "लगता है: $t ($p% यकीन)" },
        lowConfidence = "फ़ोटो से पक्का नहीं। नीचे से मशीन चुनें।",
        generalModel = "आम फ़ोटो मॉडल पंखा, वॉशिंग मशीन, सिलाई मशीन और पावर टूल पहचानता है, पर पंप, मोटर या कंप्रेसर नहीं।",
        customModel = "मशीनों की फ़ोटो पर सिखाया गया मॉडल।",
        noModel = "फ़ोटो मॉडल नहीं खुल पाया। नीचे से मशीन चुनें।",
        pickType = "या मशीन चुनें:", next = "आगे",
        step2 = "2. फ़ोन मशीन पर रखें",
        placeHint = "फ़ोन को मशीन पर मोटर के पास सीधा लिटाएँ और मशीन चालू करें।",
        steadyOk = "✓ फ़ोन स्थिर है", steadyNo = "फ़ोन हिल रहा है। इसे मशीन पर टिकने दें।",
        tapHint = "फ़ोन के ठीक पास मशीन को दो बार थपथपाएँ।", tapOk = "✓ थपकी महसूस हुई: फ़ोन मशीन से छू रहा है",
        noGyro = "इस फ़ोन में gyroscope नहीं है, इसलिए सिर्फ़ gravity से जाँचा।",
        skipMount = "यह जाँच छोड़ें",
        step3 = "3. कंपन रिकॉर्ड करें", duration = "कितनी देर:", record = "रिकॉर्डिंग शुरू करें",
        recording = { "रिकॉर्ड हो रहा है... $it सेकंड बाकी" }, dontTouch = "फ़ोन या मशीन को न छुएँ।",
        tooShort = "रिकॉर्डिंग बहुत छोटी थी। ज़्यादा देर के लिए फिर करें।",
        resultTitle = "नतीजा",
        health = {
            when (it) {
                Health.HEALTHY -> "ठीक है"
                Health.WARNING -> "चेतावनी"
                Health.CRITICAL -> "गंभीर"
                Health.NO_REFERENCE -> "अभी तुलना के लिए सामान्य रिकॉर्डिंग नहीं"
                Health.NOT_RUNNING -> "मशीन बंद लगती है"
            }
        },
        score = { "$it / 100" }, defect = "संभावित खराबी",
        ruleConfidence = { "नियम का मेल: $it% (कंपन के नियमों से, सिखाए मॉडल की संभावना नहीं)" },
        modelConfidence = { p, d -> "मॉडल का यकीन: $p% ($d पर सिखाया)" },
        chart = "कंपन: अभी बनाम सामान्य", chartLive = "अभी", chartNormal = "सामान्य",
        whatItMeans = "इसका मतलब", whatToDo = "क्या करें",
        referenceOwn = "इसी मशीन की ठीक हालत की रिकॉर्डिंग से तुलना।",
        referenceType = "डेटासेट की इसी तरह की ठीक मशीनों से तुलना।",
        saveAsNormal = "इसे इस मशीन की सामान्य हालत मानें", savedAsNormal = "सेव हो गया। आगे की जाँच इसी से तुलना करेगी।",
        exportPdf = "PDF रिपोर्ट बनाएँ", getHelp = "मदद लें", done = "हो गया", again = "फिर जाँचें",
        historyTitle = "पिछली जाँचें", historyEmpty = "अभी कोई जाँच नहीं।", back = "वापस",
        rate = { r, n -> "इस फ़ोन ने $r Hz पर नापा, इसलिए यह सिर्फ़ $n Hz तक का कंपन देख सकता है।" },
        screening = "यह सिर्फ़ शुरुआती जाँच है, पक्का निदान नहीं। फ़ोन के सेंसर धीमे होते हैं और बेयरिंग जैसी तेज़ आवृत्ति की खराबी छूट सकती है। शक हो तो मिस्त्री से पूछें।",
    )
    Lang.TAMIL -> CheckWords(
        link = "மெஷின் செக்", title = "மெஷின் ஹெல்த் செக்",
        step1 = "1. இது என்ன மெஷின்?", photoHint = "மெஷினோட photo எடுங்க அல்லது தேர்ந்தெடுங்க.",
        camera = "Photo எடுங்க", gallery = "Gallery-ல இருந்து", thinking = "Photo-வ பாக்குறேன்...",
        topMatch = { t, p -> "இது மாதிரி தெரியுது: $t ($p% உறுதி)" },
        lowConfidence = "Photo-ல இருந்து உறுதியா தெரியல. கீழே type-ஐ தேர்ந்தெடுங்க.",
        generalModel = "பொது image model ஃபேன், வாஷிங் மெஷின், தையல் மெஷின், பவர் டூல் தெரியும்; பம்ப், மோட்டார், கம்ப்ரசர் தெரியாது.",
        customModel = "மெஷின் photo-க்களில் பயிற்சி பெற்ற model.",
        noModel = "Image model load ஆகல. கீழே type-ஐ தேர்ந்தெடுங்க.",
        pickType = "அல்லது type தேர்ந்தெடுங்க:", next = "அடுத்து",
        step2 = "2. போனை மெஷின் மேல வைங்க",
        placeHint = "போனை மோட்டார் பக்கத்தில மெஷின் மேல தட்டையா வைங்க, மெஷினை on பண்ணுங்க.",
        steadyOk = "✓ போன் அசையாம இருக்கு", steadyNo = "போன் அசையுது. மெஷின் மேல நிக்கட்டும்.",
        tapHint = "போன் பக்கத்திலேயே மெஷினை ரெண்டு தடவை தட்டுங்க.", tapOk = "✓ தட்டு உணர்ந்தது: போன் மெஷின் மேல ஒட்டி இருக்கு",
        noGyro = "இந்த போன்ல gyroscope இல்ல, அதனால gravity மட்டும் வைச்சு பாக்குறேன்.",
        skipMount = "இந்த செக்கை விடுங்க",
        step3 = "3. அதிர்வை record பண்ணுங்க", duration = "எவ்வளவு நேரம்:", record = "Record ஆரம்பிங்க",
        recording = { "Record ஆகுது... இன்னும் $it வினாடி" }, dontTouch = "போனையோ மெஷினையோ தொடாதீங்க.",
        tooShort = "Recording ரொம்ப சின்னது. அதிக நேரம் வைச்சு மறுபடி பண்ணுங்க.",
        resultTitle = "முடிவு",
        health = {
            when (it) {
                Health.HEALTHY -> "நல்லா இருக்கு"
                Health.WARNING -> "எச்சரிக்கை"
                Health.CRITICAL -> "ஆபத்து"
                Health.NO_REFERENCE -> "ஒப்பிட நார்மல் recording இன்னும் இல்ல"
                Health.NOT_RUNNING -> "மெஷின் off-ல இருக்கு போல"
            }
        },
        score = { "$it / 100" }, defect = "இருக்கக்கூடிய பிரச்சனை",
        ruleConfidence = { "Rule பொருத்தம்: $it% (அதிர்வு rules-ல இருந்து, பயிற்சி model நிகழ்தகவு இல்ல)" },
        modelConfidence = { p, d -> "Model உறுதி: $p% ($d-ல பயிற்சி)" },
        chart = "அதிர்வு: இப்போ vs நார்மல்", chartLive = "இப்போ", chartNormal = "நார்மல்",
        whatItMeans = "இதன் அர்த்தம்", whatToDo = "என்ன பண்ணணும்",
        referenceOwn = "இதே மெஷினோட நல்ல நிலை recording-ஓட ஒப்பிட்டது.",
        referenceType = "Dataset-ல இதே மாதிரி நல்ல மெஷின்களோட ஒப்பிட்டது.",
        saveAsNormal = "இதை இந்த மெஷினோட நார்மலா save பண்ணு", savedAsNormal = "Save ஆச்சு. இனி செக் இதோட ஒப்பிடும்.",
        exportPdf = "PDF report எடுங்க", getHelp = "உதவி தேடுங்க", done = "முடிஞ்சது", again = "மறுபடி செக்",
        historyTitle = "முந்தைய செக்குகள்", historyEmpty = "இன்னும் செக் இல்ல.", back = "பின்னாடி",
        rate = { r, n -> "இந்த போன் $r Hz-ல அளந்தது, அதனால $n Hz வரைக்கும் தான் அதிர்வை பாக்க முடியும்." },
        screening = "இது ஆரம்ப செக் மட்டும், உறுதியான diagnosis இல்ல. போன் sensor மெதுவா அளக்கும், bearing மாதிரி high-frequency பிரச்சனைகள் தவறலாம். சந்தேகம் இருந்தா மெக்கானிக்கை கேளுங்க.",
    )
}

fun defectName(lang: Lang, defect: Defect): String = when (lang) {
    Lang.ENGLISH -> when (defect) {
        Defect.IMBALANCE -> "Imbalance"
        Defect.MISALIGNMENT -> "Misalignment"
        Defect.LOOSENESS -> "Looseness"
        Defect.BEARING -> "Bearing fault"
        Defect.UNUSUAL -> "Unusual vibration (type unclear)"
    }
    Lang.HINDI -> when (defect) {
        Defect.IMBALANCE -> "असंतुलन"
        Defect.MISALIGNMENT -> "शाफ़्ट की सीध बिगड़ी"
        Defect.LOOSENESS -> "ढीलापन"
        Defect.BEARING -> "बेयरिंग खराब"
        Defect.UNUSUAL -> "असामान्य कंपन (वजह साफ़ नहीं)"
    }
    Lang.TAMIL -> when (defect) {
        Defect.IMBALANCE -> "பேலன்ஸ் இல்ல"
        Defect.MISALIGNMENT -> "Misalignment (நேர் இல்ல)"
        Defect.LOOSENESS -> "லூஸ்"
        Defect.BEARING -> "Bearing பிரச்சனை"
        Defect.UNUSUAL -> "வித்தியாசமான அதிர்வு (காரணம் தெளிவில்ல)"
    }
}

/** A plain-language explanation of the result. */
fun explanation(lang: Lang, r: HealthResult): String {
    val pct = ((r.strengthRatio - 1f) * 100).toInt()
    return when (lang) {
        Lang.ENGLISH -> when (r.health) {
            Health.HEALTHY -> "The vibration is close to normal for this machine. Overall strength is ${signed(pct)}% compared with normal."
            Health.NO_REFERENCE -> "There is no healthy recording to compare with yet, so Mistri cannot judge this machine. If the machine is running well today, save this recording as normal."
            Health.NOT_RUNNING -> "The vibration is much weaker than normal. The machine is probably switched off, or the phone is not touching it."
            else -> when (r.defect) {
                Defect.IMBALANCE -> "The machine shakes harder than normal (${signed(pct)}%), and the extra shaking is at its running speed. That usually means a weight is uneven: a bent or dirty fan blade, an uneven load, or a worn part."
                Defect.MISALIGNMENT -> "The vibration at twice the running speed has grown. That usually means the motor shaft and the part it drives are not in a straight line, for example a shifted coupling or belt pulley."
                Defect.LOOSENESS -> "New vibration appeared at several multiples of the running speed or across many frequencies. That usually means something is loose: a mounting bolt, a cracked base or a worn fitting."
                Defect.BEARING -> "The pattern matches bearing faults in the training data. A phone can miss or mistake bearing faults, so have the bearings checked by a mechanic."
                else -> "The vibration is different from normal (${signed(pct)}% in strength), but it does not clearly match a known problem."
            }
        }
        Lang.HINDI -> when (r.health) {
            Health.HEALTHY -> "कंपन इस मशीन के लिए सामान्य के करीब है। कुल ताकत सामान्य से ${signed(pct)}% है।"
            Health.NO_REFERENCE -> "तुलना के लिए अभी कोई ठीक हालत की रिकॉर्डिंग नहीं है, इसलिए Mistri फ़ैसला नहीं कर सकता। अगर मशीन आज ठीक चल रही है तो इसे सामान्य मानकर सेव करें।"
            Health.NOT_RUNNING -> "कंपन सामान्य से बहुत कम है। शायद मशीन बंद है या फ़ोन मशीन को छू नहीं रहा।"
            else -> when (r.defect) {
                Defect.IMBALANCE -> "मशीन सामान्य से ज़्यादा हिल रही है (${signed(pct)}%), और यह कंपन उसकी चलने की रफ़्तार पर है। अक्सर इसका मतलब है वज़न बराबर नहीं: मुड़ा या गंदा पंखा, असमान भार या घिसा पुर्ज़ा।"
                Defect.MISALIGNMENT -> "चलने की दुगनी रफ़्तार पर कंपन बढ़ा है। अक्सर इसका मतलब है मोटर का शाफ़्ट और चलाया जाने वाला हिस्सा सीध में नहीं, जैसे खिसकी कपलिंग या बेल्ट पुली।"
                Defect.LOOSENESS -> "रफ़्तार के कई गुना पर या कई आवृत्तियों पर नया कंपन आया है। अक्सर इसका मतलब है कुछ ढीला है: बोल्ट, टूटा बेस या घिसा जोड़।"
                Defect.BEARING -> "यह पैटर्न सिखाए डेटा में बेयरिंग की खराबी जैसा है। फ़ोन बेयरिंग की खराबी चूक या गलत समझ सकता है, इसलिए मिस्त्री से बेयरिंग जँचवाएँ।"
                else -> "कंपन सामान्य से अलग है (ताकत में ${signed(pct)}%), पर किसी जानी-पहचानी खराबी से साफ़ मेल नहीं खाता।"
            }
        }
        Lang.TAMIL -> when (r.health) {
            Health.HEALTHY -> "அதிர்வு இந்த மெஷினுக்கு நார்மலுக்கு பக்கத்தில இருக்கு. மொத்த வலிமை நார்மலோட ${signed(pct)}%."
            Health.NO_REFERENCE -> "ஒப்பிட நல்ல நிலை recording இன்னும் இல்ல, அதனால Mistri முடிவு சொல்ல முடியாது. மெஷின் இன்னைக்கு நல்லா ஓடுதுன்னா இதை நார்மலா save பண்ணுங்க."
            Health.NOT_RUNNING -> "அதிர்வு நார்மலை விட ரொம்ப கம்மி. மெஷின் off-ல இருக்கலாம், இல்ல போன் மெஷினை தொடல."
            else -> when (r.defect) {
                Defect.IMBALANCE -> "மெஷின் நார்மலை விட அதிகமா ஆடுது (${signed(pct)}%), அந்த அதிர்வு ஓடுற வேகத்தில இருக்கு. பொதுவா எடை சமமா இல்லன்னு அர்த்தம்: வளைஞ்ச அல்லது அழுக்கான ஃபேன் இறக்கை, சமமில்லாத லோடு, தேஞ்ச பாகம்."
                Defect.MISALIGNMENT -> "ஓடுற வேகத்தோட ரெண்டு மடங்கில அதிர்வு கூடியிருக்கு. பொதுவா மோட்டார் ஷாஃப்டும் அது ஓட்டுற பாகமும் நேர் கோட்டில இல்லன்னு அர்த்தம், உதா: நகர்ந்த coupling அல்லது belt pulley."
                Defect.LOOSENESS -> "வேகத்தோட பல மடங்கில அல்லது பல frequency-ல புது அதிர்வு வந்திருக்கு. பொதுவா ஏதோ லூஸா இருக்குன்னு அர்த்தம்: போல்ட், உடைஞ்ச base, தேஞ்ச fitting."
                Defect.BEARING -> "இந்த pattern பயிற்சி data-ல bearing பிரச்சனை மாதிரி இருக்கு. போன் bearing பிரச்சனையை தவறவிடலாம் அல்லது தப்பா சொல்லலாம், மெக்கானிக்கிட்ட bearing-ஐ செக் பண்ணுங்க."
                else -> "அதிர்வு நார்மலை விட வித்தியாசமா இருக்கு (வலிமையில ${signed(pct)}%), ஆனா தெரிஞ்ச பிரச்சனையோட தெளிவா பொருந்தல."
            }
        }
    }
}

/** What to do next. */
fun suggestedAction(lang: Lang, r: HealthResult): String {
    val critical = r.health == Health.CRITICAL
    return when (lang) {
        Lang.ENGLISH -> when (r.health) {
            Health.HEALTHY -> "Nothing to do now. Check again every week or two, or turn on watching on the home screen."
            Health.NO_REFERENCE -> "Save this recording as normal if the machine is fine today, then check again later."
            Health.NOT_RUNNING -> "Switch the machine on, press the phone flat against it, and check again."
            else -> (if (critical) "Switch the machine off now. " else "Plan a check soon. ") + when (r.defect) {
                Defect.IMBALANCE -> "Clean the blades or rotor, check for bent or broken parts, and make sure the load is even."
                Defect.MISALIGNMENT -> "Check the coupling or belt alignment and the motor mounting. A mechanic can realign it."
                Defect.LOOSENESS -> "Tighten the mounting bolts and look for cracks in the base or frame."
                Defect.BEARING -> "Ask a mechanic to check or replace the bearings before they seize."
                else -> "Look for loose parts, rubbing or blockages. If the change stays, ask a mechanic."
            }
        }
        Lang.HINDI -> when (r.health) {
            Health.HEALTHY -> "अभी कुछ करने की ज़रूरत नहीं। हर एक-दो हफ़्ते में फिर जाँचें, या होम स्क्रीन पर निगरानी चालू करें।"
            Health.NO_REFERENCE -> "अगर मशीन आज ठीक है तो इसे सामान्य मानकर सेव करें, फिर बाद में जाँचें।"
            Health.NOT_RUNNING -> "मशीन चालू करें, फ़ोन को उस पर सीधा दबाकर रखें, और फिर जाँचें।"
            else -> (if (critical) "मशीन अभी बंद करें। " else "जल्दी जाँच करवाएँ। ") + when (r.defect) {
                Defect.IMBALANCE -> "पंखे या रोटर को साफ़ करें, मुड़े या टूटे हिस्से देखें, और भार बराबर करें।"
                Defect.MISALIGNMENT -> "कपलिंग या बेल्ट की सीध और मोटर की फ़िटिंग देखें। मिस्त्री सीध ठीक कर सकता है।"
                Defect.LOOSENESS -> "बोल्ट कसें और बेस या फ़्रेम में दरार देखें।"
                Defect.BEARING -> "बेयरिंग जाम होने से पहले मिस्त्री से जँचवाएँ या बदलवाएँ।"
                else -> "ढीले हिस्से, रगड़ या रुकावट देखें। बदलाव बना रहे तो मिस्त्री से पूछें।"
            }
        }
        Lang.TAMIL -> when (r.health) {
            Health.HEALTHY -> "இப்போ எதுவும் பண்ண வேண்டாம். வாரம் ஒரு தடவை செக் பண்ணுங்க, இல்ல home screen-ல watching on பண்ணுங்க."
            Health.NO_REFERENCE -> "மெஷின் இன்னைக்கு நல்லா இருந்தா இதை நார்மலா save பண்ணி, அப்புறம் செக் பண்ணுங்க."
            Health.NOT_RUNNING -> "மெஷினை on பண்ணி, போனை அதோட தட்டையா அழுத்தி வைச்சு, மறுபடி செக் பண்ணுங்க."
            else -> (if (critical) "மெஷினை இப்பவே off பண்ணுங்க. " else "சீக்கிரம் செக் பண்ணுங்க. ") + when (r.defect) {
                Defect.IMBALANCE -> "இறக்கை அல்லது rotor-ஐ சுத்தம் பண்ணுங்க, வளைஞ்ச/உடைஞ்ச பாகம் பாருங்க, லோடு சமமா இருக்கட்டும்."
                Defect.MISALIGNMENT -> "Coupling அல்லது belt நேரா இருக்கா, மோட்டார் fitting பாருங்க. மெக்கானிக் சரி பண்ணலாம்."
                Defect.LOOSENESS -> "போல்ட்டை இறுக்குங்க, base அல்லது frame-ல விரிசல் பாருங்க."
                Defect.BEARING -> "Bearing ஜாம் ஆகுறதுக்கு முன்னாடி மெக்கானிக்கிட்ட செக் பண்ணுங்க அல்லது மாத்துங்க."
                else -> "லூஸ் பாகம், உரசல், அடைப்பு பாருங்க. மாற்றம் தொடர்ந்தா மெக்கானிக்கை கேளுங்க."
            }
        }
    }
}

private fun signed(pct: Int) = if (pct >= 0) "+$pct" else "$pct"
