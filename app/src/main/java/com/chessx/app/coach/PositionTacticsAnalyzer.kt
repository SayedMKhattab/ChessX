package com.chessx.app.coach

import com.chessx.app.chess.BoardState
import com.chessx.app.chess.Move
import com.chessx.app.chess.MoveGenerator
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.chess.Square

data class TacticalFacts(
    val userInCheck: Boolean,
    val threatenedUserPiecesBefore: List<Pair<Square, PieceType>>,
    val hangingPiecesAfterMove: List<Pair<Square, PieceType>>,
    val movedPieceLeftExposed: Boolean,
    val isCapture: Boolean,
    val capturedType: PieceType?,
    val isCastling: Boolean,
    val deliversCheck: Boolean,
    val deliversCheckmate: Boolean,
    val controlsCenter: Boolean,
    val developsMinorPiece: Boolean,
    val activatesRookOnOpenOrSemiOpenFile: Boolean,
    val createsFork: Boolean,
    val createsPin: Boolean,
    val createsDiscoveredAttack: Boolean,
    val preventsPreviousThreat: Boolean,
    val isEndgame: Boolean,
    val kingCastledOrSafe: Boolean,
    val hasWeakPawnStructureOrIsolatedMove: Boolean
)

object PositionTacticsAnalyzer {

    private val centerSquares = setOf(
        Square(3, 3), Square(4, 3), // d4, e4
        Square(3, 4), Square(4, 4)  // d5, e5
    )

    private val extendedCenterSquares = setOf(
        Square(2, 2), Square(3, 2), Square(4, 2), Square(5, 2),
        Square(2, 3), Square(5, 3), Square(2, 4), Square(5, 4),
        Square(2, 5), Square(3, 5), Square(4, 5), Square(5, 5)
    )

    fun analyze(boardBefore: BoardState, move: Move, sideColor: PieceColor): TacticalFacts {
        val enemy = sideColor.opposite()
        val userInCheck = MoveGenerator.isKingInCheck(boardBefore, sideColor)

        val threatenedBefore = findHangingOrFavorablyAttackedPieces(boardBefore, sideColor)

        val movingPiece = boardBefore.pieceAt(move.from)
        val directTarget = boardBefore.pieceAt(move.to)
        val isEnPassant = movingPiece?.type == PieceType.PAWN &&
            move.to == boardBefore.enPassantTarget &&
            directTarget == null &&
            move.from.file != move.to.file
        val capturedType = if (isEnPassant) PieceType.PAWN else directTarget?.type
        val isCapture = capturedType != null

        val isCastling = movingPiece?.type == PieceType.KING &&
            kotlin.math.abs(move.to.file - move.from.file) == 2

        val backRank = if (sideColor == PieceColor.WHITE) 0 else 7
        val developsMinorPiece = movingPiece != null &&
            (movingPiece.type == PieceType.KNIGHT || movingPiece.type == PieceType.BISHOP) &&
            move.from.rank == backRank &&
            move.to.rank != backRank

        val controlsCenter = move.to in centerSquares ||
            (movingPiece?.type != PieceType.KING && move.to in extendedCenterSquares)

        val boardAfter = MoveGenerator.applyMove(boardBefore, move)
        val deliversCheck = MoveGenerator.isKingInCheck(boardAfter, enemy)
        val deliversCheckmate = deliversCheck && MoveGenerator.generateLegalMoves(boardAfter).isEmpty()

        val threatenedAfter = findHangingOrFavorablyAttackedPieces(boardAfter, sideColor)
        val movedPieceLeftExposed = threatenedAfter.any { it.first == move.to }
        val preventsPreviousThreat = threatenedBefore.isNotEmpty() &&
            threatenedAfter.size < threatenedBefore.size &&
            !userInCheck

        val activatesRook = movingPiece?.type == PieceType.ROOK &&
            isOpenOrSemiOpenFile(boardAfter, move.to.file, sideColor)

        val createsFork = detectFork(boardAfter, move.to, sideColor)
        val createsPin = detectPin(boardAfter, move.to, sideColor)
        val createsDiscoveredAttack = detectDiscoveredAttack(boardBefore, boardAfter, move.from, move.to, sideColor)

        val nonKingMaterial = boardBefore.squares.sumOf { p ->
            if (p == null || p.type == PieceType.KING || p.type == PieceType.PAWN) 0 else p.type.valueCp
        }
        val isEndgame = nonKingMaterial <= 2600

        val kingSqAfter = boardAfter.findKing(sideColor)
        val kingCastledOrSafe = isCastling || (kingSqAfter != null && kingSqAfter.rank == backRank &&
            (kingSqAfter.file >= 6 || kingSqAfter.file <= 2))

        val hasWeakPawnMove = movingPiece?.type == PieceType.PAWN &&
            (move.to.file == 5 || move.to.file == 6) &&
            !kingCastledOrSafe &&
            !isEndgame

        return TacticalFacts(
            userInCheck = userInCheck,
            threatenedUserPiecesBefore = threatenedBefore,
            hangingPiecesAfterMove = threatenedAfter,
            movedPieceLeftExposed = movedPieceLeftExposed,
            isCapture = isCapture,
            capturedType = capturedType,
            isCastling = isCastling,
            deliversCheck = deliversCheck,
            deliversCheckmate = deliversCheckmate,
            controlsCenter = controlsCenter,
            developsMinorPiece = developsMinorPiece,
            activatesRookOnOpenOrSemiOpenFile = activatesRook,
            createsFork = createsFork,
            createsPin = createsPin,
            createsDiscoveredAttack = createsDiscoveredAttack,
            preventsPreviousThreat = preventsPreviousThreat,
            isEndgame = isEndgame,
            kingCastledOrSafe = kingCastledOrSafe,
            hasWeakPawnStructureOrIsolatedMove = hasWeakPawnMove
        )
    }

    fun findHangingOrFavorablyAttackedPieces(
        board: BoardState,
        ownerColor: PieceColor
    ): List<Pair<Square, PieceType>> {
        val enemy = ownerColor.opposite()
        val threatened = mutableListOf<Pair<Square, PieceType>>()
        for (i in 0 until 64) {
            val p = board.squares[i] ?: continue
            if (p.color != ownerColor || p.type == PieceType.KING) continue
            val sq = Square.fromIndex(i)
            val attackers = MoveGenerator.getAttackersOf(board, sq, enemy)
            if (attackers.isEmpty()) continue
            val defenders = MoveGenerator.getAttackersOf(board, sq, ownerColor)
            val lowestAttackerValue = attackers.minOfOrNull {
                board.pieceAt(it)?.type?.valueCp ?: 9999
            } ?: 9999
            if (defenders.isEmpty() || lowestAttackerValue < p.type.valueCp) {
                threatened.add(sq to p.type)
            }
        }
        return threatened.sortedByDescending { it.second.valueCp }
    }

    private fun isOpenOrSemiOpenFile(board: BoardState, file: Int, ownerColor: PieceColor): Boolean {
        for (rank in 0..7) {
            val p = board.pieceAt(file, rank)
            if (p != null && p.color == ownerColor && p.type == PieceType.PAWN) {
                return false
            }
        }
        return true
    }

    private fun detectFork(boardAfter: BoardState, movedTo: Square, sideColor: PieceColor): Boolean {
        val enemy = sideColor.opposite()
        val movedPiece = boardAfter.pieceAt(movedTo) ?: return false
        var attackedValuableTargets = 0
        for (i in 0 until 64) {
            val targetPiece = boardAfter.squares[i] ?: continue
            if (targetPiece.color != enemy || targetPiece.type == PieceType.PAWN) continue
            val targetSq = Square.fromIndex(i)
            val attackers = MoveGenerator.getAttackersOf(boardAfter, targetSq, sideColor)
            if (movedTo in attackers) {
                val isMoreValuable = targetPiece.type.valueCp > movedPiece.type.valueCp
                val isUndefended = MoveGenerator.getAttackersOf(boardAfter, targetSq, enemy).isEmpty()
                if (isMoreValuable || isUndefended || targetPiece.type == PieceType.KING) {
                    attackedValuableTargets++
                }
            }
        }
        return attackedValuableTargets >= 2
    }

    private fun detectPin(boardAfter: BoardState, movedTo: Square, sideColor: PieceColor): Boolean {
        val piece = boardAfter.pieceAt(movedTo) ?: return false
        val dirs = when (piece.type) {
            PieceType.BISHOP -> arrayOf(1 to 1, 1 to -1, -1 to 1, -1 to -1)
            PieceType.ROOK -> arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
            PieceType.QUEEN -> arrayOf(
                1 to 1, 1 to -1, -1 to 1, -1 to -1,
                1 to 0, -1 to 0, 0 to 1, 0 to -1
            )
            else -> return false
        }

        for ((df, dr) in dirs) {
            var f = movedTo.file + df
            var r = movedTo.rank + dr
            var firstEnemy: PieceType? = null
            while (f in 0..7 && r in 0..7) {
                val p = boardAfter.pieceAt(f, r)
                if (p != null) {
                    if (p.color == sideColor) break
                    if (firstEnemy == null) {
                        firstEnemy = p.type
                    } else {
                        if (p.type == PieceType.KING || p.type.valueCp > firstEnemy.valueCp) {
                            return true
                        }
                        break
                    }
                }
                f += df
                r += dr
            }
        }
        return false
    }

    private fun detectDiscoveredAttack(
        boardBefore: BoardState,
        boardAfter: BoardState,
        from: Square,
        to: Square,
        sideColor: PieceColor
    ): Boolean {
        val enemy = sideColor.opposite()
        for (i in 0 until 64) {
            val targetPiece = boardAfter.squares[i] ?: continue
            if (targetPiece.color != enemy || targetPiece.type == PieceType.PAWN) continue
            val targetSq = Square.fromIndex(i)
            val attackersBefore = MoveGenerator.getAttackersOf(boardBefore, targetSq, sideColor)
            val attackersAfter = MoveGenerator.getAttackersOf(boardAfter, targetSq, sideColor)
            val newSlideAttacker = attackersAfter.any { sq ->
                sq != to && sq !in attackersBefore && boardAfter.pieceAt(sq)?.let {
                    it.type == PieceType.BISHOP || it.type == PieceType.ROOK || it.type == PieceType.QUEEN
                } == true
            }
            if (newSlideAttacker && from != targetSq) return true
        }
        return false
    }
}
