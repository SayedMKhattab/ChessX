package com.chessx.app.coach

import com.chessx.app.chess.BoardState
import com.chessx.app.chess.Move
import com.chessx.app.chess.MoveGenerator
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.chess.SanFormatter
import com.chessx.app.engine.CandidateMoveAnalysis
import com.chessx.app.engine.EngineAnalysis
import com.chessx.app.engine.UciSessionCoordinator
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

object BrilliantMoveDetector {

    fun evaluateMove(
        boardBefore: BoardState,
        playedMove: Move,
        preAnalysis: EngineAnalysis?,
        postAnalysis: EngineAnalysis?,
        thresholds: MoveClassificationThresholds = MoveClassificationThresholds(),
        plyIndex: Int = 0,
        allowPreliminaryForNonBrilliant: Boolean = false
    ): MoveEvaluationRecord {
        val fenBefore = boardBefore.toFen()
        val moverColor = boardBefore.sideToMove
        val legalMovesBefore = MoveGenerator.generateLegalMoves(boardBefore)
        val validatedMove = legalMovesBefore.firstOrNull { it == playedMove }
            ?: throw IllegalArgumentException("النقلة غير قانونية: ${playedMove.toUci()}")

        val san = SanFormatter.toSan(boardBefore, validatedMove)
        val boardAfter = MoveGenerator.applyMove(boardBefore, validatedMove)
        val fenAfter = boardAfter.toFen()
        val moveNumber = boardBefore.fullmoveNumber

        val legalMovesAfter = MoveGenerator.generateLegalMoves(boardAfter)
        val isCheckmateAfter = legalMovesAfter.isEmpty() &&
            MoveGenerator.isKingInCheck(boardAfter, boardAfter.sideToMove)
        val isStalemateAfter = legalMovesAfter.isEmpty() && !isCheckmateAfter

        val validPre = preAnalysis?.takeIf { it.positionId == fenBefore }
        val validPost = if (isCheckmateAfter || isStalemateAfter) null else postAnalysis?.takeIf { it.positionId == fenAfter }

        val minDepth = thresholds.minVerificationDepth.coerceAtLeast(8)
        val liveMinDepth = if (allowPreliminaryForNonBrilliant) 6 else minDepth
        val preFullyVerified = validPre != null && validPre.isFinal && validPre.depth >= minDepth && validPre.bestCandidate != null
        val postFullyVerified = isCheckmateAfter || isStalemateAfter ||
            (validPost != null && validPost.isFinal && validPost.depth >= minDepth && validPost.bestCandidate != null)
        val isFullyVerified = preFullyVerified && postFullyVerified

        val preOk = validPre != null && validPre.depth >= liveMinDepth && validPre.bestCandidate != null &&
            (allowPreliminaryForNonBrilliant || validPre.isFinal)
        val postOk = isCheckmateAfter || isStalemateAfter ||
            (validPost != null && validPost.depth >= liveMinDepth && validPost.bestCandidate != null &&
                (allowPreliminaryForNonBrilliant || validPost.isFinal))

        if (validPre == null || !preOk || !postOk) {
            val depthSeen = minOf(validPre?.depth ?: 0, validPost?.depth ?: 0)
            return MoveEvaluationRecord(
                id = "${fenBefore}_${validatedMove.toUci()}",
                plyIndex = plyIndex,
                moveNumber = moveNumber,
                moverColor = moverColor,
                moveUci = validatedMove.toUci(),
                moveSan = san,
                fenBefore = fenBefore,
                fenAfter = fenAfter,
                classification = ChessXMoveClass.NEEDS_DEEPER,
                reasonType = null,
                sacrificedPiece = null,
                evalBeforeLabel = validPre?.formatEvaluationArabic(moverColor) ?: "—",
                evalAfterLabel = validPost?.formatEvaluationArabic(moverColor) ?: if (isCheckmateAfter) "كش ملك!" else "—",
                cpLoss = 0,
                depthVerified = depthSeen,
                opponentBestReplySan = null,
                opponentBestReplyUci = null,
                tacticalContinuationSan = formatMovePrefix(boardBefore, san),
                tacticalContinuationUcis = listOf(validatedMove.toUci()),
                whyExceptionalArabic = "يحتاج تحليل أعمق: لم يبلغ Stockfish الحد الأدنى للتحقق ($minDepth) قبل النقلة وبعدها.",
                alternativesWeakerArabic = "قم بتشغيل تحليل أعمق لتقييم البدائل بدقة.",
                needsDeeperAnalysis = true
            )
        }

        val evalBeforeCp = toComparableCp(
            cp = validPre.scoreCpFor(moverColor),
            mateIn = validPre.mateInFor(moverColor)
        )
        val evalAfterCp = when {
            isCheckmateAfter -> 30000
            isStalemateAfter -> 0
            else -> toComparableCp(
                cp = validPost!!.scoreCpFor(moverColor),
                mateIn = validPost.mateInFor(moverColor)
            )
        }

        val evalBeforeLabel = validPre.formatEvaluationArabic(moverColor)
        val evalAfterLabel = when {
            isCheckmateAfter -> "كش ملك!"
            isStalemateAfter -> "0.00 (حصار)"
            else -> validPost!!.formatEvaluationArabic(moverColor)
        }

        val isPreBest = validPre.bestMoveUci == validatedMove.toUci()
        val rawDropCp = max(0, evalBeforeCp - evalAfterCp)

        // Compare against opponent's forced mate loss or sudden drop after move
        val mateBefore = validPre.mateInFor(moverColor)
        val mateAfter = when {
            isCheckmateAfter -> 0
            isStalemateAfter -> null
            else -> validPost?.mateInFor(moverColor)
        }
        val lostWinningMate = mateBefore != null && mateBefore > 0 && (mateAfter == null || mateAfter <= 0) && evalAfterCp < 400
        val walkedIntoMate = (mateBefore == null || mateBefore > 0) && mateAfter != null && mateAfter < 0

        val cpLoss = when {
            isCheckmateAfter -> 0
            walkedIntoMate -> max(rawDropCp, thresholds.blunderThresholdCp + 50)
            lostWinningMate -> max(rawDropCp, thresholds.blunderThresholdCp)
            isPreBest && rawDropCp <= 35 -> 0
            else -> rawDropCp
        }

        // Compute second-best alternative gap from preAnalysis MultiPV=3
        val bestAltCandidate = if (isPreBest) {
            validPre.secondCandidate
        } else {
            validPre.bestCandidate
        }
        val altEvalCp = bestAltCandidate?.let {
            toComparableCp(it.scoreCpFor(moverColor), it.mateInFor(moverColor))
        }
        val secondGapCp = if (altEvalCp != null) evalAfterCp - altEvalCp else 0

        val facts = PositionTacticsAnalyzer.analyze(boardBefore, validatedMove, moverColor)
        val sacrificedPiece = detectSacrificedPiece(boardBefore, boardAfter, validatedMove, facts, moverColor)

        val verifiedPostPv = if (validPost != null) {
            UciSessionCoordinator.validatePvLegality(boardAfter, validPost.pvLine)
        } else {
            emptyList()
        }
        val fullContinuationUcis = UciSessionCoordinator.validatePvLegality(
            startBoard = boardBefore,
            rawMoves = listOf(validatedMove.toUci()) + verifiedPostPv.take(6)
        )
        val fullContinuationSan = formatContinuationSan(boardBefore, fullContinuationUcis)

        val oppReplyUci = verifiedPostPv.firstOrNull()
        val oppReplyMove = oppReplyUci?.let { Move.fromUci(it) }?.let { raw ->
            legalMovesAfter.firstOrNull { it == raw }
        }
        val oppReplySan = oppReplyMove?.let { SanFormatter.toSan(boardAfter, it) }

        val depthVerified = if (isCheckmateAfter || isStalemateAfter) {
            validPre.depth
        } else {
            minOf(validPre.depth, validPost!!.depth)
        }

        // Check whether move satisfies strict Brilliant criteria without false positives
        // Only grant BRILLIANT when fully verified (isFinal && depth >= minVerificationDepth)
        val brilliantReason = if (isFullyVerified) {
            evaluateBrilliantQualification(
                boardBefore = boardBefore,
                playedMove = validatedMove,
                facts = facts,
                sacrificedPiece = sacrificedPiece,
                isPreBest = isPreBest,
                cpLoss = cpLoss,
                evalBeforeCp = evalBeforeCp,
                evalAfterCp = evalAfterCp,
                altEvalCp = altEvalCp,
                secondGapCp = secondGapCp,
                mateAfter = mateAfter,
                isCheckmateAfter = isCheckmateAfter,
                verifiedPostPvSize = verifiedPostPv.size,
                thresholds = thresholds
            )
        } else {
            null
        }

        val classification = when {
            brilliantReason != null -> ChessXMoveClass.BRILLIANT
            (isPreBest || cpLoss <= thresholds.bestMaxCpLoss) &&
                secondGapCp >= thresholds.greatMinGapCp &&
                (evalAfterCp >= -40 || (mateAfter != null && mateAfter >= 0)) &&
                evalBeforeCp < 750 -> ChessXMoveClass.GREAT
            isPreBest || cpLoss <= thresholds.bestMaxCpLoss -> ChessXMoveClass.BEST
            cpLoss <= thresholds.excellentMaxCpLoss -> ChessXMoveClass.EXCELLENT
            cpLoss < thresholds.inaccuracyThresholdCp -> ChessXMoveClass.GOOD
            cpLoss < thresholds.mistakeThresholdCp -> ChessXMoveClass.INACCURACY
            cpLoss < thresholds.blunderThresholdCp -> ChessXMoveClass.MISTAKE
            else -> ChessXMoveClass.BLUNDER
        }

        val whyArabic = buildArabicExplanation(
            classification = classification,
            reasonType = brilliantReason,
            san = san,
            sacrificedPiece = sacrificedPiece,
            facts = facts,
            evalBeforeLabel = evalBeforeLabel,
            evalAfterLabel = evalAfterLabel,
            cpLoss = cpLoss,
            secondGapCp = secondGapCp,
            oppReplySan = oppReplySan,
            isCheckmateAfter = isCheckmateAfter
        )

        val alternativesArabic = buildAlternativesComparison(
            boardBefore = boardBefore,
            playedMoveUci = validatedMove.toUci(),
            candidates = validPre.candidates,
            moverColor = moverColor,
            evalAfterCp = evalAfterCp
        )

        return MoveEvaluationRecord(
            id = "${fenBefore}_${validatedMove.toUci()}",
            plyIndex = plyIndex,
            moveNumber = moveNumber,
            moverColor = moverColor,
            moveUci = validatedMove.toUci(),
            moveSan = san,
            fenBefore = fenBefore,
            fenAfter = fenAfter,
            classification = classification,
            reasonType = brilliantReason,
            sacrificedPiece = if (classification == ChessXMoveClass.BRILLIANT) sacrificedPiece else null,
            evalBeforeLabel = evalBeforeLabel,
            evalAfterLabel = evalAfterLabel,
            cpLoss = cpLoss,
            depthVerified = depthVerified,
            opponentBestReplySan = oppReplySan,
            opponentBestReplyUci = oppReplyUci,
            tacticalContinuationSan = fullContinuationSan,
            tacticalContinuationUcis = fullContinuationUcis,
            whyExceptionalArabic = whyArabic,
            alternativesWeakerArabic = alternativesArabic,
            needsDeeperAnalysis = false
        )
    }

    private fun evaluateBrilliantQualification(
        boardBefore: BoardState,
        playedMove: Move,
        facts: TacticalFacts,
        sacrificedPiece: PieceType?,
        isPreBest: Boolean,
        cpLoss: Int,
        evalBeforeCp: Int,
        evalAfterCp: Int,
        altEvalCp: Int?,
        secondGapCp: Int,
        mateAfter: Int?,
        isCheckmateAfter: Boolean,
        verifiedPostPvSize: Int,
        thresholds: MoveClassificationThresholds
    ): BrilliantReasonType? {
        // 1. Must be objectively sound — reject any losing move or unsound sacrifice
        if (cpLoss > thresholds.brilliantMaxCpLoss) return null
        if (mateAfter != null && mateAfter < 0) return null
        if (evalAfterCp < -45) return null

        // 2. Must remain the best or practically equivalent/superior deeper choice
        if (!isPreBest && secondGapCp < 0) return null

        // 3. Reject trivial already-decided mop-up blowouts (+9.0 up) unless delivering a unique mate sacrifice
        if (evalBeforeCp >= 850 && (altEvalCp == null || altEvalCp >= 500) && sacrificedPiece == null) {
            return null
        }

        // 4. Reject routine earliest opening moves (e.g. 1. e4, 2. Nf3)
        if (boardBefore.fullmoveNumber <= 2 && sacrificedPiece == null && secondGapCp < 200) {
            return null
        }

        // 5. Trivial immediate mate-in-1 without sacrifice is simply Best, not Brilliant
        if (isCheckmateAfter && sacrificedPiece == null && evalBeforeCp >= 500) {
            return null
        }

        // Pattern A: Sound Piece Sacrifice
        if (sacrificedPiece != null) {
            val isSoundEnough = evalAfterCp >= -30 || (mateAfter != null && mateAfter >= 0)
            val isWorthwhileVsAlternatives = secondGapCp >= 65 || evalAfterCp >= 120
            if (isSoundEnough && isWorthwhileVsAlternatives) {
                return BrilliantReasonType.SOUND_SACRIFICE
            }
        }

        // Pattern B: Exceptional Defensive Only-Move
        if (evalBeforeCp in -120..90 && altEvalCp != null && altEvalCp <= -150 && secondGapCp >= 165) {
            if (facts.userInCheck || facts.preventsPreviousThreat || facts.threatenedUserPiecesBefore.isNotEmpty()) {
                return BrilliantReasonType.EXCEPTIONAL_DEFENSE
            }
        }

        // Pattern C: Difficult Tactical Combination (multi-piece tactical theme + decisive gap over alternatives)
        val hasTacticalTheme = facts.createsFork || facts.createsPin || facts.createsDiscoveredAttack ||
            (facts.deliversCheck && secondGapCp >= 160)
        if (hasTacticalTheme && secondGapCp >= 135 && evalAfterCp >= 120 && verifiedPostPvSize >= 3) {
            return BrilliantReasonType.TACTICAL_COMBINATION
        }

        // Pattern D: Quiet Move Creating Unavoidable Threats
        val isQuiet = !facts.isCapture && !facts.deliversCheck && playedMove.promotion == null
        if (isQuiet && secondGapCp >= 145) {
            val forcesMate = mateAfter != null && mateAfter in 1..6
            if (forcesMate || (evalAfterCp >= 180 && verifiedPostPvSize >= 2)) {
                return BrilliantReasonType.QUIET_UNAVOIDABLE_THREAT
            }
        }

        // Pattern E: Major Positional Breakthrough (large margin, quiet deep line, non-routine)
        if (!facts.isCapture && !facts.isCastling && secondGapCp >= 170 && evalAfterCp >= 150 && verifiedPostPvSize >= 4) {
            return BrilliantReasonType.POSITIONAL_BREAKTHROUGH
        }

        return null
    }

    /**
     * Detects whether the move genuinely sacrifices a piece (>= 300 cp or net loss >= 180 cp)
     * rather than a trivial equal trade or capturing a higher-value enemy piece.
     */
    private fun detectSacrificedPiece(
        boardBefore: BoardState,
        boardAfter: BoardState,
        playedMove: Move,
        facts: TacticalFacts,
        moverColor: PieceColor
    ): PieceType? {
        val enemy = moverColor.opposite()
        val movingPiece = boardBefore.pieceAt(playedMove.from) ?: return null
        val capturedVal = facts.capturedType?.valueCp ?: 0

        // Check destination square sacrifice
        if (movingPiece.type != PieceType.PAWN && movingPiece.type != PieceType.KING) {
            val attackersOnDest = MoveGenerator.getAttackersOf(boardAfter, playedMove.to, enemy)
            val defendersOnDest = MoveGenerator.getAttackersOf(boardAfter, playedMove.to, moverColor)
            val lowestAttackerVal = attackersOnDest.minOfOrNull {
                boardAfter.pieceAt(it)?.type?.valueCp ?: 9999
            } ?: 9999

            val materialRiskedOnDest = movingPiece.type.valueCp - capturedVal
            val isDestinationExposed = attackersOnDest.isNotEmpty() &&
                (defendersOnDest.isEmpty() || lowestAttackerVal < movingPiece.type.valueCp || attackersOnDest.size > defendersOnDest.size)

            if (isDestinationExposed && materialRiskedOnDest >= 180) {
                return movingPiece.type
            }
        }

        // Check leaving an already valuable piece (>= Knight/Bishop) intentionally hanging for counter-play
        val otherHangingMajor = facts.hangingPiecesAfterMove.firstOrNull { (sq, type) ->
            sq != playedMove.to && type.valueCp >= PieceType.KNIGHT.valueCp
        }
        if (otherHangingMajor != null && (otherHangingMajor.second.valueCp - capturedVal) >= 180) {
            return otherHangingMajor.second
        }

        return null
    }

    private fun buildArabicExplanation(
        classification: ChessXMoveClass,
        reasonType: BrilliantReasonType?,
        san: String,
        sacrificedPiece: PieceType?,
        facts: TacticalFacts,
        evalBeforeLabel: String,
        evalAfterLabel: String,
        cpLoss: Int,
        secondGapCp: Int,
        oppReplySan: String?,
        isCheckmateAfter: Boolean
    ): String {
        if (classification == ChessXMoveClass.BRILLIANT) {
            val parts = mutableListOf<String>()
            when (reasonType) {
                BrilliantReasonType.SOUND_SACRIFICE -> {
                    val pieceStr = sacrificedPiece?.arabicName ?: "قطعة"
                    parts.add("نقلة عبقرية ($san!!): تتضمن تضحية سليمة بـ $pieceStr يثبت Stockfish صحتها دون قدرة الخصم على تفنيدها.")
                }
                BrilliantReasonType.QUIET_UNAVOIDABLE_THREAT -> {
                    parts.add("نقلة عبقرية ($san!!): نقلة هادئة غير متوقعة بدون أسر أو كش لكنها تفرض تهديداً حتمياً لا يملك الخصم دفاعاً كافياً ضده.")
                }
                BrilliantReasonType.EXCEPTIONAL_DEFENSE -> {
                    parts.add("نقلة عبقرية ($san!!): نقلة دفاعية وحيدة تنقذ الموقف تحت الضغط بينما تخسر البدائل الأخرى.")
                }
                BrilliantReasonType.TACTICAL_COMBINATION -> {
                    parts.add("نقلة عبقرية ($san!!): تفجّر تركيباً تكتيكياً مركباً يصنع أفضلية حاسمة مقارنة بجميع البدائل.")
                }
                BrilliantReasonType.POSITIONAL_BREAKTHROUGH -> {
                    parts.add("نقلة عبقرية ($san!!): اختراق موضعي عميق يرفع تقييم الموقف بشكل واضح عبر فكرة دقيقة.")
                }
                null -> parts.add("نقلة عبقرية ($san!!).")
            }
            if (isCheckmateAfter) {
                parts.add("تنهي الدور فوراً بكش ملك.")
            } else if (oppReplySan != null) {
                parts.add("حتى مع أقوى رد للخصم ($oppReplySan)، يحافظ الموقف على التقييم ($evalAfterLabel بعد أن كان $evalBeforeLabel).")
            }
            if (secondGapCp >= 100) {
                val gapPawns = String.format(Locale.US, "%.2f", secondGapCp / 100.0)
                parts.add("تتفوق على ثاني أفضل بديل بفارق +$gapPawns بيدق.")
            }
            return parts.joinToString(" ")
        }

        val lossPawns = String.format(Locale.US, "%.2f", cpLoss / 100.0)
        return when (classification) {
            ChessXMoveClass.BRILLIANT -> "نقلة عبقرية ($san!!)."
            ChessXMoveClass.GREAT -> "نقلة رائعة ($san!): الخيار الوحيد أو الأبرز بفارق واضح عن البدائل ($evalAfterLabel)."
            ChessXMoveClass.BEST -> "أفضل نقلة ($san★): توافق توصية Stockfish وتحافظ على الموقف ($evalAfterLabel)."
            ChessXMoveClass.EXCELLENT -> "نقلة ممتازة ($san): تحافظ على توازن الموقف وتفقد هامشاً بسيطاً جداً ($lossPawns بيدق)."
            ChessXMoveClass.GOOD -> "نقلة جيدة ($san): مقبولة عملياً بفقدان طفيف ($lossPawns بيدق)."
            ChessXMoveClass.INACCURACY -> "عدم دقة ($san?!): تفقد نحو $lossPawns بيدق من التقييم وتخفف الضغط."
            ChessXMoveClass.MISTAKE -> "خطأ ($san?): خسارة واضحة في التقييم بمقدار $lossPawns بيدق."
            ChessXMoveClass.BLUNDER -> "خطأ فادح ($san??): تراجع كبير في التقييم ($evalBeforeLabel إلى $evalAfterLabel)؛ تجنّبها."
            ChessXMoveClass.NEEDS_DEEPER -> "يحتاج تحليل أعمق."
        }
    }

    private fun buildAlternativesComparison(
        boardBefore: BoardState,
        playedMoveUci: String,
        candidates: List<CandidateMoveAnalysis>,
        moverColor: PieceColor,
        evalAfterCp: Int
    ): String {
        val legal = MoveGenerator.generateLegalMoves(boardBefore)
        val others = candidates.filter { it.bestMoveUci != playedMoveUci }.take(2)
        if (others.isEmpty()) {
            return "لا توجد بدائل منافسة بنفس القوة في هذا الموقف."
        }
        val formatted = others.mapNotNull { cand ->
            val move = Move.fromUci(cand.bestMoveUci) ?: return@mapNotNull null
            val matched = legal.firstOrNull { it == move } ?: return@mapNotNull null
            val san = SanFormatter.toSan(boardBefore, matched)
            val candCp = toComparableCp(cand.scoreCpFor(moverColor), cand.mateInFor(moverColor))
            val evalStr = cand.formatEvaluationArabic(moverColor)
            val diff = evalAfterCp - candCp
            if (diff >= 30 && abs(diff) < 10000) {
                val diffStr = String.format(Locale.US, "%.2f", diff / 100.0)
                "$san ($evalStr، أضعف بـ $diffStr بيدق)"
            } else {
                "$san ($evalStr)"
            }
        }
        return if (formatted.isNotEmpty()) {
            "البدائل الأخرى: ${formatted.joinToString(" · ")}."
        } else {
            "البدائل المتاحة أضعف حسب حسابات Stockfish."
        }
    }

    private fun formatContinuationSan(startBoard: BoardState, uciMoves: List<String>): String {
        val parts = mutableListOf<String>()
        var current = startBoard
        for (uci in uciMoves) {
            val move = Move.fromUci(uci) ?: break
            val matched = MoveGenerator.generateLegalMoves(current).firstOrNull { it == move } ?: break
            val san = SanFormatter.toSan(current, matched)
            if (current.sideToMove == PieceColor.WHITE) {
                parts.add("${current.fullmoveNumber}. $san")
            } else if (parts.isEmpty()) {
                parts.add("${current.fullmoveNumber}... $san")
            } else {
                parts.add(san)
            }
            current = MoveGenerator.applyMove(current, matched)
        }
        return parts.joinToString(" ")
    }

    private fun formatMovePrefix(board: BoardState, san: String): String {
        return if (board.sideToMove == PieceColor.WHITE) {
            "${board.fullmoveNumber}. $san"
        } else {
            "${board.fullmoveNumber}... $san"
        }
    }

    fun toComparableCp(cp: Int?, mateIn: Int?): Int {
        if (mateIn != null) {
            return if (mateIn > 0) 29000 - (mateIn * 100) else -29000 + (abs(mateIn) * 100)
        }
        return cp ?: 0
    }
}
