package com.chessx.app.coach

import com.chessx.app.chess.BoardState
import com.chessx.app.chess.Move
import com.chessx.app.chess.MoveGenerator
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.chess.Square

data class TacticalFacts(
    val userInCheck: Boolean,
    val threatenedUserPieces: List<Pair<Square, PieceType>>,
    val isCapture: Boolean,
    val capturedType: PieceType?,
    val isCastling: Boolean,
    val deliversCheck: Boolean,
    val deliversCheckmate: Boolean,
    val controlsCenter: Boolean,
    val developsMinorPiece: Boolean,
    val createsFork: Boolean,
    val createsPin: Boolean,
    val createsDiscoveredAttack: Boolean,
    val isEndgame: Boolean
)

object PositionTacticsAnalyzer {

    private val centerSquares = setOf(
        Square(3, 3), Square(4, 3), // d4, e4
        Square(3, 4), Square(4, 4)  // d5, e5
    )

    fun analyze(boardBefore: BoardState, move: Move, userColor: PieceColor): TacticalFacts {
        val enemy = userColor.opposite()
        val userInCheck = MoveGenerator.isKingInCheck(boardBefore, userColor)

        // Identify real hanging or favorably attacked user pieces before moving
        val threatened = mutableListOf<Pair<Square, PieceType>>()
        for (i in 0 until 64) {
            val p = boardBefore.squares[i] ?: continue
            if (p.color != userColor || p.type == PieceType.KING) continue
            val sq = Square.fromIndex(i)
            val attackers = MoveGenerator.getAttackersOf(boardBefore, sq, enemy)
            if (attackers.isEmpty()) continue
            val defenders = MoveGenerator.getAttackersOf(boardBefore, sq, userColor)
            val lowestAttackerValue = attackers.minOfOrNull {
                boardBefore.pieceAt(it)?.type?.valueCp ?: 9999
            } ?: 9999
            if (defenders.isEmpty() || lowestAttackerValue < p.type.valueCp) {
                threatened.add(sq to p.type)
            }
        }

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

        val backRank = if (userColor == PieceColor.WHITE) 0 else 7
        val developsMinorPiece = movingPiece != null &&
            (movingPiece.type == PieceType.KNIGHT || movingPiece.type == PieceType.BISHOP) &&
            move.from.rank == backRank &&
            move.to.rank != backRank

        val controlsCenter = move.to in centerSquares

        val boardAfter = MoveGenerator.applyMove(boardBefore, move)
        val deliversCheck = MoveGenerator.isKingInCheck(boardAfter, enemy)
        val deliversCheckmate = deliversCheck && MoveGenerator.generateLegalMoves(boardAfter).isEmpty()

        val createsFork = detectFork(boardAfter, move.to, userColor)
        val createsPin = detectPin(boardAfter, move.to, userColor)
        val createsDiscoveredAttack = detectDiscoveredAttack(boardBefore, boardAfter, move.from, move.to, userColor)

        val nonKingMaterial = boardBefore.squares.sumOf { p ->
            if (p == null || p.type == PieceType.KING || p.type == PieceType.PAWN) 0 else p.type.valueCp
        }
        val isEndgame = nonKingMaterial <= 2600

        return TacticalFacts(
            userInCheck = userInCheck,
            threatenedUserPieces = threatened.sortedByDescending { it.second.valueCp },
            isCapture = isCapture,
            capturedType = capturedType,
            isCastling = isCastling,
            deliversCheck = deliversCheck,
            deliversCheckmate = deliversCheckmate,
            controlsCenter = controlsCenter,
            developsMinorPiece = developsMinorPiece,
            createsFork = createsFork,
            createsPin = createsPin,
            createsDiscoveredAttack = createsDiscoveredAttack,
            isEndgame = isEndgame
        )
    }

    private fun detectFork(boardAfter: BoardState, movedTo: Square, userColor: PieceColor): Boolean {
        val enemy = userColor.opposite()
        val movedPiece = boardAfter.pieceAt(movedTo) ?: return false
        var attackedValuableTargets = 0
        for (i in 0 until 64) {
            val targetPiece = boardAfter.squares[i] ?: continue
            if (targetPiece.color != enemy || targetPiece.type == PieceType.PAWN) continue
            val targetSq = Square.fromIndex(i)
            val attackers = MoveGenerator.getAttackersOf(boardAfter, targetSq, userColor)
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

    private fun detectPin(boardAfter: BoardState, movedTo: Square, userColor: PieceColor): Boolean {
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

        val enemy = userColor.opposite()
        for ((df, dr) in dirs) {
            var f = movedTo.file + df
            var r = movedTo.rank + dr
            var firstEnemy: PieceType? = null
            while (f in 0..7 && r in 0..7) {
                val p = boardAfter.pieceAt(f, r)
                if (p != null) {
                    if (p.color == userColor) break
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
        userColor: PieceColor
    ): Boolean {
        val enemy = userColor.opposite()
        for (i in 0 until 64) {
            val targetPiece = boardAfter.squares[i] ?: continue
            if (targetPiece.color != enemy || targetPiece.type == PieceType.PAWN) continue
            val targetSq = Square.fromIndex(i)
            val attackersBefore = MoveGenerator.getAttackersOf(boardBefore, targetSq, userColor)
            val attackersAfter = MoveGenerator.getAttackersOf(boardAfter, targetSq, userColor)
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
