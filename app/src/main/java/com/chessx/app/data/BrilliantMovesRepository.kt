package com.chessx.app.data

import android.content.Context
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.coach.BrilliantReasonType
import com.chessx.app.coach.ChessXMoveClass
import com.chessx.app.coach.MoveEvaluationRecord
import org.json.JSONArray
import org.json.JSONObject

class BrilliantMovesRepository(context: Context) {

    private val prefs = context.getSharedPreferences("chessx_brilliant_moves", Context.MODE_PRIVATE)

    fun loadAll(): List<MoveEvaluationRecord> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val contArray = obj.optJSONArray("contUcis")
                    val contUcis = buildList {
                        if (contArray != null) {
                            for (j in 0 until contArray.length()) {
                                add(contArray.getString(j))
                            }
                        }
                    }
                    val reasonName = obj.optString("reason", "")
                    val reason = runCatching {
                        if (reasonName.isNotBlank()) BrilliantReasonType.valueOf(reasonName) else null
                    }.getOrNull()
                    val sacName = obj.optString("sac", "")
                    val sacrificed = runCatching {
                        if (sacName.isNotBlank()) PieceType.valueOf(sacName) else null
                    }.getOrNull()

                    add(
                        MoveEvaluationRecord(
                            id = obj.getString("id"),
                            plyIndex = obj.optInt("ply", 0),
                            moveNumber = obj.optInt("moveNum", 1),
                            moverColor = PieceColor.valueOf(obj.getString("color")),
                            moveUci = obj.getString("uci"),
                            moveSan = obj.getString("san"),
                            fenBefore = obj.getString("fenBefore"),
                            fenAfter = obj.getString("fenAfter"),
                            classification = ChessXMoveClass.BRILLIANT,
                            reasonType = reason,
                            sacrificedPiece = sacrificed,
                            evalBeforeLabel = obj.getString("evalBefore"),
                            evalAfterLabel = obj.getString("evalAfter"),
                            cpLoss = obj.optInt("cpLoss", 0),
                            depthVerified = obj.optInt("depth", 10),
                            opponentBestReplySan = obj.optString("oppSan").takeIf { it.isNotBlank() },
                            opponentBestReplyUci = obj.optString("oppUci").takeIf { it.isNotBlank() },
                            tacticalContinuationSan = obj.optString("contSan", ""),
                            tacticalContinuationUcis = contUcis,
                            whyExceptionalArabic = obj.getString("why"),
                            alternativesWeakerArabic = obj.optString("alts", ""),
                            needsDeeperAnalysis = false,
                            timestampMillis = obj.optLong("ts", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveBrilliantMove(record: MoveEvaluationRecord) {
        if (record.classification != ChessXMoveClass.BRILLIANT || record.needsDeeperAnalysis) return
        val current = loadAll().toMutableList()
        if (current.any { it.id == record.id }) {
            return
        }
        current.add(0, record)
        saveAll(current.take(60))
    }

    fun clearAll() {
        prefs.edit().remove(KEY_ENTRIES).apply()
    }

    private fun saveAll(entries: List<MoveEvaluationRecord>) {
        val array = JSONArray()
        for (item in entries) {
            val contArr = JSONArray()
            item.tacticalContinuationUcis.forEach { contArr.put(it) }
            val obj = JSONObject()
                .put("id", item.id)
                .put("ply", item.plyIndex)
                .put("moveNum", item.moveNumber)
                .put("color", item.moverColor.name)
                .put("uci", item.moveUci)
                .put("san", item.moveSan)
                .put("fenBefore", item.fenBefore)
                .put("fenAfter", item.fenAfter)
                .put("reason", item.reasonType?.name ?: "")
                .put("sac", item.sacrificedPiece?.name ?: "")
                .put("evalBefore", item.evalBeforeLabel)
                .put("evalAfter", item.evalAfterLabel)
                .put("cpLoss", item.cpLoss)
                .put("depth", item.depthVerified)
                .put("oppSan", item.opponentBestReplySan ?: "")
                .put("oppUci", item.opponentBestReplyUci ?: "")
                .put("contSan", item.tacticalContinuationSan)
                .put("contUcis", contArr)
                .put("why", item.whyExceptionalArabic)
                .put("alts", item.alternativesWeakerArabic)
                .put("ts", item.timestampMillis)
            array.put(obj)
        }
        prefs.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }

    companion object {
        private const val KEY_ENTRIES = "brilliant_entries_json"
    }
}
