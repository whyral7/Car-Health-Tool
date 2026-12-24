package com.carhealth.obd.drive

import android.content.Context
import com.carhealth.obd.codes.Severity
import com.carhealth.obd.data.Adapter
import com.carhealth.obd.data.CarProfile
import com.carhealth.obd.data.ScanRecord
import com.carhealth.obd.data.Store
import com.carhealth.obd.health.Health
import com.carhealth.obd.health.HealthEngine
import com.carhealth.obd.health.Issue
import com.carhealth.obd.health.LiveWatch
import com.carhealth.obd.health.TyreReading
import com.carhealth.obd.health.Wheel
import com.carhealth.obd.protocol.LivePid
import com.carhealth.obd.protocol.ObdException
import com.carhealth.obd.protocol.ObdSession
import com.carhealth.obd.tpms.TyreScanner
import com.carhealth.obd.transport.BluetoothConnector
import com.carhealth.obd.transport.DemoTransport
import com.carhealth.obd.transport.Transport
import com.carhealth.obd.transport.WifiConnector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Link {
    data object Off : Link
    data class Connecting(val name: String) : Link
    data class On(val name: String, val demo: Boolean) : Link
}

data class CarState(
    val link: Link = Link.Off,
    val scan: ScanRecord? = null,
    val scanning: Boolean = false,
    val livePids: List<LivePid> = emptyList(),
    val readings: Map<LivePid, Double> = emptyMap(),
    val liveIssues: List<Issue> = emptyList(),
    val tyres: Map<Wheel, TyreReading> = emptyMap(),
    /** A result or problem to show the user once. */
    val message: String? = null,
    /** A scan from a car the app cannot place, because a saved car has no VIN yet. The user says which car it is. */
    val unplaced: ScanRecord? = null,
) {
    val health: Health get() = HealthEngine.assess(scan, liveIssues)
    val connected: Boolean get() = link is Link.On
    val demo: Boolean get() = (link as? Link.On)?.demo == true
}

/** The single owner of the connection. The phone screens, the drive service and Android Auto all read [state]. */
class CarHub(
    private val context: Context,
    private val store: Store,
    private val scanner: TyreScanner,
    private val speaker: Speaker,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(CarState(scan = store.history.value.firstOrNull(), tyres = scanner.readings.value))
    val state: StateFlow<CarState> = _state.asStateFlow()

    private var job: Job? = null
    private var session: ObdSession? = null
    private var watch = LiveWatch()
    private var stoppedByUser = false

    init {
        scope.launch { scanner.readings.collect { tyres -> if (!_state.value.demo) _state.update { it.copy(tyres = tyres) } } }
    }

    /** With [quiet], a failure is not mentioned. Used when the app tries by itself. */
    fun connect(adapter: Adapter, quiet: Boolean = false) {
        val previous = job
        job = scope.launch {
            previous?.cancel()
            previous?.join()
            hold(adapter, quiet)
        }
    }

    /** Reconnects to the scanner used last. Returns false if there is none yet. */
    fun connectLast(quiet: Boolean = false): Boolean {
        if (_state.value.link !is Link.Off) return true
        connect(store.lastAdapter ?: return false, quiet)
        return true
    }

    /** Opening the app in the car should just work, unless the user has disconnected on purpose. */
    fun connectOnOpen() {
        if (!stoppedByUser) connectLast(quiet = true)
    }

    fun disconnect() {
        stoppedByUser = true
        job?.cancel()
    }

    /** Shows another car. A scanner that is connected is still in the old car, so it is disconnected first. */
    fun pickCar(car: Int) {
        if (car == store.active.value) return
        scope.launch { leaveCar(car) }
    }

    /** Deletes a car, moving on to another one first if it is being shown. The last car stays. */
    fun removeCar(car: Int) {
        val next = store.cars.value.firstOrNull { it.id != car } ?: return
        scope.launch {
            if (car == store.active.value) leaveCar(next.id)
            store.removeCar(car)
        }
    }

    private suspend fun leaveCar(next: Int) {
        if (_state.value.link !is Link.Off) {
            stoppedByUser = true
            job?.cancel()
            job?.join()
        }
        show(next)
        _state.update { it.copy(scan = store.history.value.firstOrNull(), tyres = scanner.readings.value, unplaced = null) }
    }

    private fun show(car: Int) {
        store.select(car)
        scanner.carChanged()
        watch = LiveWatch()
    }

    /** Files a real scan under the car it came from. The VIN tells cars apart, so their scans never mix. */
    internal fun place(record: ScanRecord, save: Boolean = true) {
        if (record.demo) return
        val vin = record.vin
        if (vin != null) {
            val cars = store.cars.value
            val shown = cars.first { it.id == store.active.value }
            val owner = cars.firstOrNull { it.vin == vin }
            when {
                owner == shown -> Unit
                owner != null -> { show(owner.id); say("The scanner is in your ${owner.label}, so the app switched to it.") }
                shown.vin == null -> store.setVin(shown.id, vin)
                cars.any { it.vin == null } -> { _state.update { it.copy(unplaced = record) }; return }
                else -> { show(addFound(vin)); say("This is not a car you have saved, so it was added. Name it under Garage.") }
            }
            _state.update { it.copy(unplaced = null) }
        } else if (_state.value.unplaced != null) {
            return
        }
        keep(record, save)
    }

    /** The user's answer for [CarState.unplaced]: one of the saved cars, or null for a new one. */
    fun placeIn(car: Int?) {
        val record = _state.value.unplaced ?: return
        val vin = record.vin ?: return
        val id = car ?: addFound(vin)
        store.setVin(id, vin)
        show(id)
        _state.update { it.copy(unplaced = null) }
        keep(record, save = true)
    }

    private fun addFound(vin: String) = store.addCar(CarProfile(spokenAlerts = store.profile.value.spokenAlerts), vin)

    private fun keep(record: ScanRecord, save: Boolean) {
        if (save) store.saveScan(record)
        record.odometerKm?.let { store.saveProfile(store.profile.value.copy(odometerKm = it)) }
    }

    private fun say(message: String) = _state.update { it.copy(message = message) }

    fun clearMessage() = _state.update { it.copy(message = null) }

    fun scanNow() {
        val current = session ?: return
        if (_state.value.scanning) return
        scope.launch { reportingErrors { scan(current, save = true) } }
    }

    /** Saves the codes, clears them, then scans again to show what is left. */
    fun clearCodes() {
        val current = session ?: return
        if (_state.value.scanning) return
        scope.launch {
            reportingErrors {
                val before = scan(current, save = true)
                withContext(Dispatchers.IO) { current.clearCodes() }
                if (!before.demo && _state.value.unplaced == null) store.saveScan(before.copy(beforeClear = true))
                delay(1_500)
                val after = scan(current, save = true)
                val left = after.stored.orEmpty()
                _state.update {
                    it.copy(message = if (left.isEmpty()) "Codes cleared. If the fault is still there, the light will come back."
                    else "The car set ${left.joinToString()} again right away, so the fault is still there.")
                }
            }
        }
    }

    private suspend fun reportingErrors(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: ObdException) {
            _state.update { it.copy(message = e.message) }
        } finally {
            _state.update { it.copy(scanning = false) }
        }
    }

    private suspend fun hold(adapter: Adapter, quiet: Boolean) {
        var everConnected = false
        var failures = 0
        try {
            _state.update { it.copy(link = Link.Connecting(adapter.name), message = null) }
            if (adapter != Adapter.Demo) DriveService.start(context)
            while (true) {
                try {
                    withSession(adapter) {
                        everConnected = true
                        stoppedByUser = false
                        failures = 0
                    }
                    _state.update { it.copy(message = "The car has gone to sleep. Disconnected to protect its battery.") }
                    return
                } catch (e: ObdException) {
                    failures++
                    if (!everConnected || failures > MAX_RETRIES) {
                        if (everConnected || !quiet) _state.update { it.copy(message = e.message) }
                        return
                    }
                    _state.update { it.copy(link = Link.Connecting(adapter.name), readings = emptyMap()) }
                    delay(RETRY_MS * failures)
                }
            }
        } finally {
            scanner.stop(USER)
            watch = LiveWatch()
            _state.update {
                it.copy(link = Link.Off, scanning = false, livePids = emptyList(), readings = emptyMap(), liveIssues = emptyList(),
                    scan = store.history.value.firstOrNull(), tyres = scanner.readings.value)
            }
        }
    }

    private suspend fun withSession(adapter: Adapter, onReady: () -> Unit) {
        val current = withContext(Dispatchers.IO) { ObdSession(open(adapter)) }
        try {
            withContext(Dispatchers.IO) { current.start() }
            onReady()
            session = current
            if (adapter != Adapter.Demo) store.lastAdapter = adapter
            val demo = adapter == Adapter.Demo
            _state.update {
                it.copy(link = Link.On(adapter.name, demo), unplaced = null, livePids = current.livePids, tyres = if (demo) DEMO_TYRES else it.tyres)
            }
            if (!demo) scanner.start(USER)
            readLive(current)
            scan(current, save = true)
            poll(current)
        } finally {
            session = null
            current.close()
        }
    }

    /** Returns when the car has stopped answering, which means the ignition is off. */
    private suspend fun poll(current: ObdSession) {
        var silent = 0
        var nextScan = System.currentTimeMillis() + RESCAN_MS
        while (true) {
            delay(POLL_MS)
            readLive(current)
            silent = if (_state.value.readings.isEmpty()) silent + 1 else 0
            if (silent >= SILENT_POLLS && current.livePids.isNotEmpty()) return
            if (System.currentTimeMillis() >= nextScan && !_state.value.scanning) {
                val known = _state.value.scan?.allCodes.orEmpty().toSet()
                val latest = scan(current, save = false)
                val fresh = HealthEngine.codeIssues(latest).filter { it.code !in known }
                if (fresh.isNotEmpty() && !latest.demo && _state.value.unplaced == null) store.saveScan(latest)
                fresh.forEach(::announce)
                nextScan = System.currentTimeMillis() + RESCAN_MS
            }
        }
    }

    private suspend fun readLive(current: ObdSession) {
        // A value the car stops sending is dropped, so an old number is never shown as live.
        val readings = withContext(Dispatchers.IO) {
            current.livePids.mapNotNull { pid -> current.read(pid)?.let { pid to it } }.toMap()
        }
        val state = _state.value
        val trusted = if (state.demo || store.tyresConfirmed.value) state.tyres else emptyMap()
        val raised = watch.update(readings, trusted, store.profile.value.targets, System.currentTimeMillis())
        _state.update { it.copy(readings = readings, liveIssues = watch.active) }
        raised.forEach(::announce)
    }

    private suspend fun scan(current: ObdSession, save: Boolean): ScanRecord {
        _state.update { it.copy(scanning = true) }
        try {
            val result = withContext(Dispatchers.IO) { current.scan() }
            val record = ScanRecord.from(result, _state.value.readings, System.currentTimeMillis(), _state.value.demo)
            // The user may have moved on to another car while this one was answering.
            if (session !== current) throw CancellationException("Disconnected during the scan")
            place(record, save)
            _state.update { it.copy(scan = record) }
            return record
        } finally {
            _state.update { it.copy(scanning = false) }
        }
    }

    private fun announce(issue: Issue) {
        if (issue.severity == Severity.PLAN) return
        Notifier.alert(context, issue)
        if (store.profile.value.spokenAlerts) speaker.say("${issue.title}. ${issue.action}")
    }

    private fun open(adapter: Adapter): Transport = try {
        when (adapter) {
            is Adapter.Bluetooth -> BluetoothConnector(context).connect(adapter.address)
            is Adapter.Wifi -> WifiConnector(context).connect(adapter.host, adapter.port)
            Adapter.Demo -> DemoTransport()
        }
    } catch (e: SecurityException) {
        throw ObdException("Allow Nearby devices for Car Health in Android settings, then try again.", e)
    } catch (e: CancellationException) {
        throw e
    }

    private companion object {
        const val USER = "drive"
        const val POLL_MS = 700L
        const val RESCAN_MS = 5 * 60_000L
        const val RETRY_MS = 5_000L
        const val MAX_RETRIES = 6
        const val SILENT_POLLS = 15
        val DEMO_TYRES: Map<Wheel, TyreReading> get() = System.currentTimeMillis().let { now ->
            mapOf(
                Wheel.FRONT_LEFT to TyreReading(33.0, 38, now), Wheel.FRONT_RIGHT to TyreReading(32.0, 39, now),
                Wheel.REAR_LEFT to TyreReading(27.0, 41, now), Wheel.REAR_RIGHT to TyreReading(33.0, 37, now),
            )
        }
    }
}
