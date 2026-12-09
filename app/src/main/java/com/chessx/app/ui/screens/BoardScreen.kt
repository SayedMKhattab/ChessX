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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.chessx.app.chess.Move
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.chess.Square
import com.chessx.app.data.ChessUiState
import com.chessx.app.ui.board.ChessBoardView
import com.chessx.app.ui.theme.ChessXBorder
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
    onRequestDeeper: () -> Unit,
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

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { onToggleColor(state.playerColor.opposite()) }) {
                    Text("قلب اللون", color = ChessXGold, fontSize = 12.sp)
                }
                Box(
                    modifier = Modifier
                        .background(ChessXSurfaceElevated, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    val evalText = state.analysis?.let {
                        "${it.formatEvaluationArabic(state.playerColor)} · د${it.depth}"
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
                    val arrowMove = if (state.settings.showBestMoveArrow &&
                        state.board.sideToMove == state.playerColor
                    ) {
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
                        isInCheck = state.isInCheck
                    )
                }
            )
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

        // Move History Strip
        if (state.moveHistory.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ChessXSurface, RoundedCornerShape(10.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val moves = state.moveHistory
                var idx = 0
                var moveNum = 1
                while (idx < moves.size) {
                    val whiteSan = moves[idx].san
                    val blackSan = moves.getOrNull(idx + 1)?.san
                    Text(
                        text = if (blackSan != null) "$moveNum. $whiteSan $blackSan" else "$moveNum. $whiteSan",
                        color = ChessXTextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                    idx += 2
                    moveNum++
                }
            }
        }

        // 5-Point Arabic Coach Card
        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurface),
            border = BorderStroke(1.dp, ChessXBorder),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "المدرب الشخصي — تحليل الوضعية",
                    color = ChessXGold,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )

                when {
                    state.gameResult.isTerminal -> {
                        Text(
                            text = state.gameResult.arabicDescription,
                            color = ChessXTextPrimary,
                            fontSize = 13.sp
                        )
                    }
                    state.board.sideToMove != state.playerColor -> {
                        Text(
                            text = "دور الخصم (${state.board.sideToMove.arabicName}). المحرك يقدّم توصياته للونك المختار فقط؛ حرّك نقلة الخصم على الرقعة لمتابعة التحليل.",
                            color = ChessXTextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 20.sp
                        )
                    }
                    state.advice != null -> {
                        val adv = state.advice
                        CoachSection("1. أفضل نقلة ليك", adv.bestMoveText, ChessXGold)
                        CoachSection("2. ليه النقلة دي أفضل؟", adv.whyBetterText, ChessXTextPrimary)
                        CoachSection("3. إيه التهديد اللي بتواجهه؟", adv.threatText, Color(0xFFFCA5A5))
                        CoachSection("4. إيه رد الخصم المتوقع؟", adv.expectedReplyText, Color(0xFF93C5FD))
                        CoachSection("5. إيه خطتك بعد النقلة؟", adv.followUpPlanText, Color(0xFF86EFAC))
                    }
                    else -> {
                        Text(
                            text = "جاري تشغيل تحليل Stockfish لهذا الموقف...",
                            color = ChessXTextSecondary,
                            fontSize = 13.sp
                        )
                    }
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
private fun CoachSection(title: String, body: String, accent: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = title, color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(text = body, color = ChessXTextPrimary, fontSize = 12.5.sp, lineHeight = 19.sp)
    }
}
