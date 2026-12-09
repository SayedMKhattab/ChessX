package com.chessx.app.data

import android.content.Context
import com.chessx.app.chess.PieceColor
import org.json.JSONArray
import org.json.JSONObject

data class AnalysisHistoryEntry(
    val id: String,
    val timestampMillis: Long,
    val playerColor: PieceColor,
    val fen: String,
    val bestMoveSan: String,
    val evaluationLabel: String,
    val summary: String
)

class AnalysisHistoryRepository(context: Context) {

    private val prefs = context.getSharedPreferences("chessx_history", Context.MODE_PRIVATE)

    fun loadAll(): List<AnalysisHistoryEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        AnalysisHistoryEntry(
                            id = obj.getString("id"),
                            timestampMillis = obj.getLong("ts"),
                            playerColor = PieceColor.valueOf(obj.getString("color")),
                            fen = obj.getString("fen"),
                            bestMoveSan = obj.getString("bestSan"),
                            evaluationLabel = obj.getString("eval"),
                            summary = obj.getString("summary")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun addEntry(entry: AnalysisHistoryEntry) {
        val current = loadAll().toMutableList()
        // Avoid duplicate consecutive entries for the exact same FEN and move
        if (current.firstOrNull()?.let { it.fen == entry.fen && it.bestMoveSan == entry.bestMoveSan } == true) {
            return
        }
        current.add(0, entry)
        val trimmed = current.take(40)
        saveAll(trimmed)
    }

    fun clearAll() {
        prefs.edit().remove(KEY_ENTRIES).apply()
    }

    private fun saveAll(entries: List<AnalysisHistoryEntry>) {
        val array = JSONArray()
        for (item in entries) {
            val obj = JSONObject()
                .put("id", item.id)
                .put("ts", item.timestampMillis)
                .put("color", item.playerColor.name)
                .put("fen", item.fen)
                .put("bestSan", item.bestMoveSan)
                .put("eval", item.evaluationLabel)
                .put("summary", item.summary)
            array.put(obj)
        }
        prefs.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }

    companion object {
        private const val KEY_ENTRIES = "entries_json"
    }
}
