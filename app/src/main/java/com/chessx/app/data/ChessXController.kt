package com.chessx.app.data

import android.content.Context
import com.chessx.app.chess.BoardState
import com.chessx.app.chess.ChessGame
import com.chessx.app.chess.ExecutedMove
import com.chessx.app.chess.GameResult
import com.chessx.app.chess.Move
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.chess.Square
import com.chessx.app.coach.ArabicChessCoach
import com.chessx.app.coach.CoachingAdvice
import com.chessx.app.engine.AnalysisMode
import com.chessx.app.engine.EngineAnalysis
import com.chessx.app.engine.EngineStatus
import com.chessx.app.engine.StockfishEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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
    val feedbackMessage: String?
)

class ChessXController(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val settingsRepo = SettingsRepository(appContext)
    val historyRepo = AnalysisHistoryRepository(appContext)
    val engine = StockfishEngine(appContext)

    private var currentSettings = settingsRepo.load()
    private val game = ChessGame(initialPlayerColor = currentSettings.playerColor)
    private var cachedHistoryEntries = historyRepo.loadAll()

    private var currentMode: AnalysisMode = AnalysisMode.QUICK
    private var selectedSquare: Square? = null
    private var legalDestinations: List<Square> = emptyList()
    private var pendingPromotion: Pair<Square, Square>? = null
    private var isFloatingRunning = false
    private var isFloatingExpanded = false

    private val _uiState = MutableStateFlow(buildUiState(feedback = null))
    val uiState: StateFlow<ChessUiState> = _uiState.asStateFlow()

    init {
        engine.initialize(
            threads = currentSettings.stockfishThreads,
            hashMb = currentSettings.stockfishHashMb
        )

        scope.launch {
            engine.status.collect {
                refreshState()
            }
        }

        scope.launch {
            engine.analysis.collect { analysis ->
                val exactFen = game.exportFen()
                val allowAnySide = currentMode == AnalysisMode.REVIEW
                val validAnalysis = analysis?.takeIf { it.positionId == exactFen }
                val advice = if (validAnalysis != null) {
                    ArabicChessCoach.buildAdvice(
                        board = game.currentState,
                        userColor = game.playerColor,
                        analysis = validAnalysis,
                        allowAnySideForReview = allowAnySide
                    )
                } else {
                    null
                }

                if (validAnalysis != null && validAnalysis.isFinal && advice != null) {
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
                _uiState.value = buildUiState(adviceOverride = advice)
            }
        }
    }

    fun selectSquare(square: Square) {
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
        val result = game.makeMove(move)
        selectedSquare = null
        legalDestinations = emptyList()
        pendingPromotion = null
        if (result.isSuccess) {
            engine.clearAnalysis()
            refreshState(feedback = null)
            triggerAnalysisForCurrentState()
        } else {
            setFeedback(result.exceptionOrNull()?.message ?: "نقلة غير صالحة")
        }
    }

    fun undoMove() {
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
        if (game.stepBackward()) {
            currentMode = AnalysisMode.REVIEW
            clearSelectionAndReanalyze()
        }
    }

    fun stepReviewForward() {
        if (game.stepForward()) {
            currentMode = AnalysisMode.REVIEW
            clearSelectionAndReanalyze()
        }
    }

    fun goToReviewIndex(index: Int) {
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

    fun requestDeeperAnalysis() {
        if (game.gameResult().isTerminal) {
            setFeedback("المباراة انتهت بالفعل")
            return
        }
        if (currentMode != AnalysisMode.REVIEW && game.currentState.sideToMove != game.playerColor) {
            setFeedback("التحليل في وضع التدريب متاح عند دورك (${game.playerColor.arabicName}) — أو اختر وضع مراجعة الوضعية")
            return
        }
        currentMode = AnalysisMode.DEEP
        triggerAnalysisForCurrentState()
    }

    fun triggerAnalysisIfUserTurn(deep: Boolean = false) {
        if (deep) {
            currentMode = AnalysisMode.DEEP
        }
        triggerAnalysisForCurrentState()
    }

    fun triggerAnalysisForCurrentState() {
        if (game.gameResult().isTerminal) {
            engine.stopAnalysis()
            return
        }

        val allowAnySide = currentMode == AnalysisMode.REVIEW
        if (!allowAnySide && game.currentState.sideToMove != game.playerColor) {
            engine.stopAnalysis()
            engine.clearAnalysis()
            refreshState()
            return
        }

        val (depth, timeMs) = when (currentMode) {
            AnalysisMode.QUICK -> currentSettings.quickAnalysisDepth to currentSettings.quickAnalysisTimeMs
            AnalysisMode.DEEP -> currentSettings.deepAnalysisDepth to currentSettings.deepAnalysisTimeMs
            AnalysisMode.REVIEW -> currentSettings.deepAnalysisDepth to currentSettings.deepAnalysisTimeMs
        }

        engine.analyzePosition(
            fen = game.exportFen(),
            mode = currentMode,
            targetDepth = depth,
            moveTimeMs = timeMs
        )
    }

    fun updateSettings(newSettings: UserSettings) {
        currentSettings = newSettings
        settingsRepo.save(newSettings)
        game.setPlayerColor(newSettings.playerColor)
        engine.updateOptions(newSettings.stockfishThreads, newSettings.stockfishHashMb)
        refreshState(feedback = "تم حفظ الإعدادات")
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

    private fun setFeedback(message: String) {
        _uiState.value = buildUiState(feedback = message)
    }

    private fun refreshState(feedback: String? = _uiState.value.feedbackMessage) {
        _uiState.value = buildUiState(feedback = feedback)
    }

    private fun buildUiState(
        feedback: String? = null,
        adviceOverride: CoachingAdvice? = null
    ): ChessUiState {
        val exactFen = game.exportFen()
        val currentAnalysis = engine.analysis.value?.takeIf { it.positionId == exactFen }
        val allowAnySide = currentMode == AnalysisMode.REVIEW
        val resolvedAdvice = adviceOverride ?: currentAnalysis?.let {
            ArabicChessCoach.buildAdvice(
                board = game.currentState,
                userColor = game.playerColor,
                analysis = it,
                allowAnySideForReview = allowAnySide
            )
        }
        return ChessUiState(
            board = game.currentState,
            positionId = exactFen,
            playerColor = game.playerColor,
            analysisMode = currentMode,
            gameResult = game.gameResult(),
            isInCheck = game.isInCheck(),
            moveHistory = game.moveHistory,
            activeMoveHistory = game.activeMoveHistory,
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
            feedbackMessage = feedback
        )
    }
}
