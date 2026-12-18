package com.example.mistri

import android.Manifest
import android.content.ClipData
import android.content.pm.PackageManager
import android.os.Build
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.mistri.ui.theme.MistriTheme
import java.io.File
import kotlin.concurrent.thread

/** The screens reached from the home screen. Asking Mistri has its own flow below. */
enum class Screen { HOME, MACHINES, HISTORY, NAMEPLATE, CHECK, CHECKS, CHECK_VIEW, HELP }

/** Which photo the camera or gallery is filling in. */
enum class PhotoFor { ASK, NAMEPLATE, CHECK }

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf(Screen.HOME)
    private var diagnosis by mutableStateOf<Diagnosis?>(null)
    private var request = 0
    private val photo by lazy { File(cacheDir, "machine.jpg") }
    private val photoUri: Uri by lazy { FileProvider.getUriForFile(this, "$packageName.files", photo) }
    private var asking by mutableStateOf(false)
    private var cameraOpen by mutableStateOf(false)
    private var hasPhoto by mutableStateOf(false)
    private var photoVersion by mutableIntStateOf(0)
    private var question by mutableStateOf("")
    private var photoFor = PhotoFor.ASK
    private val plate by lazy { File(cacheDir, "nameplate.jpg") }
    private val plateUri: Uri by lazy { FileProvider.getUriForFile(this, "$packageName.files", plate) }
    private var plateMachineId by mutableStateOf<String?>(null)
    private var hasPlate by mutableStateOf(false)
    private var plateVersion by mutableIntStateOf(0)
    private var plateReading by mutableStateOf<PlateReading>(PlateReading.Idle)
    // Health check (feature A).
    private val checkPhoto by lazy { File(cacheDir, "check.jpg") }
    private val checkPhotoUri: Uri by lazy { FileProvider.getUriForFile(this, "$packageName.files", checkPhoto) }
    private val check = CheckState()
    private val recorder by lazy { VibrationRecorder(this) }
    private var classifier: MachineTypeClassifier? = null
    private val typeBaselines by lazy { loadTypeBaselines(this) }
    private val defectModel by lazy { DefectModel.load(this) }
    private var openedCheck by mutableStateOf<CheckRecord?>(null)
    // Get help (feature B).
    private var helpDefect by mutableStateOf<Defect?>(null)
    private var helpLoading by mutableStateOf(false)
    private var helpProblem by mutableStateOf<HelpProblem?>(null)
    private var helpResults by mutableStateOf<Map<PlaceKind, List<Place>?>>(emptyMap())
    private var helpFrom = Screen.HOME
    private var pendingFind: PlaceKind? = null
    private val location = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val kind = pendingFind ?: return@registerForActivityResult
        if (granted.values.any { it }) locateAndFind(kind) else helpProblem = HelpProblem.NO_PERMISSION
    }

    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        cameraOpen = false
        if (taken) photoReady()
    }
    private val gallery = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        cameraOpen = false
        if (uri != null) {
            val target = when (photoFor) {
                PhotoFor.NAMEPLATE -> plate
                PhotoFor.CHECK -> checkPhoto
                PhotoFor.ASK -> photo
            }
            runCatching {
                contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
            }.onSuccess { photoReady() }.onFailure { Engine.note = Note.PhotoFailed }
        }
    }

    private val microphone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) Engine.setMic(true) else Engine.note = Note.MicDenied
    }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Engine.note = Note.NoNotifications
        startBackground()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Engine.init(this)
        val prefs = getPreferences(MODE_PRIVATE)
        prefs.edit().remove("apiKey").apply() // earlier builds stored a key here
        Engine.lang = Lang.entries.firstOrNull { it.name == prefs.getString("lang", null) } ?: Lang.ENGLISH
        if (Engine.backgroundOn && !MonitorService.running) MonitorService.start(this)
        enableEdgeToEdge()
        setContent {
            MistriTheme {
                val lang = Engine.lang
                val current = diagnosis
                // While taking a photo or reading the answer the phone is in someone's hand.
                val handheld = cameraOpen || asking || current != null || screen != Screen.HOME
                SideEffect { if (Engine.uiVisible) Engine.handheld = handheld }
                if (current != null) {
                    BackHandler { closeDiagnosis() }
                    DiagnosisScreen(
                        current,
                        lang,
                        onSend = ::sendToMechanic,
                        onListen = Engine::speak,
                        onRetake = ::askAgain,
                        onClose = ::closeDiagnosis,
                    )
                } else if (asking) {
                    BackHandler { closeDiagnosis() }
                    AskScreen(
                        lang, photo, hasPhoto, photoVersion, question,
                        onQuestion = { question = it },
                        onCamera = { openCamera(PhotoFor.ASK) },
                        onGallery = { openGallery(PhotoFor.ASK) },
                        onRemovePhoto = { hasPhoto = false },
                        onAsk = ::diagnose,
                        onBack = ::closeDiagnosis,
                    )
                } else if (screen == Screen.MACHINES) {
                    BackHandler { screen = Screen.HOME }
                    MachinesScreen(
                        lang, Engine.machines,
                        onSelect = {
                            Engine.selectMachine(it)
                            screen = Screen.HOME
                        },
                        onAdd = {
                            Engine.addMachine(it)
                            screen = Screen.HOME
                        },
                        onRename = Engine::renameMachine,
                        onDelete = Engine::deleteMachine,
                        onBack = { screen = Screen.HOME },
                        onNameplate = ::openNameplate,
                    )
                } else if (screen == Screen.NAMEPLATE && plateMachineId != null) {
                    BackHandler { screen = Screen.MACHINES }
                    val machine = Engine.machines.list.firstOrNull { it.id == plateMachineId } ?: Engine.machines.selected
                    NameplateScreen(
                        lang, machineName(lang, machine), machine.nameplate, plate, hasPlate, plateVersion, plateReading,
                        onCamera = { openCamera(PhotoFor.NAMEPLATE) },
                        onGallery = { openGallery(PhotoFor.NAMEPLATE) },
                        onSave = {
                            Engine.setNameplate(machine.id, it)
                            screen = Screen.MACHINES
                        },
                        onRemove = { Engine.setNameplate(machine.id, null) },
                        onBack = { screen = Screen.MACHINES },
                    )
                } else if (screen == Screen.CHECK) {
                    BackHandler { go(Screen.HOME) }
                    val machine = Engine.machines.selected
                    HealthCheckScreen(
                        lang, machineName(lang, machine), check, checkPhoto, recorder,
                        onCamera = { openCamera(PhotoFor.CHECK) },
                        onGallery = { openGallery(PhotoFor.CHECK) },
                        onPickType = { check.type = it },
                        onNext = ::checkNext,
                        onRecord = ::startRecording,
                        onSaveAsNormal = ::saveCheckAsNormal,
                        onExport = ::exportCheck,
                        onHelp = { openHelp(it.result.defect, Screen.CHECK) },
                        onAgain = { check.reset(machine.type); recorder.resetTaps() },
                        onBack = { go(Screen.HOME) },
                    )
                } else if (screen == Screen.CHECKS) {
                    BackHandler { go(Screen.HOME) }
                    val machine = Engine.machines.selected
                    ChecksScreen(
                        lang, machineName(lang, machine), Engine.checks.filter { it.machineId == machine.id },
                        onOpen = { openedCheck = it; go(Screen.CHECK_VIEW) },
                        onBack = { go(Screen.HOME) },
                    )
                } else if (screen == Screen.CHECK_VIEW && openedCheck != null) {
                    BackHandler { go(Screen.CHECKS) }
                    val opened = openedCheck!!
                    androidx.compose.foundation.layout.Column(
                        androidx.compose.ui.Modifier
                            .fillMaxSize()
                            .background(androidx.compose.ui.graphics.Color(0xFF0B0F14))
                            .safeDrawingPadding()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
                    ) {
                        CheckResult(lang, opened, exporting = check.exporting, onExport = ::exportCheck, onHelp = { openHelp(it.result.defect, Screen.CHECK_VIEW) })
                        Action(checkWords(lang).back, androidx.compose.ui.graphics.Color(0xFF141B25), androidx.compose.ui.graphics.Color.White) { go(Screen.CHECKS) }
                    }
                } else if (screen == Screen.HELP) {
                    BackHandler { go(helpFrom) }
                    HelpScreen(
                        lang, helpDefect, helpLoading, helpProblem, helpResults, Engine.contacts,
                        onFind = ::findHelp,
                        onCall = ::call,
                        onDirections = ::directions,
                        onSavePlace = { p -> Engine.changeContacts { it + p.toContact() } },
                        onAdd = { c -> Engine.changeContacts { it + c } },
                        onFavourite = { c -> Engine.changeContacts { l -> l.map { if (it.id == c.id) it.copy(favourite = !it.favourite) else it } } },
                        onDelete = { c -> Engine.changeContacts { l -> l.filterNot { it.id == c.id } } },
                        onBack = { go(helpFrom) },
                    )
                } else if (screen == Screen.HISTORY) {
                    BackHandler { screen = Screen.HOME }
                    val machine = Engine.machines.selected
                    val records = Engine.history.filter { it.machineId == machine.id }
                    HistoryScreen(
                        lang, machineName(lang, machine), records,
                        onMark = Engine::mark,
                        onShare = { shareHistory(historyText(lang, machineName(lang, machine), records)) },
                        onBack = { screen = Screen.HOME },
                    )
                } else MistriScreen(
                    Engine.shownStatus, Engine.live, Engine.baseline, Engine.score, Engine.sampleRate,
                    Engine.secondsLeft, LEARN_SECONDS, noteText(lang, Engine.note),
                    onLearn = Engine::startLearning,
                    onShow = ::openAsk,
                    lang = lang,
                    onLang = {
                        Engine.lang = it
                        prefs.edit().putString("lang", it.name).apply()
                        Engine.say(Event.LEARNED)
                    },
                    machine = Engine.machines.selected,
                    onMachines = { screen = Screen.MACHINES },
                    fault = Engine.fault,
                    alertCount = Engine.history.count { it.machineId == Engine.machines.selectedId },
                    onHistory = { screen = Screen.HISTORY },
                    backgroundOn = Engine.backgroundOn,
                    watch = Engine.watch,
                    onBackground = ::setBackground,
                    soundAlert = Engine.soundAlertOnly,
                    micOn = Engine.micOn,
                    soundScore = Engine.soundScore.takeIf { Engine.micOn && Engine.soundStatus != Status.NO_BASELINE },
                    needsSoundLearning = Engine.needsSoundLearning,
                    onMic = ::setMic,
                    drift = Engine.drift,
                    taughtMatch = Engine.taughtMatch,
                    canTeach = Engine.alertSignature != null,
                    onTeach = { name -> if (Engine.teach(name)) Engine.note = Note.None },
                    onCheck = ::openCheck,
                    checkCount = Engine.checks.count { it.machineId == Engine.machines.selectedId },
                    onChecks = { go(Screen.CHECKS) },
                    onHelp = { openHelp(Engine.fault?.toDefect(), Screen.HOME) },
                )
            }
        }
    }

    private fun openAsk() {
        Engine.stopSpeaking()
        hasPhoto = false
        question = ""
        asking = true
    }

    private fun askAgain() {
        request++
        Engine.stopSpeaking()
        diagnosis = null
    }

    private fun photoReady() {
        if (photoFor == PhotoFor.CHECK) {
            check.hasPhoto = true
            check.photoVersion++
            classifyPhoto()
        } else if (photoFor == PhotoFor.NAMEPLATE) {
            hasPlate = true
            plateVersion++
            readPlate()
        } else {
            hasPhoto = true
            photoVersion++
        }
    }

    private fun openNameplate(machineId: String) {
        plateMachineId = machineId
        hasPlate = false
        plateReading = PlateReading.Idle
        screen = Screen.NAMEPLATE
    }

    /** Reads the nameplate photo with ML Kit, on the phone. */
    private fun readPlate() {
        plateReading = PlateReading.Working
        val version = plateVersion
        thread {
            val bitmap = runCatching { uprightBitmap(plate, 2048) }.getOrNull()
            runOnUiThread {
                if (version != plateVersion) return@runOnUiThread
                if (bitmap == null) {
                    plateReading = PlateReading.Failed
                    return@runOnUiThread
                }
                readText(bitmap) { text ->
                    if (version == plateVersion) {
                        plateReading = if (text == null) PlateReading.Failed else PlateReading.Done(text, parseNameplate(text))
                    }
                }
            }
        }
    }

    private fun openGallery(target: PhotoFor) {
        photoFor = target
        cameraOpen = true
        runCatching {
            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.onFailure {
            cameraOpen = false
            Engine.note = Note.GalleryFailed
        }
    }

    private fun openCamera(target: PhotoFor) {
        Engine.stopSpeaking()
        photoFor = target
        cameraOpen = true
        val uri = when (target) {
            PhotoFor.NAMEPLATE -> plateUri
            PhotoFor.CHECK -> checkPhotoUri
            PhotoFor.ASK -> photoUri
        }
        runCatching { camera.launch(uri) }.onFailure {
            cameraOpen = false
            Engine.note = Note.CameraFailed
        }
    }

    private fun diagnose() {
        val mine = ++request
        val language = Engine.lang
        val readings = Engine.problem
        val nameplate = Engine.machines.selected.nameplate
        val image = photo.takeIf { hasPhoto }
        val text = question
        diagnosis = Diagnosis.Working
        thread {
            val result = runCatching { askMistri(image, text, language, readings, nameplate) }
            runOnUiThread {
                if (mine != request || diagnosis == null) return@runOnUiThread
                diagnosis = result.fold(
                    { Diagnosis.Ready(it) },
                    { (it as? AiException)?.let { e -> Diagnosis.Failed(e.problem, e.code) } ?: Diagnosis.Failed(AiProblem.UNKNOWN) },
                )
                result.onSuccess(Engine::speak)
            }
        }
    }

    /** Moves between screens, starting the health-check sensors only while that screen is open. */
    private fun go(target: Screen) {
        screen = target
        if (target == Screen.CHECK) recorder.start() else recorder.stop()
        Engine.handheld = handheld()
    }

    private fun openCheck() {
        Engine.stopSpeaking()
        check.reset(Engine.machines.selected.type)
        recorder.resetTaps()
        go(Screen.CHECK)
    }

    /** Recognises the machine type in the photo, off the main thread. */
    private fun classifyPhoto() {
        val version = check.photoVersion
        check.guessing = true
        check.guess = null
        check.modelMissing = false
        thread {
            val model = classifier ?: MachineTypeClassifier.load(this).also { classifier = it }
            val guess = model?.let { m -> runCatching { m.classify(uprightBitmap(checkPhoto, 1024)) }.getOrNull() }
            runOnUiThread {
                if (version != check.photoVersion) return@runOnUiThread
                check.guessing = false
                check.modelMissing = model == null
                check.guess = guess
                if (guess != null && guess.confidence >= TYPE_CONFIDENT) check.type = guess.type
            }
        }
    }

    private fun checkNext() {
        when (check.step) {
            CheckStep.TYPE -> {
                check.type?.let { Engine.setType(Engine.machines.selectedId, it) }
                recorder.resetTaps()
                check.step = CheckStep.PLACE
            }
            CheckStep.PLACE -> check.step = CheckStep.RECORD
            else -> Unit
        }
    }

    private fun startRecording() {
        check.tooShort = false
        recorder.record(check.seconds) { rec ->
            val summary = summarize(rec)
            if (summary == null) {
                check.tooShort = true
                return@record
            }
            val machine = Engine.machines.selected
            val own = machine.learned
            val typeBase = check.type?.let { typeBaselines[it] }
            val (normal, reference) = when {
                own != null -> own to Reference.OWN_BASELINE
                typeBase != null -> typeBase to Reference.TYPE_BASELINE
                else -> null to Reference.NONE
            }
            val result = assess(summary, normal, reference, rec.sampleRate, rec.seconds, machine.nameplate?.runningHz, defectModel, machine.taught)
            val record = newCheck(machine, machineName(Engine.lang, machine), check.type, check.guess?.takeIf { it.type == check.type }?.confidence, result)
            lastSummary = summary
            Engine.addCheck(record)
            check.result = record
            check.step = CheckStep.RESULT
        }
    }

    private var lastSummary: Learned? = null

    private fun saveCheckAsNormal() {
        val summary = lastSummary ?: return
        Engine.useAsBaseline(Engine.machines.selectedId, summary)
        check.savedAsNormal = true
    }

    private fun exportCheck(record: CheckRecord) {
        check.exporting = true
        val lang = Engine.lang
        thread {
            val file = runCatching { writeReport(File(cacheDir, "reports"), lang, record) }.getOrNull()
            runOnUiThread {
                check.exporting = false
                if (file == null) return@runOnUiThread
                val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(null, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { startActivity(Intent.createChooser(send, checkWords(lang).exportPdf)) }
            }
        }
    }

    private fun openHelp(defect: Defect?, from: Screen) {
        helpDefect = defect
        helpProblem = null
        helpResults = emptyMap()
        helpFrom = from
        go(Screen.HELP)
    }

    /** Location permission is asked here, only when the owner asks to search nearby. */
    private fun findHelp(kind: PlaceKind) {
        pendingFind = kind
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (fine || coarse) locateAndFind(kind)
        else location.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }

    private fun locateAndFind(kind: PlaceKind) {
        helpLoading = true
        helpProblem = null
        currentLocation(this) { here ->
            if (here == null) {
                helpLoading = false
                helpProblem = HelpProblem.NO_LOCATION
                return@currentLocation
            }
            val defect = helpDefect
            thread {
                val found = runCatching { findPlaces(here.latitude, here.longitude, kind, defect) }
                runOnUiThread {
                    helpLoading = false
                    found.onSuccess { helpResults = helpResults + (kind to it) }
                        .onFailure { helpProblem = HelpProblem.OFFLINE }
                }
            }
        }
    }

    private fun call(phone: String) {
        // Opens the dialler with the number filled in; the owner presses call. No call permission is needed.
        runCatching { startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone)))) }
    }

    private fun directions(lat: Double, lon: Double, name: String) {
        val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(name)})"))
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/directions?route=%3B$lat%2C$lon"))
        runCatching { startActivity(geo) }.onFailure { runCatching { startActivity(web) } }
    }

    private fun closeDiagnosis() {
        request++
        Engine.stopSpeaking()
        diagnosis = null
        asking = false
    }

    private fun sendToMechanic(text: String) {
        val lang = Engine.lang
        val send = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, shareText(lang, machineName(lang, Engine.machines.selected), question, text))
            if (hasPhoto) {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, photoUri)
                clipData = ClipData.newRawUri(null, photoUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                type = "text/plain"
            }
        }
        startActivity(Intent.createChooser(send, words(lang).send))
    }

    private fun shareHistory(text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(send, historyWords(Engine.lang).share))
    }

    private fun setBackground(on: Boolean) {
        if (!on) {
            Engine.setBackground(false)
            MonitorService.stop(this)
            return
        }
        val asked = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (asked) notifications.launch(Manifest.permission.POST_NOTIFICATIONS) else startBackground()
    }

    private fun setMic(on: Boolean) {
        when {
            !on -> Engine.setMic(false)
            hasMicPermission(this) -> Engine.setMic(true)
            else -> microphone.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startBackground() {
        Engine.setBackground(true)
        MonitorService.start(this)
    }

    /** Whether the phone is in someone's hand because of what this screen is showing. */
    private fun handheld() = cameraOpen || asking || diagnosis != null || screen != Screen.HOME

    override fun onResume() {
        super.onResume()
        Engine.uiVisible = true
        Engine.handheld = handheld()
        Engine.startListening()
        if (screen == Screen.CHECK) recorder.start()
        MonitorService.poke()
    }

    override fun onPause() {
        super.onPause()
        Engine.uiVisible = false
        // Taking a photo leaves this screen but the phone is still in someone's hand.
        Engine.handheld = cameraOpen
        if (screen == Screen.CHECK) recorder.stop()
        if (Engine.backgroundOn && MonitorService.running) MonitorService.poke() else Engine.stopListening()
    }

    override fun onDestroy() {
        classifier?.close()
        if (isFinishing && !Engine.backgroundOn) Engine.release()
        super.onDestroy()
    }
}
