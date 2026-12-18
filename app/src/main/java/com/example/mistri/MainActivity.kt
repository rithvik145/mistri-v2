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
import androidx.compose.runtime.SideEffect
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
enum class Screen { HOME, MACHINES, HISTORY, NAMEPLATE }

/** Which photo the camera or gallery is filling in. */
enum class PhotoFor { ASK, NAMEPLATE }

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
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        cameraOpen = false
        if (taken) photoReady()
    }
    private val gallery = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        cameraOpen = false
        if (uri != null) {
            val target = if (photoFor == PhotoFor.NAMEPLATE) plate else photo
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
        if (photoFor == PhotoFor.NAMEPLATE) {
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
        runCatching { camera.launch(if (target == PhotoFor.NAMEPLATE) plateUri else photoUri) }.onFailure {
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
        MonitorService.poke()
    }

    override fun onPause() {
        super.onPause()
        Engine.uiVisible = false
        // Taking a photo leaves this screen but the phone is still in someone's hand.
        Engine.handheld = cameraOpen
        if (Engine.backgroundOn && MonitorService.running) MonitorService.poke() else Engine.stopListening()
    }

    override fun onDestroy() {
        if (isFinishing && !Engine.backgroundOn) Engine.release()
        super.onDestroy()
    }
}
