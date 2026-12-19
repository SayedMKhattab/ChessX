package com.chessx.app.coach

import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType

/**
 * ChessX proprietary move classifications (distinct from official Chess.com labels).
 */
enum class ChessXMoveClass(
    val symbol: String,
    val arabicLabel: String,
    val badgeHex: String
) {
    BRILLIANT("!!", "نقلة عبقرية", "#22D3EE"),
    GREAT("!", "نقلة رائعة", "#60A5FA"),
    BEST("★", "أفضل نقلة", "#22C55E"),
    EXCELLENT("✓", "ممتازة", "#4ADE80"),
    GOOD("•", "جيدة", "#94A3B8"),
    INACCURACY("?!", "عدم دقة", "#FBBF24"),
    MISTAKE("?", "خطأ", "#FB923C"),
    BLUNDER("??", "خطأ فادح", "#EF4444"),
    NEEDS_DEEPER("…", "يحتاج تحليل أعمق", "#64748B")
}

enum class BrilliantReasonType(val arabicTitle: String) {
    SOUND_SACRIFICE("تضحية سليمة مدعومة بتحليل المحرك"),
    TACTICAL_COMBINATION("تركيب تكتيكي دقيق يصعب رصده"),
    QUIET_UNAVOIDABLE_THREAT("نقلة هادئة تخلق تهديداً حتمياً"),
    EXCEPTIONAL_DEFENSE("دفاع استثنائي ينقذ الموقف"),
    POSITIONAL_BREAKTHROUGH("اختراق موضعي حاسم بفكرة عميقة")
}

/**
 * Coaching play style goals that re-rank and explain Stockfish MultiPV candidates
 * without ever hiding or falsifying Stockfish's true #1 evaluation.
 */
enum class CoachPlayStyle(
    val arabicTitle: String,
    val shortChipLabel: String,
    val arabicDescription: String
) {
    BALANCED(
        "أقوى لعب متوازن",
        "أقوى لعب",
        "يرشّح أقوى نقلة حسب Stockfish بدقة عالية."
    ),
    BRILLIANT_HUNT(
        "اكسب بنقلة عبقرية !!",
        "بريلينت !!",
        "يبحث عن التضحيات السليمة والتراكيب التكتيكية الخارقة للفوز بأسلوب مبدع."
    ),
    FAST_WIN(
        "إنهاء الجيم بسرعة",
        "فوز سريع",
        "يركّز على الكشات ومسارات كش ملك والضغط المباشر لحسم الدور سريعاً."
    ),
    QUIET_SOLID(
        "جيم هادئ وصلب",
        "جيم هادئ",
        "يفضّل النقلات الآمنة والموضعية وتقليل المخاطر مع تأمين الملك."
    ),
    BLUNDER_TRAINING(
        "بلندرات وتعلم العودة",
        "بلندرات وعودة",
        "يعرض أخطاءً فادحة تعليمياً (??) مع خطة العودة والفوز من الموقف الصعب."
    )
}

data class MoveClassificationThresholds(
    val minVerificationDepth: Int = 10,
    val brilliantMaxCpLoss: Int = 30,
    val greatMinGapCp: Int = 120,
    val bestMaxCpLoss: Int = 15,
    val excellentMaxCpLoss: Int = 30,
    val inaccuracyThresholdCp: Int = 50,
    val mistakeThresholdCp: Int = 120,
    val blunderThresholdCp: Int = 250
)

data class MoveEvaluationRecord(
    val id: String,
    val plyIndex: Int,
    val moveNumber: Int,
    val moverColor: PieceColor,
    val moveUci: String,
    val moveSan: String,
    val fenBefore: String,
    val fenAfter: String,
    val classification: ChessXMoveClass,
    val reasonType: BrilliantReasonType?,
    val sacrificedPiece: PieceType?,
    val evalBeforeLabel: String,
    val evalAfterLabel: String,
    val cpLoss: Int,
    val depthVerified: Int,
    val opponentBestReplySan: String?,
    val opponentBestReplyUci: String?,
    val tacticalContinuationSan: String,
    val tacticalContinuationUcis: List<String>,
    val whyExceptionalArabic: String,
    val alternativesWeakerArabic: String,
    val needsDeeperAnalysis: Boolean,
    val timestampMillis: Long = System.currentTimeMillis()
)
