package com.chessx.app.data

import android.content.Context
import com.chessx.app.chess.BoardState
import com.chessx.app.chess.FenParser
import com.chessx.app.chess.Move
import com.chessx.app.chess.MoveGenerator
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.SanFormatter
import org.json.JSONArray
import org.json.JSONObject

enum class PuzzleDifficulty(val arabicLabel: String, val badgeHex: String) {
    EASY("سهل", "#4ADE80"),
    MEDIUM("متوسط", "#FBBF24"),
    HARD("صعب", "#FB923C"),
    MASTER("أستاذ", "#22D3EE")
}

enum class PuzzleSolveStatus {
    IDLE,
    SOLVING,
    OPPONENT_REPLYING,
    WRONG_MOVE,
    SOLVED,
    SHOWING_SOLUTION
}

data class ChessPuzzle(
    val id: String,
    val title: String,
    val fen: String,
    val solutionUcis: List<String>,
    val solutionSans: List<String>,
    val sideToMove: PieceColor,
    val themeArabic: String,
    val hintArabic: String,
    val difficulty: PuzzleDifficulty,
    val isBuiltIn: Boolean = false,
    val isSolved: Boolean = false,
    val attempts: Int = 0,
    val createdAtMillis: Long = 0L
)

private data class PuzzleProgress(
    val isSolved: Boolean = false,
    val attempts: Int = 0
)

class PuzzleRepository(context: Context) {

    private val prefs = context.getSharedPreferences("chessx_puzzles", Context.MODE_PRIVATE)

    fun loadAllPuzzles(): List<ChessPuzzle> {
        val progressMap = loadProgressMap()
        val builtIns = builtInPuzzles().map { p ->
            val prog = progressMap[p.id]
            p.copy(
                isSolved = prog?.isSolved ?: false,
                attempts = prog?.attempts ?: 0
            )
        }
        val customs = loadCustomPuzzles().map { p ->
            val prog = progressMap[p.id]
            p.copy(
                isSolved = prog?.isSolved ?: p.isSolved,
                attempts = prog?.attempts ?: p.attempts
            )
        }
        return customs + builtIns
    }

    fun loadCustomPuzzles(): List<ChessPuzzle> {
        val raw = prefs.getString(KEY_CUSTOM_PUZZLES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val uciArr = obj.getJSONArray("ucis")
                    val sanArr = obj.optJSONArray("sans")
                    val ucis = buildList {
                        for (j in 0 until uciArr.length()) add(uciArr.getString(j))
                    }
                    val sans = buildList {
                        if (sanArr != null) {
                            for (j in 0 until sanArr.length()) add(sanArr.getString(j))
                        }
                    }
                    val color = runCatching { PieceColor.valueOf(obj.getString("side")) }.getOrDefault(PieceColor.WHITE)
                    val diff = runCatching { PuzzleDifficulty.valueOf(obj.optString("diff", "MEDIUM")) }
                        .getOrDefault(PuzzleDifficulty.MEDIUM)
                    add(
                        ChessPuzzle(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            fen = obj.getString("fen"),
                            solutionUcis = ucis,
                            solutionSans = if (sans.size == ucis.size) sans else ucis,
                            sideToMove = color,
                            themeArabic = obj.optString("theme", "تكتيك حر"),
                            hintArabic = obj.optString("hint", "ابحث عن أقوى نقلة إجبارية."),
                            difficulty = diff,
                            isBuiltIn = false,
                            createdAtMillis = obj.optLong("ts", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomPuzzle(puzzle: ChessPuzzle) {
        val current = loadCustomPuzzles().filterNot { it.id == puzzle.id }.toMutableList()
        current.add(0, puzzle.copy(isBuiltIn = false))
        saveCustomList(current.take(100))
    }

    fun deleteCustomPuzzle(id: String) {
        val filtered = loadCustomPuzzles().filterNot { it.id == id }
        saveCustomList(filtered)
        val prog = loadProgressMap().toMutableMap()
        if (prog.remove(id) != null) {
            saveProgressMap(prog)
        }
    }

    fun recordAttempt(puzzleId: String) {
        val prog = loadProgressMap().toMutableMap()
        val prev = prog[puzzleId] ?: PuzzleProgress()
        prog[puzzleId] = prev.copy(attempts = prev.attempts + 1)
        saveProgressMap(prog)
    }

    fun markSolved(puzzleId: String) {
        val prog = loadProgressMap().toMutableMap()
        val prev = prog[puzzleId] ?: PuzzleProgress()
        prog[puzzleId] = prev.copy(isSolved = true, attempts = prev.attempts + 1)
        saveProgressMap(prog)
    }

    fun loadStreak(): Int = prefs.getInt(KEY_STREAK, 0)

    fun saveStreak(streak: Int) {
        prefs.edit().putInt(KEY_STREAK, streak.coerceAtLeast(0)).apply()
    }

    private fun saveCustomList(list: List<ChessPuzzle>) {
        val arr = JSONArray()
        for (p in list) {
            val uciArr = JSONArray().apply { p.solutionUcis.forEach { put(it) } }
            val sanArr = JSONArray().apply { p.solutionSans.forEach { put(it) } }
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("title", p.title)
                    .put("fen", p.fen)
                    .put("ucis", uciArr)
                    .put("sans", sanArr)
                    .put("side", p.sideToMove.name)
                    .put("theme", p.themeArabic)
                    .put("hint", p.hintArabic)
                    .put("diff", p.difficulty.name)
                    .put("ts", p.createdAtMillis)
            )
        }
        prefs.edit().putString(KEY_CUSTOM_PUZZLES, arr.toString()).apply()
    }

    private fun loadProgressMap(): Map<String, PuzzleProgress> {
        val raw = prefs.getString(KEY_PROGRESS, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val item = obj.getJSONObject(key)
                    put(
                        key,
                        PuzzleProgress(
                            isSolved = item.optBoolean("solved", false),
                            attempts = item.optInt("attempts", 0)
                        )
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun saveProgressMap(map: Map<String, PuzzleProgress>) {
        val obj = JSONObject()
        for ((id, prog) in map) {
            obj.put(
                id,
                JSONObject()
                    .put("solved", prog.isSolved)
                    .put("attempts", prog.attempts)
            )
        }
        prefs.edit().putString(KEY_PROGRESS, obj.toString()).apply()
    }

    companion object {
        private const val KEY_CUSTOM_PUZZLES = "custom_puzzles_json"
        private const val KEY_PROGRESS = "puzzle_progress_json"
        private const val KEY_STREAK = "puzzle_streak"

        /**
         * Parses a solution string in either UCI (`d1d8 e2e8`) or SAN (`Rd8#`, `Qe8+ Rxe8 Rxe8#`)
         * and verifies every move is legal sequentially from the given starting FEN.
         */
        fun parseAndValidateSolution(
            fen: String,
            rawSolution: String
        ): Result<Pair<List<String>, List<String>>> {
            val startBoard = FenParser.parse(fen.trim()).getOrElse {
                return Result.failure(IllegalArgumentException("صيغة FEN غير صالحة: ${it.message}"))
            }
            val cleanedTokens = rawSolution
                .replace(Regex("\\d+\\.+"), " ")
                .replace(",", " ")
                .replace(";", " ")
                .trim()
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }

            if (cleanedTokens.isEmpty()) {
                return Result.failure(IllegalArgumentException("أضف نقلة واحدة على الأقل كحل للغز."))
            }

            var board: BoardState = startBoard
            val ucis = mutableListOf<String>()
            val sans = mutableListOf<String>()

            for (token in cleanedTokens) {
                val legalMoves = MoveGenerator.generateLegalMoves(board)
                val normalizedToken = token.trim().replace("+", "").replace("#", "").replace("!", "").replace("?", "")
                val matched = Move.fromUci(normalizedToken.lowercase())?.let { uciMove ->
                    legalMoves.firstOrNull { it == uciMove }
                } ?: legalMoves.firstOrNull { mv ->
                    val san = SanFormatter.toSan(board, mv)
                    san == token.trim() || san.replace("+", "").replace("#", "") == normalizedToken
                }

                if (matched == null) {
                    return Result.failure(
                        IllegalArgumentException("النقلة «$token» غير قانونية في هذا الموقف. تأكد من الدور الصحيح أو استخدم تسجيل الحل على الرقعة.")
                    )
                }
                val finalSan = SanFormatter.toSan(board, matched)
                ucis.add(matched.toUci())
                sans.add(finalSan)
                board = MoveGenerator.applyMove(board, matched)
            }

            return Result.success(ucis to sans)
        }

        fun builtInPuzzles(): List<ChessPuzzle> = listOf(
            ChessPuzzle(
                id = "builtin_back_rank_1",
                title = "كش ملك في الصف الخلفي",
                fen = "6k1/5ppp/8/8/8/8/5PPP/3R2K1 w - - 0 1",
                solutionUcis = listOf("d1d8"),
                solutionSans = listOf("Rd8#"),
                sideToMove = PieceColor.WHITE,
                themeArabic = "الصف الخلفي · مات في 1",
                hintArabic = "الملك الأسود محبوس خلف بيادقه — صعد بالقلعة للصف الثامن!",
                difficulty = PuzzleDifficulty.EASY,
                isBuiltIn = true
            ),
            ChessPuzzle(
                id = "builtin_scholars_mate",
                title = "ضربة الوزير القاضية",
                fen = "r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 4 4",
                solutionUcis = listOf("h5f7"),
                solutionSans = listOf("Qxf7#"),
                sideToMove = PieceColor.WHITE,
                themeArabic = "مات في 1 · مهاجمة f7",
                hintArabic = "المربع f7 محمي بالملك فقط والفيل يدعم الوزير.",
                difficulty = PuzzleDifficulty.EASY,
                isBuiltIn = true
            ),
            ChessPuzzle(
                id = "builtin_royal_fork",
                title = "شوكة الحصان الملكية",
                fen = "r3k3/8/4q3/1N6/8/8/5PPP/6K1 w - - 0 1",
                solutionUcis = listOf("b5c7"),
                solutionSans = listOf("Nc7+"),
                sideToMove = PieceColor.WHITE,
                themeArabic = "شوكة ثلاثية",
                hintArabic = "قفزة واحدة للحصان تهاجم الملك والقلعة والوزير معاً!",
                difficulty = PuzzleDifficulty.MEDIUM,
                isBuiltIn = true
            ),
            ChessPuzzle(
                id = "builtin_back_rank_decoy_2",
                title = "تضحية الوزير للمات",
                fen = "3r2k1/5ppp/8/8/8/8/4QPPP/4R1K1 w - - 0 1",
                solutionUcis = listOf("e2e8", "d8e8", "e1e8"),
                solutionSans = listOf("Qe8+", "Rxe8", "Rxe8#"),
                sideToMove = PieceColor.WHITE,
                themeArabic = "تضحية · مات في 2",
                hintArabic = "أجبر قلعة الخصم على ترك الصف أو الالتقاط على e8!",
                difficulty = PuzzleDifficulty.MEDIUM,
                isBuiltIn = true
            ),
            ChessPuzzle(
                id = "builtin_black_queen_sac",
                title = "لغز الأسود: تضحية القاضية",
                fen = "4r1k1/5ppp/8/8/8/8/4qPPP/3R2K1 b - - 0 1",
                solutionUcis = listOf("e2e1", "d1e1", "e8e1"),
                solutionSans = listOf("Qe1+", "Rxe1", "Rxe1#"),
                sideToMove = PieceColor.BLACK,
                themeArabic = "الأسود يلعب · مات في 2",
                hintArabic = "دور الأسود: ضحّ بالوزير في الصف الأول لفتح طريق كش الملك للقلعة!",
                difficulty = PuzzleDifficulty.HARD,
                isBuiltIn = true
            ),
            ChessPuzzle(
                id = "builtin_greek_gift",
                title = "تضحية الفيل الإغريقية",
                fen = "r1bq1rk1/ppp2ppp/2n1pn2/3p4/3P4/2NBPN2/PPP2PPP/R1BQK2R w KQ - 0 8",
                solutionUcis = listOf("d3h7", "g8h7", "f3g5"),
                solutionSans = listOf("Bxh7+", "Kxh7", "Ng5+"),
                sideToMove = PieceColor.WHITE,
                themeArabic = "تضحية عبقرية !!",
                hintArabic = "اضرب بيدق h7 بالفيل ثم تابع بهجوم الحصان بكش!",
                difficulty = PuzzleDifficulty.MASTER,
                isBuiltIn = true
            )
        )
    }
}
