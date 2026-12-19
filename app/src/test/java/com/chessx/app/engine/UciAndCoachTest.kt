package com.chessx.app.engine

import com.chessx.app.chess.BoardState
import com.chessx.app.chess.FenParser
import com.chessx.app.chess.Move
import com.chessx.app.chess.MoveGenerator
import com.chessx.app.chess.PieceColor
import com.chessx.app.coach.ArabicChessCoach
import com.chessx.app.coach.ChessXMoveClass
import com.chessx.app.coach.CoachPlayStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UciAndCoachTest {

    private class FakeTransport : UciTransport {
        val sentCommands = mutableListOf<String>()
        override fun sendCommand(command: String) {
            sentCommands.add(command)
        }
    }

    @Test
    fun parsesStockfishInfoCpMateAndBoundLinesAccurately() {
        val cpLine = "info depth 12 seldepth 16 multipv 1 score cp 42 nodes 51200 nps 120000 time 420 pv e2e4 e7e5 g1f3"
        val parsed = UciProtocolParser.parseInfoLine(cpLine)
        assertNotNull(parsed)
        assertEquals(12, parsed!!.depth)
        assertEquals(16, parsed.selDepth)
        assertEquals(1, parsed.multiPv)
        assertEquals(42, parsed.scoreCp)
        assertFalse(parsed.isBound)
        assertNull(parsed.mateIn)
        assertEquals(51200L, parsed.nodes)
        assertEquals(listOf("e2e4", "e7e5", "g1f3"), parsed.pvMoves)

        val boundLine = "info depth 13 multipv 1 score cp 60 upperbound nodes 60000 pv d2d4"
        val parsedBound = UciProtocolParser.parseInfoLine(boundLine)
        assertNotNull(parsedBound)
        assertTrue(parsedBound!!.isBound)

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
    fun coordinatorPerformsStrictUciHandshakeWithMaxStrengthAndMultiPv5() {
        val transport = FakeTransport()
        var latestStatus: EngineStatus = EngineStatus.Idle
        val coordinator = UciSessionCoordinator(
            transport = transport,
            onStatusChanged = { latestStatus = it },
            onAnalysisChanged = {}
        )

        coordinator.startHandshake(threads = 4, hashMb = 64)
        assertEquals(listOf("uci"), transport.sentCommands)

        coordinator.handleLine("id name Stockfish 16")
        coordinator.handleLine("uciok")
        assertTrue(transport.sentCommands.contains("setoption name MultiPV value 5"))
        assertTrue(transport.sentCommands.contains("setoption name Threads value 4"))
        assertTrue(transport.sentCommands.contains("setoption name Hash value 64"))
        assertTrue(transport.sentCommands.contains("setoption name UCI_LimitStrength value false"))
        assertTrue(transport.sentCommands.contains("setoption name Skill Level value 20"))
        assertTrue(transport.sentCommands.contains("setoption name Move Overhead value 10"))
        assertTrue(transport.sentCommands.contains("isready"))

        coordinator.handleLine("readyok")
        assertTrue(latestStatus is EngineStatus.Ready)
        assertEquals("Stockfish 16", (latestStatus as EngineStatus.Ready).engineName)
    }

    @Test
    fun coordinatorRejectsInvalidFenAndStaleResultsAcrossPositionChanges() {
        val transport = FakeTransport()
        val emissions = mutableListOf<EngineAnalysis?>()
        val coordinator = UciSessionCoordinator(
            transport = transport,
            onStatusChanged = {},
            onAnalysisChanged = { emissions.add(it) }
        )

        coordinator.startHandshake(2, 16)
        coordinator.handleLine("uciok")
        coordinator.handleLine("readyok")
        transport.sentCommands.clear()

        // Invalid FEN must be rejected immediately
        assertTrue(coordinator.requestAnalysis("invalid_fen", AnalysisMode.QUICK, 14, 2000).isFailure)

        val fenA = FenParser.STANDARD_FEN
        val afterE4 = MoveGenerator.applyMove(BoardState.standard(), Move.fromUci("e2e4")!!).toFen()

        // Start Position A
        assertTrue(coordinator.requestAnalysis(fenA, AnalysisMode.QUICK, 14, 2000).isSuccess)
        assertEquals(listOf("position fen $fenA", "go depth 14 movetime 2000"), transport.sentCommands)

        // Mid-search: Position changes to Position B -> must send stop BEFORE dispatching Position B
        assertTrue(coordinator.requestAnalysis(afterE4, AnalysisMode.QUICK, 14, 2000).isSuccess)
        assertEquals("stop", transport.sentCommands.last())
        assertFalse(transport.sentCommands.any { it == "position fen $afterE4" })

        // Stale info line from Position A arriving while stopping must be discarded
        emissions.clear()
        coordinator.handleLine("info depth 10 multipv 1 score cp 40 nodes 10000 pv e2e4 e7e5")
        assertTrue(emissions.isEmpty())

        // bestmove for Position A finishes stopping -> stale bestmove ignored, Position B dispatched
        coordinator.handleLine("bestmove e2e4 ponder e7e5")
        assertTrue(emissions.none { it?.positionId == fenA })
        assertTrue(transport.sentCommands.contains("position fen $afterE4"))

        // Now Position B emits MultiPV=3 lines
        coordinator.handleLine("info depth 10 multipv 1 score cp 25 nodes 25000 pv e7e5 g1f3 b8c6")
        coordinator.handleLine("info depth 10 multipv 2 score cp 15 nodes 25000 pv c7c5 g1f3 d7d6")
        coordinator.handleLine("info depth 10 multipv 3 score cp 10 nodes 25000 pv e7e6 d2d4 d7d5")
        coordinator.handleLine("bestmove e7e5 ponder g1f3")

        val finalB = emissions.lastOrNull()
        assertNotNull(finalB)
        assertEquals(afterE4, finalB!!.positionId)
        assertEquals(RecommendationStatus.FINAL, finalB.recommendationStatus)
        assertEquals(3, finalB.candidates.size)
        assertEquals("e7e5", finalB.bestMoveUci)
    }

    @Test
    fun coordinatorExplainsMoveSwitchAndTracksStabilityStatus() {
        val transport = FakeTransport()
        val emissions = mutableListOf<EngineAnalysis?>()
        val coordinator = UciSessionCoordinator(
            transport = transport,
            onStatusChanged = {},
            onAnalysisChanged = { emissions.add(it) }
        )

        coordinator.startHandshake(2, 16)
        coordinator.handleLine("uciok")
        coordinator.handleLine("readyok")

        coordinator.requestAnalysis(FenParser.STANDARD_FEN, AnalysisMode.DEEP, 18, 4000)

        // Bound line must be ignored
        coordinator.handleLine("info depth 6 multipv 1 score cp 90 upperbound nodes 4000 pv d2d4")
        assertNull(emissions.lastOrNull())

        // Stable depth 6 -> PRELIMINARY
        coordinator.handleLine("info depth 6 multipv 1 score cp 25 nodes 5000 pv d2d4 d7d5")
        val prelim = emissions.lastOrNull()
        assertNotNull(prelim)
        assertEquals(RecommendationStatus.PRELIMINARY, prelim!!.recommendationStatus)
        assertEquals("d2d4", prelim.bestMoveUci)

        // Deeper depth 10 switches to e2e4 -> UPDATED with changeReasonArabic
        coordinator.handleLine("info depth 10 multipv 1 score cp 55 nodes 35000 pv e2e4 e7e5 g1f3")
        val updated = emissions.lastOrNull()
        assertNotNull(updated)
        assertEquals(RecommendationStatus.UPDATED, updated!!.recommendationStatus)
        assertEquals("e2e4", updated.bestMoveUci)
        assertEquals("d2d4", updated.previousBestMoveUci)
        assertNotNull(updated.changeReasonArabic)
    }

    @Test
    fun validatesPrincipalVariationLegalityAndStopsAtIllegalMove() {
        val board = BoardState.standard()
        val validated = UciSessionCoordinator.validatePvLegality(
            startBoard = board,
            rawMoves = listOf("e2e4", "e7e5", "e1e8", "g1f3")
        )
        // Stops cleanly before illegal "e1e8"
        assertEquals(listOf("e2e4", "e7e5"), validated)
    }

    @Test
    fun coachRespectsTurnPositionIdMultiPv3AndDetectsSafetyWarnings() {
        val board = BoardState.standard() // White to move
        val analysis = EngineAnalysis(
            positionId = FenParser.STANDARD_FEN,
            searchId = 1L,
            sideToMove = PieceColor.WHITE,
            mode = AnalysisMode.QUICK,
            recommendationStatus = RecommendationStatus.FINAL,
            depth = 14,
            nodes = 90000L,
            nps = 180000L,
            elapsedMs = 500L,
            isFinal = true,
            candidates = listOf(
                CandidateMoveAnalysis(1, "e2e4", 35, null, 14, 90000L, listOf("e2e4", "e7e5", "g1f3")),
                CandidateMoveAnalysis(2, "d2d4", 30, null, 14, 85000L, listOf("d2d4", "d7d5")),
                CandidateMoveAnalysis(3, "g1f3", 22, null, 14, 80000L, listOf("g1f3", "d7d5"))
            )
        )

        // Stale analysis check (wrong positionId -> null)
        val afterMove = MoveGenerator.applyMove(board, Move.fromUci("e2e4")!!)
        assertNull(ArabicChessCoach.buildAdvice(afterMove, PieceColor.BLACK, analysis))

        // Opponent turn check in training mode -> null
        assertNull(ArabicChessCoach.buildAdvice(board, PieceColor.BLACK, analysis, allowAnySideForReview = false))

        // Position review mode -> allowed for any side
        assertNotNull(ArabicChessCoach.buildAdvice(board, PieceColor.BLACK, analysis, allowAnySideForReview = true))

        // White's turn -> complete Sections A–G advice
        val advice = ArabicChessCoach.buildAdvice(board, PieceColor.WHITE, analysis)
        assertNotNull(advice)
        assertEquals("e4", advice!!.bestMoveSan)
        assertEquals("e5", advice.opponentReplySan)
        assertEquals("Nf3", advice.myNextMoveSan)
        assertEquals(3, advice.candidateMoves.size)
        assertEquals(listOf("e4", "d4", "Nf3"), advice.candidateMoves.map { it.san })

        // Hanging piece safety warning check: White rook on a1 undefended and attacked by Black bishop on d4
        val hazardFen = "4k3/8/8/8/3b4/8/4P3/R3K3 w - - 0 1"
        val hazardBoard = FenParser.parse(hazardFen).getOrThrow()
        val hazardAnalysis = EngineAnalysis(
            positionId = hazardBoard.toFen(),
            searchId = 2L,
            sideToMove = PieceColor.WHITE,
            mode = AnalysisMode.QUICK,
            recommendationStatus = RecommendationStatus.FINAL,
            depth = 10,
            nodes = 12000L,
            nps = null,
            elapsedMs = 200L,
            isFinal = true,
            candidates = listOf(
                CandidateMoveAnalysis(1, "e2e3", -300, null, 10, 12000L, listOf("e2e3", "d4a1"))
            )
        )
        val hazardAdvice = ArabicChessCoach.buildAdvice(hazardBoard, PieceColor.WHITE, hazardAnalysis)
        assertNotNull(hazardAdvice)
        assertTrue(hazardAdvice!!.tacticalWarnings.isNotEmpty())
        assertTrue(hazardAdvice.hasCriticalSafetyWarning)
    }

    @Test
    fun coachMarksAllFiveCandidatesAppliesPlayStylesAndExplainsOpponentTurn() {
        val board = BoardState.standard()
        val analysis = EngineAnalysis(
            positionId = FenParser.STANDARD_FEN,
            searchId = 3L,
            sideToMove = PieceColor.WHITE,
            mode = AnalysisMode.QUICK,
            recommendationStatus = RecommendationStatus.FINAL,
            depth = 16,
            nodes = 250000L,
            nps = 320000L,
            elapsedMs = 800L,
            isFinal = true,
            candidates = listOf(
                CandidateMoveAnalysis(1, "e2e4", 40, null, 16, 250000L, listOf("e2e4", "e7e5", "g1f3")),
                CandidateMoveAnalysis(2, "d2d4", 20, null, 16, 240000L, listOf("d2d4", "d7d5")),
                CandidateMoveAnalysis(3, "g1f3", 5, null, 16, 230000L, listOf("g1f3", "d7d5")),
                CandidateMoveAnalysis(4, "c2c4", -45, null, 16, 220000L, listOf("c2c4", "e7e5")),
                CandidateMoveAnalysis(5, "f2f3", -260, null, 16, 210000L, listOf("f2f3", "e7e5"))
            )
        )

        // Opponent turn analysis allowed when allowAnySideForReview = true
        val opponentAdvice = ArabicChessCoach.buildAdvice(
            board = board,
            userColor = PieceColor.BLACK,
            analysis = analysis,
            allowAnySideForReview = true,
            playStyle = CoachPlayStyle.BALANCED
        )
        assertNotNull(opponentAdvice)
        assertTrue(opponentAdvice!!.isOpponentTurn)
        assertEquals(PieceColor.WHITE, opponentAdvice.sideToMove)
        assertEquals(5, opponentAdvice.candidateMoves.size)
        assertEquals(ChessXMoveClass.BEST, opponentAdvice.candidateMoves[0].classification)
        assertEquals(ChessXMoveClass.EXCELLENT, opponentAdvice.candidateMoves[1].classification)
        assertEquals(ChessXMoveClass.GOOD, opponentAdvice.candidateMoves[2].classification)
        assertEquals(ChessXMoveClass.INACCURACY, opponentAdvice.candidateMoves[3].classification)
        assertEquals(ChessXMoveClass.BLUNDER, opponentAdvice.candidateMoves[4].classification)
        assertTrue(opponentAdvice.candidateMoves.all { it.explanation.contains(it.classification.symbol) })

        // BLUNDER_TRAINING highlights the blunder candidate and produces a comeback plan
        val blunderTraining = ArabicChessCoach.buildAdvice(
            board = board,
            userColor = PieceColor.WHITE,
            analysis = analysis,
            allowAnySideForReview = true,
            playStyle = CoachPlayStyle.BLUNDER_TRAINING
        )
        assertNotNull(blunderTraining)
        assertNotNull(blunderTraining!!.comebackPlanText)
        assertEquals("f2f3", blunderTraining.stylePickUci)
        assertTrue(blunderTraining.candidateMoves.last().styleBadgeArabic!!.contains("بلندر"))

        // QUIET_SOLID, FAST_WIN, and BRILLIANT_HUNT all return valid advice with real #1 best move intact
        val quietAdvice = ArabicChessCoach.buildAdvice(board, PieceColor.WHITE, analysis, true, CoachPlayStyle.QUIET_SOLID)
        val fastAdvice = ArabicChessCoach.buildAdvice(board, PieceColor.WHITE, analysis, true, CoachPlayStyle.FAST_WIN)
        val brilliantHuntAdvice = ArabicChessCoach.buildAdvice(board, PieceColor.WHITE, analysis, true, CoachPlayStyle.BRILLIANT_HUNT)
        assertEquals("e4", quietAdvice!!.bestMoveSan)
        assertEquals("e4", fastAdvice!!.bestMoveSan)
        assertEquals("e4", brilliantHuntAdvice!!.bestMoveSan)
        assertTrue(quietAdvice.styleAdviceText.isNotBlank())
        assertTrue(fastAdvice.styleAdviceText.isNotBlank())
        assertTrue(brilliantHuntAdvice.styleAdviceText.isNotBlank())
    }

    @Test
    fun coordinatorPreventsDuplicateSameDepthEmissionsAndSameFenNullBlink() {
        val transport = FakeTransport()
        val emissions = mutableListOf<EngineAnalysis?>()
        val coordinator = UciSessionCoordinator(
            transport = transport,
            onStatusChanged = {},
            onAnalysisChanged = { emissions.add(it) }
        )

        coordinator.startHandshake(4, 64, multiPv = 3)
        coordinator.handleLine("uciok")
        coordinator.handleLine("readyok")

        val fen = FenParser.STANDARD_FEN
        assertTrue(coordinator.requestAnalysis(fen, AnalysisMode.QUICK, 16, 3000).isSuccess)
        emissions.clear()

        // First publish at depth 6
        coordinator.handleLine("info depth 6 multipv 1 score cp 30 nodes 5000 pv e2e4 e7e5")
        assertEquals(1, emissions.size)

        // Repeated PV1 line at SAME depth 6 must NOT spam a duplicate emission
        coordinator.handleLine("info depth 6 multipv 1 score cp 32 nodes 5500 pv e2e4 e7e5")
        assertEquals(1, emissions.size)

        // Single incomplete PV2 line must NOT flicker before batch completes
        coordinator.handleLine("info depth 6 multipv 2 score cp 20 nodes 5600 pv d2d4 d7d5")
        assertEquals(1, emissions.size)

        // Completing the full MultiPV=3 batch at depth 6 publishes cleanly once
        coordinator.handleLine("info depth 6 multipv 3 score cp 15 nodes 5700 pv g1f3 d7d5")
        assertEquals(2, emissions.size)
        assertEquals(3, emissions.last()!!.candidates.size)

        // Re-requesting the exact same FEN (e.g. deeper search) must NOT emit null that blanks arrows
        assertTrue(coordinator.requestAnalysis(fen, AnalysisMode.DEEP, 22, 8000).isSuccess)
        assertTrue(emissions.none { it == null })
    }
}
