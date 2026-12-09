package com.chessx.app.data

import android.content.Context
import com.chessx.app.chess.PieceColor

data class UserSettings(
    val playerColor: PieceColor = PieceColor.WHITE,
    val stockfishThreads: Int = 2,
    val stockfishHashMb: Int = 16,
    val quickAnalysisDepth: Int = 12,
    val deepAnalysisDepth: Int = 18,
    val showCoordinates: Boolean = true,
    val showBestMoveArrow: Boolean = true
)

class SettingsRepository(context: Context) {

    private val prefs = context.getSharedPreferences("chessx_settings", Context.MODE_PRIVATE)

    fun load(): UserSettings {
        val colorName = prefs.getString(KEY_COLOR, PieceColor.WHITE.name) ?: PieceColor.WHITE.name
        val color = runCatching { PieceColor.valueOf(colorName) }.getOrDefault(PieceColor.WHITE)
        return UserSettings(
            playerColor = color,
            stockfishThreads = prefs.getInt(KEY_THREADS, 2).coerceIn(1, 4),
            stockfishHashMb = prefs.getInt(KEY_HASH, 16).coerceIn(8, 64),
            quickAnalysisDepth = prefs.getInt(KEY_QUICK_DEPTH, 12).coerceIn(6, 16),
            deepAnalysisDepth = prefs.getInt(KEY_DEEP_DEPTH, 18).coerceIn(14, 22),
            showCoordinates = prefs.getBoolean(KEY_COORDS, true),
            showBestMoveArrow = prefs.getBoolean(KEY_ARROW, true)
        )
    }

    fun save(settings: UserSettings) {
        prefs.edit()
            .putString(KEY_COLOR, settings.playerColor.name)
            .putInt(KEY_THREADS, settings.stockfishThreads)
            .putInt(KEY_HASH, settings.stockfishHashMb)
            .putInt(KEY_QUICK_DEPTH, settings.quickAnalysisDepth)
            .putInt(KEY_DEEP_DEPTH, settings.deepAnalysisDepth)
            .putBoolean(KEY_COORDS, settings.showCoordinates)
            .putBoolean(KEY_ARROW, settings.showBestMoveArrow)
            .apply()
    }

    companion object {
        private const val KEY_COLOR = "player_color"
        private const val KEY_THREADS = "stockfish_threads"
        private const val KEY_HASH = "stockfish_hash_mb"
        private const val KEY_QUICK_DEPTH = "quick_depth"
        private const val KEY_DEEP_DEPTH = "deep_depth"
        private const val KEY_COORDS = "show_coords"
        private const val KEY_ARROW = "show_arrow"
    }
}
