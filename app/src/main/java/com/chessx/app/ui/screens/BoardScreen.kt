package com.chessx.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.clickable
import com.chessx.app.chess.Move
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.chess.Square
import com.chessx.app.coach.ChessXMoveClass
import com.chessx.app.coach.MoveEvaluationRecord
import com.chessx.app.data.ChessUiState
import com.chessx.app.engine.AnalysisMode
import com.chessx.app.engine.EngineStatus
import com.chessx.app.engine.RecommendationStatus
import com.chessx.app.ui.board.ChessBoardView
import com.chessx.app.ui.theme.ChessXBorder
import com.chessx.app.ui.theme.ChessXCrimson
import com.chessx.app.ui.theme.ChessXEmerald
import com.chessx.app.ui.theme.ChessXGold
import com.chessx.app.ui.theme.ChessXSurface
import com.chessx.app.ui.theme.ChessXSurfaceElevated
import com.chessx.app.ui.theme.ChessXTextPrimary
import com.chessx.app.ui.theme.ChessXTextSecondary

@Composable
fun BoardScreen(
    state: ChessUiState,
    onSquareTap: (Square) -> Unit,
    onConfirmPromotion: (PieceType) -> Unit,
    onCancelPromotion: () -> Unit,
    onUndo: () -> Unit,
    onRestartWithColorPrompt: () -> Unit,
    onSelectMode: (AnalysisMode) -> Unit,
    onRequestDeeper: () -> Unit,
    onStepBackward: () -> Unit,
    onStepForward: () -> Unit,
    onGoToMoveIndex: (Int) -> Unit,
    onVerifyLastMove: () -> Unit,
    onReplayCombination: (MoveEvaluationRecord) -> Unit,
    onStopReplay: () -> Unit,
    onOpenBrilliantMoves: () -> Unit,
    onImportFenOrPgn: (String) -> Boolean,
    onExportFen: () -> String,
    onToggleColor: (PieceColor) -> Unit
) {
    val context = LocalContext.current
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var clipboardCopiedNotice by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Analysis Mode Selector (Quick / Deep / Review)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChessXSurface, RoundedCornerShape(10.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AnalysisMode.entries.forEach { mode ->
                val selected = state.analysisMode == mode
                Button(
                    onClick = { onSelectMode(mode) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selected) ChessXGold else Color.Transparent,
                        contentColor = if (selected) Color(0xFF111827) else ChessXTextSecondary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = mode.arabicName,
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        // Turn & Eval Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = when {
                        state.gameResult.isTerminal -> state.gameResult.arabicDescription
                        state.analysisMode == AnalysisMode.REVIEW -> "مراجعة دور: ${state.board.sideToMove.arabicName}"
                        state.board.sideToMove == state.playerColor -> "دورك الآن (${state.playerColor.arabicName})"
                        else -> "دور الخصم (${state.board.sideToMove.arabicName})"
                    },
                    color = ChessXTextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "لونك في الأسفل: ${state.playerColor.arabicName}",
                    color = ChessXTextSecondary,
                    fontSize = 12.sp
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { onToggleColor(state.playerColor.opposite()) }) {
                    Text("قلب اللون", color = ChessXGold, fontSize = 12.sp)
                }
                Box(
                    modifier = Modifier
                        .background(ChessXSurfaceElevated, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    val viewerColor = if (state.analysisMode == AnalysisMode.REVIEW) {
                        state.board.sideToMove
                    } else {
                        state.playerColor
                    }
                    val evalText = state.analysis?.let {
                        "${it.formatEvaluationArabic(viewerColor)} · د${it.depth}"
                    } ?: "—"
                    Text(
                        text = evalText,
                        color = ChessXEmerald,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }

        // Interactive 8x8 Chessboard
        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurface),
            border = BorderStroke(1.dp, ChessXBorder),
            shape = RoundedCornerShape(12.dp)
        ) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                factory = { ctx ->
                    ChessBoardView(ctx).apply {
                        onSquareTapped = { sq -> onSquareTap(sq) }
                    }
                },
                update = { boardView ->
                    val showArrow = state.settings.showBestMoveArrow &&
                        (state.analysisMode == AnalysisMode.REVIEW || state.board.sideToMove == state.playerColor)
                    val arrowMove = if (showArrow) {
                        state.analysis?.let { Move.fromUci(it.bestMoveUci) }
                    } else {
                        null
                    }
                    boardView.onSquareTapped = { sq -> onSquareTap(sq) }
                    boardView.updateState(
                        board = state.board,
                        playerColor = state.playerColor,
                        selected = state.selectedSquare,
                        legalMoves = state.legalDestinations,
                        lastMove = state.lastMove,
                        bestMoveArrow = arrowMove,
                        showCoordinates = state.settings.showCoordinates,
                        isInCheck = state.isInCheck,
                        highlightedClass = state.currentMoveEvaluation?.classification
                    )
                }
            )
        }

        // Position Review Step Controls (when moves exist)
        if (state.totalMovesCount > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { onGoToMoveIndex(0) },
                    enabled = state.currentMoveIndex > 0,
                    border = BorderStroke(1.dp, ChessXBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("البداية", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onStepBackward,
                    enabled = state.canUndo,
                    border = BorderStroke(1.dp, ChessXBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("السابق", fontSize = 11.sp)
                }
                Text(
                    text = "${state.currentMoveIndex}/${state.totalMovesCount}",
                    color = ChessXGold,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                OutlinedButton(
                    onClick = onStepForward,
                    enabled = state.canStepForward,
                    border = BorderStroke(1.dp, ChessXBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("التالي", fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = { onGoToMoveIndex(state.totalMovesCount) },
                    enabled = state.canStepForward,
                    border = BorderStroke(1.dp, ChessXBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("النهاية", fontSize = 11.sp)
                }
            }
        }

        // Action Buttons Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onUndo,
                enabled = state.canUndo,
                border = BorderStroke(1.dp, ChessXBorder),
                modifier = Modifier.weight(1f)
            ) {
                Text("تراجع", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = onRestartWithColorPrompt,
                border = BorderStroke(1.dp, ChessXBorder),
                modifier = Modifier.weight(1f)
            ) {
                Text("دور جديد", fontSize = 12.sp)
            }
            Button(
                onClick = onRequestDeeper,
                colors = ButtonDefaults.buttonColors(containerColor = ChessXEmerald, contentColor = Color(0xFF052E16)),
                modifier = Modifier.weight(1.25f)
            ) {
                Text("تحليل أعمق", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // FEN / PGN Import & Copy Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { showImportDialog = true },
                border = BorderStroke(1.dp, ChessXGold.copy(alpha = 0.5f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ChessXGold),
                modifier = Modifier.weight(1f)
            ) {
                Text("استيراد FEN / PGN", fontSize = 12.sp)
            }
            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("ChessX FEN", onExportFen()))
                    clipboardCopiedNotice = "تم نسخ FEN إلى الحافظة"
                },
                border = BorderStroke(1.dp, ChessXBorder),
                modifier = Modifier.weight(1f)
            ) {
                Text("نسخ FEN", fontSize = 12.sp)
            }
        }

        val notice = clipboardCopiedNotice ?: state.feedbackMessage
        if (!notice.isNullOrBlank()) {
            Text(text = notice, color = ChessXGold, fontSize = 12.sp)
        }

        // Move History Strip with ChessX Move Classifications
        if (state.activeMoveHistory.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ChessXSurface, RoundedCornerShape(10.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val moves = state.activeMoveHistory
                moves.forEachIndexed { plyIdx, executed ->
                    val prefix = if (plyIdx % 2 == 0) "${(plyIdx / 2) + 1}." else ""
                    val evalRec = state.moveClassifications[plyIdx]
                    val sym = evalRec?.classification?.takeIf {
                        it != ChessXMoveClass.GOOD && it != ChessXMoveClass.NEEDS_DEEPER
                    }?.symbol ?: ""
                    val chipColor = evalRec?.let {
                        Color(android.graphics.Color.parseColor(it.classification.badgeHex))
                    } ?: ChessXTextSecondary
                    val isCurrent = plyIdx == state.currentMoveIndex - 1

                    Text(
                        text = "$prefix${executed.san}$sym",
                        color = if (isCurrent) ChessXGold else chipColor,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (evalRec?.classification == ChessXMoveClass.BRILLIANT || isCurrent) {
                            FontWeight.Bold
                        } else {
                            FontWeight.Normal
                        },
                        fontSize = 12.sp,
                        modifier = Modifier
                            .background(
                                if (evalRec?.classification == ChessXMoveClass.BRILLIANT) {
                                    Color(0xFF22D3EE).copy(alpha = 0.16f)
                                } else {
                                    Color.Transparent
                                },
                                RoundedCornerShape(6.dp)
                            )
                            .clickable { onGoToMoveIndex(plyIdx + 1) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // Current Move Classification & Verified Brilliant Move Highlight Card
        if (state.activeMoveHistory.isNotEmpty()) {
            val moveEval = state.currentMoveEvaluation
            val lastSan = state.activeMoveHistory.lastOrNull()?.san ?: ""
            if (moveEval != null && moveEval.classification == ChessXMoveClass.BRILLIANT) {
                BrilliantMoveCard(
                    record = moveEval,
                    onShowOnBoard = onOpenBrilliantMoves,
                    onReplay = {
                        if (state.isReplayingCombination) onStopReplay()
                        else onReplayCombination(moveEval)
                    }
                )
            } else {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ChessXSurface),
                    border = BorderStroke(1.dp, ChessXBorder),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (moveEval != null) {
                                val badgeColor = Color(android.graphics.Color.parseColor(moveEval.classification.badgeHex))
                                Text(
                                    text = "تصنيف ChessX للنقلة ${moveEval.moveSan}: ${moveEval.classification.symbol} ${moveEval.classification.arabicLabel}",
                                    color = badgeColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            } else {
                                Text(
                                    text = "آخر نقلة: $lastSan — بانتظار التحقق عبر Stockfish",
                                    color = ChessXTextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        if (moveEval != null) {
                            Text(
                                text = moveEval.whyExceptionalArabic,
                                color = ChessXTextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onVerifyLastMove,
                                border = BorderStroke(1.dp, Color(0xFF22D3EE).copy(alpha = 0.6f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("فحص النقلة الأخيرة (Stockfish)", color = Color(0xFF22D3EE), fontSize = 11.5.sp)
                            }
                            if (state.isReplayingCombination) {
                                OutlinedButton(
                                    onClick = onStopReplay,
                                    border = BorderStroke(1.dp, ChessXCrimson)
                                ) {
                                    Text("إيقاف العرض", color = ChessXCrimson, fontSize = 11.5.sp)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onOpenBrilliantMoves,
                                    border = BorderStroke(1.dp, ChessXGold.copy(alpha = 0.5f))
                                ) {
                                    Text("النقلات العبقرية", color = ChessXGold, fontSize = 11.5.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Structured Sections A - G Analysis & Arabic Coach Interface
        val advice = state.advice
        val analysis = state.analysis

        when {
            state.gameResult.isTerminal -> {
                AnalysisCard(title = "نتيجة الدور") {
                    Text(state.gameResult.arabicDescription, color = ChessXTextPrimary, fontSize = 14.sp)
                }
            }
            state.analysisMode != AnalysisMode.REVIEW && state.board.sideToMove != state.playerColor -> {
                AnalysisCard(title = "في انتظار نقلة الخصم") {
                    Text(
                        text = "أنت في وضع التدريب للون ${state.playerColor.arabicName}. حرّك نقلة الخصم على الرقعة، أو بدّل إلى وضع \"مراجعة الوضعية\" بالأعلى لتحليل نقلة الخصم أيضاً.",
                        color = ChessXTextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    )
                }
            }
            state.engineStatus is EngineStatus.Error -> {
                AnalysisCard(title = "تنبيه محرك Stockfish") {
                    Text(
                        text = state.engineStatus.arabicMessage,
                        color = ChessXCrimson,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            }
            advice != null && analysis != null -> {
                // A. Recommended Move
                AnalysisCard(title = "أ. النقلة الموصى بها", accent = ChessXGold) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = advice.bestMoveSan,
                            color = ChessXGold,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = advice.status.arabicLabel,
                            color = when (advice.status) {
                                RecommendationStatus.FINAL -> ChessXEmerald
                                RecommendationStatus.UPDATED -> ChessXGold
                                else -> ChessXTextSecondary
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(advice.bestMoveText, color = ChessXTextPrimary, fontSize = 13.sp, lineHeight = 19.sp)
                    Text(advice.whyBetterText, color = ChessXTextSecondary, fontSize = 12.5.sp, lineHeight = 19.sp)
                    Text(advice.improvedPieceText, color = Color(0xFF93C5FD), fontSize = 12.sp)
                    if (!advice.changeReason.isNullOrBlank()) {
                        Text(
                            text = advice.changeReason,
                            color = ChessXGold,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                }

                // F. Verified Tactical Warnings (promoted right under recommendation if critical!)
                if (advice.tacticalWarnings.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (advice.hasCriticalSafetyWarning) Color(0xFF231418) else ChessXSurface
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (advice.hasCriticalSafetyWarning) ChessXCrimson.copy(alpha = 0.7f) else ChessXGold.copy(alpha = 0.4f)
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = if (advice.hasCriticalSafetyWarning) ChessXCrimson else ChessXGold
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "و. فحص الأمان والتحذيرات التكتيكية",
                                    color = if (advice.hasCriticalSafetyWarning) ChessXCrimson else ChessXGold,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                            advice.tacticalWarnings.forEach { warning ->
                                Text(
                                    text = "• $warning",
                                    color = ChessXTextPrimary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }
                    }
                }

                // B. Opponent's Best Response & C. My Next Move
                AnalysisCard(title = "ب. أقوى رد متوقع من الخصم", accent = Color(0xFF93C5FD)) {
                    Text(
                        text = advice.opponentReplySan ?: "—",
                        color = Color(0xFF93C5FD),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(advice.opponentReplyText, color = ChessXTextPrimary, fontSize = 12.5.sp, lineHeight = 19.sp)
                    Text(advice.opponentReplyWhyStrong, color = ChessXTextSecondary, fontSize = 12.sp, lineHeight = 18.sp)
                    Text(advice.resultingEvalText, color = ChessXEmerald, fontSize = 12.sp)

                    HorizontalDivider(color = ChessXBorder, modifier = Modifier.padding(vertical = 4.dp))

                    Text(
                        text = "ج. نقلتي التالية بعد رد الخصم",
                        color = Color(0xFF86EFAC),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    if (advice.myNextMoveSan != null) {
                        Text(
                            text = advice.myNextMoveSan,
                            color = Color(0xFF86EFAC),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Text(advice.followUpPlanText, color = ChessXTextPrimary, fontSize = 12.5.sp, lineHeight = 19.sp)
                }

                // D. Top 3 MultiPV Candidate Moves
                if (advice.candidateMoves.isNotEmpty()) {
                    AnalysisCard(title = "د. أفضل 3 نقلات مرشحة (MultiPV)") {
                        advice.candidateMoves.forEachIndexed { index, cand ->
                            if (index > 0) {
                                HorizontalDivider(color = ChessXBorder, modifier = Modifier.padding(vertical = 4.dp))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${cand.rank}. ${cand.san}",
                                    color = if (cand.rank == 1) ChessXGold else ChessXTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = "${cand.evaluationLabel} · عمق ${cand.depth}",
                                    color = ChessXEmerald,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp
                                )
                            }
                            if (cand.continuationSan.isNotBlank()) {
                                Text(
                                    text = cand.continuationSan,
                                    color = ChessXTextSecondary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp
                                )
                            }
                            Text(
                                text = cand.explanation,
                                color = ChessXTextPrimary,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }

                // E. Position Evaluation & Telemetry
                AnalysisCard(title = "هـ. تقييم الموقف وتفاصيل المحرك") {
                    Text(advice.advantageSummary, color = ChessXTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    Text(
                        text = "التقييم: ${advice.evaluationLabel} · العمق: ${advice.depth} · العقد المفحوصة: ${advice.nodes}",
                        color = ChessXTextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "الحالة: ${advice.status.arabicLabel}",
                        color = ChessXGold,
                        fontSize = 12.sp
                    )
                }

                // G. Long-Term Plan & Mistakes to Avoid
                AnalysisCard(title = "ز. الخطة طويلة المدى وما يجب تجنبه") {
                    Text(advice.longTermPlanText, color = ChessXTextPrimary, fontSize = 12.5.sp, lineHeight = 19.sp)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "أخطاء يجب تجنبها: ${advice.mistakesToAvoidText}",
                        color = Color(0xFFFCA5A5),
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
            }
            else -> {
                AnalysisCard(title = "جاري تحليل الموقف عبر Stockfish...") {
                    val depthNow = (state.engineStatus as? EngineStatus.Analyzing)?.depth ?: 0
                    Text(
                        text = if (depthNow > 0) {
                            "وصل المحرك إلى العمق $depthNow — ستظهر التوصية بمجرد اكتمال أول عمق مستقر."
                        } else {
                            "جاري بدء البحث المبدئي لإعطاء توصية سريعة ودقيقة..."
                        },
                        color = ChessXTextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }

    // Pawn Promotion Selector Dialog
    if (state.pendingPromotion != null) {
        AlertDialog(
            onDismissRequest = onCancelPromotion,
            containerColor = ChessXSurface,
            title = { Text("اختر قطعة الترقية", color = ChessXGold, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val choices = listOf(
                        "وزير (Queen)" to PieceType.QUEEN,
                        "قلعة (Rook)" to PieceType.ROOK,
                        "فيل (Bishop)" to PieceType.BISHOP,
                        "حصان (Knight)" to PieceType.KNIGHT
                    )
                    choices.forEach { (label, type) ->
                        Button(
                            onClick = { onConfirmPromotion(type) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ChessXSurfaceElevated,
                                contentColor = ChessXTextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(label, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onCancelPromotion) {
                    Text("إلغاء", color = ChessXTextSecondary)
                }
            }
        )
    }

    // Import FEN / PGN Dialog
    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = ChessXSurface,
            title = { Text("استيراد وضعية FEN أو دور PGN", color = ChessXGold, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        label = { Text("ألصق نص FEN أو PGN هنا") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            importText = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        }
                    ) {
                        Text("لصق من الحافظة", color = ChessXGold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (onImportFenOrPgn(importText)) {
                            showImportDialog = false
                            importText = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ChessXGold, contentColor = Color(0xFF111827))
                ) {
                    Text("تطبيق على الرقعة", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("إلغاء", color = ChessXTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun AnalysisCard(
    title: String,
    accent: Color = ChessXGold,
    content: @Composable () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ChessXSurface),
        border = BorderStroke(1.dp, ChessXBorder),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = title, color = accent, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
            content()
        }
    }
}
