package com.chessx.app.chess

object PgnParser {

    data class ParsedPgn(
        val initialFen: String,
        val moves: List<Move>,
        val finalState: BoardState
    )

    fun parse(rawPgn: String): Result<ParsedPgn> {
        val text = rawPgn.trim()
        if (text.isEmpty()) {
            return Result.failure(IllegalArgumentException("نص PGN فارغ"))
        }

        // Extract optional [FEN "..."] header
        val fenRegex = Regex("""\[FEN\s+"([^"]+)"\]""")
        val initialFen = fenRegex.find(text)?.groupValues?.get(1) ?: FenParser.STANDARD_FEN

        val startState = FenParser.parse(initialFen).getOrElse {
            return Result.failure(it)
        }

        // Remove header tags [Key "Value"]
        var movetext = text.replace(Regex("""\[[^\]]*\]"""), " ")
        // Remove brace comments {...}
        movetext = movetext.replace(Regex("""\{[^}]*\}"""), " ")
        // Remove semicolon comments to end of line
        movetext = movetext.replace(Regex(""";[^\n]*"""), " ")
        // Remove nested variations (...) iteratively
        while (movetext.contains('(')) {
            val next = movetext.replace(Regex("""\([^()]*\)"""), " ")
            if (next == movetext) break
            movetext = next
        }

        val tokens = movetext.split(Regex("\\s+")).filter { it.isNotBlank() }
        val resultMarkers = setOf("1-0", "0-1", "1/2-1/2", "*")

        var currentState = startState
        val parsedMoves = mutableListOf<Move>()

        for (rawToken in tokens) {
            if (rawToken in resultMarkers) break
            if (rawToken.startsWith("$")) continue // NAG like $1
            if (Regex("""^\d+\.+$""").matches(rawToken)) continue // Move number like 1. or 1...

            // Strip leading move number attached to move (e.g. "1.e4" or "12...Nf6")
            val token = rawToken.replace(Regex("""^\d+\.+"""), "")
            if (token.isBlank() || token in resultMarkers) continue

            val matched = matchSanMove(currentState, token)
                ?: return Result.failure(IllegalArgumentException("تعذّر فهم النقلة '$token' في PGN"))

            parsedMoves.add(matched)
            currentState = MoveGenerator.applyMove(currentState, matched)
        }

        return Result.success(ParsedPgn(initialFen, parsedMoves, currentState))
    }

    private fun matchSanMove(state: BoardState, rawSan: String): Move? {
        val clean = rawSan
            .replace("+", "")
            .replace("#", "")
            .replace("!", "")
            .replace("?", "")
            .trim()

        val legalMoves = MoveGenerator.generateLegalMoves(state)

        // Direct UCI fallback just in case
        Move.fromUci(clean)?.let { uciMove ->
            legalMoves.find { it == uciMove }?.let { return it }
        }

        // Castling (handle O-O or 0-0)
        val normalizedCastle = clean.replace('0', 'O').uppercase()
        if (normalizedCastle == "O-O") {
            val rank = if (state.sideToMove == PieceColor.WHITE) 0 else 7
            return legalMoves.find {
                state.pieceAt(it.from)?.type == PieceType.KING &&
                    it.from == Square(4, rank) &&
                    it.to == Square(6, rank)
            }
        }
        if (normalizedCastle == "O-O-O") {
            val rank = if (state.sideToMove == PieceColor.WHITE) 0 else 7
            return legalMoves.find {
                state.pieceAt(it.from)?.type == PieceType.KING &&
                    it.from == Square(4, rank) &&
                    it.to == Square(2, rank)
            }
        }

        var working = clean
        var promoType: PieceType? = null
        val eqIdx = working.indexOf('=')
        if (eqIdx != -1 && eqIdx + 1 < working.length) {
            promoType = PieceType.fromChar(working[eqIdx + 1]) ?: return null
            working = working.substring(0, eqIdx)
        } else if (working.length >= 3 && working.last().uppercaseChar() in setOf('Q', 'R', 'B', 'N') &&
            working[working.length - 2].isDigit()
        ) {
            // Handles e8Q without '='
            promoType = PieceType.fromChar(working.last())
            working = working.dropLast(1)
        }

        working = working.replace("x", "")
        if (working.length < 2) return null

        val targetStr = working.takeLast(2)
        val targetSquare = Square.fromAlgebraic(targetStr) ?: return null
        val prefix = working.dropLast(2)

        val pieceType: PieceType
        val disambig: String
        if (prefix.isNotEmpty() && prefix[0] in charArrayOf('K', 'Q', 'R', 'B', 'N')) {
            pieceType = PieceType.fromChar(prefix[0]) ?: return null
            disambig = prefix.drop(1)
        } else {
            pieceType = PieceType.PAWN
            disambig = prefix
        }

        val candidates = legalMoves.filter { move ->
            val p = state.pieceAt(move.from) ?: return@filter false
            p.type == pieceType &&
                move.to == targetSquare &&
                move.promotion == promoType
        }

        if (candidates.isEmpty()) return null
        if (candidates.size == 1 && disambig.isEmpty()) return candidates.first()

        var disambigFile: Int? = null
        var disambigRank: Int? = null
        for (ch in disambig) {
            if (ch in 'a'..'h') disambigFile = ch - 'a'
            else if (ch in '1'..'8') disambigRank = ch - '1'
        }

        return candidates.firstOrNull { move ->
            (disambigFile == null || move.from.file == disambigFile) &&
                (disambigRank == null || move.from.rank == disambigRank)
        }
    }
}
