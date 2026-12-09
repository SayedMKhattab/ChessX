package com.chessx.app.engine

data class UciInfoLine(
    val depth: Int,
    val selDepth: Int?,
    val multiPv: Int,
    val scoreCp: Int?,
    val mateIn: Int?,
    val isBound: Boolean,
    val pvMoves: List<String>,
    val nodes: Long?,
    val nps: Long?,
    val timeMs: Long?
)

object UciProtocolParser {

    fun parseInfoLine(line: String): UciInfoLine? {
        if (!line.startsWith("info ")) return null
        val tokens = line.trim().split(Regex("\\s+"))
        if (tokens.contains("string")) return null

        var depth: Int? = null
        var selDepth: Int? = null
        var multiPv = 1
        var scoreCp: Int? = null
        var mateIn: Int? = null
        var isBound = false
        var nodes: Long? = null
        var nps: Long? = null
        var timeMs: Long? = null
        val pvMoves = mutableListOf<String>()

        var i = 1
        while (i < tokens.size) {
            when (tokens[i]) {
                "depth" -> {
                    depth = tokens.getOrNull(i + 1)?.toIntOrNull()
                    i += 2
                }
                "seldepth" -> {
                    selDepth = tokens.getOrNull(i + 1)?.toIntOrNull()
                    i += 2
                }
                "multipv" -> {
                    multiPv = tokens.getOrNull(i + 1)?.toIntOrNull() ?: 1
                    i += 2
                }
                "nodes" -> {
                    nodes = tokens.getOrNull(i + 1)?.toLongOrNull()
                    i += 2
                }
                "nps" -> {
                    nps = tokens.getOrNull(i + 1)?.toLongOrNull()
                    i += 2
                }
                "time" -> {
                    timeMs = tokens.getOrNull(i + 1)?.toLongOrNull()
                    i += 2
                }
                "score" -> {
                    val kind = tokens.getOrNull(i + 1)
                    val value = tokens.getOrNull(i + 2)?.toIntOrNull()
                    if (kind == "cp" && value != null) {
                        scoreCp = value
                        mateIn = null
                    } else if (kind == "mate" && value != null) {
                        mateIn = value
                        scoreCp = null
                    }
                    val maybeBound = tokens.getOrNull(i + 3)
                    if (maybeBound == "lowerbound" || maybeBound == "upperbound") {
                        isBound = true
                        i += 4
                    } else {
                        i += 3
                    }
                }
                "pv" -> {
                    for (j in (i + 1) until tokens.size) {
                        val moveToken = tokens[j]
                        if (moveToken.length in 4..5) {
                            pvMoves.add(moveToken)
                        }
                    }
                    break
                }
                else -> i++
            }
        }

        if (depth == null || pvMoves.isEmpty()) return null
        if (scoreCp == null && mateIn == null) return null

        return UciInfoLine(
            depth = depth,
            selDepth = selDepth,
            multiPv = multiPv,
            scoreCp = scoreCp,
            mateIn = mateIn,
            isBound = isBound,
            pvMoves = pvMoves,
            nodes = nodes,
            nps = nps,
            timeMs = timeMs
        )
    }

    fun parseBestMove(line: String): Pair<String, String?>? {
        if (!line.startsWith("bestmove ")) return null
        val tokens = line.trim().split(Regex("\\s+"))
        val best = tokens.getOrNull(1)?.takeIf { it != "(none)" && it.length in 4..5 } ?: return null
        val ponderIdx = tokens.indexOf("ponder")
        val ponder = if (ponderIdx != -1) tokens.getOrNull(ponderIdx + 1) else null
        return best to ponder
    }
}
