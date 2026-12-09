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
    val playerColor: PieceColor,
    val gameResult: GameResult,
    val isInCheck: Boolean,
    val moveHistory: List<ExecutedMove>,
    val lastMove: Move?,
    val selectedSquare: Square?,
    val legalDestinations: List<Square>,
    val pendingPromotion: Pair<Square, Square>?,
    val canUndo: Boolean,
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
                val advice = if (analysis != null && analysis.fen == game.exportFen()) {
                    ArabicChessCoach.buildAdvice(game.currentState, game.playerColor, analysis)
                } else {
                    null
                }
                if (analysis != null && analysis.isFinal && advice != null) {
                    historyRepo.addEntry(
                        AnalysisHistoryEntry(
                            id = "${System.currentTimeMillis()}_${advice.bestMoveUci}",
                            timestampMillis = System.currentTimeMillis(),
                            playerColor = game.playerColor,
                            fen = game.exportFen(),
                            bestMoveSan = advice.bestMoveSan,
                            evaluationLabel = advice.evaluationLabel,
                            summary = advice.whyBetterText
                        )
                    )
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

        pendingPromotion = null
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
        if (result.isSuccess) {
            refreshState()
            triggerAnalysisIfUserTurn(deep = false)
        } else {
            setFeedback(result.exceptionOrNull()?.message ?: "نقلة غير صالحة")
        }
    }

    fun undoMove() {
        if (game.undo()) {
            selectedSquare = null
            legalDestinations = emptyList()
            pendingPromotion = null
            engine.clearAnalysis()
            refreshState()
            triggerAnalysisIfUserTurn(deep = false)
        }
    }

    fun startNewGame(color: PieceColor) {
        currentSettings = currentSettings.copy(playerColor = color)
        settingsRepo.save(currentSettings)
        game.startNewGame(color)
        selectedSquare = null
        legalDestinations = emptyList()
        pendingPromotion = null
        engine.clearAnalysis()
        refreshState(feedback = "بدأت مباراة جديدة — تلعب بقطع ${color.arabicName}")
        triggerAnalysisIfUserTurn(deep = false)
    }

    fun restartGame() {
        game.restart()
        selectedSquare = null
        legalDestinations = emptyList()
        pendingPromotion = null
        engine.clearAnalysis()
        refreshState(feedback = "تمت إعادة الرقعة لنقطة البداية")
        triggerAnalysisIfUserTurn(deep = false)
    }

    fun setPlayerColor(color: PieceColor) {
        currentSettings = currentSettings.copy(playerColor = color)
        settingsRepo.save(currentSettings)
        game.setPlayerColor(color)
        selectedSquare = null
        legalDestinations = emptyList()
        engine.clearAnalysis()
        refreshState(feedback = "تم تحديد لونك: ${color.arabicName}")
        triggerAnalysisIfUserTurn(deep = false)
    }

    fun importFenOrPgn(rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            setFeedback("النص المدخل فارغ")
            return false
        }

        // Heuristic: FEN contains '/' separators in board section; PGN otherwise
        val fenResult = game.importFen(trimmed)
        if (fenResult.isSuccess) {
            selectedSquare = null
            legalDestinations = emptyList()
            pendingPromotion = null
            engine.clearAnalysis()
            refreshState(feedback = "تم استيراد الوضعية (FEN) بنجاح")
            triggerAnalysisIfUserTurn(deep = false)
            return true
        }

        val pgnResult = game.importPgn(trimmed)
        if (pgnResult.isSuccess) {
            selectedSquare = null
            legalDestinations = emptyList()
            pendingPromotion = null
            engine.clearAnalysis()
            refreshState(feedback = "تم استيراد الدور (PGN) بنجاح (${game.moveHistory.size} نقلة)")
            triggerAnalysisIfUserTurn(deep = false)
            return true
        }

        val errMsg = pgnResult.exceptionOrNull()?.message
            ?: fenResult.exceptionOrNull()?.message
            ?: "صيغة FEN أو PGN غير صالحة"
        setFeedback(errMsg)
        return false
    }

    fun exportCurrentFen(): String = game.exportFen()

    fun requestDeeperAnalysis() {
        if (game.gameResult().isTerminal) {
            setFeedback("المباراة انتهت بالفعل")
            return
        }
        if (game.currentState.sideToMove != game.playerColor) {
            setFeedback("التحليل متاح فقط عند دورك (${game.playerColor.arabicName})")
            return
        }
        triggerAnalysisIfUserTurn(deep = true)
    }

    fun triggerAnalysisIfUserTurn(deep: Boolean = false) {
        if (game.gameResult().isTerminal) {
            engine.stopAnalysis()
            return
        }
        if (game.currentState.sideToMove != game.playerColor) {
            engine.stopAnalysis()
            engine.clearAnalysis()
            refreshState()
            return
        }
        val depth = if (deep) currentSettings.deepAnalysisDepth else currentSettings.quickAnalysisDepth
        engine.analyzePosition(game.exportFen(), game.currentState.sideToMove, depth)
    }

    fun updateSettings(newSettings: UserSettings) {
        currentSettings = newSettings
        settingsRepo.save(newSettings)
        game.setPlayerColor(newSettings.playerColor)
        engine.updateOptions(newSettings.stockfishThreads, newSettings.stockfishHashMb)
        refreshState(feedback = "تم حفظ الإعدادات")
    }

    fun retryEngineInit() {
        engine.initialize(
            threads = currentSettings.stockfishThreads,
            hashMb = currentSettings.stockfishHashMb
        )
        refreshState()
    }

    fun clearAnalysisHistory() {
        historyRepo.clearAll()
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
            triggerAnalysisIfUserTurn(deep = false)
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
        val currentAnalysis = engine.analysis.value?.takeIf { it.fen == game.exportFen() }
        val resolvedAdvice = adviceOverride ?: currentAnalysis?.let {
            ArabicChessCoach.buildAdvice(game.currentState, game.playerColor, it)
        }
        return ChessUiState(
            board = game.currentState,
            playerColor = game.playerColor,
            gameResult = game.gameResult(),
            isInCheck = game.isInCheck(),
            moveHistory = game.moveHistory,
            lastMove = game.lastMove?.move,
            selectedSquare = selectedSquare,
            legalDestinations = legalDestinations,
            pendingPromotion = pendingPromotion,
            canUndo = game.canUndo,
            isFloatingRunning = isFloatingRunning,
            isFloatingExpanded = isFloatingExpanded,
            engineStatus = engine.status.value,
            analysis = currentAnalysis,
            advice = resolvedAdvice,
            settings = currentSettings,
            historyEntries = historyRepo.loadAll(),
            feedbackMessage = feedback
        )
    }
}
