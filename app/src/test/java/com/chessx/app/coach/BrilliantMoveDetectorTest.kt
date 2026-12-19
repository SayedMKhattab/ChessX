package com.chessx.app.coach

import com.chessx.app.chess.BoardState
import com.chessx.app.chess.FenParser
import com.chessx.app.chess.Move
import com.chessx.app.chess.MoveGenerator
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.engine.AnalysisMode
import com.chessx.app.engine.CandidateMoveAnalysis
import com.chessx.app.engine.EngineAnalysis
import com.chessx.app.engine.RecommendationStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrilliantMoveDetectorTest {

    private fun makeAnalysis(
        fen: String,
        sideToMove: PieceColor,
        depth: Int = 14,
        isFinal: Boolean = true,
        candidates: List<CandidateMoveAnalysis>
    ): EngineAnalysis {
        return EngineAnalysis(
            positionId = fen,
            searchId = 1L,
            sideToMove = sideToMove,
            mode = AnalysisMode.REVIEW,
            recommendationStatus = if (isFinal) RecommendationStatus.FINAL else RecommendationStatus.UPDATED,
            depth = depth,
            nodes = 150_000L,
            nps = 250_000L,
            elapsedMs = 600L,
            isFinal = isFinal,
            candidates = candidates
        )
    }

    @Test
    fun detectsSoundPieceSacrificeAsBrilliantWithFullArabicExplanation() {
        // Classic Greek Gift setup: White plays Bxh7+ sacrificing the Bishop for a decisive attack
        val fenBefore = "r1bq1rk1/ppp2ppp/2n1pn2/3p4/3P4/2NBPN2/PPP2PPP/R1BQK2R w KQ - 0 8"
        val boardBefore = FenParser.parse(fenBefore).getOrThrow()
        val sacMove = Move.fromUci("d3h7")!!
        val boardAfter = MoveGenerator.applyMove(boardBefore, sacMove)
        val fenAfter = boardAfter.toFen()

        val preAnalysis = makeAnalysis(
            fen = fenBefore,
            sideToMove = PieceColor.WHITE,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "d3h7", 360, null, 14, 150_000L, listOf("d3h7", "g8h7", "f3g5", "h7g8", "d1h5")),
                CandidateMoveAnalysis(2, "e1g1", 40, null, 14, 140_000L, listOf("e1g1", "c6b4")),
                CandidateMoveAnalysis(3, "h2h3", 15, null, 14, 130_000L, listOf("h2h3", "e6e5"))
            )
        )
        val postAnalysis = makeAnalysis(
            fen = fenAfter,
            sideToMove = PieceColor.BLACK,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "g8h7", 365, null, 14, 160_000L, listOf("g8h7", "f3g5", "h7g8", "d1h5")),
                CandidateMoveAnalysis(2, "g8h8", 480, null, 14, 150_000L, listOf("g8h8", "f3g5"))
            )
        )

        val record = BrilliantMoveDetector.evaluateMove(
            boardBefore = boardBefore,
            playedMove = sacMove,
            preAnalysis = preAnalysis,
            postAnalysis = postAnalysis
        )

        assertEquals(ChessXMoveClass.BRILLIANT, record.classification)
        assertEquals(BrilliantReasonType.SOUND_SACRIFICE, record.reasonType)
        assertEquals(PieceType.BISHOP, record.sacrificedPiece)
        assertEquals("Kxh7", record.opponentBestReplySan)
        assertTrue(record.tacticalContinuationSan.contains("Bxh7+"))
        assertTrue(record.tacticalContinuationSan.contains("Ng5+"))
        assertTrue(record.whyExceptionalArabic.contains("تضحية سليمة"))
        assertFalse(record.needsDeeperAnalysis)
    }

    @Test
    fun rejectsUnsoundSacrificeAsBlunderAndNeverMarksBrilliant() {
        // White dumps Bishop on f5 where Black's e6 pawn simply takes it cleanly for free
        val fenBefore = "r1bq1rk1/ppp2ppp/2n1pn2/3p4/3P4/2NBPN2/PPP2PPP/R1BQK2R w KQ - 0 8"
        val boardBefore = FenParser.parse(fenBefore).getOrThrow()
        val blunderSac = Move.fromUci("d3f5")!!
        val boardAfter = MoveGenerator.applyMove(boardBefore, blunderSac)
        val fenAfter = boardAfter.toFen()

        val preAnalysis = makeAnalysis(
            fen = fenBefore,
            sideToMove = PieceColor.WHITE,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "e1g1", 40, null, 14, 120_000L, listOf("e1g1", "f8e8")),
                CandidateMoveAnalysis(2, "h2h3", 18, null, 14, 110_000L, listOf("h2h3", "c6b4")),
                CandidateMoveAnalysis(3, "d3b5", 5, null, 14, 100_000L, listOf("d3b5", "c8d7"))
            )
        )
        val postAnalysis = makeAnalysis(
            fen = fenAfter,
            sideToMove = PieceColor.BLACK,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "e6f5", -290, null, 14, 120_000L, listOf("e6f5", "e1g1", "c6e7"))
            )
        )

        val record = BrilliantMoveDetector.evaluateMove(
            boardBefore = boardBefore,
            playedMove = blunderSac,
            preAnalysis = preAnalysis,
            postAnalysis = postAnalysis
        )

        assertNotEquals(ChessXMoveClass.BRILLIANT, record.classification)
        assertEquals(ChessXMoveClass.BLUNDER, record.classification)
        assertNull(record.sacrificedPiece)
    }

    @Test
    fun classifiesOrdinaryEngineBestMoveAsBestAndNotBrilliant() {
        // 1. e4 opening best move must NEVER be classified as Brilliant
        val startBoard = BoardState.standard()
        val e4 = Move.fromUci("e2e4")!!
        val afterE4 = MoveGenerator.applyMove(startBoard, e4)

        val preOpen = makeAnalysis(
            fen = startBoard.toFen(),
            sideToMove = PieceColor.WHITE,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "e2e4", 35, null, 14, 100_000L, listOf("e2e4", "e7e5", "g1f3")),
                CandidateMoveAnalysis(2, "d2d4", 30, null, 14, 90_000L, listOf("d2d4", "d7d5")),
                CandidateMoveAnalysis(3, "g1f3", 22, null, 14, 80_000L, listOf("g1f3", "d7d5"))
            )
        )
        val postOpen = makeAnalysis(
            fen = afterE4.toFen(),
            sideToMove = PieceColor.BLACK,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "e7e5", 32, null, 14, 100_000L, listOf("e7e5", "g1f3", "b8c6"))
            )
        )

        val openRec = BrilliantMoveDetector.evaluateMove(startBoard, e4, preOpen, postOpen)
        assertEquals(ChessXMoveClass.BEST, openRec.classification)

        // Later middlegame routine developing best move with tiny gap over alternatives -> BEST, not Brilliant
        val midFen = "r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/3P1N2/PPP2PPP/RNBQ1RK1 w kq - 4 6"
        val midBoard = FenParser.parse(midFen).getOrThrow()
        val bg5 = Move.fromUci("c1g5")!!
        val afterBg5 = MoveGenerator.applyMove(midBoard, bg5)

        val preMid = makeAnalysis(
            fen = midFen,
            sideToMove = PieceColor.WHITE,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "c1g5", 45, null, 14, 110_000L, listOf("c1g5", "h7h6", "g5h4")),
                CandidateMoveAnalysis(2, "b1c3", 25, null, 14, 100_000L, listOf("b1c3", "d7d6")),
                CandidateMoveAnalysis(3, "c2c3", 20, null, 14, 95_000L, listOf("c2c3", "d7d6"))
            )
        )
        val postMid = makeAnalysis(
            fen = afterBg5.toFen(),
            sideToMove = PieceColor.BLACK,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "h7h6", 44, null, 14, 110_000L, listOf("h7h6", "g5h4", "d7d6"))
            )
        )

        val midRec = BrilliantMoveDetector.evaluateMove(midBoard, bg5, preMid, postMid)
        assertEquals(ChessXMoveClass.BEST, midRec.classification)
    }

    @Test
    fun detectsDifficultTacticalCombinationWithoutDirectPieceSacrifice() {
        // White plays c3d5 (Nd5) forking Rook on b6, Queen on f6, and Bishop on e7 without hanging
        val fenBefore = "4k3/pp1pbppp/1r3q2/8/8/2N5/PP3PPP/4R1K1 w - - 0 22"
        val boardBefore = FenParser.parse(fenBefore).getOrThrow()
        val nd5 = Move.fromUci("c3d5")!!
        val boardAfter = MoveGenerator.applyMove(boardBefore, nd5)

        val preAnalysis = makeAnalysis(
            fen = fenBefore,
            sideToMove = PieceColor.WHITE,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "c3d5", 450, null, 14, 150_000L, listOf("c3d5", "f6d6", "d5e7", "d6e7")),
                CandidateMoveAnalysis(2, "e1e2", 40, null, 14, 130_000L, listOf("e1e2", "b6e6")),
                CandidateMoveAnalysis(3, "g2g3", 25, null, 14, 120_000L, listOf("g2g3", "f6d6"))
            )
        )
        val postAnalysis = makeAnalysis(
            fen = boardAfter.toFen(),
            sideToMove = PieceColor.BLACK,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "f6d6", 460, null, 14, 150_000L, listOf("f6d6", "d5e7", "d6e7", "e1e7", "e8e7"))
            )
        )

        val record = BrilliantMoveDetector.evaluateMove(boardBefore, nd5, preAnalysis, postAnalysis)
        assertEquals(ChessXMoveClass.BRILLIANT, record.classification)
        assertEquals(BrilliantReasonType.TACTICAL_COMBINATION, record.reasonType)
        assertNull(record.sacrificedPiece)
    }

    @Test
    fun detectsQuietMoveCreatingUnavoidableThreat() {
        // Quiet queen repositioning b3e3 (no capture, no check) creating unstoppable back-rank mate threat
        val fenBefore = "1r4k1/p1q2ppp/8/8/8/1Q4P1/P4P1P/4R1K1 w - - 0 30"
        val boardBefore = FenParser.parse(fenBefore).getOrThrow()
        val qe3 = Move.fromUci("b3e3")!!
        val boardAfter = MoveGenerator.applyMove(boardBefore, qe3)

        val preAnalysis = makeAnalysis(
            fen = fenBefore,
            sideToMove = PieceColor.WHITE,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "b3e3", 520, null, 14, 150_000L, listOf("b3e3", "g8f8", "e1e8")),
                CandidateMoveAnalysis(2, "e1d1", 40, null, 14, 130_000L, listOf("e1d1", "h7h6"))
            )
        )
        val postAnalysis = makeAnalysis(
            fen = boardAfter.toFen(),
            sideToMove = PieceColor.BLACK,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "g8f8", 530, null, 14, 150_000L, listOf("g8f8", "e3a3", "f8g8"))
            )
        )

        val record = BrilliantMoveDetector.evaluateMove(boardBefore, qe3, preAnalysis, postAnalysis)
        assertEquals(ChessXMoveClass.BRILLIANT, record.classification)
        assertEquals(BrilliantReasonType.QUIET_UNAVOIDABLE_THREAT, record.reasonType)
    }

    @Test
    fun detectsExceptionalDefensiveOnlyMoveSavingLostPosition() {
        // White King on g1 is in check from Black Rook on b1; Rd1 (d3d1) is the only saving defense
        val fenBefore = "6k1/5ppp/8/8/8/3R4/4QPPP/1r4K1 w - - 0 35"
        val boardBefore = FenParser.parse(fenBefore).getOrThrow()
        val rd1 = Move.fromUci("d3d1")!!
        val boardAfter = MoveGenerator.applyMove(boardBefore, rd1)

        val preAnalysis = makeAnalysis(
            fen = fenBefore,
            sideToMove = PieceColor.WHITE,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "d3d1", 0, null, 14, 150_000L, listOf("d3d1", "b1d1", "e2d1")),
                CandidateMoveAnalysis(2, "e2f1", -350, null, 14, 140_000L, listOf("e2f1", "b1f1"))
            )
        )
        val postAnalysis = makeAnalysis(
            fen = boardAfter.toFen(),
            sideToMove = PieceColor.BLACK,
            depth = 14,
            candidates = listOf(
                CandidateMoveAnalysis(1, "b1d1", 0, null, 14, 150_000L, listOf("b1d1", "e2d1", "h7h6"))
            )
        )

        val record = BrilliantMoveDetector.evaluateMove(boardBefore, rd1, preAnalysis, postAnalysis)
        assertEquals(ChessXMoveClass.BRILLIANT, record.classification)
        assertEquals(BrilliantReasonType.EXCEPTIONAL_DEFENSE, record.reasonType)
    }

    @Test
    fun returnsNeedsDeeperWhenStockfishDepthOrAnalysisIsInsufficient() {
        val board = BoardState.standard()
        val e4 = Move.fromUci("e2e4")!!
        val afterE4 = MoveGenerator.applyMove(board, e4)

        val shallowPre = makeAnalysis(
            fen = board.toFen(),
            sideToMove = PieceColor.WHITE,
            depth = 6, // Below default minVerificationDepth = 10
            candidates = listOf(
                CandidateMoveAnalysis(1, "e2e4", 35, null, 6, 4000L, listOf("e2e4"))
            )
        )
        val deepPost = makeAnalysis(
            fen = afterE4.toFen(),
            sideToMove = PieceColor.BLACK,
            depth = 12,
            candidates = listOf(
                CandidateMoveAnalysis(1, "e7e5", 30, null, 12, 80_000L, listOf("e7e5"))
            )
        )

        val recShallow = BrilliantMoveDetector.evaluateMove(
            boardBefore = board,
            playedMove = e4,
            preAnalysis = shallowPre,
            postAnalysis = deepPost,
            thresholds = MoveClassificationThresholds(minVerificationDepth = 10)
        )
        assertEquals(ChessXMoveClass.NEEDS_DEEPER, recShallow.classification)
        assertTrue(recShallow.needsDeeperAnalysis)
        assertTrue(recShallow.whyExceptionalArabic.contains("يحتاج تحليل أعمق"))

        val recNullPost = BrilliantMoveDetector.evaluateMove(
            boardBefore = board,
            playedMove = e4,
            preAnalysis = makeAnalysis(
                fen = board.toFen(),
                sideToMove = PieceColor.WHITE,
                depth = 12,
                candidates = listOf(CandidateMoveAnalysis(1, "e2e4", 35, null, 12, 80_000L, listOf("e2e4")))
            ),
            postAnalysis = null
        )
        assertEquals(ChessXMoveClass.NEEDS_DEEPER, recNullPost.classification)
        assertTrue(recNullPost.needsDeeperAnalysis)
    }

    @Test
    fun respectsChessXClassificationTiersAndConfigurableThresholds() {
        val midFen = "r1bqk2r/pppp1ppp/2n2n2/2b1p3/2B1P3/3P1N2/PPP2PPP/RNBQ1RK1 w kq - 4 6"
        val boardBefore = FenParser.parse(midFen).getOrThrow()
        val played = Move.fromUci("a2a3")!!
        val boardAfter = MoveGenerator.applyMove(boardBefore, played)

        val pre = makeAnalysis(
            fen = midFen,
            sideToMove = PieceColor.WHITE,
            depth = 12,
            candidates = listOf(
                CandidateMoveAnalysis(1, "c1g5", 100, null, 12, 90_000L, listOf("c1g5", "h7h6")),
                CandidateMoveAnalysis(2, "a2a3", 45, null, 12, 85_000L, listOf("a2a3", "d7d6"))
            )
        )
        val post = makeAnalysis(
            fen = boardAfter.toFen(),
            sideToMove = PieceColor.BLACK,
            depth = 12,
            candidates = listOf(
                CandidateMoveAnalysis(1, "d7d6", 45, null, 12, 90_000L, listOf("d7d6", "b1c3"))
            )
        )

        // With cpLoss = 55: default thresholds (inaccuracy = 50, mistake = 120) -> INACCURACY
        val defaultRec = BrilliantMoveDetector.evaluateMove(
            boardBefore = boardBefore,
            playedMove = played,
            preAnalysis = pre,
            postAnalysis = post,
            thresholds = MoveClassificationThresholds(inaccuracyThresholdCp = 50, mistakeThresholdCp = 120)
        )
        assertEquals(ChessXMoveClass.INACCURACY, defaultRec.classification)
        assertEquals(55, defaultRec.cpLoss)

        // With stricter thresholds (inaccuracy = 30, mistake = 50) -> MISTAKE
        val strictRec = BrilliantMoveDetector.evaluateMove(
            boardBefore = boardBefore,
            playedMove = played,
            preAnalysis = pre,
            postAnalysis = post,
            thresholds = MoveClassificationThresholds(inaccuracyThresholdCp = 30, mistakeThresholdCp = 50, blunderThresholdCp = 200)
        )
        assertEquals(ChessXMoveClass.MISTAKE, strictRec.classification)
    }

    @Test
    fun pgnReviewEngineAnalyzesBothWhiteAndBlackAndFindsBlackBrilliantMove() = runBlocking {
        val startFen = "r1bq1rk1/ppp2ppp/2nbpn2/3p4/3P4/2NBP3/PPP1NPPP/R1BQK2R w KQ - 0 8"
        val pgn = """
            [FEN "$startFen"]
            1. O-O Bxh2+ 2. Kxh2 Ng4+
        """.trimIndent()

        val board0 = FenParser.parse(startFen).getOrThrow()
        val board1 = MoveGenerator.applyMove(board0, Move.fromUci("e1g1")!!) // 1. O-O
        val board2 = MoveGenerator.applyMove(board1, Move.fromUci("d6h2")!!) // 1... Bxh2+
        val board3 = MoveGenerator.applyMove(board2, Move.fromUci("g1h2")!!) // 2. Kxh2
        val board4 = MoveGenerator.applyMove(board3, Move.fromUci("f6g4")!!) // 2... Ng4+

        val fakeAnalyses = mapOf(
            board0.toFen() to makeAnalysis(
                fen = board0.toFen(),
                sideToMove = PieceColor.WHITE,
                depth = 14,
                candidates = listOf(
                    CandidateMoveAnalysis(1, "e1g1", 20, null, 14, 90_000L, listOf("e1g1", "e6e5")),
                    CandidateMoveAnalysis(2, "a2a3", 10, null, 14, 85_000L, listOf("a2a3", "e6e5"))
                )
            ),
            board1.toFen() to makeAnalysis(
                fen = board1.toFen(),
                sideToMove = PieceColor.BLACK,
                depth = 14,
                candidates = listOf(
                    CandidateMoveAnalysis(1, "d6h2", -370, null, 14, 160_000L, listOf("d6h2", "g1h2", "f6g4", "h2g1", "d8h4")),
                    CandidateMoveAnalysis(2, "e6e5", -40, null, 14, 140_000L, listOf("e6e5", "d4e5"))
                )
            ),
            board2.toFen() to makeAnalysis(
                fen = board2.toFen(),
                sideToMove = PieceColor.WHITE,
                depth = 14,
                candidates = listOf(
                    CandidateMoveAnalysis(1, "g1h2", -380, null, 14, 160_000L, listOf("g1h2", "f6g4", "h2g1", "d8h4"))
                )
            ),
            board3.toFen() to makeAnalysis(
                fen = board3.toFen(),
                sideToMove = PieceColor.BLACK,
                depth = 14,
                candidates = listOf(
                    CandidateMoveAnalysis(1, "f6g4", -390, null, 14, 160_000L, listOf("f6g4", "h2g1", "d8h4"))
                )
            ),
            board4.toFen() to makeAnalysis(
                fen = board4.toFen(),
                sideToMove = PieceColor.WHITE,
                depth = 14,
                candidates = listOf(
                    CandidateMoveAnalysis(1, "h2g1", -400, null, 14, 160_000L, listOf("h2g1", "d8h4"))
                )
            )
        )

        val result = PgnBrilliantReviewEngine.analyzePgnGame(
            rawPgn = pgn,
            thresholds = MoveClassificationThresholds(minVerificationDepth = 10),
            evaluateFen = { fen -> fakeAnalyses[fen] }
        )

        assertTrue(result.isSuccess)
        val report = result.getOrThrow()
        assertEquals(4, report.moveEvaluations.size)
        assertEquals(PieceColor.WHITE, report.moveEvaluations[0].moverColor)
        assertEquals(PieceColor.BLACK, report.moveEvaluations[1].moverColor)
        assertEquals(1, report.brilliantMoves.size)
        val blackBrilliant = report.brilliantMoves.first()
        assertEquals(PieceColor.BLACK, blackBrilliant.moverColor)
        assertEquals("Bxh2+", blackBrilliant.moveSan)
        assertEquals(PieceType.BISHOP, blackBrilliant.sacrificedPiece)
        assertEquals("Kxh2", blackBrilliant.opponentBestReplySan)
        assertEquals(1, report.blackSummary[ChessXMoveClass.BRILLIANT])
        assertFalse(report.hasInsufficientAnalysis)
    }

    @Test
    fun allowPreliminaryForNonBrilliantNeverAwardsBrilliantPrematurely() {
        val fenBefore = "r1bq1rk1/ppp2ppp/2n1pn2/3p4/3P4/2NBPN2/PPP2PPP/R1BQK2R w KQ - 0 8"
        val boardBefore = FenParser.parse(fenBefore).getOrThrow()
        val sacMove = Move.fromUci("d3h7")!!
        val boardAfter = MoveGenerator.applyMove(boardBefore, sacMove)

        val prelimPre = makeAnalysis(
            fen = fenBefore,
            sideToMove = PieceColor.WHITE,
            depth = 7,
            isFinal = false,
            candidates = listOf(
                CandidateMoveAnalysis(1, "d3h7", 360, null, 7, 25_000L, listOf("d3h7", "g8h7", "f3g5")),
                CandidateMoveAnalysis(2, "e1g1", 40, null, 7, 22_000L, listOf("e1g1", "c6b4"))
            )
        )
        val prelimPost = makeAnalysis(
            fen = boardAfter.toFen(),
            sideToMove = PieceColor.BLACK,
            depth = 7,
            isFinal = false,
            candidates = listOf(
                CandidateMoveAnalysis(1, "g8h7", 365, null, 7, 25_000L, listOf("g8h7", "f3g5"))
            )
        )

        val sacRecord = BrilliantMoveDetector.evaluateMove(
            boardBefore = boardBefore,
            playedMove = sacMove,
            preAnalysis = prelimPre,
            postAnalysis = prelimPost,
            thresholds = MoveClassificationThresholds(minVerificationDepth = 10),
            allowPreliminaryForNonBrilliant = true
        )
        assertNotEquals(ChessXMoveClass.BRILLIANT, sacRecord.classification)
        assertTrue(sacRecord.classification == ChessXMoveClass.BEST || sacRecord.classification == ChessXMoveClass.GREAT)

        // Blunder should still be marked immediately even during live preliminary search
        val blunderMove = Move.fromUci("d3f5")!!
        val blunderAfter = MoveGenerator.applyMove(boardBefore, blunderMove)
        val blunderPost = makeAnalysis(
            fen = blunderAfter.toFen(),
            sideToMove = PieceColor.BLACK,
            depth = 7,
            isFinal = false,
            candidates = listOf(
                CandidateMoveAnalysis(1, "e6f5", -290, null, 7, 20_000L, listOf("e6f5", "e1g1"))
            )
        )
        val blunderRecord = BrilliantMoveDetector.evaluateMove(
            boardBefore = boardBefore,
            playedMove = blunderMove,
            preAnalysis = prelimPre.copy(
                candidates = listOf(
                    CandidateMoveAnalysis(1, "e1g1", 40, null, 7, 22_000L, listOf("e1g1", "f8e8"))
                )
            ),
            postAnalysis = blunderPost,
            thresholds = MoveClassificationThresholds(minVerificationDepth = 10),
            allowPreliminaryForNonBrilliant = true
        )
        assertEquals(ChessXMoveClass.BLUNDER, blunderRecord.classification)
    }
}
