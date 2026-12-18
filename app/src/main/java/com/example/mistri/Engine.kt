package com.example.mistri

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.CountDownTimer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

const val WINDOW = 512
const val LEARN_SECONDS = 30

/**
 * The part of Mistri that feels the machine: the accelerometer, the detector, the learning timer and the voice.
 * It lives as long as the app's process, so the screen and the background service share one detector.
 * All calls happen on the main thread.
 */
object Engine : SensorEventListener {
    private var app: Context? = null
    private var sensors: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var voice: Voice? = null
    private var timer: CountDownTimer? = null
    private var listening = false
    private var store: MachineStore? = null
    private var historyStore: HistoryStore? = null
    private var checkStore: CheckStore? = null
    private var contactStore: ContactStore? = null

    private val detector = Detector()
    private val soundDetector = soundDetector()
    private val ear = Ear(::onSoundWindow)
    private val embedDetector = EmbeddingDetector()
    private var embedder: SoundEmbedder? = null
    private var learningSound = false
    /** Mistri's own voice and beep must not count as the machine's sound. */
    private var micMutedUntil = 0L
    private val x = FloatArray(WINDOW)
    private val y = FloatArray(WINDOW)
    private val z = FloatArray(WINDOW)
    private val t = LongArray(WINDOW)
    private var filled = 0

    var status by mutableStateOf(Status.NO_BASELINE)
        private set
    var live by mutableStateOf<Analysis?>(null)
        private set
    var baseline by mutableStateOf<Analysis?>(null)
        private set
    var score by mutableFloatStateOf(0f)
        private set
    var sampleRate by mutableFloatStateOf(0f)
        private set
    var secondsLeft by mutableIntStateOf(0)
        private set
    var note by mutableStateOf<Note>(Note.None)
    /** The likely cause of the current alert, if the vibration clearly points to one. */
    var fault by mutableStateOf<Fault?>(null)
        private set
    var lang by mutableStateOf(Lang.ENGLISH)
    var machines by mutableStateOf(Machines.firstTime())
        private set
    var history by mutableStateOf<List<AlertRecord>>(emptyList())
        private set
    /** Saved health checks, all machines. */
    var checks by mutableStateOf<List<CheckRecord>>(emptyList())
        private set
    /** The owner's own list of mechanics and parts dealers. */
    var contacts by mutableStateOf<List<Contact>>(emptyList())
        private set

    /** True while the app's screen is open. The background service steps back then. The microphone only listens then. */
    var uiVisible = false
        set(value) {
            field = value
            updateEar()
        }
    /** Whether to also listen with the microphone. Saved across restarts. */
    var micOn by mutableStateOf(false)
        private set
    /** The sound detector's own status, and how far the sound is from healthy. */
    var soundStatus by mutableStateOf(Status.NO_BASELINE)
        private set
    var soundScore by mutableFloatStateOf(0f)
        private set
    /** Whether to keep watching when the app is closed. Saved across restarts. */
    var backgroundOn by mutableStateOf(false)
        private set
    /** What the background watch is doing, or null when it is not running. */
    var watch by mutableStateOf<Watch?>(null)

    /** The slow-drift trend of the selected machine, or null before there are enough days. */
    var drift by mutableStateOf<Drift?>(null)
        private set
    /** The name the owner gave to a problem that looks like the current one, if any. */
    var taughtMatch by mutableStateOf<String?>(null)
        private set
    /** How the current alert's vibration differs from healthy, at its worst moment, so the owner can name it. */
    var alertSignature: FloatArray? = null
        private set
    /** Daily drift averages not yet written to the machine file. */
    private var driftDays: List<DayPoint> = emptyList()
    private var driftUnsaved = 0
    private var alertPeak = 0f

    /** What the sensors measured at the worst moment of the current problem, for the AI. */
    var problem: Readings? = null
        private set

    /** True while the phone is in someone's hand (taking a photo, reading an answer): readings are ignored. */
    var handheld = false
        set(value) {
            if (value != field) filled = 0
            field = value
        }

    /** Called for every spoken event, after the engine has beeped and spoken. The service uses it for notifications. */
    var onEvent: ((Event) -> Unit)? = null

    fun init(context: Context) {
        if (app != null) return
        val appContext = context.applicationContext
        app = appContext
        sensors = appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (accelerometer == null) note = Note.NoAccelerometer
        store = MachineStore(File(appContext.filesDir, "machines.json")).also { machines = it.load() }
        historyStore = HistoryStore(File(appContext.filesDir, "history.json")).also { history = it.load() }
        checkStore = CheckStore(File(appContext.filesDir, "checks.json")).also { checks = it.load() }
        contactStore = ContactStore(File(appContext.filesDir, "contacts.json")).also { contacts = it.load() }
        backgroundOn = settings()?.getBoolean("background", false) ?: false
        micOn = (settings()?.getBoolean("mic", false) ?: false) && hasMicPermission(appContext)
        applyMachine(machines.selected)
    }

    private fun settings() = app?.getSharedPreferences("mistri", Context.MODE_PRIVATE)

    fun setBackground(on: Boolean) {
        backgroundOn = on
        settings()?.edit()?.putBoolean("background", on)?.apply()
    }

    fun setMic(on: Boolean) {
        micOn = on
        settings()?.edit()?.putBoolean("mic", on)?.apply()
        updateEar()
    }

    /** The status the screen shows: an alert from the sound counts too. */
    val shownStatus: Status
        get() = if (soundStatus == Status.ALERT && (status == Status.NORMAL || status == Status.CHECKING)) Status.ALERT else status

    /** True when the alert on screen comes from the sound alone. */
    val soundAlertOnly get() = shownStatus == Status.ALERT && status != Status.ALERT

    /** Whether this machine still needs to learn its sound before the microphone can help. */
    val needsSoundLearning get() = micOn && machines.selected.learned != null && machines.selected.sound == null

    private fun updateEar() {
        val context = app
        val hear = context != null && listening && micOn && uiVisible
        if (hear && !ear.running) {
            if (embedder == null) embedder = SoundEmbedder.load(context!!)
            val model = embedder
            ear.embed = if (model != null) { samples -> synchronized(model) { model.embed(samples) } } else null
            if (!ear.start(context!!)) micOn = false
        } else if (!hear && ear.running) {
            ear.stop()
        }
    }

    private fun changeMachines(change: (Machines) -> Machines) {
        machines = change(machines)
        runCatching { store?.save(machines) }
    }

    fun selectMachine(id: String) {
        if (id == machines.selectedId) return
        changeMachines { it.select(id) }
        applyMachine(machines.selected)
    }

    fun addMachine(name: String) {
        changeMachines { it.add(name) }
        applyMachine(machines.selected)
    }

    private fun changeHistory(change: (List<AlertRecord>) -> List<AlertRecord>) {
        history = change(history)
        runCatching { historyStore?.save(history) }
    }

    fun addAlert(record: AlertRecord) = changeHistory { it + record }

    fun mark(id: String, verdict: Verdict?) = changeHistory { list ->
        list.map { if (it.id == id) it.copy(verdict = verdict) else it }
    }

    fun addCheck(check: CheckRecord) {
        checks = (checks + check).sortedBy { it.time }.takeLast(200)
        runCatching { checkStore?.save(checks) }
    }

    fun changeContacts(change: (List<Contact>) -> List<Contact>) {
        contacts = change(contacts)
        runCatching { contactStore?.save(contacts) }
    }

    fun setNameplate(id: String, plate: Nameplate?) = changeMachines { it.update(id) { m -> m.copy(nameplate = plate) } }

    fun renameMachine(id: String, name: String) = changeMachines { it.rename(id, name) }

    fun deleteMachine(id: String) {
        val wasSelected = id == machines.selectedId
        if (machines.list.size > 1) {
            changeHistory { list -> list.filterNot { it.machineId == id } }
            checks = checks.filterNot { it.machineId == id }
            runCatching { checkStore?.save(checks) }
        }
        changeMachines { it.delete(id) }
        if (wasSelected) applyMachine(machines.selected)
    }

    /** Switches the detector over to another machine's saved baseline. */
    private fun applyMachine(machine: Machine) {
        timer?.cancel()
        timer = null
        secondsLeft = 0
        problem = null
        fault = null
        taughtMatch = null
        alertSignature = null
        driftDays = machine.drift
        driftUnsaved = 0
        drift = driftOf(driftDays)
        filled = 0
        machine.learned?.let(detector::restore) ?: detector.forget()
        status = detector.status
        baseline = detector.baseline
        score = 0f
        learningSound = false
        machine.sound?.let(soundDetector::restore) ?: soundDetector.forget()
        machine.soundEmbedding?.let(embedDetector::restore) ?: embedDetector.forget()
        soundStatus = soundDetector.status
        soundScore = 0f
    }

    private fun voice(): Voice? {
        val context = app ?: return null
        return voice ?: Voice(context) { note = it }.also { voice = it }
    }

    val isListening get() = listening

    fun startListening() {
        if (listening) return
        filled = 0
        accelerometer?.let { sensors?.registerListener(this, it, SensorManager.SENSOR_DELAY_FASTEST) }
        listening = true
        updateEar()
    }

    fun stopListening() {
        flushDrift()
        if (!listening) return
        sensors?.unregisterListener(this)
        listening = false
        filled = 0
        updateEar()
    }

    /** Frees the voice when nothing needs the engine any more. It comes back by itself when needed. */
    fun release() {
        stopListening()
        ear.embed = null
        embedder?.let { synchronized(it) { it.close() } }
        embedder = null
        timer?.cancel()
        timer = null
        voice?.release()
        voice = null
    }

    /** For tests: forget everything, as if the app's process had just started. */
    internal fun resetForTests() {
        release()
        app = null
        store = null
        machines = Machines.firstTime()
        history = emptyList()
        historyStore = null
        checks = emptyList()
        checkStore = null
        contacts = emptyList()
        contactStore = null
        drift = null
        taughtMatch = null
        alertSignature = null
        backgroundOn = false
        uiVisible = false
        micOn = false
        watch = null
        note = Note.None
        handheld = false
        onEvent = null
    }

    fun say(event: Event) = speak(spoken(lang, event))

    fun speak(text: String) {
        micMutedUntil = System.currentTimeMillis() + 2_000L
        voice()?.speak(text, lang)
    }

    fun stopSpeaking() {
        voice?.stop()
    }

    fun startLearning() {
        timer?.cancel()
        detector.startLearning()
        learningSound = micOn
        if (learningSound) soundDetector.startLearning() else soundDetector.forget()
        if (learningSound) embedDetector.startLearning() else embedDetector.forget()
        soundStatus = soundDetector.status
        problem = null
        fault = null
        status = detector.status
        baseline = null
        note = Note.None
        filled = 0
        say(Event.LEARNING)
        secondsLeft = LEARN_SECONDS
        timer = object : CountDownTimer(LEARN_SECONDS * 1000L, 1000L) {
            override fun onTick(ms: Long) {
                secondsLeft = ((ms + 999) / 1000).toInt()
            }

            override fun onFinish() {
                secondsLeft = 0
                val learned = detector.finishLearning()
                say(if (learned) Event.LEARNED else Event.LEARN_FAILED)
                val id = machines.selectedId
                val heard = learningSound && soundDetector.finishLearning()
                val embedded = learningSound && embedDetector.finishLearning()
                learningSound = false
                if (learned) {
                    val sound = if (heard) soundDetector.learned() else null
                    if (!heard) soundDetector.forget()
                    // A new baseline starts a new drift record: old ratios were against the old baseline.
                    driftDays = emptyList()
                    driftUnsaved = 0
                    drift = null
                    val embedding = if (heard && embedded) embedDetector.learned() else null
                    if (embedding == null) embedDetector.forget()
                    changeMachines { it.update(id) { m -> m.copy(learned = detector.learned(), sound = sound, soundEmbedding = embedding, drift = emptyList()) } }
                } else {
                    // Keep watching with what was learned before, if anything.
                    machines.selected.learned?.let(detector::restore)
                    machines.selected.sound?.let(soundDetector::restore) ?: soundDetector.forget()
                    machines.selected.soundEmbedding?.let(embedDetector::restore) ?: embedDetector.forget()
                }
                status = detector.status
                baseline = detector.baseline
                soundStatus = soundDetector.status
            }
        }.start()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (handheld) {
            filled = 0
            return
        }
        x[filled] = event.values[0]
        y[filled] = event.values[1]
        z[filled] = event.values[2]
        t[filled] = event.timestamp
        if (++filled < WINDOW) return

        val seconds = (t[WINDOW - 1] - t[0]) / 1e9f
        if (seconds > 0f) {
            sampleRate = (WINDOW - 1) / seconds
            onWindow(analyze(x, y, z, sampleRate))
        }
        // Keep the second half so consecutive windows overlap by 50%.
        val half = WINDOW / 2
        x.copyInto(x, 0, half)
        y.copyInto(y, 0, half)
        z.copyInto(z, 0, half)
        t.copyInto(t, 0, half)
        filled = half
    }

    private fun onWindow(analysis: Analysis) {
        val before = status
        live = analysis
        status = detector.add(analysis)
        score = detector.score
        val strength = analysis.rms / (detector.baseline?.rms ?: analysis.rms).coerceAtLeast(1e-6f)
        val healthy = detector.baseline
        if (status == Status.NORMAL || status == Status.CHECKING || status == Status.ALERT) trackDrift(strength, detector.score)
        val learned = detector.learned()
        // Keep the shape of the change at the worst moment of *this* alert, for naming it.
        if (status == Status.ALERT && learned != null && (before != Status.ALERT || detector.score >= alertPeak)) {
            alertSignature = signature(analysis, learned)
            alertPeak = detector.score
        }
        if (status == Status.ALERT && before != Status.ALERT) {
            taughtMatch = alertSignature?.let { bestMatch(it, machines.selected.taught) }?.first?.name
            if (healthy != null) fault = classify(healthy, analysis, strength, machines.selected.nameplate?.runningHz)
            val now = Readings(strength, analysis.peakHz, healthy?.peakHz ?: 0f, detector.score, fault)
            addAlert(newAlert(machines.selectedId, AlertSource.VIBRATION, now))
        }
        if (status == Status.NORMAL || status == Status.MOVED) {
            fault = null
            taughtMatch = null
        }
        if (status == Status.ALERT && detector.score > (problem?.change ?: 0f)) {
            problem = Readings(strength, analysis.peakHz, healthy?.peakHz ?: 0f, detector.score, fault)
        }
        val plain = eventFor(before, status, strength)
        // Name the fault when the vibration points to one; otherwise keep the general warning.
        val named = if (plain == Event.SHAKING || plain == Event.DIFFERENT) fault?.event() ?: plain else plain
        named?.let { event ->
            if (status == Status.ALERT) voice()?.beep()
            say(event)
            onEvent?.invoke(event)
        }
    }

    private fun onSoundWindow(analysis: Analysis, embedding: FloatArray?) {
        if (handheld || !micOn) return
        val voiceBusy = voice?.isSpeaking == true
        if (voiceBusy) micMutedUntil = System.currentTimeMillis() + 2_000L
        if (voiceBusy || System.currentTimeMillis() < micMutedUntil) return
        val shownBefore = shownStatus
        val before = soundStatus
        val spectral = soundDetector.add(analysis)
        val learned = embedding?.let { embedDetector.add(it) } ?: embedDetector.status
        // Either way of listening can raise the sound alert: band energies, or the pretrained model's embedding.
        soundStatus = if (learned == Status.ALERT || learned == Status.CHECKING && spectral == Status.NORMAL) learned else spectral
        soundScore = maxOf(soundDetector.score, embedDetector.score)
        // The sound only matters while the vibration says the machine is running where it was learned.
        val watching = status == Status.NORMAL || status == Status.CHECKING
        // A sound the microphone hears but the machine's body does not feel is background noise, not the machine.
        if (soundStatus == Status.ALERT && before != Status.ALERT && watching && !soundIsMachine(score, status)) {
            note = Note.AmbientSound
            return
        }
        if (soundStatus == Status.ALERT && before != Status.ALERT && watching) {
            val readings = Readings(1f, live?.peakHz ?: 0f, baseline?.peakHz ?: 0f, score, null, soundScore)
            if (soundScore > (problem?.soundChange ?: 0f)) problem = readings
            addAlert(newAlert(machines.selectedId, AlertSource.SOUND, readings))
            voice()?.beep()
            say(Event.SOUND)
            onEvent?.invoke(Event.SOUND)
        } else if (shownBefore == Status.ALERT && shownStatus == Status.NORMAL) {
            say(Event.RECOVERED)
        }
    }

    /** Adds this window to today's drift average; writes it to the machine file now and then, not every second. */
    private fun trackDrift(strength: Float, change: Float) {
        val today = System.currentTimeMillis() / 86_400_000L
        driftDays = addToDay(driftDays, today, strength, change)
        if (++driftUnsaved >= 50) flushDrift()
    }

    private fun flushDrift() {
        if (driftUnsaved == 0) return
        driftUnsaved = 0
        val id = machines.selectedId
        val days = driftDays
        changeMachines { it.update(id) { m -> m.copy(drift = days) } }
        drift = driftOf(days)
    }

    /** Remembers the current alert under the owner's name for it. Returns false when there is nothing to name. */
    fun teach(name: String): Boolean {
        val sig = alertSignature ?: return false
        val clean = name.trim().take(40)
        if (clean.isEmpty()) return false
        val id = machines.selectedId
        changeMachines { it.update(id) { m -> m.copy(taught = m.taught.filterNot { t -> t.name.equals(clean, true) } + TaughtFault(clean, sig)) } }
        taughtMatch = clean
        return true
    }

    /** Sets the machine type found by the photo check or picked by hand. */
    fun setType(id: String, type: MachineType?) = changeMachines { it.update(id) { m -> m.copy(type = type) } }

    /** Saves a health-check recording as the machine's healthy baseline, as if it had been learned. */
    fun useAsBaseline(id: String, learned: Learned) {
        changeMachines { it.update(id) { m -> m.copy(learned = learned, drift = emptyList()) } }
        if (id == machines.selectedId) applyMachine(machines.selected)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
