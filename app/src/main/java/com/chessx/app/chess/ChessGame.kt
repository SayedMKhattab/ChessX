package com.chessx.app.chess

class ChessGame(
    initialPlayerColor: PieceColor = PieceColor.WHITE,
    initialFen: String = FenParser.STANDARD_FEN
) {
    private data class HistorySnapshot(
        val board: BoardState,
        val moveRecord: ExecutedMove?
    )

    var playerColor: PieceColor = initialPlayerColor
        private set

    private var initialStartFen: String = initialFen
    private val timeline = mutableListOf<HistorySnapshot>()
    private var cursor: Int = 0

    var currentState: BoardState = FenParser.parse(initialFen).getOrThrow()
        private set

    init {
        resetWithBoard(currentState, initialPlayerColor, initialFen)
    }

    val moveHistory: List<ExecutedMove>
        get() = timeline.drop(1).mapNotNull { it.moveRecord }

    val activeMoveHistory: List<ExecutedMove>
        get() = timeline.subList(1, cursor + 1).mapNotNull { it.moveRecord }

    val currentMoveIndex: Int
        get() = cursor

    val totalMovesCount: Int
        get() = timeline.size - 1

    val lastMove: ExecutedMove?
        get() = timeline.getOrNull(cursor)?.moveRecord

    val canUndo: Boolean
        get() = cursor > 0

    val canStepForward: Boolean
        get() = cursor < timeline.lastIndex

    fun boardBeforeCurrentMove(): BoardState? = timeline.getOrNull(cursor - 1)?.board

    fun boardAtIndex(index: Int): BoardState? = timeline.getOrNull(index)?.board

    fun setPlayerColor(color: PieceColor) {
        playerColor = color
    }

    fun startNewGame(color: PieceColor, fen: String = FenParser.STANDARD_FEN): Result<Unit> {
        val parsed = FenParser.parse(fen)
        return parsed.map { board ->
            resetWithBoard(board, color, fen.trim())
        }
    }

    fun restart() {
        val board = FenParser.parse(initialStartFen).getOrElse { BoardState.standard() }
        resetWithBoard(board, playerColor, initialStartFen)
    }

    fun importFen(fen: String): Result<Unit> {
        return FenParser.parse(fen).map { board ->
            resetWithBoard(board, playerColor, fen.trim())
        }
    }

    fun importPgn(pgn: String): Result<Unit> {
        return PgnParser.parse(pgn).map { parsed ->
            val startBoard = FenParser.parse(parsed.initialFen).getOrThrow()
            resetWithBoard(startBoard, playerColor, parsed.initialFen)
            for (move in parsed.moves) {
                makeMove(move).getOrThrow()
            }
        }
    }

    fun legalMovesFor(square: Square): List<Move> {
        if (gameResult().isTerminal) return emptyList()
        return MoveGenerator.generateLegalMoves(currentState, square)
    }

    fun allLegalMoves(): List<Move> {
        if (gameResult().isTerminal) return emptyList()
        return MoveGenerator.generateLegalMoves(currentState)
    }

    fun requiresPromotion(from: Square, to: Square): Boolean {
        val piece = currentState.pieceAt(from) ?: return false
        if (piece.type != PieceType.PAWN || piece.color != currentState.sideToMove) return false
        val promoRank = if (piece.color == PieceColor.WHITE) 7 else 0
        if (to.rank != promoRank) return false
        return legalMovesFor(from).any { it.to == to && it.promotion != null }
    }

    fun makeMove(move: Move): Result<ExecutedMove> {
        if (gameResult().isTerminal) {
            return Result.failure(IllegalStateException("المباراة انتهت بالفعل"))
        }

        val legalMoves = MoveGenerator.generateLegalMoves(currentState, move.from)
        val matched = legalMoves.firstOrNull {
            it.from == move.from && it.to == move.to && it.promotion == move.promotion
        } ?: return Result.failure(IllegalArgumentException("نقلة غير قانونية: ${move.toUci()}"))

        val movingPiece = currentState.pieceAt(matched.from)!!
        val directCapture = currentState.pieceAt(matched.to)
        val isEnPassant = movingPiece.type == PieceType.PAWN &&
            matched.to == currentState.enPassantTarget &&
            directCapture == null &&
            matched.from.file != matched.to.file
        val capturedPiece = if (isEnPassant) {
            currentState.pieceAt(Square(matched.to.file, matched.from.rank))
        } else {
            directCapture
        }
        val isCastling = movingPiece.type == PieceType.KING &&
            kotlin.math.abs(matched.to.file - matched.from.file) == 2

        val san = SanFormatter.toSan(currentState, matched)
        val nextBoard = MoveGenerator.applyMove(currentState, matched)
        val opponentInCheck = MoveGenerator.isKingInCheck(nextBoard, nextBoard.sideToMove)
        val opponentHasMoves = MoveGenerator.generateLegalMoves(nextBoard).isNotEmpty()
        val isMate = opponentInCheck && !opponentHasMoves

        val executed = ExecutedMove(
            move = matched,
            piece = movingPiece,
            capturedPiece = capturedPiece,
            isCastling = isCastling,
            isEnPassant = isEnPassant,
            isCheck = opponentInCheck,
            isCheckmate = isMate,
            san = san,
            fenAfter = nextBoard.toFen()
        )

        // If user branched from an earlier review cursor, truncate future timeline
        while (timeline.lastIndex > cursor) {
            timeline.removeAt(timeline.lastIndex)
        }

        currentState = nextBoard
        timeline.add(HistorySnapshot(nextBoard, executed))
        cursor = timeline.lastIndex

        return Result.success(executed)
    }

    fun undo(): Boolean {
        if (cursor <= 0) return false
        while (timeline.lastIndex > cursor) {
            timeline.removeAt(timeline.lastIndex)
        }
        timeline.removeAt(timeline.lastIndex)
        cursor = timeline.lastIndex
        currentState = timeline[cursor].board
        return true
    }

    fun stepBackward(): Boolean {
        if (cursor <= 0) return false
        cursor--
        currentState = timeline[cursor].board
        return true
    }

    fun stepForward(): Boolean {
        if (cursor >= timeline.lastIndex) return false
        cursor++
        currentState = timeline[cursor].board
        return true
    }

    fun goToMoveIndex(index: Int): Boolean {
        if (index !in 0..timeline.lastIndex) return false
        cursor = index
        currentState = timeline[cursor].board
        return true
    }

    fun isInCheck(): Boolean = MoveGenerator.isKingInCheck(currentState, currentState.sideToMove)

    fun gameResult(): GameResult {
        val legal = MoveGenerator.generateLegalMoves(currentState)
        if (legal.isEmpty()) {
            return if (MoveGenerator.isKingInCheck(currentState, currentState.sideToMove)) {
                if (currentState.sideToMove == PieceColor.WHITE) {
                    GameResult.BLACK_WIN_CHECKMATE
                } else {
                    GameResult.WHITE_WIN_CHECKMATE
                }
            } else {
                GameResult.DRAW_STALEMATE
            }
        }
        if (currentState.halfmoveClock >= 100) return GameResult.DRAW_FIFTY_MOVE
        if (MoveGenerator.isInsufficientMaterial(currentState)) return GameResult.DRAW_INSUFFICIENT_MATERIAL

        val counts = mutableMapOf<String, Int>()
        for (i in 0..cursor) {
            val key = timeline[i].board.toPositionKey()
            val c = (counts[key] ?: 0) + 1
            if (c >= 3) return GameResult.DRAW_THREEFOLD_REPETITION
            counts[key] = c
        }
        return GameResult.ONGOING
    }

    fun exportFen(): String = currentState.toFen()

    fun exportPgn(): String {
        val sb = StringBuilder()
        if (initialStartFen != FenParser.STANDARD_FEN) {
            sb.appendLine("[SetUp \"1\"]")
            sb.appendLine("[FEN \"$initialStartFen\"]")
            sb.appendLine()
        }
        val history = activeMoveHistory
        var i = 0
        var moveNum = 1
        while (i < history.size) {
            sb.append("$moveNum. ${history[i].san} ")
            if (i + 1 < history.size) {
                sb.append("${history[i + 1].san} ")
            }
            i += 2
            moveNum++
        }
        return sb.toString().trim()
    }

    private fun resetWithBoard(board: BoardState, color: PieceColor, startFen: String) {
        playerColor = color
        initialStartFen = startFen
        currentState = board
        timeline.clear()
        timeline.add(HistorySnapshot(board, null))
        cursor = 0
    }
}
