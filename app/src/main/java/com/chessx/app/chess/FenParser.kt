package com.chessx.app.chess

import kotlin.math.abs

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
        var whiteKingSq: Square? = null
        var blackKingSq: Square? = null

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
                    if (piece.type == PieceType.PAWN && (rank == 0 || rank == 7)) {
                        return Result.failure(IllegalArgumentException("لا يمكن وجود بيدق في الصف الأول أو الثامن (${Square(file, rank).toAlgebraic()})"))
                    }
                    if (piece.type == PieceType.KING) {
                        val sq = Square(file, rank)
                        if (piece.color == PieceColor.WHITE) {
                            whiteKings++
                            whiteKingSq = sq
                        } else {
                            blackKings++
                            blackKingSq = sq
                        }
                    }
                    squares[rank * 8 + file] = piece
                    file++
                }
            }
            if (file != 8) {
                return Result.failure(IllegalArgumentException("الصف ${rank + 1} لا يحتوي على 8 خانات كاملة"))
            }
        }

        if (whiteKings != 1 || blackKings != 1 || whiteKingSq == null || blackKingSq == null) {
            return Result.failure(IllegalArgumentException("يجب أن تحتوي الرقعة على ملك أبيض واحد وملك أسود واحد"))
        }

        if (abs(whiteKingSq.file - blackKingSq.file) <= 1 && abs(whiteKingSq.rank - blackKingSq.rank) <= 1) {
            return Result.failure(IllegalArgumentException("وضعية FEN غير قانونية: الملكان متجاوران"))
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

        // Validate castling flags against actual King/Rook placement so Stockfish never receives contradictory rights
        if (wks) {
            val k = squares[Square(4, 0).index]
            val r = squares[Square(7, 0).index]
            if (k != Piece(PieceType.KING, PieceColor.WHITE) || r != Piece(PieceType.ROOK, PieceColor.WHITE)) {
                return Result.failure(IllegalArgumentException("حق التبييت K غير متوافق مع مواقع الملك أو القلعة"))
            }
        }
        if (wqs) {
            val k = squares[Square(4, 0).index]
            val r = squares[Square(0, 0).index]
            if (k != Piece(PieceType.KING, PieceColor.WHITE) || r != Piece(PieceType.ROOK, PieceColor.WHITE)) {
                return Result.failure(IllegalArgumentException("حق التبييت Q غير متوافق مع مواقع الملك أو القلعة"))
            }
        }
        if (bks) {
            val k = squares[Square(4, 7).index]
            val r = squares[Square(7, 7).index]
            if (k != Piece(PieceType.KING, PieceColor.BLACK) || r != Piece(PieceType.ROOK, PieceColor.BLACK)) {
                return Result.failure(IllegalArgumentException("حق التبييت k غير متوافق مع مواقع الملك أو القلعة"))
            }
        }
        if (bqs) {
            val k = squares[Square(4, 7).index]
            val r = squares[Square(0, 7).index]
            if (k != Piece(PieceType.KING, PieceColor.BLACK) || r != Piece(PieceType.ROOK, PieceColor.BLACK)) {
                return Result.failure(IllegalArgumentException("حق التبييت q غير متوافق مع مواقع الملك أو القلعة"))
            }
        }

        val epStr = parts[3]
        val enPassant = if (epStr == "-") {
            null
        } else {
            val epSq = Square.fromAlgebraic(epStr)
                ?: return Result.failure(IllegalArgumentException("خانة الأخذ بالتجاوز غير صالحة: $epStr"))
            if (sideToMove == PieceColor.WHITE) {
                if (epSq.rank != 5 || squares[epSq.index] != null ||
                    squares[Square(epSq.file, 6).index] != null ||
                    squares[Square(epSq.file, 4).index] != Piece(PieceType.PAWN, PieceColor.BLACK)
                ) {
                    return Result.failure(IllegalArgumentException("خانة الأخذ بالتجاوز $epStr لا تتطابق مع وضعية البيادق"))
                }
            } else {
                if (epSq.rank != 2 || squares[epSq.index] != null ||
                    squares[Square(epSq.file, 1).index] != null ||
                    squares[Square(epSq.file, 3).index] != Piece(PieceType.PAWN, PieceColor.WHITE)
                ) {
                    return Result.failure(IllegalArgumentException("خانة الأخذ بالتجاوز $epStr لا تتطابق مع وضعية البيادق"))
                }
            }
            epSq
        }

        val halfmove = parts.getOrNull(4)?.let {
            it.toIntOrNull()?.takeIf { v -> v >= 0 }
                ?: return Result.failure(IllegalArgumentException("عداد نصف النقلات في FEN غير صالح: $it"))
        } ?: 0

        val fullmove = parts.getOrNull(5)?.let {
            it.toIntOrNull()?.takeIf { v -> v >= 1 }
                ?: return Result.failure(IllegalArgumentException("رقم النقلة الكاملة في FEN غير صالح: $it"))
        } ?: 1

        val state = BoardState(
            squares = squares,
            sideToMove = sideToMove,
            castlingRights = CastlingRights(wks, wqs, bks, bqs),
            enPassantTarget = enPassant,
            halfmoveClock = halfmove,
            fullmoveNumber = fullmove
        )

        // Side NOT to move cannot already be in check
        if (MoveGenerator.isKingInCheck(state, sideToMove.opposite())) {
            return Result.failure(IllegalArgumentException("وضعية FEN غير قانونية: ملك الطرف المنتظر تحت الكش بالفعل"))
        }

        return Result.success(state)
    }

    fun isValid(fen: String): Boolean = parse(fen).isSuccess
}
