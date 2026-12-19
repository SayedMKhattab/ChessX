package com.chessx.app.data

import android.content.Context
import com.chessx.app.chess.PieceColor
import com.chessx.app.coach.CoachPlayStyle
import com.chessx.app.coach.MoveClassificationThresholds

data class UserSettings(
    val playerColor: PieceColor = PieceColor.WHITE,
    val stockfishThreads: Int = 4,
    val stockfishHashMb: Int = 64,
    val multiPvCount: Int = 5,
    val quickAnalysisDepth: Int = 16,
    val quickAnalysisTimeMs: Long = 3500L,
    val deepAnalysisDepth: Int = 22,
    val deepAnalysisTimeMs: Long = 10000L,
    val showCoordinates: Boolean = true,
    val showBestMoveArrow: Boolean = true,
    val showAllMoveMarks: Boolean = true,
    val analyzeOpponentMoves: Boolean = true,
    val playStyle: CoachPlayStyle = CoachPlayStyle.BALANCED,
    val thresholds: MoveClassificationThresholds = MoveClassificationThresholds()
)

class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("chessx_settings", Context.MODE_PRIVATE)

    fun load(): UserSettings {
        val colorName = prefs.getString(KEY_COLOR, PieceColor.WHITE.name) ?: PieceColor.WHITE.name
        val color = runCatching { PieceColor.valueOf(colorName) }.getOrDefault(PieceColor.WHITE)
        val styleName = prefs.getString(KEY_PLAY_STYLE, CoachPlayStyle.BALANCED.name) ?: CoachPlayStyle.BALANCED.name
        val style = runCatching { CoachPlayStyle.valueOf(styleName) }.getOrDefault(CoachPlayStyle.BALANCED)
        val thresholds = MoveClassificationThresholds(
            minVerificationDepth = prefs.getInt(KEY_MIN_VERIFY_DEPTH, 10).coerceIn(8, 18),
            inaccuracyThresholdCp = prefs.getInt(KEY_INACCURACY_CP, 50).coerceIn(30, 90),
            mistakeThresholdCp = prefs.getInt(KEY_MISTAKE_CP, 120).coerceIn(90, 200),
            blunderThresholdCp = prefs.getInt(KEY_BLUNDER_CP, 250).coerceIn(200, 450)
        )
        return UserSettings(
            playerColor = color,
            stockfishThreads = prefs.getInt(KEY_THREADS, 4).coerceIn(1, 8),
            stockfishHashMb = prefs.getInt(KEY_HASH, 64).coerceIn(16, 256),
            multiPvCount = prefs.getInt(KEY_MULTIPV, 5).coerceIn(3, 5),
            quickAnalysisDepth = prefs.getInt(KEY_QUICK_DEPTH, 16).coerceIn(10, 20),
            quickAnalysisTimeMs = prefs.getLong(KEY_QUICK_TIME_MS, 3500L).coerceIn(1500L, 6000L),
            deepAnalysisDepth = prefs.getInt(KEY_DEEP_DEPTH, 22).coerceIn(16, 28),
            deepAnalysisTimeMs = prefs.getLong(KEY_DEEP_TIME_MS, 10000L).coerceIn(4000L, 20000L),
            showCoordinates = prefs.getBoolean(KEY_COORDS, true),
            showBestMoveArrow = prefs.getBoolean(KEY_ARROW, true),
            showAllMoveMarks = prefs.getBoolean(KEY_ALL_MARKS, true),
            analyzeOpponentMoves = prefs.getBoolean(KEY_ANALYZE_OPPONENT, true),
            playStyle = style,
            thresholds = thresholds
        )
    }

    fun save(settings: UserSettings) {
        prefs.edit()
            .putString(KEY_COLOR, settings.playerColor.name)
            .putInt(KEY_THREADS, settings.stockfishThreads)
            .putInt(KEY_HASH, settings.stockfishHashMb)
            .putInt(KEY_MULTIPV, settings.multiPvCount)
            .putInt(KEY_QUICK_DEPTH, settings.quickAnalysisDepth)
            .putLong(KEY_QUICK_TIME_MS, settings.quickAnalysisTimeMs)
            .putInt(KEY_DEEP_DEPTH, settings.deepAnalysisDepth)
            .putLong(KEY_DEEP_TIME_MS, settings.deepAnalysisTimeMs)
            .putBoolean(KEY_COORDS, settings.showCoordinates)
            .putBoolean(KEY_ARROW, settings.showBestMoveArrow)
            .putBoolean(KEY_ALL_MARKS, settings.showAllMoveMarks)
            .putBoolean(KEY_ANALYZE_OPPONENT, settings.analyzeOpponentMoves)
            .putString(KEY_PLAY_STYLE, settings.playStyle.name)
            .putInt(KEY_MIN_VERIFY_DEPTH, settings.thresholds.minVerificationDepth)
            .putInt(KEY_INACCURACY_CP, settings.thresholds.inaccuracyThresholdCp)
            .putInt(KEY_MISTAKE_CP, settings.thresholds.mistakeThresholdCp)
            .putInt(KEY_BLUNDER_CP, settings.thresholds.blunderThresholdCp)
            .apply()
    }

    companion object {
        private const val KEY_COLOR = "player_color"
        private const val KEY_THREADS = "stockfish_threads"
        private const val KEY_HASH = "stockfish_hash_mb"
        private const val KEY_MULTIPV = "stockfish_multipv"
        private const val KEY_QUICK_DEPTH = "quick_depth"
        private const val KEY_QUICK_TIME_MS = "quick_time_ms"
        private const val KEY_DEEP_DEPTH = "deep_depth"
        private const val KEY_DEEP_TIME_MS = "deep_time_ms"
        private const val KEY_COORDS = "show_coords"
        private const val KEY_ARROW = "show_arrow"
        private const val KEY_ALL_MARKS = "show_all_marks"
        private const val KEY_ANALYZE_OPPONENT = "analyze_opponent"
        private const val KEY_PLAY_STYLE = "coach_play_style"
        private const val KEY_MIN_VERIFY_DEPTH = "min_verify_depth"
        private const val KEY_INACCURACY_CP = "inaccuracy_cp"
        private const val KEY_MISTAKE_CP = "mistake_cp"
        private const val KEY_BLUNDER_CP = "blunder_cp"
    }
}
