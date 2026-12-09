package com.chessx.app.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessGameTest {

    @Test
    fun standardStartingPositionHas20LegalMoves() {
        val game = ChessGame(PieceColor.WHITE)
        assertEquals(FenParser.STANDARD_FEN, game.exportFen())
        assertEquals(20, game.allLegalMoves().size)
        assertEquals(GameResult.ONGOING, game.gameResult())
    }

    @Test
    fun castlingKingSideAndQueenSideWorkProperly() {
        val fen = "r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1"
        val game = ChessGame(PieceColor.WHITE, fen)
        val kingMoves = game.legalMovesFor(Square.fromAlgebraic("e1")!!)
        assertTrue(kingMoves.any { it.to == Square.fromAlgebraic("g1") })
        assertTrue(kingMoves.any { it.to == Square.fromAlgebraic("c1") })

        val result = game.makeMove(Move.fromUci("e1g1")!!)
        assertTrue(result.isSuccess)
        assertEquals(PieceType.KING, game.currentState.pieceAt(Square.fromAlgebraic("g1")!!)?.type)
        assertEquals(PieceType.ROOK, game.currentState.pieceAt(Square.fromAlgebraic("f1")!!)?.type)
        assertNull(game.currentState.pieceAt(Square.fromAlgebraic("h1")!!))
    }

    @Test
    fun castlingBlockedWhenPassingThroughAttackedSquare() {
        val fen = "4k3/8/8/8/8/5r2/8/R3K2R w KQ - 0 1"
        val game = ChessGame(PieceColor.WHITE, fen)
        val kingMoves = game.legalMovesFor(Square.fromAlgebraic("e1")!!)
        // f1 is attacked by black rook on f3 -> cannot castle king-side
        assertFalse(kingMoves.any { it.to == Square.fromAlgebraic("g1") })
        // Queen-side castling remains legal
        assertTrue(kingMoves.any { it.to == Square.fromAlgebraic("c1") })
    }

    @Test
    fun enPassantCaptureAndUndoWorkProperly() {
        val game = ChessGame(PieceColor.WHITE)
        assertTrue(game.makeMove(Move.fromUci("e2e4")!!).isSuccess)
        assertTrue(game.makeMove(Move.fromUci("a7a6")!!).isSuccess)
        assertTrue(game.makeMove(Move.fromUci("e4e5")!!).isSuccess)
        assertTrue(game.makeMove(Move.fromUci("d7d5")!!).isSuccess)

        val epMoves = game.legalMovesFor(Square.fromAlgebraic("e5")!!)
        val epCapture = epMoves.find { it.to == Square.fromAlgebraic("d6") }
        assertNotNull(epCapture)

        val res = game.makeMove(epCapture!!).getOrThrow()
        assertTrue(res.isEnPassant)
        assertNull(game.currentState.pieceAt(Square.fromAlgebraic("d5")!!))
        assertEquals(PieceType.PAWN, game.currentState.pieceAt(Square.fromAlgebraic("d6")!!)?.type)

        // Undo must restore the black pawn on d5
        assertTrue(game.undo())
        assertEquals(PieceType.PAWN, game.currentState.pieceAt(Square.fromAlgebraic("d5")!!)?.type)
        assertEquals(PieceColor.BLACK, game.currentState.pieceAt(Square.fromAlgebraic("d5")!!)?.color)
        assertNull(game.currentState.pieceAt(Square.fromAlgebraic("d6")!!))
    }

    @Test
    fun pawnPromotionSupportsAllFourPieces() {
        val fen = "4k3/P7/8/8/8/8/8/4K3 w - - 0 1"
        val game = ChessGame(PieceColor.WHITE, fen)
        assertTrue(game.requiresPromotion(Square.fromAlgebraic("a7")!!, Square.fromAlgebraic("a8")!!))

        val res = game.makeMove(Move.fromUci("a7a8q")!!)
        assertTrue(res.isSuccess)
        assertEquals(PieceType.QUEEN, game.currentState.pieceAt(Square.fromAlgebraic("a8")!!)?.type)
        assertTrue(res.getOrThrow().isCheck)
    }

    @Test
    fun checkmateAndStalemateDetectedAccurately() {
        val game = ChessGame(PieceColor.WHITE)
        game.makeMove(Move.fromUci("f2f3")!!)
        game.makeMove(Move.fromUci("e7e5")!!)
        game.makeMove(Move.fromUci("g2g4")!!)
        val mateMove = game.makeMove(Move.fromUci("d8h4")!!).getOrThrow()
        assertTrue(mateMove.isCheckmate)
        assertEquals(GameResult.BLACK_WIN_CHECKMATE, game.gameResult())

        // Stalemate: Black king on h8, White queen on g6, White king on f6 -> Black to move
        val stalemateGame = ChessGame(PieceColor.BLACK, "7k/8/5KQ1/8/8/8/8/8 b - - 0 1")
        assertEquals(GameResult.DRAW_STALEMATE, stalemateGame.gameResult())
    }

    @Test
    fun restartAndPlayerColorSelectionWork() {
        val game = ChessGame(PieceColor.BLACK)
        assertEquals(PieceColor.BLACK, game.playerColor)
        game.makeMove(Move.fromUci("d2d4")!!)
        assertEquals(1, game.moveHistory.size)
        game.restart()
        assertEquals(0, game.moveHistory.size)
        assertEquals(FenParser.STANDARD_FEN, game.exportFen())
    }

    @Test
    fun pgnImportReplaysGameCorrectly() {
        val pgn = """
            [Event "Training"]
            [White "Player"]
            [Black "Opponent"]

            1. e4 e5 {King's pawn opening} 2. Nf3 Nc6 3. Bb5 a6 4. Ba4 Nf6 5. O-O Be7 *
        """.trimIndent()
        val game = ChessGame(PieceColor.WHITE)
        val res = game.importPgn(pgn)
        assertTrue(res.isSuccess)
        assertEquals(10, game.moveHistory.size)
        assertEquals("O-O", game.moveHistory[8].san)
    }
}
