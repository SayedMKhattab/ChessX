package com.chessx.app.coach

import com.chessx.app.chess.BoardState
import com.chessx.app.chess.Move
import com.chessx.app.chess.MoveGenerator
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.chess.SanFormatter
import com.chessx.app.engine.CandidateMoveAnalysis
import com.chessx.app.engine.EngineAnalysis
import com.chessx.app.engine.RecommendationStatus
import java.util.Locale

data class CandidateMoveAdvice(
    val rank: Int,
    val san: String,
    val uci: String,
    val evaluationLabel: String,
    val depth: Int,
    val continuationSan: String,
    val explanation: String
)

data class CoachingAdvice(
    val positionId: String,
    val bestMoveSan: String,
    val bestMoveUci: String,
    val evaluationLabel: String,
    val advantageSummary: String,
    val status: RecommendationStatus,
    val depth: Int,
    val nodes: Long,
    val changeReason: String?,
    // A. Recommended Move
    val bestMoveText: String,
    val whyBetterText: String,
    val improvedPieceText: String,
    // B. Opponent's Best Response
    val opponentReplySan: String?,
    val opponentReplyText: String,
    val opponentReplyWhyStrong: String,
    val resultingEvalText: String,
    // C. My Next Best Move
    val myNextMoveSan: String?,
    val followUpPlanText: String,
    // D. Top 3 MultiPV Candidate Moves
    val candidateMoves: List<CandidateMoveAdvice>,
    // F. Verified Tactical Warnings & Safety Checks
    val threatText: String,
    val tacticalWarnings: List<String>,
    val hasCriticalSafetyWarning: Boolean,
    // G. Long-Term Strategic Plan & Mistakes to Avoid
    val longTermPlanText: String,
    val mistakesToAvoidText: String,
    val tacticalTags: List<String>
) {
    // Compatibility helper aliases
    val expectedReplyText: String get() = opponentReplyText
}

data class ChessConceptGuideItem(
    val title: String,
    val subtitle: String,
    val explanation: String
)

object ArabicChessCoach {

    fun buildAdvice(
        board: BoardState,
        userColor: PieceColor,
        analysis: EngineAnalysis,
        allowAnySideForReview: Boolean = false
    ): CoachingAdvice? {
        if (analysis.positionId != board.toFen()) return null
        if (!allowAnySideForReview && board.sideToMove != userColor) return null

        val targetSide = board.sideToMove
        val bestMove = Move.fromUci(analysis.bestMoveUci) ?: return null
        val legal = MoveGenerator.generateLegalMoves(board)
        val validatedMove = legal.firstOrNull { it == bestMove } ?: return null

        val bestSan = SanFormatter.toSan(board, validatedMove)
        val movingPiece = board.pieceAt(validatedMove.from)
        val facts = PositionTacticsAnalyzer.analyze(board, validatedMove, targetSide)
        val evalLabel = analysis.formatEvaluationArabic(targetSide)
        val advantageSummary = analysis.advantageSummaryArabic()

        val pieceDesc = movingPiece?.type?.arabicName ?: "القطعة"
        val bestMoveText = buildString {
            append("$bestSan — ")
            if (facts.isCastling) {
                append("قم بالتبييت لحماية الملك وإدخال القلعة في اللعب.")
            } else {
                append("حرّك $pieceDesc من ${validatedMove.from.toAlgebraic()} إلى ${validatedMove.to.toAlgebraic()}")
                if (validatedMove.promotion != null) {
                    append(" مع الترقية إلى ${validatedMove.promotion.arabicName}")
                }
                append(".")
            }
        }

        val (whyBetterText, tags) = buildWhyExplanation(facts, analysis, targetSide, bestSan)

        val improvedPieceText = buildString {
            when {
                facts.isCastling -> append("تحسّن أمان الملك وتنشّط القلعة باتجاه الوسط.")
                facts.developsMinorPiece -> append("تنشر $pieceDesc من الصف الخلفي إلى مربع فعّال في الوسط.")
                facts.activatesRookOnOpenOrSemiOpenFile -> append("تضع القلعة على عمود مفتوح أو شبه مفتوح لزيادة ضغطها.")
                movingPiece?.type == PieceType.PAWN && facts.controlsCenter -> append("تدعم السيطرة على مربعات الوسط وتفتح مسارات للفيلة.")
                else -> append("ترفع فعالية $pieceDesc في المربع ${validatedMove.to.toAlgebraic()}.")
            }
        }

        // B. Opponent's strongest response (PV[1])
        val boardAfterBest = MoveGenerator.applyMove(board, validatedMove)
        val replyMove = analysis.pvLine.getOrNull(1)?.let { Move.fromUci(it) }?.let { raw ->
            MoveGenerator.generateLegalMoves(boardAfterBest).firstOrNull { it == raw }
        }
        val opponentReplySan = replyMove?.let { SanFormatter.toSan(boardAfterBest, it) }
        val (opponentReplyText, opponentReplyWhyStrong) = buildOpponentResponseSection(
            boardAfterBest = boardAfterBest,
            replyMove = replyMove,
            replySan = opponentReplySan,
            facts = facts
        )

        val resultingEvalText = "تقييم الموقف المتوقع بعد هذه السلسلة: $evalLabel (${advantageSummary})."

        // C. My next best move after opponent's reply (PV[2])
        val boardAfterReply = if (replyMove != null) MoveGenerator.applyMove(boardAfterBest, replyMove) else null
        val nextMove = if (boardAfterReply != null) {
            analysis.pvLine.getOrNull(2)?.let { Move.fromUci(it) }?.let { raw ->
                MoveGenerator.generateLegalMoves(boardAfterReply).firstOrNull { it == raw }
            }
        } else null
        val myNextMoveSan = if (boardAfterReply != null && nextMove != null) {
            SanFormatter.toSan(boardAfterReply, nextMove)
        } else null

        val followUpPlanText = buildFollowUpSection(
            boardAfterReply = boardAfterReply,
            nextMove = nextMove,
            nextSan = myNextMoveSan,
            facts = facts,
            sideColor = targetSide
        )

        // D. MultiPV=3 Candidate Moves Comparison
        val candidateAdvices = buildCandidateList(
            board = board,
            candidates = analysis.candidates,
            viewerColor = targetSide,
            bestCandidateScoreCp = analysis.scoreCpFor(targetSide)
        )

        // F. Verified Tactical Safety Checks & Warnings
        val (threatText, warnings, criticalWarning) = buildSafetyAndWarnings(
            boardAfterBest = boardAfterBest,
            replyMove = replyMove,
            replySan = opponentReplySan,
            facts = facts,
            analysis = analysis,
            targetSide = targetSide
        )

        // G. Long-Term Plan & Mistakes to Avoid
        val longTermPlanText = buildLongTermPlan(boardAfterBest, facts, targetSide)
        val mistakesToAvoidText = buildMistakesToAvoid(
            board = board,
            candidates = analysis.candidates,
            targetSide = targetSide,
            facts = facts
        )

        return CoachingAdvice(
            positionId = analysis.positionId,
            bestMoveSan = bestSan,
            bestMoveUci = validatedMove.toUci(),
            evaluationLabel = evalLabel,
            advantageSummary = advantageSummary,
            status = analysis.recommendationStatus,
            depth = analysis.depth,
            nodes = analysis.nodes,
            changeReason = analysis.changeReasonArabic,
            bestMoveText = bestMoveText,
            whyBetterText = whyBetterText,
            improvedPieceText = improvedPieceText,
            opponentReplySan = opponentReplySan,
            opponentReplyText = opponentReplyText,
            opponentReplyWhyStrong = opponentReplyWhyStrong,
            resultingEvalText = resultingEvalText,
            myNextMoveSan = myNextMoveSan,
            followUpPlanText = followUpPlanText,
            candidateMoves = candidateAdvices,
            threatText = threatText,
            tacticalWarnings = warnings,
            hasCriticalSafetyWarning = criticalWarning,
            longTermPlanText = longTermPlanText,
            mistakesToAvoidText = mistakesToAvoidText,
            tacticalTags = tags.distinct()
        )
    }

    private fun buildWhyExplanation(
        facts: TacticalFacts,
        analysis: EngineAnalysis,
        targetSide: PieceColor,
        bestSan: String
    ): Pair<String, List<String>> {
        val whyReasons = mutableListOf<String>()
        val tags = mutableListOf<String>()

        if (facts.deliversCheckmate) {
            whyReasons.add("تُنهي الدور فوراً بكش ملك.")
            tags.add("كش ملك")
        } else {
            val mate = analysis.mateInFor(targetSide)
            if (mate != null && mate > 0) {
                whyReasons.add("تفتح مسار كش ملك إجباري خلال $mate نقلات.")
                tags.add("تهديد كش ملك")
            }
        }

        if (facts.preventsPreviousThreat) {
            whyReasons.add("تُعالج تهديداً مباشراً كان موجهاً ضد قطعك في النقلة السابقة.")
            tags.add("دفاع ومنع تهديد")
        }
        if (facts.isCapture && facts.capturedType != null) {
            whyReasons.add("تلتقط ${facts.capturedType.arabicName} للخصم وتُحسّن الميزان المادي أو تزيل قطعة ضاغطة.")
            tags.add("أسر قطعة")
        }
        if (facts.createsFork) {
            whyReasons.add("تصنع شوكة تكتيكية تهدد أكثر من قطعة مهمة في نفس الوقت.")
            tags.add("شوكة")
        }
        if (facts.createsPin) {
            whyReasons.add("تفرض ربطاً على قطعة للخصم أمام قطعة أثمن أو أمام الملك.")
            tags.add("ربط")
        }
        if (facts.createsDiscoveredAttack) {
            whyReasons.add("تكشف هجوماً خلفياً مفاجئاً على معسكر الخصم.")
            tags.add("هجوم مكشوف")
        }
        if (facts.deliversCheck && !facts.deliversCheckmate) {
            whyReasons.add("توجه كشاً للملك وتُجبر الخصم على التجاوب وتضييع المبادرة.")
            tags.add("كش")
        }
        if (facts.isCastling) {
            whyReasons.add("تؤمّن الملك بالتبييت وتنقل القلعة إلى اللعب.")
            tags.add("أمان الملك")
        }
        if (facts.developsMinorPiece) {
            whyReasons.add("تنشر قطعة خفيفة إلى مربع نشط دون إضاعة وقت.")
            tags.add("انتشار القطع")
        }
        if (facts.controlsCenter) {
            whyReasons.add("تزيد السيطرة على وسط الرقعة وتمنح قطعك حرية حركة.")
            tags.add("السيطرة على الوسط")
        }

        val cp1 = analysis.scoreCpFor(targetSide)
        val cp2 = analysis.secondCandidate?.scoreCpFor(targetSide)
        if (cp1 != null && cp2 != null) {
            val diff = cp1 - cp2
            if (diff >= 100) {
                val diffStr = String.format(Locale.US, "%.2f", diff / 100.0)
                whyReasons.add("تتفوق نقلة $bestSan على ثاني أفضل خيار بفارق واضح ($diffStr بيدق) حسب Stockfish.")
            }
        }

        if (whyReasons.isEmpty()) {
            whyReasons.add(
                if (facts.isEndgame) {
                    "تحسّن موقع القطع في نهاية الدور وتدعم تقدم البيادق."
                } else {
                    "تحافظ على أعلى تقييم متوازن وتنسيق متماسك للقطع مقارنة بباقي البدائل."
                }
            )
        }

        return whyReasons.take(3).joinToString(" ") to tags
    }

    private fun buildOpponentResponseSection(
        boardAfterBest: BoardState,
        replyMove: Move?,
        replySan: String?,
        facts: TacticalFacts
    ): Pair<String, String> {
        if (facts.deliversCheckmate) {
            return "لا يوجد رد ممكن للخصم لأن النقلة تُنهي المباراة بكش ملك." to
                "الخصم في وضعية كش ملك نهائية."
        }
        if (replyMove == null || replySan == null) {
            return "لم يكتمل مسار الرد بعد — انتظر عمق تحليل أعلى إذا أردت رؤية تفريعة أطول." to
                "سيحاول الخصم تحسين دفاعاته أو استكمال الانتشار."
        }

        val pieceName = boardAfterBest.pieceAt(replyMove.from)?.type?.arabicName ?: "القطعة"
        val replyFacts = PositionTacticsAnalyzer.analyze(
            boardBefore = boardAfterBest,
            move = replyMove,
            sideColor = boardAfterBest.sideToMove
        )

        val whyStrong = buildString {
            val parts = mutableListOf<String>()
            if (replyFacts.deliversCheck) parts.add("يوجه كشاً مضاداً للملك")
            if (replyFacts.isCapture && replyFacts.capturedType != null) {
                parts.add("يستعيد أو يلتقط ${replyFacts.capturedType.arabicName}")
            }
            if (replyFacts.preventsPreviousThreat) parts.add("يدافع عن قطعة أو تهديد مباشر")
            if (replyFacts.controlsCenter) parts.add("ينافس على مربعات الوسط")
            if (replyFacts.developsMinorPiece) parts.add("ينشر قطعة خفيفة ويجهز للتبييت")
            if (replyFacts.isCastling) parts.add("يؤمّن ملكه بالتبييت")
            if (parts.isEmpty()) parts.add("يحسّن انتشار قطعه ويحافظ على توازن الموقف")
            append("قوة هذا الرد أنه ")
            append(parts.joinToString(" و"))
            append(".")
        }

        val replyText = "أقوى رد متوقع من الخصم هو $replySan (تحريك $pieceName إلى ${replyMove.to.toAlgebraic()})."
        return replyText to whyStrong
    }

    private fun buildFollowUpSection(
        boardAfterReply: BoardState?,
        nextMove: Move?,
        nextSan: String?,
        facts: TacticalFacts,
        sideColor: PieceColor
    ): String {
        if (boardAfterReply != null && nextMove != null && nextSan != null) {
            val nextFacts = PositionTacticsAnalyzer.analyze(boardAfterReply, nextMove, sideColor)
            val reason = when {
                nextFacts.deliversCheck -> "لإبقاء الضغط عبر كش مباشر"
                nextFacts.isCapture && nextFacts.capturedType != null -> "لاستعادة المادة أو أسر ${nextFacts.capturedType.arabicName}"
                nextFacts.isCastling -> "لتأمين الملك وإكمال الانتشار"
                nextFacts.controlsCenter -> "لتعزيز السيطرة على الوسط"
                nextFacts.developsMinorPiece -> "لإكمال نشر القطع الخفيفة"
                else -> "لمواصلة خطة اللعب المتماسكة"
            }
            return "أفضل نقلة متابعة لك بعد رد الخصم هي $nextSan ($reason)."
        }

        return when {
            facts.isEndgame -> "تقدّم بالملك نحو الوسط وادعم تقدم البيادق السالكة."
            !facts.kingCastledOrSafe -> "أكمل انتشار القطع وجهّز للتبييت قبل فتح الوسط."
            else -> "ثبّت سيطرتك في الوسط وابحث عن خطوط مفتوحة للقلاع."
        }
    }

    private fun buildCandidateList(
        board: BoardState,
        candidates: List<CandidateMoveAnalysis>,
        viewerColor: PieceColor,
        bestCandidateScoreCp: Int?
    ): List<CandidateMoveAdvice> {
        val legal = MoveGenerator.generateLegalMoves(board)
        return candidates.take(3).mapNotNull { cand ->
            val move = Move.fromUci(cand.bestMoveUci) ?: return@mapNotNull null
            val validated = legal.firstOrNull { it == move } ?: return@mapNotNull null
            val san = SanFormatter.toSan(board, validated)
            val contSan = formatContinuationSan(board, cand.pvMoves.take(5))
            val facts = PositionTacticsAnalyzer.analyze(board, validated, viewerColor)

            val cp = cand.scoreCpFor(viewerColor)
            val explanation = when (cand.rank) {
                1 -> "الخيار الأقوى حسب Stockfish (${cand.formatEvaluationArabic(viewerColor)})."
                else -> {
                    val diffStr = if (bestCandidateScoreCp != null && cp != null) {
                        val delta = (bestCandidateScoreCp - cp) / 100.0
                        if (delta > 0.05) "أقل بـ ${String.format(Locale.US, "%.2f", delta)} بيدق عن الخيار الأول"
                        else "خيار قريب جداً في القوة من النقلة الأولى"
                    } else {
                        "بديل ثانوي"
                    }
                    val styleNote = when {
                        facts.isCastling -> "يركّز على أمان الملك."
                        facts.isCapture -> "يميل للتبادل أو اللعب التكتيكي."
                        facts.controlsCenter -> "ينافس على الوسط بأسلوب مختلف."
                        else -> "يعطي بنية لعب بديلة."
                    }
                    "$diffStr — $styleNote"
                }
            }

            CandidateMoveAdvice(
                rank = cand.rank,
                san = san,
                uci = validated.toUci(),
                evaluationLabel = cand.formatEvaluationArabic(viewerColor),
                depth = cand.depth,
                continuationSan = contSan,
                explanation = explanation
            )
        }
    }

    private fun formatContinuationSan(startBoard: BoardState, pvMoves: List<String>): String {
        val parts = mutableListOf<String>()
        var current = startBoard
        for (uci in pvMoves) {
            val move = Move.fromUci(uci) ?: break
            val legal = MoveGenerator.generateLegalMoves(current)
            val matched = legal.firstOrNull { it == move } ?: break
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

    private fun buildSafetyAndWarnings(
        boardAfterBest: BoardState,
        replyMove: Move?,
        replySan: String?,
        facts: TacticalFacts,
        analysis: EngineAnalysis,
        targetSide: PieceColor
    ): Triple<String, List<String>, Boolean> {
        val warnings = mutableListOf<String>()
        var critical = false

        if (facts.userInCheck) {
            warnings.add("ملكك تحت الكش حالياً — النقلة ترفع الكش وتحمي الملك.")
            critical = true
        }

        val mate = analysis.mateInFor(targetSide)
        if (mate != null && mate < 0) {
            warnings.add("تحذير حرج: الخصم يمتلك تهديد كش ملك خلال ${kotlin.math.abs(mate)} نقلات؛ هذه النقلة ضرورية للدفاع.")
            critical = true
        }

        if (facts.threatenedUserPiecesBefore.isNotEmpty() && !facts.preventsPreviousThreat) {
            val (sq, type) = facts.threatenedUserPiecesBefore.first()
            warnings.add("انتبه: قطعتك (${type.arabicName}) في ${sq.toAlgebraic()} مهددة قبل النقلة.")
        }

        if (facts.movedPieceLeftExposed) {
            val movedPiece = boardAfterBest.pieceAt(
                analysis.pvLine.firstOrNull()?.let { Move.fromUci(it)?.to } ?: return Triple("", warnings, critical)
            )
            if (movedPiece != null && movedPiece.type != PieceType.PAWN) {
                warnings.add("تنبيه تكتيكي: القطعة المتحركة (${movedPiece.type.arabicName}) تصبح معرضة للأسر إذا لم تكن تعويضاً تكتيكياً محسوباً.")
            }
        }

        val nonMovedHanging = facts.hangingPiecesAfterMove.filter { (sq, type) ->
            type.valueCp >= PieceType.KNIGHT.valueCp &&
                sq != Move.fromUci(analysis.bestMoveUci)?.to
        }
        if (nonMovedHanging.isNotEmpty()) {
            val (sq, type) = nonMovedHanging.first()
            warnings.add("قطعة غير محمية بعد النقلة: ${type.arabicName} في ${sq.toAlgebraic()}.")
            if (type == PieceType.QUEEN || type == PieceType.ROOK) {
                critical = true
            }
        }

        if (replyMove != null && replySan != null) {
            val replyFacts = PositionTacticsAnalyzer.analyze(
                boardBefore = boardAfterBest,
                move = replyMove,
                sideColor = boardAfterBest.sideToMove
            )
            if (replyFacts.deliversCheck) {
                warnings.add("رد الخصم المتوقع ($replySan) يوجه كشاً لملكك — استعد له في حسبانك.")
            }
            if (replyFacts.createsFork || replyFacts.createsPin) {
                warnings.add("انتبه لتهديد تكتيكي من الخصم بعد $replySan (${if (replyFacts.createsFork) "شوكة" else "ربط"}). ")
                critical = true
            }
        }

        val cp = analysis.scoreCpFor(targetSide)
        if (cp != null && cp <= -300 && !critical) {
            warnings.add("الموقف صعب مادياً أو موضعياً؛ التزم بالدقة الدفاعية وتجنب التبديلات غير المدروسة.")
        }

        val threatSummary = when {
            warnings.isNotEmpty() -> warnings.first()
            else -> "لا توجد تهديدات تكتيكية خطيرة على قطعك الآن؛ ركّز على تحسين النشاط والسيطرة على الوسط."
        }

        return Triple(threatSummary, warnings.distinct(), critical)
    }

    private fun buildLongTermPlan(
        boardAfterBest: BoardState,
        facts: TacticalFacts,
        targetSide: PieceColor
    ): String {
        val parts = mutableListOf<String>()
        if (!facts.kingCastledOrSafe && !facts.isEndgame) {
            parts.add("أمان الملك: خطّط للتبييت قريباً وإبقاء البيادق أمام الملك متماسكة.")
        } else if (!facts.isEndgame) {
            parts.add("أمان الملك: حافظ على درع البيادق وتنسيق القلاع في الصف الخلفي.")
        }

        if (facts.isEndgame) {
            parts.add("نهاية الدور: فعّل الملك باتجاه الوسط وادفع البيادق السالكة بحذر.")
        } else {
            parts.add("الوسط والانتشار: اربط قطعك على المربعات المركزية واستخدم الأعمدة المفتوحة للقلاع.")
        }

        val remainingUserPawns = boardAfterBest.squares.count {
            it?.color == targetSide && it.type == PieceType.PAWN
        }
        if (remainingUserPawns <= 4) {
            parts.add("بنية البيادق: تجنّب ترك بيادق معزولة يسهل اصطيادها في النهاية.")
        }
        return parts.joinToString(" ")
    }

    private fun buildMistakesToAvoid(
        board: BoardState,
        candidates: List<CandidateMoveAnalysis>,
        targetSide: PieceColor,
        facts: TacticalFacts
    ): String {
        val topCp = candidates.firstOrNull()?.scoreCpFor(targetSide)
        val thirdCand = candidates.getOrNull(2)
        val thirdCp = thirdCand?.scoreCpFor(targetSide)
        if (topCp != null && thirdCp != null && topCp - thirdCp >= 150) {
            val thirdSan = Move.fromUci(thirdCand.bestMoveUci)?.let { SanFormatter.toSan(board, it) }
            if (thirdSan != null) {
                return "تجنّب التسرع في لعب بدائل أضعف مثل $thirdSan لأنها تخسر جزءاً معتبراً من التقييم، واحذر ترك قطع بلا حماية."
            }
        }
        return if (facts.hasWeakPawnStructureOrIsolatedMove) {
            "تجنّب دفع بيادق جناح الملك دون داعٍ قبل إكمال التبييت وتأمين الملك."
        } else {
            "تجنّب تحريك نفس القطعة أكثر من مرة في الافتتاح بدون هدف، وافحص دائماً ردود الخصم قبل اللعب."
        }
    }
}

object ArabicChessConcepts {
    val allConcepts = listOf(
        ChessConceptGuideItem(
            title = "السيطرة على الوسط",
            subtitle = "مربعات d4 و d5 و e4 و e5",
            explanation = "القطع الموجودة في الوسط تتحكم في عدد أكبر من الخانات وتستطيع الانتقال بسرعة بين جناح الملك وجناح الوزير."
        ),
        ChessConceptGuideItem(
            title = "انتشار القطع",
            subtitle = "تفعيل الأحصنة والفيلة مبكراً",
            explanation = "حاول تحريك كل قطعة خفيفة مرة واحدة في الافتتاح ولا تحرك الوزير مبكراً قبل تأمين الملك."
        ),
        ChessConceptGuideItem(
            title = "أمان الملك والتبييت",
            subtitle = "إبعاد الملك عن الوسط المفتوح",
            explanation = "التبييت المبكر يضع الملك خلف درع من البيادق ويدخل القلعة للمساعدة في الدفاع والهجوم."
        ),
        ChessConceptGuideItem(
            title = "التهديدات التكتيكية",
            subtitle = "فحص القطع غير المحمية",
            explanation = "قبل كل نقلة اسأل نفسك: ما هي آخر نقلة للخصم، وهل تركت أي قطعة بدون حماية؟"
        ),
        ChessConceptGuideItem(
            title = "الربط (Pin)",
            subtitle = "تجميد قطعة أمام قطعة أثمن",
            explanation = "يحدث الربط عندما تهاجم قلعة أو فيل أو وزير قطعة للخصم لا تستطيع التحرك لأن خلفها الملك أو قطعة أعلى قيمة."
        ),
        ChessConceptGuideItem(
            title = "الشوكة (Fork)",
            subtitle = "تهديد قطعتين بنقلة واحدة",
            explanation = "الحصان والوزير والبيدق ممتازون في صنع الشوكات؛ عندما تهدد قطعتين معاً يصعب على الخصم إنقاذ الاثنتين."
        ),
        ChessConceptGuideItem(
            title = "الهجوم المكشوف",
            subtitle = "إخلاء مسار قطعة طويلة المدى",
            explanation = "تحرك قطعة أمامية لفتح الطريق فجأة لفيل أو قلعة أو وزير خلفها، وغالباً ما يكون قوياً جداً إذا ترافق مع كش."
        ),
        ChessConceptGuideItem(
            title = "تهديدات كش ملك",
            subtitle = "مراقبة الصف الأخير والمربعات الضعيفة",
            explanation = "تأكد دائماً من وجود منفذ هروب للملك في الصف الأخير وانتبه لتنسيق الوزير مع الحصان أو الفيل قرب الملك."
        ),
        ChessConceptGuideItem(
            title = "مبادئ نهاية الدور",
            subtitle = "نشاط الملك والبيادق السالكة",
            explanation = "في نهاية الدور يتحول الملك إلى قطعة هجومية قوية؛ تقدّم به إلى الوسط وادفع البيادق غير المعترضة نحو الترقية."
        )
    )
}
