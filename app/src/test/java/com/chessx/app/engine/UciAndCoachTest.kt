package com.chessx.app.engine

import com.chessx.app.chess.BoardState
import com.chessx.app.chess.FenParser
import com.chessx.app.chess.PieceColor
import com.chessx.app.coach.ArabicChessCoach
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UciAndCoachTest {

    @Test
    fun parsesStockfishInfoCpAndMateLinesAccurately() {
        val cpLine = "info depth 12 seldepth 16 multipv 1 score cp 42 nodes 51200 nps 120000 pv e2e4 e7e5 g1f3"
        val parsed = UciProtocolParser.parseInfoLine(cpLine)
        assertNotNull(parsed)
        assertEquals(12, parsed!!.depth)
        assertEquals(1, parsed.multiPv)
        assertEquals(42, parsed.scoreCp)
        assertNull(parsed.mateIn)
        assertEquals(listOf("e2e4", "e7e5", "g1f3"), parsed.pvMoves)

        val mateLine = "info depth 14 multipv 2 score mate -3 pv d8h4 g2g3 h4e4"
        val parsedMate = UciProtocolParser.parseInfoLine(mateLine)
        assertNotNull(parsedMate)
        assertEquals(2, parsedMate!!.multiPv)
        assertEquals(-3, parsedMate.mateIn)
        assertNull(parsedMate.scoreCp)
    }

    @Test
    fun parsesBestMoveAndPonder() {
        val bm = UciProtocolParser.parseBestMove("bestmove g1f3 ponder b8c6")
        assertNotNull(bm)
        assertEquals("g1f3", bm!!.first)
        assertEquals("b8c6", bm.second)
    }

    @Test
    fun coachDoesNotRecommendOnOpponentTurn() {
        val board = BoardState.standard() // White to move
        val analysis = EngineAnalysis(
            fen = FenParser.STANDARD_FEN,
            sideToMove = PieceColor.WHITE,
            depth = 12,
            isFinal = true,
            bestMoveUci = "e2e4",
            scoreCpFromWhite = 35,
            mateInFromWhite = null,
            pvLine = listOf("e2e4", "e7e5", "g1f3")
        )
        // User selected Black, but it's White's turn -> must return null
        val adviceForBlack = ArabicChessCoach.buildAdvice(board, PieceColor.BLACK, analysis)
        assertNull(adviceForBlack)

        // User selected White -> must generate full 5-part Arabic advice
        val adviceForWhite = ArabicChessCoach.buildAdvice(board, PieceColor.WHITE, analysis)
        assertNotNull(adviceForWhite)
        assertEquals("e4", adviceForWhite!!.bestMoveSan)
        assertTrue(adviceForWhite.expectedReplyText.contains("e5"))
        assertTrue(adviceForWhite.followUpPlanText.contains("Nf3"))
    }
}
