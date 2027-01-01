package app.crewrower.rower

import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/**
 * Serial UART ergometer reader/writer. Opens accessible serial ports directly,
 * with an optional shell-pipe fallback when direct device permissions are restricted.
 * Emits at ~30 Hz for smooth 3D oar animation and real-time stroke gauges.
 */
class SerialRowerHal private constructor(
    private val scope: CoroutineScope,
    private val path: String,
    private val transport: Transport,
) : RowerHal {
    private val acc = SessionAccumulator(TelemetrySource.Serial, path)
    private val _telemetry = MutableStateFlow(acc.snapshot(connected = false))
    override val telemetry: StateFlow<RowerTelemetry> = _telemetry.asStateFlow()

    private var readJob: Job? = null
    private var clockJob: Job? = null
    private var healthJob: Job? = null
    private var output: OutputStreamWriter? = null
    private var input: BufferedReader? = null
    private var directIn: FileInputStream? = null
    private var directOut: FileOutputStream? = null
    private var rootReadProc: Process? = null
    @Volatile private var pendingResistance: Int? = null
    @Volatile private var lastSentResistance: Int? = null

    private enum class Transport { Direct, Root }

    override suspend fun start() {
        stop()
        withContext(Dispatchers.IO) {
            when (transport) {
                Transport.Direct -> openDirect()
                Transport.Root -> openRoot()
            }
            writeRaw(BrakeProtocol.continuousModeOn() + BrakeProtocol.queryResistance())
        }
        if (acc.currentPhase == SessionPhase.Idle) {
            acc.reset()
        }
        acc.protocol = BrakeProtocolVersion.Unknown
        _telemetry.value = acc.snapshot(connected = true)

        readJob = scope.launch(Dispatchers.IO) {
            val reader = input ?: return@launch
            var lastEmitMs = 0L
            var pendingInstant = false
            while (isActive) {
                val line = try {
                    reader.readLine()
                } catch (e: Exception) {
                    Log.w(TAG, "UART read failed", e)
                    break
                } ?: break
                var emitNow = false
                val parsed = BrakeProtocol.parseLine(line)
                if (parsed != null && acc.protocol == BrakeProtocolVersion.Unknown) {
                    BrakeProtocol.versionOf(parsed)?.let {
                        onProtocolDetected(it)
                        emitNow = true
                    }
                }
                when (parsed) {
                    is BrakeProtocol.ParsedPacket.InstantV1Packet -> {
                        acc.onInstantV1(parsed.data)
                        pendingInstant = true
                    }
                    is BrakeProtocol.ParsedPacket.StrokeV1Packet -> {
                        acc.onStrokeV1(parsed.data)
                        emitNow = true
                    }
                    is BrakeProtocol.ParsedPacket.Stroke -> {
                        acc.onStroke(
                            parsed.data.distanceMeters,
                            parsed.data.averagePowerWatts,
                            parsed.data.distanceIsAbsolute,
                        )
                        emitNow = true
                    }
                    is BrakeProtocol.ParsedPacket.Instant -> {
                        acc.onInstantV2(parsed.data.watts, parsed.data.handleMeters)
                        pendingInstant = true
                    }
                    is BrakeProtocol.ParsedPacket.Resistance -> {
                        acc.setResistanceFromBrake(parsed.level)
                        lastSentResistance = parsed.level
                        emitNow = true
                    }
                    null -> Unit
                }
                val now = System.currentTimeMillis()
                if (emitNow || (pendingInstant && now - lastEmitMs >= EMIT_MIN_MS)) {
                    _telemetry.value = acc.snapshot(connected = true)
                    lastEmitMs = now
                    pendingInstant = false
                }
            }
            _telemetry.value = acc.snapshot(connected = false)
        }
    }

    private fun openDirect() {
        val file = File(path)
        if (!file.exists() || !file.canRead() || !file.canWrite()) {
            error("UART unavailable: $path")
        }
        runCatching {
            Runtime.getRuntime().exec(arrayOf("sh", "-c", stty(path))).waitFor()
        }
        directIn = FileInputStream(file)
        directOut = FileOutputStream(file)
        input = BufferedReader(InputStreamReader(directIn, Charsets.UTF_8))
        output = OutputStreamWriter(directOut, Charsets.UTF_8)
        Log.i(TAG, "Opened $path directly @ ${BrakeProtocol.BAUD}")
    }

    private fun openRoot() {
        val cmd = "${stty(path)} 2>/dev/null; exec cat $path"
        val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
        rootReadProc = proc
        input = BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8))
        Log.i(TAG, "Opened $path via su @ ${BrakeProtocol.BAUD}")
    }

    override fun startSession() {
        acc.startOrResume()
        _telemetry.value = acc.snapshot(connected = _telemetry.value.connected)
        clockJob?.cancel()
        clockJob = scope.launch {
            while (isActive) {
                delay(250)
                val snap = acc.snapshot(connected = _telemetry.value.connected)
                if (snap.sessionPhase != SessionPhase.Running) break
                _telemetry.value = snap
            }
        }
    }

    override fun pauseSession() {
        acc.pause()
        clockJob?.cancel()
        clockJob = null
        _telemetry.value = acc.snapshot(connected = _telemetry.value.connected)
    }

    override fun resetSession() {
        acc.reset()
        clockJob?.cancel()
        clockJob = null
        _telemetry.value = acc.snapshot(connected = _telemetry.value.connected)
    }

    private fun onProtocolDetected(version: BrakeProtocolVersion) {
        acc.protocol = version
        Log.i(TAG, "Detected ergometer serial protocol: $version")
        pendingResistance?.let { level ->
            pendingResistance = null
            sendResistanceIfChanged(acc.setBaseResistance(level), version)
        }
        if (version == BrakeProtocolVersion.V1) {
            healthJob?.cancel()
            healthJob = scope.launch(Dispatchers.IO) {
                while (isActive) {
                    delay(BrakeProtocol.HEALTH_POLL_MS)
                    writeRaw(BrakeProtocol.health())
                }
            }
        }
    }

    override suspend fun stop() {
        readJob?.cancel()
        clockJob?.cancel()
        healthJob?.cancel()
        readJob = null
        clockJob = null
        healthJob = null
        withContext(Dispatchers.IO) {
            runCatching { output?.close() }
            runCatching { input?.close() }
            runCatching { directIn?.close() }
            runCatching { directOut?.close() }
            runCatching { rootReadProc?.destroy() }
            output = null
            input = null
            directIn = null
            directOut = null
            rootReadProc = null
        }
    }

    override fun setBaseResistance(level: Int) {
        val version = acc.protocol
        if (version == BrakeProtocolVersion.Unknown) {
            pendingResistance = level
            return
        }
        val effective = acc.setBaseResistance(level)
        scope.launch(Dispatchers.IO) { sendResistanceIfChanged(effective, version) }
        _telemetry.value = acc.snapshot(connected = _telemetry.value.connected)
    }

    override fun setEnvironmentDrag(delta: Int, conditionLabel: String) {
        val version = acc.protocol
        val scaledDelta = if (version == BrakeProtocolVersion.V2) {
            (delta / 12).coerceIn(-4, 4)
        } else {
            delta
        }
        val effective = acc.setEnvironmentDrag(scaledDelta, conditionLabel)
        if (version != BrakeProtocolVersion.Unknown) {
            scope.launch(Dispatchers.IO) { sendResistanceIfChanged(effective, version) }
        }
        _telemetry.value = acc.snapshot(connected = _telemetry.value.connected)
    }

    override fun setHeartRate(bpm: Int?) {
        acc.setHeartRate(bpm)
        _telemetry.value = acc.snapshot(connected = _telemetry.value.connected)
    }

    private fun sendResistanceIfChanged(level: Int, version: BrakeProtocolVersion) {
        if (lastSentResistance == level) return
        lastSentResistance = level
        writeRaw(BrakeProtocol.setResistance(level, version))
    }

    @Synchronized
    private fun writeRaw(payload: String) {
        when (transport) {
            Transport.Direct -> {
                val out = output ?: return
                runCatching {
                    out.write(payload)
                    out.flush()
                }.onFailure { Log.w(TAG, "UART write failed", it) }
            }
            Transport.Root -> {
                runCatching {
                    val b64 = Base64.encodeToString(payload.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                    Runtime.getRuntime().exec(arrayOf("su", "-c", "echo $b64 | base64 -d > $path")).waitFor()
                }.onFailure { Log.w(TAG, "su UART write failed", it) }
            }
        }
    }

    companion object {
        private const val TAG = "SerialRowerHal"
        private const val EMIT_MIN_MS = 33L

        private fun stty(path: String) =
            "stty -F $path ${BrakeProtocol.BAUD} raw -echo cs8 -parenb -cstopb"

        fun tryOpen(scope: CoroutineScope): SerialRowerHal? {
            for (path in BrakeProtocol.UART_CANDIDATES) {
                val file = File(path)
                if (!file.exists()) continue
                if (file.canRead() && file.canWrite()) {
                    return SerialRowerHal(scope, path, Transport.Direct)
                }
            }
            for (path in BrakeProtocol.UART_CANDIDATES) {
                if (!File(path).exists()) continue
                if (rootCanOpen(path)) {
                    return SerialRowerHal(scope, path, Transport.Root)
                }
            }
            return null
        }

        private fun rootCanOpen(path: String): Boolean = runCatching {
            val proc = Runtime.getRuntime().exec(
                arrayOf("su", "-c", "test -e $path && test -r $path && echo OK"),
            )
            val out = proc.inputStream.bufferedReader().readText()
            proc.waitFor()
            out.contains("OK")
        }.getOrDefault(false)
    }
}
