package com.chessx.app.engine

import android.content.Context
import com.chessx.app.chess.PieceColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

sealed interface EngineStatus {
    data object Idle : EngineStatus
    data object Initializing : EngineStatus
    data class Ready(val engineName: String) : EngineStatus
    data class Analyzing(val engineName: String, val depth: Int) : EngineStatus
    data class Error(val arabicMessage: String) : EngineStatus
}

data class EngineAnalysis(
    val fen: String,
    val sideToMove: PieceColor,
    val depth: Int,
    val isFinal: Boolean,
    val bestMoveUci: String,
    val scoreCpFromWhite: Int?,
    val mateInFromWhite: Int?,
    val pvLine: List<String>,
    val secondBestMoveUci: String? = null,
    val secondScoreCpFromWhite: Int? = null,
    val secondMateInFromWhite: Int? = null
) {
    fun scoreCpFor(color: PieceColor): Int? {
        val cp = scoreCpFromWhite ?: return null
        return if (color == PieceColor.WHITE) cp else -cp
    }

    fun mateInFor(color: PieceColor): Int? {
        val m = mateInFromWhite ?: return null
        return if (color == PieceColor.WHITE) m else -m
    }

    fun formatEvaluationArabic(viewerColor: PieceColor): String {
        val mate = mateInFor(viewerColor)
        if (mate != null) {
            return if (mate > 0) "مات في $mate" else "خطر مات في ${kotlin.math.abs(mate)}"
        }
        val cp = scoreCpFor(viewerColor) ?: return "0.00"
        val pawns = cp / 100.0
        val sign = if (pawns > 0) "+" else ""
        return String.format(java.util.Locale.US, "%s%.2f", sign, pawns)
    }
}

class StockfishEngine(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val commandMutex = Mutex()
    private val searchGeneration = AtomicLong(0L)
    private val isStarted = AtomicBoolean(false)

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null

    private var engineName: String = "Stockfish"
    private var configuredThreads: Int = 2
    private var configuredHashMb: Int = 16

    private var currentSearchFen: String = ""
    private var currentSideToMove: PieceColor = PieceColor.WHITE
    private var currentSearchToken: Long = 0L
    private var latestPv1: UciInfoLine? = null
    private var latestPv2: UciInfoLine? = null

    private val _status = MutableStateFlow<EngineStatus>(EngineStatus.Idle)
    val status: StateFlow<EngineStatus> = _status.asStateFlow()

    private val _analysis = MutableStateFlow<EngineAnalysis?>(null)
    val analysis: StateFlow<EngineAnalysis?> = _analysis.asStateFlow()

    fun initialize(threads: Int = 2, hashMb: Int = 16) {
        configuredThreads = threads.coerceIn(1, 4)
        configuredHashMb = hashMb.coerceIn(8, 64)
        if (isStarted.get() && process?.isAlive == true) return

        scope.launch {
            commandMutex.withLock {
                if (isStarted.get() && process?.isAlive == true) return@withLock
                startProcessLocked()
            }
        }
    }

    fun updateOptions(threads: Int, hashMb: Int) {
        val safeThreads = threads.coerceIn(1, 4)
        val safeHash = hashMb.coerceIn(8, 64)
        if (safeThreads == configuredThreads && safeHash == configuredHashMb) return
        configuredThreads = safeThreads
        configuredHashMb = safeHash

        scope.launch {
            commandMutex.withLock {
                if (process?.isAlive == true) {
                    sendLineLocked("stop")
                    sendLineLocked("setoption name Threads value $configuredThreads")
                    sendLineLocked("setoption name Hash value $configuredHashMb")
                    sendLineLocked("isready")
                }
            }
        }
    }

    fun analyzePosition(fen: String, sideToMove: PieceColor, targetDepth: Int = 12) {
        val token = searchGeneration.incrementAndGet()
        scope.launch {
            commandMutex.withLock {
                if (process == null || process?.isAlive != true) {
                    startProcessLocked()
                }
                if (process?.isAlive != true) return@withLock

                currentSearchToken = token
                currentSearchFen = fen
                currentSideToMove = sideToMove
                latestPv1 = null
                latestPv2 = null
                _analysis.value = null
                _status.value = EngineStatus.Analyzing(engineName, 0)

                sendLineLocked("stop")
                sendLineLocked("position fen $fen")
                sendLineLocked("go depth ${targetDepth.coerceIn(6, 22)}")
            }
        }
    }

    fun stopAnalysis() {
        searchGeneration.incrementAndGet()
        scope.launch {
            commandMutex.withLock {
                if (process?.isAlive == true) {
                    sendLineLocked("stop")
                    _status.value = EngineStatus.Ready(engineName)
                }
            }
        }
    }

    fun clearAnalysis() {
        _analysis.value = null
    }

    fun shutdown() {
        searchGeneration.incrementAndGet()
        isStarted.set(false)
        try {
            writer?.apply {
                write("stop\n")
                write("quit\n")
                flush()
            }
        } catch (_: Exception) {
        }
        try {
            process?.destroy()
            process?.destroyForcibly()
        } catch (_: Exception) {
        }
        process = null
        writer = null
        reader = null
        _status.value = EngineStatus.Idle
        scope.cancel()
    }

    private fun startProcessLocked() {
        _status.value = EngineStatus.Initializing
        val binaryFile = File(context.applicationInfo.nativeLibraryDir, "libstockfish.so")
        if (!binaryFile.exists()) {
            _status.value = EngineStatus.Error(
                "ملف محرك Stockfish الأصلي (libstockfish.so) غير موجود لهذه المعمارية. تأكد من بناء المحرك عبر Android NDK."
            )
            return
        }

        try {
            if (!binaryFile.canExecute()) {
                binaryFile.setExecutable(true)
            }
            val pb = ProcessBuilder(binaryFile.absolutePath)
            pb.redirectErrorStream(true)
            val proc = pb.start()
            process = proc
            writer = BufferedWriter(OutputStreamWriter(proc.outputStream))
            reader = BufferedReader(InputStreamReader(proc.inputStream))
            isStarted.set(true)

            startReaderLoop(proc, reader!!)

            sendLineLocked("uci")
            sendLineLocked("setoption name Threads value $configuredThreads")
            sendLineLocked("setoption name Hash value $configuredHashMb")
            sendLineLocked("setoption name MultiPV value 2")
            sendLineLocked("isready")
        } catch (e: Exception) {
            isStarted.set(false)
            _status.value = EngineStatus.Error(
                "تعذّر تشغيل محرك Stockfish: ${e.localizedMessage ?: "خطأ غير معروف"}"
            )
        }
    }

    private fun startReaderLoop(proc: Process, procReader: BufferedReader) {
        scope.launch {
            try {
                while (proc.isAlive) {
                    val line = procReader.readLine() ?: break
                    handleUciLine(line)
                }
            } catch (_: Exception) {
            } finally {
                if (isStarted.get()) {
                    _status.value = EngineStatus.Error("توقف محرك Stockfish بشكل غير متوقع")
                }
            }
        }
    }

    private fun handleUciLine(line: String) {
        if (line.startsWith("id name ")) {
            engineName = line.removePrefix("id name ").trim().ifEmpty { "Stockfish" }
            return
        }
        if (line == "uciok" || line == "readyok") {
            if (_status.value !is EngineStatus.Analyzing) {
                _status.value = EngineStatus.Ready(engineName)
            }
            return
        }

        // Ignore stale output from superseded searches
        val activeToken = searchGeneration.get()
        if (currentSearchToken != activeToken) return

        if (line.startsWith("info ")) {
            val info = UciProtocolParser.parseInfoLine(line) ?: return
            if (info.multiPv == 1) {
                latestPv1 = info
            } else if (info.multiPv == 2) {
                latestPv2 = info
            }
            if (info.multiPv == 1 && info.depth >= 4) {
                publishAnalysis(isFinal = false)
                _status.value = EngineStatus.Analyzing(engineName, info.depth)
            }
            return
        }

        if (line.startsWith("bestmove ")) {
            val parsed = UciProtocolParser.parseBestMove(line)
            if (parsed != null) {
                val bestUci = parsed.first
                val pv1 = latestPv1
                if (pv1 != null) {
                    publishAnalysis(isFinal = true, overrideBestMove = bestUci)
                } else {
                    _analysis.value = EngineAnalysis(
                        fen = currentSearchFen,
                        sideToMove = currentSideToMove,
                        depth = 1,
                        isFinal = true,
                        bestMoveUci = bestUci,
                        scoreCpFromWhite = 0,
                        mateInFromWhite = null,
                        pvLine = listOf(bestUci)
                    )
                }
            }
            _status.value = EngineStatus.Ready(engineName)
        }
    }

    private fun publishAnalysis(isFinal: Boolean, overrideBestMove: String? = null) {
        val pv1 = latestPv1 ?: return
        val pv2 = latestPv2
        val bestMove = overrideBestMove ?: pv1.pvMoves.firstOrNull() ?: return

        val sign = if (currentSideToMove == PieceColor.WHITE) 1 else -1
        val cpWhite = pv1.scoreCp?.times(sign)
        val mateWhite = pv1.mateIn?.times(sign)

        val secondCpWhite = pv2?.scoreCp?.times(sign)
        val secondMateWhite = pv2?.mateIn?.times(sign)

        _analysis.value = EngineAnalysis(
            fen = currentSearchFen,
            sideToMove = currentSideToMove,
            depth = pv1.depth,
            isFinal = isFinal,
            bestMoveUci = bestMove,
            scoreCpFromWhite = cpWhite,
            mateInFromWhite = mateWhite,
            pvLine = pv1.pvMoves,
            secondBestMoveUci = pv2?.pvMoves?.firstOrNull(),
            secondScoreCpFromWhite = secondCpWhite,
            secondMateInFromWhite = secondMateWhite
        )
    }

    private fun sendLineLocked(cmd: String) {
        try {
            writer?.apply {
                write(cmd)
                write("\n")
                flush()
            }
        } catch (e: Exception) {
            _status.value = EngineStatus.Error("فشل إرسال أمر للمحرك: ${e.localizedMessage ?: "خطأ"}")
        }
    }
}
