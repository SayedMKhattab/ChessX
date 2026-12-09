package com.chessx.app.chess

enum class PieceColor {
    WHITE,
    BLACK;

    fun opposite(): PieceColor = if (this == WHITE) BLACK else WHITE

    val arabicName: String
        get() = if (this == WHITE) "الأبيض" else "الأسود"
}

enum class PieceType(
    val symbol: Char,
    val valueCp: Int,
    val arabicName: String
) {
    KING('K', 20000, "الملك"),
    QUEEN('Q', 900, "الوزير"),
    ROOK('R', 500, "القلعة"),
    BISHOP('B', 330, "الفيل"),
    KNIGHT('N', 320, "الحصان"),
    PAWN('P', 100, "البيدق");

    companion object {
        fun fromChar(c: Char): PieceType? = when (c.uppercaseChar()) {
            'K' -> KING
            'Q' -> QUEEN
            'R' -> ROOK
            'B' -> BISHOP
            'N' -> KNIGHT
            'P' -> PAWN
            else -> null
        }
    }
}

data class Piece(
    val type: PieceType,
    val color: PieceColor
) {
    fun fenChar(): Char {
        val c = type.symbol
        return if (color == PieceColor.WHITE) c.uppercaseChar() else c.lowercaseChar()
    }

    companion object {
        fun fromFenChar(c: Char): Piece? {
            val type = PieceType.fromChar(c) ?: return null
            val color = if (c.isUpperCase()) PieceColor.WHITE else PieceColor.BLACK
            return Piece(type, color)
        }
    }
}

data class Square(val file: Int, val rank: Int) {
    init {
        require(file in 0..7 && rank in 0..7) { "Invalid square ($file, $rank)" }
    }

    val index: Int get() = rank * 8 + file

    fun toAlgebraic(): String {
        val f = ('a' + file)
        val r = ('1' + rank)
        return "$f$r"
    }

    companion object {
        fun fromIndex(index: Int): Square {
            require(index in 0..63) { "Invalid index $index" }
            return Square(index % 8, index / 8)
        }

        fun fromAlgebraic(str: String): Square? {
            if (str.length != 2) return null
            val file = str[0].lowercaseChar() - 'a'
            val rank = str[1] - '1'
            if (file !in 0..7 || rank !in 0..7) return null
            return Square(file, rank)
        }
    }
}

data class Move(
    val from: Square,
    val to: Square,
    val promotion: PieceType? = null
) {
    fun toUci(): String {
        val base = "${from.toAlgebraic()}${to.toAlgebraic()}"
        return if (promotion != null) "$base${promotion.symbol.lowercaseChar()}" else base
    }

    companion object {
        fun fromUci(uci: String): Move? {
            val trimmed = uci.trim()
            if (trimmed.length < 4 || trimmed.length > 5) return null
            val from = Square.fromAlgebraic(trimmed.substring(0, 2)) ?: return null
            val to = Square.fromAlgebraic(trimmed.substring(2, 4)) ?: return null
            val promo = if (trimmed.length == 5) {
                when (trimmed[4].lowercaseChar()) {
                    'q' -> PieceType.QUEEN
                    'r' -> PieceType.ROOK
                    'b' -> PieceType.BISHOP
                    'n' -> PieceType.KNIGHT
                    else -> return null
                }
            } else {
                null
            }
            return Move(from, to, promo)
        }
    }
}

data class CastlingRights(
    val whiteKingSide: Boolean = true,
    val whiteQueenSide: Boolean = true,
    val blackKingSide: Boolean = true,
    val blackQueenSide: Boolean = true
) {
    fun toFenString(): String {
        val sb = StringBuilder()
        if (whiteKingSide) sb.append('K')
        if (whiteQueenSide) sb.append('Q')
        if (blackKingSide) sb.append('k')
        if (blackQueenSide) sb.append('q')
        return if (sb.isEmpty()) "-" else sb.toString()
    }

    companion object {
        val NONE = CastlingRights(false, false, false, false)
    }
}

enum class GameResult(val arabicDescription: String) {
    ONGOING("اللعب مستمر"),
    WHITE_WIN_CHECKMATE("كش ملك — فوز الأبيض"),
    BLACK_WIN_CHECKMATE("كش ملك — فوز الأسود"),
    DRAW_STALEMATE("تعادل (حصار / Stalemate)"),
    DRAW_FIFTY_MOVE("تعادل بقاعدة الـ 50 نقلة"),
    DRAW_INSUFFICIENT_MATERIAL("تعادل لعدم كفاية القطع"),
    DRAW_THREEFOLD_REPETITION("تعادل بتكرار الوضعية 3 مرات");

    val isTerminal: Boolean get() = this != ONGOING
}

data class ExecutedMove(
    val move: Move,
    val piece: Piece,
    val capturedPiece: Piece?,
    val isCastling: Boolean,
    val isEnPassant: Boolean,
    val isCheck: Boolean,
    val isCheckmate: Boolean,
    val san: String,
    val fenAfter: String
)
