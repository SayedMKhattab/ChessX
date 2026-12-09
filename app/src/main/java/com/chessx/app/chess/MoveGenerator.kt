package com.chessx.app.chess

object MoveGenerator {

    private val knightOffsets = arrayOf(
        1 to 2, 2 to 1, 2 to -1, 1 to -2,
        -1 to -2, -2 to -1, -2 to 1, -1 to 2
    )

    private val kingOffsets = arrayOf(
        -1 to -1, 0 to -1, 1 to -1,
        -1 to 0, 1 to 0,
        -1 to 1, 0 to 1, 1 to 1
    )

    private val bishopDirs = arrayOf(1 to 1, 1 to -1, -1 to 1, -1 to -1)
    private val rookDirs = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    private val queenDirs = bishopDirs + rookDirs

    private val promotionChoices = listOf(
        PieceType.QUEEN,
        PieceType.ROOK,
        PieceType.BISHOP,
        PieceType.KNIGHT
    )

    fun generateLegalMoves(state: BoardState, fromSquare: Square? = null): List<Move> {
        val pseudo = generatePseudoLegalMoves(state, fromSquare)
        return pseudo.filter { move ->
            val next = applyMove(state, move)
            !isKingInCheck(next, state.sideToMove)
        }
    }

    fun isKingInCheck(state: BoardState, kingColor: PieceColor): Boolean {
        val kingSq = state.findKing(kingColor) ?: return false
        return isSquareAttacked(state, kingSq, kingColor.opposite())
    }

    fun isSquareAttacked(state: BoardState, target: Square, byColor: PieceColor): Boolean {
        return getAttackersOf(state, target, byColor).isNotEmpty()
    }

    fun getAttackersOf(state: BoardState, target: Square, byColor: PieceColor): List<Square> {
        val attackers = mutableListOf<Square>()

        // Pawn attacks: look backwards from target square to where attacking pawns would sit
        val pawnSourceRank = if (byColor == PieceColor.WHITE) target.rank - 1 else target.rank + 1
        if (pawnSourceRank in 0..7) {
            for (df in intArrayOf(-1, 1)) {
                val f = target.file + df
                if (f in 0..7) {
                    val p = state.pieceAt(f, pawnSourceRank)
                    if (p != null && p.color == byColor && p.type == PieceType.PAWN) {
                        attackers.add(Square(f, pawnSourceRank))
                    }
                }
            }
        }

        // Knight attacks
        for ((df, dr) in knightOffsets) {
            val f = target.file + df
            val r = target.rank + dr
            if (f in 0..7 && r in 0..7) {
                val p = state.pieceAt(f, r)
                if (p != null && p.color == byColor && p.type == PieceType.KNIGHT) {
                    attackers.add(Square(f, r))
                }
            }
        }

        // King attacks
        for ((df, dr) in kingOffsets) {
            val f = target.file + df
            val r = target.rank + dr
            if (f in 0..7 && r in 0..7) {
                val p = state.pieceAt(f, r)
                if (p != null && p.color == byColor && p.type == PieceType.KING) {
                    attackers.add(Square(f, r))
                }
            }
        }

        // Diagonal sliders (Bishop / Queen)
        for ((df, dr) in bishopDirs) {
            var f = target.file + df
            var r = target.rank + dr
            while (f in 0..7 && r in 0..7) {
                val p = state.pieceAt(f, r)
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.BISHOP || p.type == PieceType.QUEEN)) {
                        attackers.add(Square(f, r))
                    }
                    break
                }
                f += df
                r += dr
            }
        }

        // Orthogonal sliders (Rook / Queen)
        for ((df, dr) in rookDirs) {
            var f = target.file + df
            var r = target.rank + dr
            while (f in 0..7 && r in 0..7) {
                val p = state.pieceAt(f, r)
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.ROOK || p.type == PieceType.QUEEN)) {
                        attackers.add(Square(f, r))
                    }
                    break
                }
                f += df
                r += dr
            }
        }

        return attackers
    }

    fun generatePseudoLegalMoves(state: BoardState, filterFrom: Square? = null): List<Move> {
        val moves = mutableListOf<Move>()
        val color = state.sideToMove

        val indices = if (filterFrom != null) listOf(filterFrom.index) else (0 until 64).toList()
        for (idx in indices) {
            val piece = state.squares[idx] ?: continue
            if (piece.color != color) continue
            val from = Square.fromIndex(idx)

            when (piece.type) {
                PieceType.PAWN -> addPawnMoves(state, from, color, moves)
                PieceType.KNIGHT -> addJumpMoves(state, from, color, knightOffsets, moves)
                PieceType.BISHOP -> addSlidingMoves(state, from, color, bishopDirs, moves)
                PieceType.ROOK -> addSlidingMoves(state, from, color, rookDirs, moves)
                PieceType.QUEEN -> addSlidingMoves(state, from, color, queenDirs, moves)
                PieceType.KING -> {
                    addJumpMoves(state, from, color, kingOffsets, moves)
                    addCastlingMoves(state, from, color, moves)
                }
            }
        }
        return moves
    }

    private fun addPawnMoves(
        state: BoardState,
        from: Square,
        color: PieceColor,
        out: MutableList<Move>
    ) {
        val dir = if (color == PieceColor.WHITE) 1 else -1
        val startRank = if (color == PieceColor.WHITE) 1 else 6
        val promoRank = if (color == PieceColor.WHITE) 7 else 0

        val oneRank = from.rank + dir
        if (oneRank in 0..7) {
            val oneAhead = Square(from.file, oneRank)
            if (state.pieceAt(oneAhead) == null) {
                if (oneRank == promoRank) {
                    for (promo in promotionChoices) {
                        out.add(Move(from, oneAhead, promo))
                    }
                } else {
                    out.add(Move(from, oneAhead))
                    val twoRank = from.rank + dir * 2
                    if (from.rank == startRank && twoRank in 0..7) {
                        val twoAhead = Square(from.file, twoRank)
                        if (state.pieceAt(twoAhead) == null) {
                            out.add(Move(from, twoAhead))
                        }
                    }
                }
            }

            // Captures & En Passant
            for (df in intArrayOf(-1, 1)) {
                val targetFile = from.file + df
                if (targetFile !in 0..7) continue
                val targetSq = Square(targetFile, oneRank)
                val targetPiece = state.pieceAt(targetSq)
                val isNormalCapture = targetPiece != null && targetPiece.color != color
                val isEnPassant = state.enPassantTarget == targetSq && targetPiece == null

                if (isNormalCapture || isEnPassant) {
                    if (oneRank == promoRank) {
                        for (promo in promotionChoices) {
                            out.add(Move(from, targetSq, promo))
                        }
                    } else {
                        out.add(Move(from, targetSq))
                    }
                }
            }
        }
    }

    private fun addJumpMoves(
        state: BoardState,
        from: Square,
        color: PieceColor,
        offsets: Array<Pair<Int, Int>>,
        out: MutableList<Move>
    ) {
        for ((df, dr) in offsets) {
            val f = from.file + df
            val r = from.rank + dr
            if (f !in 0..7 || r !in 0..7) continue
            val target = Square(f, r)
            val occ = state.pieceAt(target)
            if (occ == null || occ.color != color) {
                out.add(Move(from, target))
            }
        }
    }

    private fun addSlidingMoves(
        state: BoardState,
        from: Square,
        color: PieceColor,
        dirs: Array<Pair<Int, Int>>,
        out: MutableList<Move>
    ) {
        for ((df, dr) in dirs) {
            var f = from.file + df
            var r = from.rank + dr
            while (f in 0..7 && r in 0..7) {
                val target = Square(f, r)
                val occ = state.pieceAt(target)
                if (occ == null) {
                    out.add(Move(from, target))
                } else {
                    if (occ.color != color) {
                        out.add(Move(from, target))
                    }
                    break
                }
                f += df
                r += dr
            }
        }
    }

    private fun addCastlingMoves(
        state: BoardState,
        from: Square,
        color: PieceColor,
        out: MutableList<Move>
    ) {
        val expectedRank = if (color == PieceColor.WHITE) 0 else 7
        if (from.file != 4 || from.rank != expectedRank) return
        val enemy = color.opposite()

        // King cannot castle out of check
        if (isSquareAttacked(state, from, enemy)) return

        val canKingSide = if (color == PieceColor.WHITE) {
            state.castlingRights.whiteKingSide
        } else {
            state.castlingRights.blackKingSide
        }
        if (canKingSide) {
            val fSq = Square(5, expectedRank)
            val gSq = Square(6, expectedRank)
            val hRook = state.pieceAt(7, expectedRank)
            if (hRook?.type == PieceType.ROOK && hRook.color == color &&
                state.pieceAt(fSq) == null && state.pieceAt(gSq) == null &&
                !isSquareAttacked(state, fSq, enemy) && !isSquareAttacked(state, gSq, enemy)
            ) {
                out.add(Move(from, gSq))
            }
        }

        val canQueenSide = if (color == PieceColor.WHITE) {
            state.castlingRights.whiteQueenSide
        } else {
            state.castlingRights.blackQueenSide
        }
        if (canQueenSide) {
            val dSq = Square(3, expectedRank)
            val cSq = Square(2, expectedRank)
            val bSq = Square(1, expectedRank)
            val aRook = state.pieceAt(0, expectedRank)
            if (aRook?.type == PieceType.ROOK && aRook.color == color &&
                state.pieceAt(dSq) == null && state.pieceAt(cSq) == null && state.pieceAt(bSq) == null &&
                !isSquareAttacked(state, dSq, enemy) && !isSquareAttacked(state, cSq, enemy)
            ) {
                out.add(Move(from, cSq))
            }
        }
    }

    fun applyMove(state: BoardState, move: Move): BoardState {
        val newSquares = state.squares.toMutableList()
        val movingPiece = state.pieceAt(move.from)
            ?: throw IllegalArgumentException("No piece at ${move.from.toAlgebraic()}")

        val capturedDirect = state.pieceAt(move.to)
        val isEnPassant = movingPiece.type == PieceType.PAWN &&
            move.to == state.enPassantTarget &&
            capturedDirect == null &&
            move.from.file != move.to.file

        val isCastling = movingPiece.type == PieceType.KING &&
            kotlin.math.abs(move.to.file - move.from.file) == 2

        newSquares[move.from.index] = null

        if (isEnPassant) {
            val capturedPawnRank = move.from.rank
            newSquares[Square(move.to.file, capturedPawnRank).index] = null
        }

        if (isCastling) {
            val rank = move.from.rank
            if (move.to.file == 6) {
                val rook = newSquares[Square(7, rank).index]
                newSquares[Square(7, rank).index] = null
                newSquares[Square(5, rank).index] = rook
            } else if (move.to.file == 2) {
                val rook = newSquares[Square(0, rank).index]
                newSquares[Square(0, rank).index] = null
                newSquares[Square(3, rank).index] = rook
            }
        }

        val placedPiece = if (movingPiece.type == PieceType.PAWN && move.promotion != null) {
            Piece(move.promotion, movingPiece.color)
        } else {
            movingPiece
        }
        newSquares[move.to.index] = placedPiece

        // Update castling rights
        var wks = state.castlingRights.whiteKingSide
        var wqs = state.castlingRights.whiteQueenSide
        var bks = state.castlingRights.blackKingSide
        var bqs = state.castlingRights.blackQueenSide

        if (movingPiece.type == PieceType.KING) {
            if (movingPiece.color == PieceColor.WHITE) {
                wks = false
                wqs = false
            } else {
                bks = false
                bqs = false
            }
        }
        if (move.from == Square(0, 0) || move.to == Square(0, 0)) wqs = false
        if (move.from == Square(7, 0) || move.to == Square(7, 0)) wks = false
        if (move.from == Square(0, 7) || move.to == Square(0, 7)) bqs = false
        if (move.from == Square(7, 7) || move.to == Square(7, 7)) bks = false

        // Update En Passant target square
        val newEnPassant = if (movingPiece.type == PieceType.PAWN &&
            kotlin.math.abs(move.to.rank - move.from.rank) == 2
        ) {
            Square(move.from.file, (move.from.rank + move.to.rank) / 2)
        } else {
            null
        }

        val resetHalfmove = movingPiece.type == PieceType.PAWN || capturedDirect != null || isEnPassant
        val newHalfmove = if (resetHalfmove) 0 else state.halfmoveClock + 1
        val newFullmove = if (state.sideToMove == PieceColor.BLACK) {
            state.fullmoveNumber + 1
        } else {
            state.fullmoveNumber
        }

        return BoardState(
            squares = newSquares,
            sideToMove = state.sideToMove.opposite(),
            castlingRights = CastlingRights(wks, wqs, bks, bqs),
            enPassantTarget = newEnPassant,
            halfmoveClock = newHalfmove,
            fullmoveNumber = newFullmove
        )
    }

    fun isInsufficientMaterial(state: BoardState): Boolean {
        val whitePieces = mutableListOf<Pair<PieceType, Square>>()
        val blackPieces = mutableListOf<Pair<PieceType, Square>>()

        for (i in 0 until 64) {
            val p = state.squares[i] ?: continue
            if (p.type == PieceType.KING) continue
            val sq = Square.fromIndex(i)
            if (p.color == PieceColor.WHITE) whitePieces.add(p.type to sq)
            else blackPieces.add(p.type to sq)
        }

        if (whitePieces.isEmpty() && blackPieces.isEmpty()) return true

        val onlyWhiteMinor = whitePieces.size == 1 &&
            (whitePieces[0].first == PieceType.BISHOP || whitePieces[0].first == PieceType.KNIGHT) &&
            blackPieces.isEmpty()
        val onlyBlackMinor = blackPieces.size == 1 &&
            (blackPieces[0].first == PieceType.BISHOP || blackPieces[0].first == PieceType.KNIGHT) &&
            whitePieces.isEmpty()

        if (onlyWhiteMinor || onlyBlackMinor) return true

        // K+B vs K+B on same color squares
        if (whitePieces.size == 1 && blackPieces.size == 1 &&
            whitePieces[0].first == PieceType.BISHOP && blackPieces[0].first == PieceType.BISHOP
        ) {
            val wSq = whitePieces[0].second
            val bSq = blackPieces[0].second
            val wLight = (wSq.file + wSq.rank) % 2 != 0
            val bLight = (bSq.file + bSq.rank) % 2 != 0
            if (wLight == bLight) return true
        }

        return false
    }
}
