package com.chessx.app.data

import android.content.Context
import com.chessx.app.chess.BoardState
import com.chessx.app.chess.ChessGame
import com.chessx.app.chess.ExecutedMove
import com.chessx.app.chess.FenParser
import com.chessx.app.chess.GameResult
import com.chessx.app.chess.Move
import com.chessx.app.chess.MoveGenerator
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.chess.SanFormatter
import com.chessx.app.chess.Square
import com.chessx.app.coach.ArabicChessCoach
import com.chessx.app.coach.BrilliantMoveDetector
import com.chessx.app.coach.ChessXMoveClass
import com.chessx.app.coach.CoachPlayStyle
import com.chessx.app.coach.CoachingAdvice
import com.chessx.app.coach.MoveEvaluationRecord
import com.chessx.app.coach.PgnBrilliantReviewEngine
import com.chessx.app.coach.PgnReviewProgress
import com.chessx.app.coach.PgnReviewReport
import com.chessx.app.engine.AnalysisMode
import com.chessx.app.engine.EngineAnalysis
import com.chessx.app.engine.EngineStatus
import com.chessx.app.engine.StockfishEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class ChessUiState(
    val board: BoardState,
    val positionId: String,
    val playerColor: PieceColor,
    val analysisMode: AnalysisMode,
    val gameResult: GameResult,
    val isInCheck: Boolean,
    val moveHistory: List<ExecutedMove>,
    val activeMoveHistory: List<ExecutedMove>,
    val currentMoveIndex: Int,
    val totalMovesCount: Int,
    val lastMove: Move?,
    val selectedSquare: Square?,
    val legalDestinations: List<Square>,
    val pendingPromotion: Pair<Square, Square>?,
    val canUndo: Boolean,
    val canStepForward: Boolean,
    val isFloatingRunning: Boolean,
    val isFloatingExpanded: Boolean,
    val engineStatus: EngineStatus,
    val analysis: EngineAnalysis?,
    val advice: CoachingAdvice?,
    val settings: UserSettings,
    val historyEntries: List<AnalysisHistoryEntry>,
    val moveClassifications: Map<Int, MoveEvaluationRecord>,
    val currentMoveEvaluation: MoveEvaluationRecord?,
    val savedBrilliantMoves: List<MoveEvaluationRecord>,
    val pgnReviewRunning: Boolean,
    val pgnReviewProgress: PgnReviewProgress?,
    val pgnReviewReport: PgnReviewReport?,
    val isReplayingCombination: Boolean,
    val selectedCandidateUci: String?,
    val feedbackMessage: String?,
    // Chess Puzzles state
    val puzzles: List<ChessPuzzle>,
    val activePuzzle: ChessPuzzle?,
    val puzzleBoard: BoardState,
    val puzzleStepIndex: Int,
    val puzzleStatus: PuzzleSolveStatus,
    val puzzleFeedback: String?,
    val puzzleSelectedSquare: Square?,
    val puzzleLegalDestinations: List<Square>,
    val puzzleLastMove: Move?,
    val puzzleHintVisible: Boolean,
    val puzzlePendingPromotion: Pair<Square, Square>?,
    val puzzleSolvedCount: Int,
    val puzzleStreak: Int
)

class ChessXController(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settingsRepo = SettingsRepository(appContext)
    val historyRepo = AnalysisHistoryRepository(appContext)
    val brilliantRepo = BrilliantMovesRepository(appContext)
    val puzzleRepo = PuzzleRepository(appContext)
    val engine = StockfishEngine(appContext)

    private var currentSettings = settingsRepo.load()
    private val game = ChessGame(initialPlayerColor = currentSettings.playerColor)
    private var cachedHistoryEntries = historyRepo.loadAll()
    private var cachedBrilliantMoves = brilliantRepo.loadAll()
    private var cachedPuzzles: List<ChessPuzzle> = puzzleRepo.loadAllPuzzles()
    private var activePuzzle: ChessPuzzle? = cachedPuzzles.firstOrNull()
    private var puzzleBoard: BoardState = activePuzzle?.let {
        FenParser.parse(it.fen).getOrNull()
    } ?: BoardState.standard()
    private var puzzleStepIndex: Int = 0
    private var puzzleStatus: PuzzleSolveStatus = if (activePuzzle != null) PuzzleSolveStatus.SOLVING else PuzzleSolveStatus.IDLE
    private var puzzleFeedback: String? = activePuzzle?.let {
        "دور ${it.sideToMove.arabicName} — ابحث عن أفضل نقلة للحل!"
    }
    private var puzzleSelectedSquare: Square? = null
    private var puzzleLegalDestinations: List<Square> = emptyList()
    private var puzzleLastMove: Move? = null
    private var puzzleHintVisible: Boolean = false
    private var puzzlePendingPromotion: Pair<Square, Square>? = null
    private var puzzleStreak: Int = puzzleRepo.loadStreak()
    private var puzzleReplyJob: Job? = null

    private val analysisCache = ConcurrentHashMap<String, EngineAnalysis>()
    private val moveEvaluationsByKey = ConcurrentHashMap<String, MoveEvaluationRecord>()

    private var currentMode: AnalysisMode = AnalysisMode.QUICK
    private var selectedSquare: Square? = null
    private var legalDestinations: List<Square> = emptyList()
    private var pendingPromotion: Pair<Square, Square>? = null
    private var isFloatingRunning = false
    private var isFloatingExpanded = false

    private var pgnReviewRunning = false
    private var pgnReviewProgress: PgnReviewProgress? = null
    private var pgnReviewReport: PgnReviewReport? = null
    private var pgnReviewJob: Job? = null
    private var verifyMoveJob: Job? = null
    private var replayJob: Job? = null
    private var isReplayingCombination = false
    private var selectedCandidateUci: String? = null

    // Anti-flicker deduplication caches
    private var lastStatusSignature: String = ""
    private var lastAnalysisSignature: String = ""
    private var lastAdviceCacheKey: String = ""
    private var lastAdviceCacheValue: CoachingAdvice? = null

    private val _uiState = MutableStateFlow(buildUiState(feedback = null))
    val uiState: StateFlow<ChessUiState> = _uiState.asStateFlow()

    init {
        engine.initialize(
            threads = currentSettings.stockfishThreads,
            hashMb = currentSettings.stockfishHashMb,
            multiPv = currentSettings.multiPvCount
        )

        scope.launch {
            engine.status.collect { status ->
                val sig = when (status) {
                    is EngineStatus.Analyzing -> "A:${status.engineName}:${status.depth}"
                    is EngineStatus.Ready -> "R:${status.engineName}"
                    is EngineStatus.Error -> "E:${status.arabicMessage}"
                    is EngineStatus.Initializing -> "I"
                    is EngineStatus.Idle -> "ID"
                }
                if (sig != lastStatusSignature) {
                    lastStatusSignature = sig
                    refreshState()
                }
            }
        }

        scope.launch {
            engine.analysis.collect { analysis ->
                if (analysis != null && analysis.depth >= 6) {
                    val existing = analysisCache[analysis.positionId]
                    val shouldReplace = existing == null ||
                        analysis.depth > existing.depth ||
                        (analysis.depth == existing.depth && analysis.isFinal && !existing.isFinal) ||
                        (analysis.depth == existing.depth && analysis.candidates.size > existing.candidates.size)
                    if (shouldReplace) {
                        analysisCache[analysis.positionId] = analysis
                    }
                    tryClassifyLastMoveIfReady(analysis)
                }

                val exactFen = game.exportFen()
                val validAnalysis = analysis?.takeIf { it.positionId == exactFen }
                if (validAnalysis == null) {
                    // Do NOT clear displayed arrows on transient null when we already have a cached analysis for this exact FEN
                    if (analysis == null && analysisCache.containsKey(exactFen)) {
                        return@collect
                    }
                    return@collect
                }

                val sig = buildAnalysisSignature(validAnalysis)
                if (sig == lastAnalysisSignature) {
                    return@collect
                }
                lastAnalysisSignature = sig

                val allowAnySide = currentMode == AnalysisMode.REVIEW || currentSettings.analyzeOpponentMoves
                val advice = getOrBuildAdvice(exactFen, validAnalysis, allowAnySide)

                if (validAnalysis.isFinal && advice != null) {
                    val top = cachedHistoryEntries.firstOrNull()
                    if (top == null || top.fen != exactFen || top.bestMoveSan != advice.bestMoveSan) {
                        historyRepo.addEntry(
                            AnalysisHistoryEntry(
                                id = "${System.currentTimeMillis()}_${advice.bestMoveUci}",
                                timestampMillis = System.currentTimeMillis(),
                                playerColor = game.currentState.sideToMove,
                                fen = exactFen,
                                bestMoveSan = advice.bestMoveSan,
                                evaluationLabel = advice.evaluationLabel,
                                summary = advice.whyBetterText
                            )
                        )
                        cachedHistoryEntries = historyRepo.loadAll()
                    }
                }
                _uiState.value = buildUiState(adviceOverride = advice)
            }
        }
    }

    private fun buildAnalysisSignature(a: EngineAnalysis): String {
        val cands = a.candidates.joinToString(",") {
            "${it.bestMoveUci}:${it.scoreCpFromWhite}:${it.mateInFromWhite}"
        }
        return "${a.positionId}|${a.depth}|${a.isFinal}|${a.recommendationStatus.name}|$cands"
    }

    private fun getOrBuildAdvice(
        exactFen: String,
        analysis: EngineAnalysis,
        allowAnySide: Boolean
    ): CoachingAdvice? {
        val key = "${buildAnalysisSignature(analysis)}|${currentSettings.playStyle.name}|${game.playerColor.name}|$allowAnySide"
        if (key == lastAdviceCacheKey && lastAdviceCacheValue != null) {
            return lastAdviceCacheValue
        }
        val built = ArabicChessCoach.buildAdvice(
            board = game.currentState,
            userColor = game.playerColor,
            analysis = analysis,
            allowAnySideForReview = allowAnySide,
            playStyle = currentSettings.playStyle,
            thresholds = currentSettings.thresholds
        )
        lastAdviceCacheKey = key
        lastAdviceCacheValue = built
        return built
    }

    private fun tryClassifyLastMoveIfReady(postAnalysis: EngineAnalysis) {
        val lastMove = game.lastMove ?: return
        val boardBefore = game.boardBeforeCurrentMove() ?: return
        val fenBefore = boardBefore.toFen()
        val fenAfter = game.exportFen()
        if (postAnalysis.positionId != fenAfter) return

        val preAnalysis = analysisCache[fenBefore] ?: return
        val plyIdx = (game.currentMoveIndex - 1).coerceAtLeast(0)
        val record = BrilliantMoveDetector.evaluateMove(
            boardBefore = boardBefore,
            playedMove = lastMove.move,
            preAnalysis = preAnalysis,
            postAnalysis = postAnalysis,
            thresholds = currentSettings.thresholds,
            plyIndex = plyIdx,
            allowPreliminaryForNonBrilliant = true
        )
        if (record.classification == ChessXMoveClass.NEEDS_DEEPER) return
        val key = moveKey(fenBefore, lastMove.move.toUci())
        val prev = moveEvaluationsByKey[key]
        val shouldUpdate = prev == null ||
            prev.needsDeeperAnalysis ||
            record.depthVerified > prev.depthVerified ||
            (record.depthVerified == prev.depthVerified && record.classification == ChessXMoveClass.BRILLIANT)
        if (shouldUpdate) {
            moveEvaluationsByKey[key] = record
            if (record.classification == ChessXMoveClass.BRILLIANT && !record.needsDeeperAnalysis) {
                brilliantRepo.saveBrilliantMove(record)
                cachedBrilliantMoves = brilliantRepo.loadAll()
            }
        }
    }

    fun selectSquare(square: Square) {
        stopCombinationReplayInternal()
        if (game.gameResult().isTerminal) {
            setFeedback(game.gameResult().arabicDescription)
            return
        }

        val currentSel = selectedSquare
        if (currentSel != null && square in legalDestinations) {
            if (game.requiresPromotion(currentSel, square)) {
                pendingPromotion = currentSel to square
                refreshState()
                return
            }
            executeMove(Move(currentSel, square))
            return
        }

        pendingPromotion = null
        val piece = game.currentState.pieceAt(square)
        if (piece != null && piece.color == game.currentState.sideToMove) {
            selectedSquare = square
            legalDestinations = game.legalMovesFor(square).map { it.to }.distinct()
            refreshState()
        } else {
            selectedSquare = null
            legalDestinations = emptyList()
            refreshState()
        }
    }

    fun confirmPromotion(pieceType: PieceType) {
        val pair = pendingPromotion ?: return
        pendingPromotion = null
        executeMove(Move(pair.first, pair.second, pieceType))
    }

    fun cancelPromotion() {
        pendingPromotion = null
        refreshState()
    }

    private fun executeMove(move: Move) {
        val boardBefore = game.currentState
        val fenBefore = boardBefore.toFen()
        val result = game.makeMove(move)
        selectedSquare = null
        legalDestinations = emptyList()
        pendingPromotion = null
        selectedCandidateUci = null
        if (result.isSuccess) {
            val exec = result.getOrThrow()
            // Immediate classification if fenBefore was cached (especially checkmate or cached evals)
            if (exec.isCheckmate && analysisCache[fenBefore] != null) {
                val pre = analysisCache[fenBefore]
                val rec = BrilliantMoveDetector.evaluateMove(
                    boardBefore = boardBefore,
                    playedMove = exec.move,
                    preAnalysis = pre,
                    postAnalysis = null,
                    thresholds = currentSettings.thresholds,
                    plyIndex = (game.currentMoveIndex - 1).coerceAtLeast(0)
                )
                moveEvaluationsByKey[moveKey(fenBefore, exec.move.toUci())] = rec
                if (rec.classification == ChessXMoveClass.BRILLIANT) {
                    brilliantRepo.saveBrilliantMove(rec)
                    cachedBrilliantMoves = brilliantRepo.loadAll()
                }
            }
            engine.clearAnalysis()
            refreshState(feedback = null)
            triggerAnalysisForCurrentState()
        } else {
            setFeedback(result.exceptionOrNull()?.message ?: "نقلة غير صالحة")
        }
    }

    /**
     * Explicitly verifies the last played move using Stockfish on BOTH the position before the move
     * and the position after the move so Brilliant / Great / Inaccuracy / Mistake / Blunder is guaranteed accurate.
     */
    fun verifyLastMoveWithStockfish() {
        val lastMove = game.lastMove ?: run {
            setFeedback("العب نقلة أولاً لتقييمها")
            return
        }
        val boardBefore = game.boardBeforeCurrentMove() ?: return
        val fenBefore = boardBefore.toFen()
        val boardAfter = game.currentState
        val fenAfter = boardAfter.toFen()
        val plyIdx = (game.currentMoveIndex - 1).coerceAtLeast(0)

        verifyMoveJob?.cancel()
        verifyMoveJob = scope.launch {
            setFeedback("جاري التحقق الدقيق من النقلة ${lastMove.san} عبر Stockfish...")
            val verifyDepth = maxOf(currentSettings.deepAnalysisDepth, currentSettings.thresholds.minVerificationDepth + 2)

            val pre = withContext(Dispatchers.IO) {
                val cachedPre = analysisCache[fenBefore]
                if (cachedPre != null && cachedPre.isFinal && cachedPre.depth >= currentSettings.thresholds.minVerificationDepth) {
                    cachedPre
                } else {
                    engine.analyzePositionAndWait(fenBefore, AnalysisMode.REVIEW, verifyDepth, 2000L)
                        .getOrNull()
                        ?.also { analysisCache[fenBefore] = it }
                }
            }

            val post = withContext(Dispatchers.IO) {
                if (game.gameResult().isTerminal) {
                    null
                } else {
                    val cachedPost = analysisCache[fenAfter]
                    if (cachedPost != null && cachedPost.isFinal && cachedPost.depth >= currentSettings.thresholds.minVerificationDepth) {
                        cachedPost
                    } else {
                        engine.analyzePositionAndWait(fenAfter, AnalysisMode.REVIEW, verifyDepth, 2000L)
                            .getOrNull()
                            ?.also { analysisCache[fenAfter] = it }
                    }
                }
            }

            val record = BrilliantMoveDetector.evaluateMove(
                boardBefore = boardBefore,
                playedMove = lastMove.move,
                preAnalysis = pre,
                postAnalysis = post,
                thresholds = currentSettings.thresholds,
                plyIndex = plyIdx
            )
            moveEvaluationsByKey[moveKey(fenBefore, lastMove.move.toUci())] = record
            if (record.classification == ChessXMoveClass.BRILLIANT && !record.needsDeeperAnalysis) {
                brilliantRepo.saveBrilliantMove(record)
                cachedBrilliantMoves = brilliantRepo.loadAll()
            }

            refreshState(feedback = "${record.moveSan}: ${record.classification.arabicLabel}")
            triggerAnalysisForCurrentState()
        }
    }

    fun analyzePgnForBrilliantMoves(rawPgn: String) {
        if (pgnReviewRunning) return
        val trimmed = rawPgn.trim()
        if (trimmed.isEmpty()) {
            setFeedback("أدخل نص PGN أو افتح دوراً لتحليل النقلات العبقرية")
            return
        }

        stopCombinationReplayInternal()
        verifyMoveJob?.cancel()
        pgnReviewJob?.cancel()
        engine.stopAnalysis()

        pgnReviewRunning = true
        pgnReviewProgress = PgnReviewProgress(0, 1, "جاري قراءة الدور وبدء التحليل بمحرك Stockfish...")
        refreshState(feedback = null)

        pgnReviewJob = scope.launch {
            val depth = currentSettings.thresholds.minVerificationDepth.coerceAtLeast(10)
            val result = withContext(Dispatchers.IO) {
                PgnBrilliantReviewEngine.analyzePgnGame(
                    rawPgn = trimmed,
                    thresholds = currentSettings.thresholds,
                    cachedAnalyses = analysisCache,
                    evaluateFen = { fen ->
                        engine.analyzePositionAndWait(
                            fen = fen,
                            mode = AnalysisMode.REVIEW,
                            targetDepth = depth,
                            moveTimeMs = 1300L
                        ).getOrNull()
                    },
                    onProgress = { prog ->
                        scope.launch {
                            pgnReviewProgress = prog
                            refreshState()
                        }
                    }
                )
            }

            pgnReviewRunning = false
            result.fold(
                onSuccess = { report ->
                    pgnReviewReport = report
                    report.moveEvaluations.forEach { rec ->
                        moveEvaluationsByKey[moveKey(rec.fenBefore, rec.moveUci)] = rec
                        if (rec.classification == ChessXMoveClass.BRILLIANT && !rec.needsDeeperAnalysis) {
                            brilliantRepo.saveBrilliantMove(rec)
                        }
                    }
                    cachedBrilliantMoves = brilliantRepo.loadAll()
                    val msg = if (report.brilliantMoves.isNotEmpty()) {
                        "تم اكتشاف ${report.brilliantMoves.size} نقلة عبقرية في الدور"
                    } else if (report.hasInsufficientAnalysis) {
                        "بعض النقلات تحتاج تحليل أعمق لتأكيدها"
                    } else {
                        "اكتمل فحص الدور (${report.moveEvaluations.size} نقلة) — لا توجد نقلات عبقرية في هذا الدور"
                    }
                    refreshState(feedback = msg)
                },
                onFailure = { err ->
                    refreshState(feedback = err.message ?: "تعذّر تحليل ملف PGN")
                }
            )
        }
    }

    fun analyzeCurrentGameForBrilliantMoves() {
        if (game.totalMovesCount == 0) {
            setFeedback("الرقعة الحالية لا تحتوي على نقلات بعد — استورد PGN أو العب دوراً أولاً")
            return
        }
        val currentIdx = game.currentMoveIndex
        game.goToMoveIndex(game.totalMovesCount)
        val pgn = game.exportPgn()
        game.goToMoveIndex(currentIdx)
        analyzePgnForBrilliantMoves(pgn)
    }

    fun cancelPgnReview() {
        pgnReviewJob?.cancel()
        pgnReviewRunning = false
        pgnReviewProgress = null
        engine.stopAnalysis()
        refreshState(feedback = "تم إيقاف فحص المباراة")
    }

    fun navigateToBrilliantMove(record: MoveEvaluationRecord, useCurrentReportPgn: Boolean = true) {
        stopCombinationReplayInternal()
        currentMode = AnalysisMode.REVIEW
        selectedSquare = null
        legalDestinations = emptyList()
        pendingPromotion = null
        engine.stopAnalysis()
        engine.clearAnalysis()

        val report = pgnReviewReport
        val loadedFromReport = if (useCurrentReportPgn && report != null &&
            report.moveEvaluations.any { it.id == record.id }
        ) {
            val res = game.importPgn(report.pgnText)
            if (res.isSuccess) {
                game.goToMoveIndex(record.plyIndex + 1)
            } else {
                false
            }
        } else {
            false
        }

        if (!loadedFromReport) {
            val loaded = game.importFen(record.fenBefore).isSuccess
            if (loaded) {
                Move.fromUci(record.moveUci)?.let { game.makeMove(it) }
            }
        }

        moveEvaluationsByKey[moveKey(record.fenBefore, record.moveUci)] = record
        refreshState(feedback = "عرض النقلة العبقرية ${record.moveSan} (${record.moverColor.arabicName})")
        triggerAnalysisForCurrentState()
    }

    fun replayCombination(record: MoveEvaluationRecord) {
        stopCombinationReplayInternal()
        val ucis = record.tacticalContinuationUcis
        if (ucis.isEmpty()) return

        currentMode = AnalysisMode.REVIEW
        selectedSquare = null
        legalDestinations = emptyList()
        pendingPromotion = null
        engine.stopAnalysis()
        engine.clearAnalysis()

        if (game.importFen(record.fenBefore).isFailure) return
        moveEvaluationsByKey[moveKey(record.fenBefore, record.moveUci)] = record
        isReplayingCombination = true
        refreshState(feedback = "تشغيل التفريعة التكتيكية لـ ${record.moveSan}...")

        replayJob = scope.launch {
            for (uci in ucis) {
                val move = Move.fromUci(uci) ?: break
                delay(900L)
                val moved = game.makeMove(move)
                if (moved.isFailure) break
                refreshState()
            }
            isReplayingCombination = false
            refreshState(feedback = "انتهى عرض التفريعة العبقرية (${record.tacticalContinuationSan})")
            triggerAnalysisForCurrentState()
        }
    }

    fun stopCombinationReplay() {
        stopCombinationReplayInternal()
        refreshState(feedback = null)
    }

    private fun stopCombinationReplayInternal() {
        replayJob?.cancel()
        replayJob = null
        isReplayingCombination = false
    }

    fun clearSavedBrilliantMoves() {
        brilliantRepo.clearAll()
        cachedBrilliantMoves = emptyList()
        refreshState(feedback = "تم مسح مجموعة النقلات العبقرية المحفوظة")
    }

    fun undoMove() {
        stopCombinationReplayInternal()
        if (game.undo()) {
            selectedSquare = null
            legalDestinations = emptyList()
            pendingPromotion = null
            engine.stopAnalysis()
            engine.clearAnalysis()
            refreshState(feedback = null)
            triggerAnalysisForCurrentState()
        }
    }

    fun stepReviewBackward() {
        stopCombinationReplayInternal()
        if (game.stepBackward()) {
            currentMode = AnalysisMode.REVIEW
            clearSelectionAndReanalyze()
        }
    }

    fun stepReviewForward() {
        stopCombinationReplayInternal()
        if (game.stepForward()) {
            currentMode = AnalysisMode.REVIEW
            clearSelectionAndReanalyze()
        }
    }

    fun goToReviewIndex(index: Int) {
        stopCombinationReplayInternal()
        if (game.goToMoveIndex(index)) {
            currentMode = AnalysisMode.REVIEW
            clearSelectionAndReanalyze()
        }
    }

    private fun clearSelectionAndReanalyze() {
        selectedSquare = null
        legalDestinations = emptyList()
        pendingPromotion = null
        engine.stopAnalysis()
        engine.clearAnalysis()
        refreshState(feedback = null)
        triggerAnalysisForCurrentState()
    }

    fun setAnalysisMode(mode: AnalysisMode) {
        stopCombinationReplayInternal()
        if (currentMode == mode) {
            triggerAnalysisForCurrentState()
            return
        }
        currentMode = mode
        engine.stopAnalysis()
        engine.clearAnalysis()
        refreshState(feedback = "وضع التحليل: ${mode.arabicName}")
        triggerAnalysisForCurrentState()
    }

    fun startNewGame(color: PieceColor) {
        stopCombinationReplayInternal()
        currentSettings = currentSettings.copy(playerColor = color)
        settingsRepo.save(currentSettings)
        currentMode = AnalysisMode.QUICK
        game.startNewGame(color)
        selectedSquare = null
        legalDestinations = emptyList()
        pendingPromotion = null
        engine.stopAnalysis()
        engine.clearAnalysis()
        refreshState(feedback = "بدأت مباراة جديدة — تلعب بقطع ${color.arabicName}")
        triggerAnalysisForCurrentState()
    }

    fun restartGame() {
        stopCombinationReplayInternal()
        game.restart()
        selectedSquare = null
        legalDestinations = emptyList()
        pendingPromotion = null
        engine.stopAnalysis()
        engine.clearAnalysis()
        refreshState(feedback = "تمت إعادة الرقعة لنقطة البداية")
        triggerAnalysisForCurrentState()
    }

    fun setPlayerColor(color: PieceColor) {
        currentSettings = currentSettings.copy(playerColor = color)
        settingsRepo.save(currentSettings)
        game.setPlayerColor(color)
        selectedSquare = null
        legalDestinations = emptyList()
        pendingPromotion = null
        engine.stopAnalysis()
        engine.clearAnalysis()
        refreshState(feedback = "تم تحديد لونك: ${color.arabicName}")
        triggerAnalysisForCurrentState()
    }

    fun importFenOrPgn(rawInput: String): Boolean {
        stopCombinationReplayInternal()
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            setFeedback("النص المدخل فارغ")
            return false
        }

        val fenResult = game.importFen(trimmed)
        if (fenResult.isSuccess) {
            currentMode = AnalysisMode.REVIEW
            selectedSquare = null
            legalDestinations = emptyList()
            pendingPromotion = null
            engine.stopAnalysis()
            engine.clearAnalysis()
            refreshState(feedback = "تم استيراد الوضعية (FEN) في وضع المراجعة")
            triggerAnalysisForCurrentState()
            return true
        }

        val pgnResult = game.importPgn(trimmed)
        if (pgnResult.isSuccess) {
            currentMode = AnalysisMode.REVIEW
            selectedSquare = null
            legalDestinations = emptyList()
            pendingPromotion = null
            engine.stopAnalysis()
            engine.clearAnalysis()
            refreshState(feedback = "تم استيراد الدور (${game.totalMovesCount} نقلة) — يمكنك التنقل بين النقلات")
            triggerAnalysisForCurrentState()
            return true
        }

        val errMsg = pgnResult.exceptionOrNull()?.message
            ?: fenResult.exceptionOrNull()?.message
            ?: "صيغة FEN أو PGN غير صالحة"
        setFeedback(errMsg)
        return false
    }

    fun exportCurrentFen(): String = game.exportFen()

    fun exportCurrentPgn(): String = game.exportPgn()

    fun setPlayStyle(style: CoachPlayStyle) {
        if (currentSettings.playStyle == style) return
        currentSettings = currentSettings.copy(playStyle = style)
        settingsRepo.save(currentSettings)
        selectedCandidateUci = null
        refreshState(feedback = "أسلوب التدريب الآن: ${style.arabicTitle}")
    }

    fun selectCandidatePreview(uci: String?) {
        selectedCandidateUci = if (selectedCandidateUci == uci) null else uci
        refreshState()
    }

    fun jumpToWorstBlunderForComeback() {
        stopCombinationReplayInternal()
        val activeMoves = game.moveHistory
        if (activeMoves.isEmpty()) {
            setFeedback("العب أو استورد دوراً أولاً للرجوع إلى نقطة خطأ للتعلم.")
            return
        }
        var bestTargetPly: Int? = null
        var worstLoss = -1
        for (ply in activeMoves.indices) {
            val bBefore = game.boardAtIndex(ply) ?: continue
            val rec = moveEvaluationsByKey[moveKey(bBefore.toFen(), activeMoves[ply].move.toUci())] ?: continue
            if (rec.moverColor == game.playerColor && rec.cpLoss > worstLoss &&
                (rec.classification == ChessXMoveClass.BLUNDER ||
                    rec.classification == ChessXMoveClass.MISTAKE ||
                    rec.classification == ChessXMoveClass.INACCURACY)
            ) {
                worstLoss = rec.cpLoss
                bestTargetPly = ply
            }
        }
        val targetPly = bestTargetPly ?: (game.totalMovesCount - 2).coerceAtLeast(0)
        game.goToMoveIndex(targetPly)
        currentMode = AnalysisMode.DEEP
        selectedSquare = null
        legalDestinations = emptyList()
        pendingPromotion = null
        selectedCandidateUci = null
        engine.stopAnalysis()
        engine.clearAnalysis()
        val msg = if (bestTargetPly != null) {
            "عدتَ إلى ما قبل أكبر خطأ في الدور (فقدان ${String.format(java.util.Locale.US, "%.2f", worstLoss / 100.0)} بيدق) — جرّب الآن الفوز بخطة العودة!"
        } else {
            "عدتَ إلى لحظة حاسمة في نهاية الدور لتجربة خطة العودة والفوز."
        }
        refreshState(feedback = msg)
        triggerAnalysisForCurrentState()
    }

    fun requestDeeperAnalysis() {
        stopCombinationReplayInternal()
        if (game.gameResult().isTerminal) {
            setFeedback("المباراة انتهت بالفعل")
            return
        }
        if (currentMode != AnalysisMode.REVIEW && !currentSettings.analyzeOpponentMoves && game.currentState.sideToMove != game.playerColor) {
            setFeedback("التحليل متاح عند دورك (${game.playerColor.arabicName}) — أو فعّل تحليل دور الخصم من الإعدادات")
            return
        }
        currentMode = AnalysisMode.DEEP
        triggerAnalysisForCurrentState(force = true)
    }

    fun triggerAnalysisIfUserTurn(deep: Boolean = false) {
        if (pgnReviewRunning || isReplayingCombination) return
        if (deep) {
            currentMode = AnalysisMode.DEEP
        }
        triggerAnalysisForCurrentState(force = deep)
    }

    fun triggerAnalysisForCurrentState(force: Boolean = false) {
        if (pgnReviewRunning || isReplayingCombination) return
        if (game.gameResult().isTerminal) {
            engine.stopAnalysis()
            return
        }

        val allowAnySide = currentMode == AnalysisMode.REVIEW || currentSettings.analyzeOpponentMoves
        if (!allowAnySide && game.currentState.sideToMove != game.playerColor) {
            engine.stopAnalysis()
            engine.clearAnalysis()
            lastAnalysisSignature = ""
            refreshState()
            return
        }

        val exactFen = game.exportFen()
        val (depth, timeMs) = when (currentMode) {
            AnalysisMode.QUICK -> currentSettings.quickAnalysisDepth to currentSettings.quickAnalysisTimeMs
            AnalysisMode.DEEP -> currentSettings.deepAnalysisDepth to currentSettings.deepAnalysisTimeMs
            AnalysisMode.REVIEW -> currentSettings.deepAnalysisDepth to currentSettings.deepAnalysisTimeMs
        }

        if (!force) {
            val existing = engine.analysis.value?.takeIf { it.positionId == exactFen }
                ?: analysisCache[exactFen]
            if (existing != null && existing.isFinal && existing.depth >= minOf(depth, 14) && existing.candidates.size >= minOf(currentSettings.multiPvCount, 3)) {
                return
            }
            val currentStatus = engine.status.value
            if (currentStatus is EngineStatus.Analyzing && engine.analysis.value?.positionId == exactFen) {
                return
            }
        }

        engine.analyzePosition(
            fen = exactFen,
            mode = currentMode,
            targetDepth = depth,
            moveTimeMs = timeMs
        )
    }

    fun updateSettings(newSettings: UserSettings) {
        currentSettings = newSettings
        settingsRepo.save(newSettings)
        game.setPlayerColor(newSettings.playerColor)
        engine.updateOptions(
            threads = newSettings.stockfishThreads,
            hashMb = newSettings.stockfishHashMb,
            multiPv = newSettings.multiPvCount
        )
        refreshState(feedback = "تم حفظ الإعدادات وتحديث قوة Stockfish")
    }

    fun retryEngineInit() {
        engine.restartEngine()
        refreshState()
    }

    fun clearAnalysisHistory() {
        historyRepo.clearAll()
        cachedHistoryEntries = emptyList()
        refreshState(feedback = "تم مسح سجل التحليلات")
    }

    fun loadHistoryEntry(entry: AnalysisHistoryEntry) {
        setPlayerColor(entry.playerColor)
        importFenOrPgn(entry.fen)
    }

    fun setFloatingState(running: Boolean, expanded: Boolean) {
        isFloatingRunning = running
        isFloatingExpanded = expanded
        refreshState()
        if (running && expanded) {
            triggerAnalysisForCurrentState()
        }
    }

    fun clearFeedback() {
        refreshState(feedback = null)
    }

    // ==================== PUZZLES ENGINE ====================

    fun startPuzzle(puzzle: ChessPuzzle) {
        puzzleReplyJob?.cancel()
        val parsed = FenParser.parse(puzzle.fen).getOrNull() ?: return
        activePuzzle = puzzle
        puzzleBoard = parsed
        puzzleStepIndex = 0
        puzzleStatus = PuzzleSolveStatus.SOLVING
        puzzleSelectedSquare = null
        puzzleLegalDestinations = emptyList()
        puzzleLastMove = null
        puzzleHintVisible = false
        puzzlePendingPromotion = null
        puzzleFeedback = "دور ${puzzle.sideToMove.arabicName} — ابحث عن النقلة الصحيحة!"
        refreshState()
    }

    fun startNextPuzzle() {
        val list = cachedPuzzles
        if (list.isEmpty()) return
        val curIdx = list.indexOfFirst { it.id == activePuzzle?.id }
        val next = list.getOrNull((curIdx + 1) % list.size) ?: list.first()
        startPuzzle(next)
    }

    fun resetActivePuzzle() {
        val p = activePuzzle ?: return
        startPuzzle(p)
    }

    fun showPuzzleHint() {
        val p = activePuzzle ?: return
        puzzleHintVisible = true
        val expectedUci = p.solutionUcis.getOrNull(puzzleStepIndex)
        val expectedMove = expectedUci?.let { Move.fromUci(it) }
        puzzleSelectedSquare = expectedMove?.from
        puzzleLegalDestinations = if (expectedMove != null) listOf(expectedMove.to) else emptyList()
        puzzleFeedback = "تلميح: ${p.hintArabic}"
        refreshState()
    }

    fun revealPuzzleSolution() {
        val p = activePuzzle ?: return
        puzzleReplyJob?.cancel()
        val start = FenParser.parse(p.fen).getOrNull() ?: return
        puzzleBoard = start
        puzzleStepIndex = 0
        puzzleSelectedSquare = null
        puzzleLegalDestinations = emptyList()
        puzzlePendingPromotion = null
        puzzleStatus = PuzzleSolveStatus.SHOWING_SOLUTION
        puzzleFeedback = "الحل الكامل: ${p.solutionSans.joinToString(" ← ")}"
        refreshState()

        puzzleReplyJob = scope.launch {
            var board = start
            for (i in p.solutionUcis.indices) {
                delay(750L)
                val mv = Move.fromUci(p.solutionUcis[i]) ?: break
                val legal = MoveGenerator.generateLegalMoves(board).firstOrNull { it == mv } ?: break
                board = MoveGenerator.applyMove(board, legal)
                puzzleBoard = board
                puzzleLastMove = legal
                puzzleStepIndex = i + 1
                refreshState()
            }
        }
    }

    fun tapPuzzleSquare(square: Square) {
        val p = activePuzzle ?: return
        if (puzzleStatus == PuzzleSolveStatus.OPPONENT_REPLYING ||
            puzzleStatus == PuzzleSolveStatus.SOLVED ||
            puzzleStatus == PuzzleSolveStatus.SHOWING_SOLUTION
        ) {
            return
        }

        val currentSel = puzzleSelectedSquare
        if (currentSel != null && square in puzzleLegalDestinations) {
            val movingPiece = puzzleBoard.pieceAt(currentSel)
            val promoRank = if (movingPiece?.color == PieceColor.WHITE) 7 else 0
            val needsPromo = movingPiece?.type == PieceType.PAWN &&
                square.rank == promoRank &&
                MoveGenerator.generateLegalMoves(puzzleBoard, currentSel).any { it.to == square && it.promotion != null }
            if (needsPromo) {
                puzzlePendingPromotion = currentSel to square
                refreshState()
                return
            }
            submitPuzzleMove(Move(currentSel, square))
            return
        }

        puzzlePendingPromotion = null
        val piece = puzzleBoard.pieceAt(square)
        if (piece != null && piece.color == puzzleBoard.sideToMove) {
            puzzleSelectedSquare = square
            puzzleLegalDestinations = MoveGenerator.generateLegalMoves(puzzleBoard, square).map { it.to }.distinct()
            refreshState()
        } else {
            puzzleSelectedSquare = null
            puzzleLegalDestinations = emptyList()
            refreshState()
        }
    }

    fun confirmPuzzlePromotion(pieceType: PieceType) {
        val pair = puzzlePendingPromotion ?: return
        puzzlePendingPromotion = null
        submitPuzzleMove(Move(pair.first, pair.second, pieceType))
    }

    fun cancelPuzzlePromotion() {
        puzzlePendingPromotion = null
        refreshState()
    }

    private fun submitPuzzleMove(move: Move) {
        val p = activePuzzle ?: return
        val legalMoves = MoveGenerator.generateLegalMoves(puzzleBoard)
        val matched = legalMoves.firstOrNull { it == move } ?: return
        val expectedUci = p.solutionUcis.getOrNull(puzzleStepIndex) ?: return

        puzzleSelectedSquare = null
        puzzleLegalDestinations = emptyList()
        puzzlePendingPromotion = null

        val playedSan = SanFormatter.toSan(puzzleBoard, matched)
        val isMatch = matched.toUci().equals(expectedUci, ignoreCase = true)

        if (!isMatch) {
            puzzleStatus = PuzzleSolveStatus.WRONG_MOVE
            puzzleStreak = 0
            puzzleRepo.saveStreak(0)
            puzzleRepo.recordAttempt(p.id)
            cachedPuzzles = puzzleRepo.loadAllPuzzles()
            activePuzzle = cachedPuzzles.firstOrNull { it.id == p.id } ?: p
            puzzleFeedback = "✗ النقلة $playedSan ليست الحل الصحيح — جرّب نقلة أقوى أو اضغط تلميح!"
            refreshState()
            return
        }

        // Apply player's correct move
        puzzleBoard = MoveGenerator.applyMove(puzzleBoard, matched)
        puzzleLastMove = matched
        puzzleStepIndex += 1
        puzzleHintVisible = false

        if (puzzleStepIndex >= p.solutionUcis.size) {
            puzzleStatus = PuzzleSolveStatus.SOLVED
            puzzleStreak += 1
            puzzleRepo.saveStreak(puzzleStreak)
            puzzleRepo.markSolved(p.id)
            cachedPuzzles = puzzleRepo.loadAllPuzzles()
            activePuzzle = cachedPuzzles.firstOrNull { it.id == p.id } ?: p
            puzzleFeedback = "★ ممتاز! حللت اللغز بنجاح (${p.solutionSans.joinToString(" ")})"
            refreshState()
            return
        }

        // Auto-play opponent's forced reply move
        val replyUci = p.solutionUcis[puzzleStepIndex]
        val replySan = p.solutionSans.getOrNull(puzzleStepIndex) ?: replyUci
        puzzleStatus = PuzzleSolveStatus.OPPONENT_REPLYING
        puzzleFeedback = "✓ نقلة صحيحة ($playedSan)! جاري رد الخصم..."
        refreshState()

        puzzleReplyJob?.cancel()
        puzzleReplyJob = scope.launch {
            delay(480L)
            val replyRaw = Move.fromUci(replyUci) ?: return@launch
            val replyLegal = MoveGenerator.generateLegalMoves(puzzleBoard).firstOrNull { it == replyRaw } ?: return@launch
            puzzleBoard = MoveGenerator.applyMove(puzzleBoard, replyLegal)
            puzzleLastMove = replyLegal
            puzzleStepIndex += 1
            if (puzzleStepIndex >= p.solutionUcis.size) {
                puzzleStatus = PuzzleSolveStatus.SOLVED
                puzzleStreak += 1
                puzzleRepo.saveStreak(puzzleStreak)
                puzzleRepo.markSolved(p.id)
                cachedPuzzles = puzzleRepo.loadAllPuzzles()
                activePuzzle = cachedPuzzles.firstOrNull { it.id == p.id } ?: p
                puzzleFeedback = "★ ممتاز! اكتمل حل اللغز!"
            } else {
                puzzleStatus = PuzzleSolveStatus.SOLVING
                puzzleFeedback = "الخصم رد بـ $replySan — أكمل الحل الآن!"
            }
            refreshState()
        }
    }

    fun createCustomPuzzle(
        title: String,
        fen: String,
        rawSolution: String,
        themeArabic: String,
        hintArabic: String,
        difficulty: PuzzleDifficulty
    ): Result<ChessPuzzle> {
        val cleanTitle = title.trim().ifBlank { "لغز مخصص #${cachedPuzzles.count { !it.isBuiltIn } + 1}" }
        val validatedFenBoard = FenParser.parse(fen.trim()).getOrElse {
            return Result.failure(IllegalArgumentException("موقف الرقعة غير صالح (FEN): ${it.message}"))
        }
        val (ucis, sans) = PuzzleRepository.parseAndValidateSolution(validatedFenBoard.toFen(), rawSolution)
            .getOrElse { return Result.failure(it) }

        val puzzle = ChessPuzzle(
            id = "custom_${System.currentTimeMillis()}",
            title = cleanTitle,
            fen = validatedFenBoard.toFen(),
            solutionUcis = ucis,
            solutionSans = sans,
            sideToMove = validatedFenBoard.sideToMove,
            themeArabic = themeArabic.trim().ifBlank { "لغز مخصص" },
            hintArabic = hintArabic.trim().ifBlank { "ابحث عن أفضل نقلة إجبارية للخصم." },
            difficulty = difficulty,
            isBuiltIn = false,
            isSolved = false,
            attempts = 0,
            createdAtMillis = System.currentTimeMillis()
        )
        puzzleRepo.saveCustomPuzzle(puzzle)
        cachedPuzzles = puzzleRepo.loadAllPuzzles()
        startPuzzle(puzzle)
        return Result.success(puzzle)
    }

    fun deleteCustomPuzzle(id: String) {
        puzzleRepo.deleteCustomPuzzle(id)
        cachedPuzzles = puzzleRepo.loadAllPuzzles()
        if (activePuzzle?.id == id) {
            val fallback = cachedPuzzles.firstOrNull()
            if (fallback != null) {
                startPuzzle(fallback)
            } else {
                activePuzzle = null
                puzzleStatus = PuzzleSolveStatus.IDLE
                refreshState()
            }
        } else {
            refreshState()
        }
    }

    private fun setFeedback(message: String) {
        _uiState.value = buildUiState(feedback = message)
    }

    private fun refreshState(feedback: String? = _uiState.value.feedbackMessage) {
        _uiState.value = buildUiState(feedback = feedback)
    }

    private fun moveKey(fenBefore: String, moveUci: String): String = "${fenBefore}_$moveUci"

    private fun buildUiState(
        feedback: String? = null,
        adviceOverride: CoachingAdvice? = null
    ): ChessUiState {
        val exactFen = game.exportFen()
        // Smooth fallback to cached analysis for the exact same FEN prevents arrows from blinking off during deeper re-search
        val currentAnalysis = engine.analysis.value?.takeIf { it.positionId == exactFen }
            ?: analysisCache[exactFen]
        val allowAnySide = currentMode == AnalysisMode.REVIEW || currentSettings.analyzeOpponentMoves
        val resolvedAdvice = adviceOverride ?: currentAnalysis?.let {
            getOrBuildAdvice(exactFen, it, allowAnySide)
        }

        val activeMoves = game.activeMoveHistory
        val classificationsMap = buildMap<Int, MoveEvaluationRecord> {
            for (ply in activeMoves.indices) {
                val bBefore = game.boardAtIndex(ply) ?: continue
                val key = moveKey(bBefore.toFen(), activeMoves[ply].move.toUci())
                moveEvaluationsByKey[key]?.let { put(ply, it) }
            }
        }
        val lastPlyIdx = game.currentMoveIndex - 1
        val currentMoveEval = if (lastPlyIdx >= 0) classificationsMap[lastPlyIdx] else null
        val solvedCount = cachedPuzzles.count { it.isSolved }

        return ChessUiState(
            board = game.currentState,
            positionId = exactFen,
            playerColor = game.playerColor,
            analysisMode = currentMode,
            gameResult = game.gameResult(),
            isInCheck = game.isInCheck(),
            moveHistory = game.moveHistory,
            activeMoveHistory = activeMoves,
            currentMoveIndex = game.currentMoveIndex,
            totalMovesCount = game.totalMovesCount,
            lastMove = game.lastMove?.move,
            selectedSquare = selectedSquare,
            legalDestinations = legalDestinations,
            pendingPromotion = pendingPromotion,
            canUndo = game.canUndo,
            canStepForward = game.canStepForward,
            isFloatingRunning = isFloatingRunning,
            isFloatingExpanded = isFloatingExpanded,
            engineStatus = engine.status.value,
            analysis = currentAnalysis,
            advice = resolvedAdvice,
            settings = currentSettings,
            historyEntries = cachedHistoryEntries,
            moveClassifications = classificationsMap,
            currentMoveEvaluation = currentMoveEval,
            savedBrilliantMoves = cachedBrilliantMoves,
            pgnReviewRunning = pgnReviewRunning,
            pgnReviewProgress = pgnReviewProgress,
            pgnReviewReport = pgnReviewReport,
            isReplayingCombination = isReplayingCombination,
            selectedCandidateUci = selectedCandidateUci,
            feedbackMessage = feedback,
            puzzles = cachedPuzzles,
            activePuzzle = activePuzzle,
            puzzleBoard = puzzleBoard,
            puzzleStepIndex = puzzleStepIndex,
            puzzleStatus = puzzleStatus,
            puzzleFeedback = puzzleFeedback,
            puzzleSelectedSquare = puzzleSelectedSquare,
            puzzleLegalDestinations = puzzleLegalDestinations,
            puzzleLastMove = puzzleLastMove,
            puzzleHintVisible = puzzleHintVisible,
            puzzlePendingPromotion = puzzlePendingPromotion,
            puzzleSolvedCount = solvedCount,
            puzzleStreak = puzzleStreak
        )
    }
}
