package com.chessx.app.engine

import com.chessx.app.chess.PieceColor
import java.util.Locale

enum class AnalysisMode(val arabicName: String) {
    QUICK("تحليل سريع"),
    DEEP("تحليل عميق"),
    REVIEW("مراجعة الوضعية")
}

enum class RecommendationStatus(val arabicLabel: String) {
    ANALYZING("جاري التحليل"),
    PRELIMINARY("توصية مبدئية"),
    UPDATED("محدّث بعمق أكبر"),
    FINAL("توصية نهائية")
}

sealed interface EngineStatus {
    data object Idle : EngineStatus
    data object Initializing : EngineStatus
    data class Ready(val engineName: String) : EngineStatus
    data class Analyzing(val engineName: String, val depth: Int, val nodes: Long = 0L) : EngineStatus
    data class Error(val arabicMessage: String) : EngineStatus
}

data class CandidateMoveAnalysis(
    val rank: Int,
    val bestMoveUci: String,
    val scoreCpFromWhite: Int?,
    val mateInFromWhite: Int?,
    val depth: Int,
    val nodes: Long?,
    val pvMoves: List<String>
) {
    fun scoreCpFor(color: PieceColor): Int? {
        val cp = scoreCpFromWhite ?: return null
        return if (color == PieceColor.WHITE) cp else -cp
    }

    fun mateInFor(color: PieceColor): Int? {
        val m = mateInFromWhite ?: return null
        return if (color == PieceColor.WHITE) m else -m
    }

    fun formatEvaluationArabic(viewerColor: PieceColor): String {
        val mate = mateInFor(viewerColor)
        if (mate != null) {
            return if (mate > 0) "مات في $mate" else "خطر مات في ${kotlin.math.abs(mate)}"
        }
        val cp = scoreCpFor(viewerColor) ?: return "0.00"
        val pawns = cp / 100.0
        val sign = if (pawns > 0) "+" else ""
        return String.format(Locale.US, "%s%.2f", sign, pawns)
    }
}

data class EngineAnalysis(
    val positionId: String,
    val searchId: Long,
    val sideToMove: PieceColor,
    val mode: AnalysisMode,
    val recommendationStatus: RecommendationStatus,
    val depth: Int,
    val nodes: Long,
    val nps: Long?,
    val elapsedMs: Long,
    val isFinal: Boolean,
    val candidates: List<CandidateMoveAnalysis>,
    val previousBestMoveUci: String? = null,
    val changeReasonArabic: String? = null
) {
    val fen: String get() = positionId

    val bestCandidate: CandidateMoveAnalysis?
        get() = candidates.firstOrNull()

    val secondCandidate: CandidateMoveAnalysis?
        get() = candidates.getOrNull(1)

    val bestMoveUci: String
        get() = bestCandidate?.bestMoveUci ?: ""

    val scoreCpFromWhite: Int?
        get() = bestCandidate?.scoreCpFromWhite

    val mateInFromWhite: Int?
        get() = bestCandidate?.mateInFromWhite

    val pvLine: List<String>
        get() = bestCandidate?.pvMoves ?: emptyList()

    val secondBestMoveUci: String?
        get() = secondCandidate?.bestMoveUci

    val secondScoreCpFromWhite: Int?
        get() = secondCandidate?.scoreCpFromWhite

    val secondMateInFromWhite: Int?
        get() = secondCandidate?.mateInFromWhite

    fun scoreCpFor(color: PieceColor): Int? = bestCandidate?.scoreCpFor(color)

    fun mateInFor(color: PieceColor): Int? = bestCandidate?.mateInFor(color)

    fun formatEvaluationArabic(viewerColor: PieceColor): String {
        return bestCandidate?.formatEvaluationArabic(viewerColor) ?: "0.00"
    }

    fun advantageSummaryArabic(): String {
        val mate = mateInFromWhite
        if (mate != null) {
            return if (mate > 0) "أفضلية حاسمة للأبيض (مات في $mate)"
            else "أفضلية حاسمة للأسود (مات في ${kotlin.math.abs(mate)})"
        }
        val cp = scoreCpFromWhite ?: 0
        return when {
            cp >= 150 -> "أفضلية واضحة للأبيض"
            cp >= 45 -> "أفضلية طفيفة للأبيض"
            cp <= -150 -> "أفضلية واضحة للأسود"
            cp <= -45 -> "أفضلية طفيفة للأسود"
            else -> "موقف متعادل تقريباً"
        }
    }
}
