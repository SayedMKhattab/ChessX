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
    private val snapshots = mutableListOf<HistorySnapshot>()
    private val positionCounts = mutableMapOf<String, Int>()

    var currentState: BoardState = FenParser.parse(initialFen).getOrThrow()
        private set

    init {
        resetWithBoard(currentState, initialPlayerColor, initialFen)
    }

    val moveHistory: List<ExecutedMove>
        get() = snapshots.mapNotNull { it.moveRecord }

    val lastMove: ExecutedMove?
        get() = snapshots.lastOrNull()?.moveRecord

    val canUndo: Boolean
        get() = snapshots.size > 1

    fun setPlayerColor(color: PieceColor) {
        playerColor = color
    }

    fun startNewGame(color: PieceColor, fen: String = FenParser.STANDARD_FEN): Result<Unit> {
        val parsed = FenParser.parse(fen)
        return parsed.map { board ->
            resetWithBoard(board, color, fen)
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

        currentState = nextBoard
        snapshots.add(HistorySnapshot(nextBoard, executed))
        val key = nextBoard.toPositionKey()
        positionCounts[key] = (positionCounts[key] ?: 0) + 1

        return Result.success(executed)
    }

    fun undo(): Boolean {
        if (snapshots.size <= 1) return false
        val removed = snapshots.removeAt(snapshots.lastIndex)
        val key = removed.board.toPositionKey()
        val count = positionCounts[key] ?: 0
        if (count <= 1) positionCounts.remove(key) else positionCounts[key] = count - 1
        currentState = snapshots.last().board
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
        val currentKey = currentState.toPositionKey()
        if ((positionCounts[currentKey] ?: 0) >= 3) return GameResult.DRAW_THREEFOLD_REPETITION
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
        val history = moveHistory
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
        snapshots.clear()
        positionCounts.clear()
        snapshots.add(HistorySnapshot(board, null))
        positionCounts[board.toPositionKey()] = 1
    }
}
