package com.chessx.app.coach

import com.chessx.app.chess.BoardState
import com.chessx.app.chess.FenParser
import com.chessx.app.chess.MoveGenerator
import com.chessx.app.chess.PgnParser
import com.chessx.app.chess.PieceColor
import com.chessx.app.engine.EngineAnalysis
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class PgnReviewProgress(
    val completedPlies: Int,
    val totalPlies: Int,
    val currentStatusText: String
)

data class PgnReviewReport(
    val pgnText: String,
    val initialFen: String,
    val moveEvaluations: List<MoveEvaluationRecord>,
    val brilliantMoves: List<MoveEvaluationRecord>,
    val whiteSummary: Map<ChessXMoveClass, Int>,
    val blackSummary: Map<ChessXMoveClass, Int>,
    val hasInsufficientAnalysis: Boolean
)

object PgnBrilliantReviewEngine {

    /**
     * Analyzes every half-move in a completed PGN game for BOTH White and Black.
     * Reuses each position's analysis as postAnalysis for move i and preAnalysis for move i+1.
     */
    suspend fun analyzePgnGame(
        rawPgn: String,
        thresholds: MoveClassificationThresholds,
        cachedAnalyses: MutableMap<String, EngineAnalysis> = mutableMapOf(),
        evaluateFen: suspend (String) -> EngineAnalysis?,
        onProgress: (PgnReviewProgress) -> Unit = {}
    ): Result<PgnReviewReport> {
        val parsed = PgnParser.parse(rawPgn).getOrElse {
            return Result.failure(it)
        }
        if (parsed.moves.isEmpty()) {
            return Result.failure(IllegalArgumentException("لا توجد نقلات داخل ملف PGN لتحليلها"))
        }

        val startBoard = FenParser.parse(parsed.initialFen).getOrElse {
            return Result.failure(it)
        }

        val boards = mutableListOf<BoardState>()
        var cursorBoard = startBoard
        boards.add(cursorBoard)
        for (move in parsed.moves) {
            cursorBoard = MoveGenerator.applyMove(cursorBoard, move)
            boards.add(cursorBoard)
        }

        val totalPlies = parsed.moves.size
        suspend fun fetchOrReuse(fen: String): EngineAnalysis? {
            val cached = cachedAnalyses[fen]
            if (cached != null && cached.isFinal && cached.depth >= thresholds.minVerificationDepth) {
                return cached
            }
            val fresh = evaluateFen(fen)
            if (fresh != null && fresh.positionId == fen) {
                if (cached == null || fresh.depth >= cached.depth) {
                    cachedAnalyses[fen] = fresh
                }
            }
            return cachedAnalyses[fen] ?: fresh
        }

        val records = mutableListOf<MoveEvaluationRecord>()
        var preAnalysis = fetchOrReuse(boards[0].toFen())

        for (i in 0 until totalPlies) {
            currentCoroutineContext().ensureActive()
            val boardBefore = boards[i]
            val move = parsed.moves[i]
            val boardAfter = boards[i + 1]
            val fenAfter = boardAfter.toFen()

            onProgress(
                PgnReviewProgress(
                    completedPlies = i,
                    totalPlies = totalPlies,
                    currentStatusText = "فحص النقلة ${i + 1} من $totalPlies (${boardBefore.sideToMove.arabicName})..."
                )
            )

            val legalAfter = MoveGenerator.generateLegalMoves(boardAfter)
            val postAnalysis = if (legalAfter.isEmpty()) null else fetchOrReuse(fenAfter)

            val evaluated = BrilliantMoveDetector.evaluateMove(
                boardBefore = boardBefore,
                playedMove = move,
                preAnalysis = preAnalysis,
                postAnalysis = postAnalysis,
                thresholds = thresholds,
                plyIndex = i
            )
            records.add(evaluated)
            preAnalysis = postAnalysis
        }

        onProgress(
            PgnReviewProgress(
                completedPlies = totalPlies,
                totalPlies = totalPlies,
                currentStatusText = "اكتمل فحص المباراة ($totalPlies نقلة)"
            )
        )

        val brilliants = records.filter { it.classification == ChessXMoveClass.BRILLIANT }
        val whiteSummary = records.filter { it.moverColor == PieceColor.WHITE }
            .groupingBy { it.classification }
            .eachCount()
        val blackSummary = records.filter { it.moverColor == PieceColor.BLACK }
            .groupingBy { it.classification }
            .eachCount()

        return Result.success(
            PgnReviewReport(
                pgnText = rawPgn.trim(),
                initialFen = parsed.initialFen,
                moveEvaluations = records,
                brilliantMoves = brilliants,
                whiteSummary = whiteSummary,
                blackSummary = blackSummary,
                hasInsufficientAnalysis = records.any { it.needsDeeperAnalysis }
            )
        )
    }
}
