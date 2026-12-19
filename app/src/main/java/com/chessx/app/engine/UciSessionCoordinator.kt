package com.chessx.app.engine

import com.chessx.app.chess.BoardState
import com.chessx.app.chess.FenParser
import com.chessx.app.chess.Move
import com.chessx.app.chess.MoveGenerator
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.SanFormatter
import java.util.Locale

data class SearchRequest(
    val searchId: Long,
    val fen: String,
    val board: BoardState,
    val mode: AnalysisMode,
    val targetDepth: Int,
    val moveTimeMs: Long
)

interface UciTransport {
    fun sendCommand(command: String)
}

/**
 * Pure-Kotlin UCI session coordinator guaranteeing:
 * 1. Strict UCI handshake (`uci` -> `uciok`, `setoption`, `isready` -> `readyok`).
 * 2. Strict search serialization (`stop` -> wait for `bestmove` of previous search -> `position fen` + `go`),
 *    preventing stale `info` / `bestmove` lines from leaking into newer positions.
 * 3. MultiPV=3 candidate tracking and legal PV validation against the exact BoardState.
 * 4. Recommendation stability statuses (`ANALYZING`, `PRELIMINARY`, `UPDATED`, `FINAL`) and change-reason explanation.
 */
class UciSessionCoordinator(
    private val transport: UciTransport,
    private val onStatusChanged: (EngineStatus) -> Unit,
    private val onAnalysisChanged: (EngineAnalysis?) -> Unit,
    private val onSearchCancelled: (Long) -> Unit = {},
    initialMultiPv: Int = DEFAULT_MULTI_PV
) {
    private val lock = Any()

    private var engineName: String = "Stockfish"
    private var threads: Int = 4
    private var hashMb: Int = 64
    private var multiPvCount: Int = initialMultiPv.coerceIn(1, 5)

    private var uciInitialized = false
    private var engineReady = false

    private var activeSearch: SearchRequest? = null
    private var stoppingActiveSearch = false
    private var pendingSearch: SearchRequest? = null
    private var nextSearchId = 1L

    private val currentCandidates = mutableMapOf<Int, UciInfoLine>()
    private var highestPublishedDepth = 0
    private var displayedBestMoveUci: String? = null
    private var displayedScoreForSideCp: Int? = null
    private var displayedMateForSide: Int? = null
    private var lastPublishedChangeReason: String? = null
    private var lastPreviousMoveUci: String? = null
    private var lastPublishedSnapshotSignature: String = ""

    fun startHandshake(threads: Int, hashMb: Int, multiPv: Int = this.multiPvCount) {
        synchronized(lock) {
            this.threads = threads.coerceIn(1, 8)
            this.hashMb = hashMb.coerceIn(16, 256)
            this.multiPvCount = multiPv.coerceIn(1, 5)
            uciInitialized = false
            engineReady = false
            activeSearch?.let { onSearchCancelled(it.searchId) }
            pendingSearch?.let { onSearchCancelled(it.searchId) }
            activeSearch = null
            stoppingActiveSearch = false
            pendingSearch = null
            onStatusChanged(EngineStatus.Initializing)
            transport.sendCommand("uci")
        }
    }

    fun updateOptions(threads: Int, hashMb: Int, multiPv: Int = this.multiPvCount) {
        val safeT = threads.coerceIn(1, 8)
        val safeH = hashMb.coerceIn(16, 256)
        val safeMp = multiPv.coerceIn(1, 5)
        synchronized(lock) {
            if (safeT == this.threads && safeH == this.hashMb && safeMp == this.multiPvCount) return
            this.threads = safeT
            this.hashMb = safeH
            this.multiPvCount = safeMp
            if (!uciInitialized) return
            if (activeSearch != null && !stoppingActiveSearch) {
                stoppingActiveSearch = true
                transport.sendCommand("stop")
            }
            engineReady = false
            transport.sendCommand("setoption name Threads value $safeT")
            transport.sendCommand("setoption name Hash value $safeH")
            transport.sendCommand("setoption name MultiPV value $safeMp")
            transport.sendCommand("isready")
        }
    }

    fun requestAnalysis(
        fen: String,
        mode: AnalysisMode,
        targetDepth: Int,
        moveTimeMs: Long
    ): Result<Long> {
        val parsedBoard = FenParser.parse(fen).getOrElse {
            return Result.failure(it)
        }

        synchronized(lock) {
            val normalizedFen = parsedBoard.toFen()
            val req = SearchRequest(
                searchId = nextSearchId++,
                fen = normalizedFen,
                board = parsedBoard,
                mode = mode,
                targetDepth = targetDepth.coerceIn(6, 28),
                moveTimeMs = moveTimeMs.coerceIn(400L, 30000L)
            )

            // Only clear displayed analysis when the position actually changed so arrows never blink during deeper re-analysis
            val currentActiveFen = activeSearch?.fen
            if (currentActiveFen == null || currentActiveFen != normalizedFen) {
                onAnalysisChanged(null)
            }

            if (!engineReady) {
                pendingSearch?.let { onSearchCancelled(it.searchId) }
                pendingSearch = req
                return Result.success(req.searchId)
            }

            if (activeSearch != null) {
                pendingSearch?.let { onSearchCancelled(it.searchId) }
                pendingSearch = req
                if (!stoppingActiveSearch) {
                    stoppingActiveSearch = true
                    transport.sendCommand("stop")
                }
                return Result.success(req.searchId)
            }

            dispatchSearchLocked(req)
            return Result.success(req.searchId)
        }
    }

    fun stopCurrentSearch() {
        synchronized(lock) {
            pendingSearch?.let { onSearchCancelled(it.searchId) }
            pendingSearch = null
            if (activeSearch != null && !stoppingActiveSearch) {
                stoppingActiveSearch = true
                transport.sendCommand("stop")
            }
            onAnalysisChanged(null)
            if (engineReady && activeSearch == null) {
                onStatusChanged(EngineStatus.Ready(engineName))
            }
        }
    }

    fun handleLine(rawLine: String) {
        val line = rawLine.trim()
        if (line.isEmpty()) return

        synchronized(lock) {
            if (line.startsWith("id name ")) {
                engineName = line.removePrefix("id name ").trim().ifEmpty { "Stockfish" }
                return
            }

            if (line == "uciok") {
                uciInitialized = true
                transport.sendCommand("setoption name Threads value $threads")
                transport.sendCommand("setoption name Hash value $hashMb")
                transport.sendCommand("setoption name MultiPV value $multiPvCount")
                transport.sendCommand("setoption name UCI_LimitStrength value false")
                transport.sendCommand("setoption name Skill Level value 20")
                transport.sendCommand("setoption name Move Overhead value 10")
                transport.sendCommand("isready")
                return
            }

            if (line == "readyok") {
                engineReady = true
                val pending = pendingSearch
                if (activeSearch == null && pending != null) {
                    pendingSearch = null
                    dispatchSearchLocked(pending)
                } else if (activeSearch == null) {
                    onStatusChanged(EngineStatus.Ready(engineName))
                }
                return
            }

            val current = activeSearch ?: return

            if (line.startsWith("info ")) {
                // While stopping an old search, discard all incoming info lines immediately
                if (stoppingActiveSearch || pendingSearch != null) return

                val info = UciProtocolParser.parseInfoLine(line) ?: return
                // Ignore unstable upperbound/lowerbound fail-low/fail-high ticks
                if (info.isBound) return
                if (info.multiPv !in 1..multiPvCount) return

                // Reject info line if its first move is not even legal on the exact board position!
                val firstMove = Move.fromUci(info.pvMoves.first()) ?: return
                val legalMoves = MoveGenerator.generateLegalMoves(current.board)
                if (legalMoves.none { it == firstMove }) return

                currentCandidates[info.multiPv] = info

                // Emit stable updates only when PV1 strictly advances in depth (or first publish),
                // or when the full MultiPV batch completes at the current depth without repeating identical snapshots.
                val pv1 = currentCandidates[1] ?: return
                val minPublishDepth = if (current.mode == AnalysisMode.QUICK) 4 else 5
                val isFirstPublish = displayedBestMoveUci == null && pv1.depth >= minPublishDepth
                val isPv1Advance = info.multiPv == 1 && pv1.depth >= minPublishDepth && (isFirstPublish || pv1.depth > highestPublishedDepth)
                val completedAtDepth = (1..multiPvCount).count { idx ->
                    (currentCandidates[idx]?.depth ?: 0) >= pv1.depth
                }
                val isFullBatchComplete = info.multiPv in 2..multiPvCount &&
                    pv1.depth >= minPublishDepth &&
                    info.depth >= pv1.depth &&
                    completedAtDepth == multiPvCount
                val isNewCandidateCountAtDepth = if (isFullBatchComplete) {
                    val sig = buildSnapshotSignatureLocked(pv1.depth)
                    sig != lastPublishedSnapshotSignature
                } else {
                    false
                }

                if (isPv1Advance || isNewCandidateCountAtDepth) {
                    publishSnapshotLocked(current, isFinal = false, overrideBestUci = null)
                    if (isPv1Advance) {
                        onStatusChanged(
                            EngineStatus.Analyzing(
                                engineName = engineName,
                                depth = pv1.depth,
                                nodes = pv1.nodes ?: 0L
                            )
                        )
                    }
                }
                return
            }

            if (line.startsWith("bestmove ")) {
                val parsed = UciProtocolParser.parseBestMove(line)
                val wasStoppingOrSuperseded = stoppingActiveSearch || pendingSearch != null
                activeSearch = null
                stoppingActiveSearch = false

                if (!wasStoppingOrSuperseded && parsed != null) {
                    val bestMoveObj = Move.fromUci(parsed.first)
                    val isLegalBest = bestMoveObj != null &&
                        MoveGenerator.generateLegalMoves(current.board).any { it == bestMoveObj }
                    if (isLegalBest) {
                        publishSnapshotLocked(
                            current = current,
                            isFinal = true,
                            overrideBestUci = parsed.first
                        )
                    } else {
                        onSearchCancelled(current.searchId)
                    }
                } else {
                    onSearchCancelled(current.searchId)
                }

                val nextReq = pendingSearch
                if (nextReq != null) {
                    pendingSearch = null
                    dispatchSearchLocked(nextReq)
                } else {
                    onStatusChanged(EngineStatus.Ready(engineName))
                }
            }
        }
    }

    private fun dispatchSearchLocked(req: SearchRequest) {
        activeSearch = req
        stoppingActiveSearch = false
        currentCandidates.clear()
        highestPublishedDepth = 0
        displayedBestMoveUci = null
        displayedScoreForSideCp = null
        displayedMateForSide = null
        lastPublishedChangeReason = null
        lastPreviousMoveUci = null
        lastPublishedSnapshotSignature = ""

        onStatusChanged(EngineStatus.Analyzing(engineName, 0, 0L))
        transport.sendCommand("position fen ${req.fen}")
        transport.sendCommand("go depth ${req.targetDepth} movetime ${req.moveTimeMs}")
    }

    private fun buildSnapshotSignatureLocked(depth: Int): String {
        val moves = (1..multiPvCount).mapNotNull { idx ->
            currentCandidates[idx]?.pvMoves?.firstOrNull()
        }
        return "$depth:${moves.joinToString(",")}"
    }

    private fun publishSnapshotLocked(
        current: SearchRequest,
        isFinal: Boolean,
        overrideBestUci: String?
    ) {
        val pv1 = currentCandidates[1]
        val orderedInfos = (1..multiPvCount)
            .mapNotNull { currentCandidates[it] }
            .distinctBy { it.pvMoves.firstOrNull() }

        val candidates = if (orderedInfos.isNotEmpty()) {
            orderedInfos.mapIndexedNotNull { idx, info ->
                val rawFirst = if (idx == 0 && overrideBestUci != null) overrideBestUci else info.pvMoves.firstOrNull()
                val validatedPv = validatePvLegality(
                    startBoard = current.board,
                    rawMoves = if (idx == 0 && overrideBestUci != null && info.pvMoves.firstOrNull() != overrideBestUci) {
                        listOf(overrideBestUci)
                    } else {
                        info.pvMoves
                    }
                )
                if (rawFirst == null || validatedPv.isEmpty()) return@mapIndexedNotNull null
                val sign = if (current.board.sideToMove == PieceColor.WHITE) 1 else -1
                CandidateMoveAnalysis(
                    rank = idx + 1,
                    bestMoveUci = validatedPv.first(),
                    scoreCpFromWhite = info.scoreCp?.times(sign),
                    mateInFromWhite = info.mateIn?.times(sign),
                    depth = info.depth,
                    nodes = info.nodes,
                    pvMoves = validatedPv
                )
            }
        } else if (overrideBestUci != null) {
            val validatedPv = validatePvLegality(current.board, listOf(overrideBestUci))
            if (validatedPv.isEmpty()) emptyList()
            else listOf(
                CandidateMoveAnalysis(
                    rank = 1,
                    bestMoveUci = validatedPv.first(),
                    scoreCpFromWhite = 0,
                    mateInFromWhite = null,
                    depth = 1,
                    nodes = null,
                    pvMoves = validatedPv
                )
            )
        } else {
            emptyList()
        }

        val topCandidate = candidates.firstOrNull() ?: return
        val topDepth = pv1?.depth ?: topCandidate.depth
        highestPublishedDepth = maxOf(highestPublishedDepth, topDepth)

        // Track stability & explain why recommendation changed if deeper search switched moves
        val prevMove = displayedBestMoveUci
        val newMove = topCandidate.bestMoveUci
        val sideToMove = current.board.sideToMove
        val newScoreSide = topCandidate.scoreCpFor(sideToMove)
        val newMateSide = topCandidate.mateInFor(sideToMove)

        val status = when {
            isFinal -> RecommendationStatus.FINAL
            prevMove == null -> RecommendationStatus.PRELIMINARY
            prevMove != newMove -> {
                val prevSan = Move.fromUci(prevMove)?.let { SanFormatter.toSan(current.board, it) } ?: prevMove
                val newSan = Move.fromUci(newMove)?.let { SanFormatter.toSan(current.board, it) } ?: newMove
                lastPreviousMoveUci = prevMove
                lastPublishedChangeReason = buildChangeReasonArabic(
                    prevSan = prevSan,
                    newSan = newSan,
                    depth = topDepth,
                    oldCp = displayedScoreForSideCp,
                    newCp = newScoreSide,
                    oldMate = displayedMateForSide,
                    newMate = newMateSide
                )
                RecommendationStatus.UPDATED
            }
            lastPublishedChangeReason != null -> RecommendationStatus.UPDATED
            else -> RecommendationStatus.PRELIMINARY
        }

        displayedBestMoveUci = newMove
        displayedScoreForSideCp = newScoreSide
        displayedMateForSide = newMateSide
        lastPublishedSnapshotSignature = "$topDepth:${candidates.joinToString(",") { it.bestMoveUci }}"

        val analysis = EngineAnalysis(
            positionId = current.fen,
            searchId = current.searchId,
            sideToMove = sideToMove,
            mode = current.mode,
            recommendationStatus = status,
            depth = topDepth,
            nodes = pv1?.nodes ?: topCandidate.nodes ?: 0L,
            nps = pv1?.nps,
            elapsedMs = pv1?.timeMs ?: 0L,
            isFinal = isFinal,
            candidates = candidates,
            previousBestMoveUci = lastPreviousMoveUci,
            changeReasonArabic = lastPublishedChangeReason
        )
        onAnalysisChanged(analysis)
    }

    private fun buildChangeReasonArabic(
        prevSan: String,
        newSan: String,
        depth: Int,
        oldCp: Int?,
        newCp: Int?,
        oldMate: Int?,
        newMate: Int?
    ): String {
        if (newMate != null && newMate > 0 && (oldMate == null || newMate < oldMate)) {
            return "تم تحديث التوصية عند العمق $depth من $prevSan إلى $newSan لأن البحث الأعمق اكتشف مسار كش ملك خلال $newMate نقلات."
        }
        if (oldCp != null && newCp != null) {
            val gain = (newCp - oldCp) / 100.0
            if (gain >= 0.15) {
                val gainStr = String.format(Locale.US, "+%.2f", gain)
                return "تم تحديث التوصية عند العمق $depth من $prevSan إلى $newSan بعد اكتشاف أفضلية أعلى بمقدار $gainStr بيدق."
            }
        }
        return "تم تحديث التوصية عند العمق $depth من $prevSan إلى $newSan بعد فحص تفريعات أعمق أظهرت تناسقاً أفضل."
    }

    companion object {
        const val DEFAULT_MULTI_PV = 5

        fun validatePvLegality(startBoard: BoardState, rawMoves: List<String>): List<String> {
            val result = mutableListOf<String>()
            var board = startBoard
            for (uci in rawMoves) {
                val move = Move.fromUci(uci) ?: break
                val legal = MoveGenerator.generateLegalMoves(board)
                val matched = legal.firstOrNull { it == move } ?: break
                result.add(matched.toUci())
                board = MoveGenerator.applyMove(board, matched)
            }
            return result
        }
    }
}
