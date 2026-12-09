package com.chessx.app.chess

data class BoardState(
    val squares: List<Piece?>,
    val sideToMove: PieceColor,
    val castlingRights: CastlingRights,
    val enPassantTarget: Square?,
    val halfmoveClock: Int,
    val fullmoveNumber: Int
) {
    init {
        require(squares.size == 64) { "Board must have 64 squares" }
    }

    fun pieceAt(square: Square): Piece? = squares[square.index]

    fun pieceAt(file: Int, rank: Int): Piece? {
        if (file !in 0..7 || rank !in 0..7) return null
        return squares[rank * 8 + file]
    }

    fun findKing(color: PieceColor): Square? {
        for (i in 0 until 64) {
            val p = squares[i]
            if (p != null && p.color == color && p.type == PieceType.KING) {
                return Square.fromIndex(i)
            }
        }
        return null
    }

    fun toPositionKey(): String {
        val sb = StringBuilder()
        for (rank in 7 downTo 0) {
            var empty = 0
            for (file in 0..7) {
                val piece = pieceAt(file, rank)
                if (piece == null) {
                    empty++
                } else {
                    if (empty > 0) {
                        sb.append(empty)
                        empty = 0
                    }
                    sb.append(piece.fenChar())
                }
            }
            if (empty > 0) sb.append(empty)
            if (rank > 0) sb.append('/')
        }
        sb.append(' ').append(if (sideToMove == PieceColor.WHITE) 'w' else 'b')
        sb.append(' ').append(castlingRights.toFenString())
        sb.append(' ').append(enPassantTarget?.toAlgebraic() ?: "-")
        return sb.toString()
    }

    fun toFen(): String {
        return "${toPositionKey()} $halfmoveClock $fullmoveNumber"
    }

    companion object {
        fun standard(): BoardState = FenParser.parse(FenParser.STANDARD_FEN).getOrThrow()
    }
}
