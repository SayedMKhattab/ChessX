package com.chessx.app.chess

object FenParser {

    const val STANDARD_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

    fun parse(fen: String): Result<BoardState> {
        val trimmed = fen.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("نص FEN فارغ"))
        }

        val parts = trimmed.split(Regex("\\s+"))
        if (parts.size < 4) {
            return Result.failure(IllegalArgumentException("صيغة FEN غير مكتملة — يجب أن تحتوي على 4 حقول على الأقل"))
        }

        val ranks = parts[0].split('/')
        if (ranks.size != 8) {
            return Result.failure(IllegalArgumentException("يجب أن يحتوي FEN على 8 صفوف مفصولة بشرطة مائلة (/)"))
        }

        val squares = MutableList<Piece?>(64) { null }
        var whiteKings = 0
        var blackKings = 0

        for (rIndex in 0 until 8) {
            val rank = 7 - rIndex
            val rowStr = ranks[rIndex]
            var file = 0
            for (ch in rowStr) {
                if (ch.isDigit()) {
                    val skip = ch.digitToInt()
                    if (skip !in 1..8) {
                        return Result.failure(IllegalArgumentException("رقم غير صالح في صف FEN: $ch"))
                    }
                    file += skip
                } else {
                    if (file > 7) {
                        return Result.failure(IllegalArgumentException("عدد الخانات يتجاوز 8 في الصف ${rank + 1}"))
                    }
                    val piece = Piece.fromFenChar(ch)
                        ?: return Result.failure(IllegalArgumentException("رمز قطعة غير معروف في FEN: $ch"))
                    if (piece.type == PieceType.KING) {
                        if (piece.color == PieceColor.WHITE) whiteKings++ else blackKings++
                    }
                    squares[rank * 8 + file] = piece
                    file++
                }
            }
            if (file != 8) {
                return Result.failure(IllegalArgumentException("الصف ${rank + 1} لا يحتوي على 8 خانات كاملة"))
            }
        }

        if (whiteKings != 1 || blackKings != 1) {
            return Result.failure(IllegalArgumentException("يجب أن تحتوي الرقعة على ملك أبيض واحد وملك أسود واحد"))
        }

        val sideToMove = when (parts[1]) {
            "w" -> PieceColor.WHITE
            "b" -> PieceColor.BLACK
            else -> return Result.failure(IllegalArgumentException("دور اللاعب في FEN يجب أن يكون w أو b"))
        }

        val castlingStr = parts[2]
        var wks = false
        var wqs = false
        var bks = false
        var bqs = false
        if (castlingStr != "-") {
            for (c in castlingStr) {
                when (c) {
                    'K' -> wks = true
                    'Q' -> wqs = true
                    'k' -> bks = true
                    'q' -> bqs = true
                    else -> return Result.failure(IllegalArgumentException("رمز تبييت غير صالح: $c"))
                }
            }
        }

        val epStr = parts[3]
        val enPassant = if (epStr == "-") {
            null
        } else {
            Square.fromAlgebraic(epStr)
                ?: return Result.failure(IllegalArgumentException("خانة الأخذ بالتجاوز غير صالحة: $epStr"))
        }

        val halfmove = parts.getOrNull(4)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val fullmove = parts.getOrNull(5)?.toIntOrNull()?.coerceAtLeast(1) ?: 1

        val state = BoardState(
            squares = squares,
            sideToMove = sideToMove,
            castlingRights = CastlingRights(wks, wqs, bks, bqs),
            enPassantTarget = enPassant,
            halfmoveClock = halfmove,
            fullmoveNumber = fullmove
        )

        return Result.success(state)
    }
}
