package com.chessx.app.data

import com.chessx.app.chess.FenParser
import com.chessx.app.chess.Move
import com.chessx.app.chess.MoveGenerator
import com.chessx.app.chess.SanFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PuzzleRepositoryTest {

    @Test
    fun allBuiltInPuzzlesHaveValidFenAndStrictlyLegalSolutionSequences() {
        val puzzles = PuzzleRepository.builtInPuzzles()
        assertTrue(puzzles.size >= 5)

        for (puzzle in puzzles) {
            val boardParsed = FenParser.parse(puzzle.fen)
            assertTrue("Invalid FEN in puzzle ${puzzle.id}: ${puzzle.fen}", boardParsed.isSuccess)
            var board = boardParsed.getOrThrow()
            assertEquals("Side mismatch in puzzle ${puzzle.id}", puzzle.sideToMove, board.sideToMove)
            assertTrue("Empty solution in puzzle ${puzzle.id}", puzzle.solutionUcis.isNotEmpty())
            assertEquals(puzzle.solutionUcis.size, puzzle.solutionSans.size)

            for (i in puzzle.solutionUcis.indices) {
                val uci = puzzle.solutionUcis[i]
                val expectedSan = puzzle.solutionSans[i]
                val move = Move.fromUci(uci)
                assertTrue("Bad UCI '$uci' in ${puzzle.id}", move != null)
                val legal = MoveGenerator.generateLegalMoves(board).firstOrNull { it == move }
                assertTrue("Illegal move '$uci' at step $i in ${puzzle.id}", legal != null)
                val actualSan = SanFormatter.toSan(board, legal!!)
                assertEquals("SAN mismatch at step $i in ${puzzle.id}", expectedSan, actualSan)
                board = MoveGenerator.applyMove(board, legal)
            }
        }
    }

    @Test
    fun parseAndValidateSolutionAcceptsSanUciAndRejectsIllegalMoves() {
        val fen = "3r2k1/5ppp/8/8/8/8/4QPPP/4R1K1 w - - 0 1"

        val uciRes = PuzzleRepository.parseAndValidateSolution(fen, "e2e8 d8e8 e1e8")
        assertTrue(uciRes.isSuccess)
        assertEquals(listOf("e2e8", "d8e8", "e1e8"), uciRes.getOrThrow().first)
        assertEquals(listOf("Qe8+", "Rxe8", "Rxe8#"), uciRes.getOrThrow().second)

        val sanRes = PuzzleRepository.parseAndValidateSolution(fen, "1. Qe8+ Rxe8 2. Rxe8#")
        assertTrue(sanRes.isSuccess)
        assertEquals(listOf("e2e8", "d8e8", "e1e8"), sanRes.getOrThrow().first)

        // e1e8 is genuinely illegal: White's own Queen on e2 blocks the Rook on e1
        val illegalRes = PuzzleRepository.parseAndValidateSolution(fen, "e1e8 d8e8")
        assertTrue(illegalRes.isFailure)

        val emptyRes = PuzzleRepository.parseAndValidateSolution(fen, "   ")
        assertTrue(emptyRes.isFailure)
    }
}
