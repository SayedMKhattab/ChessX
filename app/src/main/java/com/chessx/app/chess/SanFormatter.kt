package com.chessx.app.chess

object SanFormatter {

    fun toSan(stateBefore: BoardState, move: Move): String {
        val piece = stateBefore.pieceAt(move.from)
            ?: return move.toUci()

        val nextState = MoveGenerator.applyMove(stateBefore, move)
        val opponentColor = stateBefore.sideToMove.opposite()
        val inCheck = MoveGenerator.isKingInCheck(nextState, opponentColor)
        val isMate = inCheck && MoveGenerator.generateLegalMoves(nextState).isEmpty()
        val suffix = when {
            isMate -> "#"
            inCheck -> "+"
            else -> ""
        }

        // Castling
        if (piece.type == PieceType.KING && kotlin.math.abs(move.to.file - move.from.file) == 2) {
            val castleStr = if (move.to.file == 6) "O-O" else "O-O-O"
            return "$castleStr$suffix"
        }

        val capturedDirect = stateBefore.pieceAt(move.to)
        val isEnPassant = piece.type == PieceType.PAWN &&
            move.to == stateBefore.enPassantTarget &&
            capturedDirect == null &&
            move.from.file != move.to.file
        val isCapture = capturedDirect != null || isEnPassant

        val sb = StringBuilder()

        if (piece.type == PieceType.PAWN) {
            if (isCapture) {
                sb.append('a' + move.from.file)
                sb.append('x')
            }
            sb.append(move.to.toAlgebraic())
            if (move.promotion != null) {
                sb.append('=').append(move.promotion.symbol)
            }
        } else {
            sb.append(piece.type.symbol)

            // Disambiguation for multiple identical pieces able to move to the same target square
            val peers = MoveGenerator.generateLegalMoves(stateBefore).filter { other ->
                other.to == move.to &&
                    other.from != move.from &&
                    stateBefore.pieceAt(other.from)?.type == piece.type
            }
            if (peers.isNotEmpty()) {
                val sameFile = peers.any { it.from.file == move.from.file }
                val sameRank = peers.any { it.from.rank == move.from.rank }
                if (!sameFile) {
                    sb.append('a' + move.from.file)
                } else if (!sameRank) {
                    sb.append('1' + move.from.rank)
                } else {
                    sb.append(move.from.toAlgebraic())
                }
            }

            if (isCapture) {
                sb.append('x')
            }
            sb.append(move.to.toAlgebraic())
        }

        sb.append(suffix)
        return sb.toString()
    }
}
