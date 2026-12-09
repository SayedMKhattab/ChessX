package com.chessx.app.coach

import com.chessx.app.chess.BoardState
import com.chessx.app.chess.Move
import com.chessx.app.chess.MoveGenerator
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.chess.SanFormatter
import com.chessx.app.engine.EngineAnalysis

data class CoachingAdvice(
    val bestMoveSan: String,
    val bestMoveUci: String,
    val evaluationLabel: String,
    val bestMoveText: String,
    val whyBetterText: String,
    val threatText: String,
    val expectedReplyText: String,
    val followUpPlanText: String,
    val tacticalTags: List<String>
)

data class ChessConceptGuideItem(
    val title: String,
    val subtitle: String,
    val explanation: String
)

object ArabicChessCoach {

    fun buildAdvice(
        board: BoardState,
        userColor: PieceColor,
        analysis: EngineAnalysis
    ): CoachingAdvice? {
        if (board.sideToMove != userColor) return null
        val bestMove = Move.fromUci(analysis.bestMoveUci) ?: return null
        val legal = MoveGenerator.generateLegalMoves(board)
        val validatedMove = legal.firstOrNull { it == bestMove } ?: return null

        val bestSan = SanFormatter.toSan(board, validatedMove)
        val movingPiece = board.pieceAt(validatedMove.from)
        val facts = PositionTacticsAnalyzer.analyze(board, validatedMove, userColor)
        val evalLabel = analysis.formatEvaluationArabic(userColor)

        val pieceDesc = movingPiece?.type?.arabicName ?: "القطعة"
        val bestMoveText = buildString {
            append("$bestSan — ")
            if (facts.isCastling) {
                append("قم بالتبييت لحماية الملك وتفعيل القلعة.")
            } else {
                append("حرّك $pieceDesc من ${validatedMove.from.toAlgebraic()} إلى ${validatedMove.to.toAlgebraic()}")
                if (validatedMove.promotion != null) {
                    append(" مع الترقية إلى ${validatedMove.promotion.arabicName}")
                }
                append(".")
            }
        }

        val whyReasons = mutableListOf<String>()
        val tags = mutableListOf<String>()

        if (facts.deliversCheckmate) {
            whyReasons.add("تُنهي الدور مباشرة بكش ملك لا مفر منه.")
            tags.add("كش ملك")
        } else {
            val mateForUser = analysis.mateInFor(userColor)
            if (mateForUser != null && mateForUser > 0) {
                whyReasons.add("تفتح مساراً إجبارياً نحو كش ملك خلال $mateForUser نقلات.")
                tags.add("تهديد كش ملك")
            }
        }

        if (facts.isCapture && facts.capturedType != null) {
            whyReasons.add("تلتقط ${facts.capturedType.arabicName} للخصم وتكسب أفضلية مادية أو تزيل قطعة نشطة.")
            tags.add("أسر قطعة")
        }
        if (facts.createsFork) {
            whyReasons.add("تصنع شوكة تكتيكية تهاجم أكثر من قطعة مهمة للخصم في وقت واحد.")
            tags.add("شوكة")
        }
        if (facts.createsPin) {
            whyReasons.add("تفرض ربطاً على قطعة للخصم وتقيّد حركتها أمام قطعة أثمن.")
            tags.add("ربط")
        }
        if (facts.createsDiscoveredAttack) {
            whyReasons.add("تكشف هجوماً خلفياً من إحدى قطعك طويلة المدى على معسكر الخصم.")
            tags.add("هجوم مكشوف")
        }
        if (facts.deliversCheck && !facts.deliversCheckmate) {
            whyReasons.add("توجه كشاً للملك وتُجبر الخصم على التجاوب فوراً.")
            tags.add("كش")
        }
        if (facts.isCastling) {
            whyReasons.add("تُخرج الملك من منطقة الخطر وتُدخل القلعة إلى اللعب.")
            tags.add("أمان الملك")
        }
        if (facts.developsMinorPiece) {
            whyReasons.add("تنشر قطعة خفيفة إلى مربع فعّال وتساعد في إنهاء الافتتاح.")
            tags.add("انتشار القطع")
        }
        if (facts.controlsCenter) {
            whyReasons.add("تسيطر على مربعات الوسط وتمنح قطعك مساحة حركة أكبر.")
            tags.add("السيطرة على الوسط")
        }

        // Compare PV1 vs PV2 when available from Stockfish
        val cp1 = analysis.scoreCpFor(userColor)
        val cp2 = analysis.secondScoreCpFromWhite?.let { if (userColor == PieceColor.WHITE) it else -it }
        if (cp1 != null && cp2 != null) {
            val diff = cp1 - cp2
            if (diff >= 120) {
                whyReasons.add("تتفوق بوضوح على البديل الثاني حسب حسابات Stockfish (فارق ${diff / 100.0} بيدق).")
            } else if (whyReasons.isEmpty()) {
                whyReasons.add("تحافظ على أعلى تقييم متوازن للموقف مقارنة ببقية النقلات المتاحة.")
            }
        } else if (whyReasons.isEmpty()) {
            whyReasons.add(
                if (facts.isEndgame) {
                    "تحسّن نشاط القطع في نهاية الدور وتدعم تقدم البيادق."
                } else {
                    "تحسّن تنسيق القطع وتمنع الخصم من كسب مساحة مجانية."
                }
            )
        }

        val threatText = buildThreatExplanation(facts, analysis, userColor)

        val boardAfterBest = MoveGenerator.applyMove(board, validatedMove)
        val expectedReplyText = buildExpectedReply(boardAfterBest, analysis, facts)
        val followUpPlanText = buildFollowUpPlan(boardAfterBest, analysis, facts)

        return CoachingAdvice(
            bestMoveSan = bestSan,
            bestMoveUci = validatedMove.toUci(),
            evaluationLabel = evalLabel,
            bestMoveText = bestMoveText,
            whyBetterText = whyReasons.take(3).joinToString(" "),
            threatText = threatText,
            expectedReplyText = expectedReplyText,
            followUpPlanText = followUpPlanText,
            tacticalTags = tags.distinct()
        )
    }

    private fun buildThreatExplanation(
        facts: TacticalFacts,
        analysis: EngineAnalysis,
        userColor: PieceColor
    ): String {
        if (facts.userInCheck) {
            return "ملكك تحت الكش حالياً؛ يجب حماية الملك فوراً لأن أي نقلة لا ترفع الكش غير قانونية."
        }
        val mate = analysis.mateInFor(userColor)
        if (mate != null && mate < 0) {
            return "الخصم يملك تهديد كش ملك خلال ${kotlin.math.abs(mate)} نقلات؛ النقلة المقترحة ضرورية لصد الهجوم."
        }
        if (facts.threatenedUserPieces.isNotEmpty()) {
            val (sq, type) = facts.threatenedUserPieces.first()
            return "قطعتك (${type.arabicName}) في المربع ${sq.toAlgebraic()} مهددة بالأسر أو التبادل غير المربح؛ انتبه لحمايتها أو تحريكها."
        }
        return "لا يوجد تهديد تكتيكي مباشر على قطعك في هذه النقلة؛ التحدي الأساسي هو منع الخصم من السيطرة على الوسط."
    }

    private fun buildExpectedReply(
        boardAfterBest: BoardState,
        analysis: EngineAnalysis,
        facts: TacticalFacts
    ): String {
        if (facts.deliversCheckmate) {
            return "لا يوجد رد ممكن للخصم لأن النقلة تُنهي الدور بكش ملك."
        }
        val replyUci = analysis.pvLine.getOrNull(1)
        val replyMove = replyUci?.let { Move.fromUci(it) }
        if (replyMove != null) {
            val legalReplies = MoveGenerator.generateLegalMoves(boardAfterBest)
            if (legalReplies.any { it == replyMove }) {
                val replySan = SanFormatter.toSan(boardAfterBest, replyMove)
                val pieceName = boardAfterBest.pieceAt(replyMove.from)?.type?.arabicName ?: "قطعته"
                return "الرد الأقوى المتوقع من الخصم هو $replySan (تحريك $pieceName إلى ${replyMove.to.toAlgebraic()})."
            }
        }
        return "سيرد الخصم غالباً بمحاولة الدفاع عن القطع المهددة أو استكمال انتشاره."
    }

    private fun buildFollowUpPlan(
        boardAfterBest: BoardState,
        analysis: EngineAnalysis,
        facts: TacticalFacts
    ): String {
        val replyUci = analysis.pvLine.getOrNull(1)
        val followUci = analysis.pvLine.getOrNull(2)
        val replyMove = replyUci?.let { Move.fromUci(it) }
        val followMove = followUci?.let { Move.fromUci(it) }

        if (replyMove != null && followMove != null) {
            val legalReplies = MoveGenerator.generateLegalMoves(boardAfterBest)
            if (legalReplies.any { it == replyMove }) {
                val boardAfterReply = MoveGenerator.applyMove(boardAfterBest, replyMove)
                val legalFollows = MoveGenerator.generateLegalMoves(boardAfterReply)
                if (legalFollows.any { it == followMove }) {
                    val followSan = SanFormatter.toSan(boardAfterReply, followMove)
                    return "بعد رد الخصم، فكّر في المتابعة بنقلة $followSan لمواصلة الضغط والحفاظ على المبادرة."
                }
            }
        }

        return when {
            facts.isEndgame -> "استمر في تنشيط الملك نحو وسط الرقعة ودعم البيادق السالكة للوصول للترقية."
            !facts.isCastling -> "أكمل انتشار الفيلة والأحصنة وجهّز للتبييت وربط القلاع في الصف الأول."
            else -> "حافظ على تماسك بيادقك وابحث عن خطوط مفتوحة للقلاع أو نقاط ضعف في معسكر الخصم."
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
