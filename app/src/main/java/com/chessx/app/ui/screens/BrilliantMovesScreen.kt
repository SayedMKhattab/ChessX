package com.chessx.app.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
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
import com.chessx.app.chess.PieceColor
import com.chessx.app.coach.ChessXMoveClass
import com.chessx.app.coach.MoveEvaluationRecord
import com.chessx.app.data.ChessUiState
import com.chessx.app.ui.theme.ChessXBorder
import com.chessx.app.ui.theme.ChessXCrimson
import com.chessx.app.ui.theme.ChessXEmerald
import com.chessx.app.ui.theme.ChessXGold
import com.chessx.app.ui.theme.ChessXSurface
import com.chessx.app.ui.theme.ChessXSurfaceElevated
import com.chessx.app.ui.theme.ChessXTextPrimary
import com.chessx.app.ui.theme.ChessXTextSecondary

private val BrilliantCyan = Color(0xFF22D3EE)

@Composable
fun BrilliantMovesScreen(
    state: ChessUiState,
    onAnalyzePgn: (String) -> Unit,
    onAnalyzeCurrentGame: () -> Unit,
    onCancelReview: () -> Unit,
    onNavigateToMove: (MoveEvaluationRecord, Boolean) -> Unit,
    onReplayCombination: (MoveEvaluationRecord) -> Unit,
    onClearSavedBrilliantMoves: () -> Unit
) {
    val context = LocalContext.current
    var pgnInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Section Header: النقلات العبقرية
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "النقلات العبقرية",
                color = BrilliantCyan,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "فحص حقيقي للأدوار المكتملة عبر Stockfish للطرفين (الأبيض والأسود) — تصنيف ChessX الخاص مع تجنب الإيجابيات الخاطئة.",
                color = ChessXTextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        // PGN Analyzer Card
        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurface),
            border = BorderStroke(1.dp, BrilliantCyan.copy(alpha = 0.4f)),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "تحليل دور PGN واكتشاف النقلات العبقرية",
                    color = ChessXGold,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp
                )

                OutlinedTextField(
                    value = pgnInput,
                    onValueChange = { pgnInput = it },
                    label = { Text("ألصق نص PGN للمباراة كاملة هنا") },
                    minLines = 3,
                    maxLines = 6,
                    enabled = !state.pgnReviewRunning,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            pgnInput = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        },
                        enabled = !state.pgnReviewRunning
                    ) {
                        Text("لصق PGN", color = ChessXGold, fontSize = 12.sp)
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    OutlinedButton(
                        onClick = onAnalyzeCurrentGame,
                        enabled = !state.pgnReviewRunning && state.totalMovesCount > 0,
                        border = BorderStroke(1.dp, ChessXGold.copy(alpha = 0.5f))
                    ) {
                        Text("فحص الدور الحالي", color = ChessXGold, fontSize = 12.sp)
                    }
                }

                if (state.pgnReviewRunning) {
                    val prog = state.pgnReviewProgress
                    val fraction = if (prog != null && prog.totalPlies > 0) {
                        prog.completedPlies.toFloat() / prog.totalPlies.toFloat()
                    } else 0f
                    LinearProgressIndicator(
                        progress = { fraction.coerceIn(0f, 1f) },
                        color = BrilliantCyan,
                        trackColor = ChessXSurfaceElevated,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = prog?.currentStatusText ?: "جاري التحليل...",
                        color = BrilliantCyan,
                        fontSize = 12.sp
                    )
                    OutlinedButton(
                        onClick = onCancelReview,
                        border = BorderStroke(1.dp, ChessXCrimson),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("إيقاف التحليل", color = ChessXCrimson, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = { onAnalyzePgn(pgnInput) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BrilliantCyan,
                            contentColor = Color(0xFF082F49)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("فحص نص PGN بالكامل", fontWeight = FontWeight.Bold)
                    }
                }

                if (!state.feedbackMessage.isNullOrBlank()) {
                    Text(text = state.feedbackMessage, color = ChessXGold, fontSize = 12.sp)
                }
            }
        }

        // PGN Review Report
        val report = state.pgnReviewReport
        if (report != null) {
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
                    Text(
                        text = "ملخص تقييم المباراة (${report.moveEvaluations.size} نقلة)",
                        color = ChessXTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp
                    )
                    SummaryRow("الأبيض", report.whiteSummary)
                    SummaryRow("الأسود", report.blackSummary)

                    if (report.hasInsufficientAnalysis) {
                        Text(
                            text = "تنبيه: بعض النقلات ظهرت بحالة \"يحتاج تحليل أعمق\" لأن المحرك لم يبلغ الحد الأدنى من العمق المطلوب.",
                            color = Color(0xFFFBBF24),
                            fontSize = 11.5.sp
                        )
                    }
                }
            }

            Text(
                text = "النقلات العبقرية المكتشفة في المباراة (${report.brilliantMoves.size})",
                color = BrilliantCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )

            if (report.brilliantMoves.isEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ChessXSurface),
                    border = BorderStroke(1.dp, ChessXBorder),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "لم تُسجَّل نقلات عبقرية مؤكدة في هذه المباراة وفق معايير ChessX الصارمة (التضحية السليمة أو التكتيك غير الواضح).",
                        color = ChessXTextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                report.brilliantMoves.forEach { rec ->
                    BrilliantMoveCard(
                        record = rec,
                        onShowOnBoard = { onNavigateToMove(rec, true) },
                        onReplay = { onReplayCombination(rec) }
                    )
                }
            }

            // Full Move Classification Breakdown from PGN
            Card(
                colors = CardDefaults.cardColors(containerColor = ChessXSurface),
                border = BorderStroke(1.dp, ChessXBorder),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "تصنيف جميع نقلات الدور (اضغط للانتقال للرقعة)",
                        color = ChessXGold,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp
                    )
                    report.moveEvaluations.forEach { rec ->
                        val movePrefix = if (rec.moverColor == PieceColor.WHITE) {
                            "${rec.moveNumber}."
                        } else {
                            "${rec.moveNumber}..."
                        }
                        val badgeColor = Color(android.graphics.Color.parseColor(rec.classification.badgeHex))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ChessXSurfaceElevated, RoundedCornerShape(8.dp))
                                .clickable { onNavigateToMove(rec, true) }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "$movePrefix ${rec.moveSan}",
                                    color = ChessXTextPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = rec.moverColor.arabicName,
                                    color = ChessXTextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "${rec.evalBeforeLabel} -> ${rec.evalAfterLabel}",
                                    color = ChessXTextSecondary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp
                                )
                                Box(
                                    modifier = Modifier
                                        .background(badgeColor.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "${rec.classification.symbol} ${rec.classification.arabicLabel}",
                                        color = badgeColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Saved Verified Brilliant Moves Collection
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "مجموعة النقلات العبقرية المحفوظة (${state.savedBrilliantMoves.size})",
                color = ChessXGold,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            if (state.savedBrilliantMoves.isNotEmpty()) {
                TextButton(onClick = onClearSavedBrilliantMoves) {
                    Text("مسح المجموعة", color = ChessXCrimson, fontSize = 12.sp)
                }
            }
        }

        if (state.savedBrilliantMoves.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = ChessXSurface),
                border = BorderStroke(1.dp, ChessXBorder),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "لا توجد نقلات عبقرية محفوظة بعد. عند لعب أو فحص أي دور يحتوي على نقلة عبقرية مؤكدة عبر Stockfish سيتم حفظها هنا مع التفريعة الكاملة.",
                    color = ChessXTextSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            state.savedBrilliantMoves.forEach { rec ->
                BrilliantMoveCard(
                    record = rec,
                    onShowOnBoard = { onNavigateToMove(rec, false) },
                    onReplay = { onReplayCombination(rec) }
                )
            }
        }
    }
}

@Composable
private fun SummaryRow(playerLabel: String, counts: Map<ChessXMoveClass, Int>) {
    val chips = listOf(
        ChessXMoveClass.BRILLIANT,
        ChessXMoveClass.GREAT,
        ChessXMoveClass.BEST,
        ChessXMoveClass.INACCURACY,
        ChessXMoveClass.MISTAKE,
        ChessXMoveClass.BLUNDER
    ).map { cls -> "${cls.symbol}:${counts[cls] ?: 0}" }.joinToString("  ·  ")

    Text(
        text = "$playerLabel:  $chips",
        color = ChessXTextSecondary,
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp
    )
}

@Composable
fun BrilliantMoveCard(
    record: MoveEvaluationRecord,
    onShowOnBoard: () -> Unit,
    onReplay: () -> Unit
) {
    val prefix = if (record.moverColor == PieceColor.WHITE) {
        "${record.moveNumber}."
    } else {
        "${record.moveNumber}..."
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1C24)),
        border = BorderStroke(1.5.dp, BrilliantCyan.copy(alpha = 0.75f)),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .background(BrilliantCyan, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "BRILLIANT !!",
                            color = Color(0xFF082F49),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 11.5.sp
                        )
                    }
                    Text(
                        text = "$prefix ${record.moveSan}",
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                }

                Text(
                    text = "${record.moverColor.arabicName} · عمق ${record.depthVerified}",
                    color = BrilliantCyan,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (record.sacrificedPiece != null) {
                Text(
                    text = "القطعة المضحّى بها: ${record.sacrificedPiece.arabicName}",
                    color = ChessXGold,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp
                )
            }

            Text(
                text = "التقييم قبل وبعد النقلة: ${record.evalBeforeLabel}  ←  ${record.evalAfterLabel}",
                color = ChessXEmerald,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp
            )

            Text(
                text = record.whyExceptionalArabic,
                color = ChessXTextPrimary,
                fontSize = 12.5.sp,
                lineHeight = 19.sp
            )

            if (!record.opponentBestReplySan.isNullOrBlank()) {
                Text(
                    text = "أقوى رد للخصم: ${record.opponentBestReplySan}",
                    color = Color(0xFF93C5FD),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (record.tacticalContinuationSan.isNotBlank()) {
                Text(
                    text = "التفريعة التكتيكية الكاملة: ${record.tacticalContinuationSan}",
                    color = ChessXTextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp
                )
            }

            Text(
                text = record.alternativesWeakerArabic,
                color = ChessXTextSecondary,
                fontSize = 11.5.sp,
                lineHeight = 17.sp
            )

            HorizontalDivider(color = BrilliantCyan.copy(alpha = 0.25f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onShowOnBoard,
                    border = BorderStroke(1.dp, BrilliantCyan),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("عرض على الرقعة", color = BrilliantCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onReplay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BrilliantCyan,
                        contentColor = Color(0xFF082F49)
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("تشغيل التفريعة", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
