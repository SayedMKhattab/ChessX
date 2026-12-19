package com.chessx.app.engine

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class StockfishEngine(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ioMutex = Mutex()
    private val isStarted = AtomicBoolean(false)
    private val pendingWaiters = ConcurrentHashMap<Long, CompletableDeferred<Result<EngineAnalysis>>>()

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null

    private var configuredThreads: Int = 4
    private var configuredHashMb: Int = 64
    private var configuredMultiPv: Int = UciSessionCoordinator.DEFAULT_MULTI_PV

    private val _status = MutableStateFlow<EngineStatus>(EngineStatus.Idle)
    val status: StateFlow<EngineStatus> = _status.asStateFlow()

    private val _analysis = MutableStateFlow<EngineAnalysis?>(null)
    val analysis: StateFlow<EngineAnalysis?> = _analysis.asStateFlow()

    private val coordinator = UciSessionCoordinator(
        transport = object : UciTransport {
            override fun sendCommand(command: String) {
                sendLineUnsafe(command)
            }
        },
        onStatusChanged = { newStatus -> _status.value = newStatus },
        onAnalysisChanged = { newAnalysis ->
            _analysis.value = newAnalysis
            if (newAnalysis != null && newAnalysis.isFinal) {
                pendingWaiters.remove(newAnalysis.searchId)?.complete(Result.success(newAnalysis))
            }
        },
        onSearchCancelled = { searchId ->
            pendingWaiters.remove(searchId)?.complete(
                Result.failure(CancellationException("تم إيقاف التحليل أو استبداله بموقف أحدث"))
            )
        },
        initialMultiPv = configuredMultiPv
    )

    fun initialize(
        threads: Int = 4,
        hashMb: Int = 64,
        multiPv: Int = UciSessionCoordinator.DEFAULT_MULTI_PV
    ) {
        configuredThreads = threads.coerceIn(1, 8)
        configuredHashMb = hashMb.coerceIn(16, 256)
        configuredMultiPv = multiPv.coerceIn(1, 5)
        if (isStarted.get() && process?.isAlive == true) return

        scope.launch {
            ioMutex.withLock {
                if (isStarted.get() && process?.isAlive == true) return@withLock
                startProcessLocked()
            }
        }
    }

    fun updateOptions(
        threads: Int,
        hashMb: Int,
        multiPv: Int = configuredMultiPv
    ) {
        val safeThreads = threads.coerceIn(1, 8)
        val safeHash = hashMb.coerceIn(16, 256)
        val safeMp = multiPv.coerceIn(1, 5)
        configuredThreads = safeThreads
        configuredHashMb = safeHash
        configuredMultiPv = safeMp

        scope.launch {
            ioMutex.withLock {
                if (process?.isAlive == true) {
                    coordinator.updateOptions(safeThreads, safeHash, safeMp)
                }
            }
        }
    }

    fun analyzePosition(
        fen: String,
        mode: AnalysisMode = AnalysisMode.QUICK,
        targetDepth: Int = 12,
        moveTimeMs: Long = 2000L
    ) {
        scope.launch {
            ioMutex.withLock {
                if (process == null || process?.isAlive != true) {
                    startProcessLocked()
                }
                if (process?.isAlive != true) return@withLock

                val result = coordinator.requestAnalysis(
                    fen = fen,
                    mode = mode,
                    targetDepth = targetDepth,
                    moveTimeMs = moveTimeMs
                )
                if (result.isFailure) {
                    _status.value = EngineStatus.Error(
                        result.exceptionOrNull()?.message ?: "صيغة FEN غير صالحة للتحليل"
                    )
                }
            }
        }
    }

    suspend fun analyzePositionAndWait(
        fen: String,
        mode: AnalysisMode = AnalysisMode.REVIEW,
        targetDepth: Int = 12,
        moveTimeMs: Long = 1400L
    ): Result<EngineAnalysis> {
        val deferred = CompletableDeferred<Result<EngineAnalysis>>()
        var assignedId: Long? = null

        ioMutex.withLock {
            if (process == null || process?.isAlive != true) {
                startProcessLocked()
            }
            if (process?.isAlive != true) {
                return Result.failure(IllegalStateException("محرك Stockfish غير متاح على الجهاز"))
            }

            val req = coordinator.requestAnalysis(
                fen = fen,
                mode = mode,
                targetDepth = targetDepth,
                moveTimeMs = moveTimeMs
            )
            if (req.isFailure) {
                return Result.failure(req.exceptionOrNull() ?: IllegalArgumentException("FEN غير صالح"))
            }
            assignedId = req.getOrThrow()
            pendingWaiters[assignedId!!] = deferred
        }

        val waited = withTimeoutOrNull(moveTimeMs + 5000L) {
            deferred.await()
        }
        if (waited == null) {
            assignedId?.let { pendingWaiters.remove(it) }
            return Result.failure(IllegalStateException("انتهت مهلة تحليل المحرك للموقف"))
        }
        return waited
    }

    fun stopAnalysis() {
        scope.launch {
            ioMutex.withLock {
                if (process?.isAlive == true) {
                    coordinator.stopCurrentSearch()
                }
            }
        }
    }

    fun clearAnalysis() {
        _analysis.value = null
    }

    fun restartEngine() {
        scope.launch {
            ioMutex.withLock {
                destroyProcessLocked()
                startProcessLocked()
            }
        }
    }

    fun shutdown() {
        isStarted.set(false)
        pendingWaiters.values.forEach {
            it.complete(Result.failure(CancellationException("تم إغلاق المحرك")))
        }
        pendingWaiters.clear()
        destroyProcessLocked()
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
            coordinator.startHandshake(configuredThreads, configuredHashMb, configuredMultiPv)
        } catch (e: Exception) {
            isStarted.set(false)
            _status.value = EngineStatus.Error(
                "تعذّر تشغيل محرك Stockfish: ${e.localizedMessage ?: "خطأ غير معروف"}"
            )
        }
    }

    private fun destroyProcessLocked() {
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
    }

    private fun startReaderLoop(proc: Process, procReader: BufferedReader) {
        scope.launch {
            try {
                while (proc.isAlive) {
                    val line = procReader.readLine() ?: break
                    coordinator.handleLine(line)
                }
            } catch (_: Exception) {
            } finally {
                if (isStarted.get()) {
                    _status.value = EngineStatus.Error("توقف محرك Stockfish بشكل غير متوقع")
                }
            }
        }
    }

    private fun sendLineUnsafe(cmd: String) {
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
