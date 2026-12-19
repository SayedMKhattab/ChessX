package com.chessx.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chessx.app.chess.PieceColor
import com.chessx.app.coach.CoachPlayStyle
import com.chessx.app.data.ChessUiState
import com.chessx.app.data.UserSettings
import com.chessx.app.ui.theme.ChessXBorder
import com.chessx.app.ui.theme.ChessXGold
import com.chessx.app.ui.theme.ChessXSurface
import com.chessx.app.ui.theme.ChessXTextPrimary
import com.chessx.app.ui.theme.ChessXTextSecondary

@Composable
fun SettingsScreen(
    state: ChessUiState,
    onUpdateSettings: (UserSettings) -> Unit
) {
    val s = state.settings

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "إعدادات ChessX ومحرك Stockfish",
            color = ChessXGold,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurface),
            border = BorderStroke(1.dp, ChessXBorder),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "اللون الافتراضي للاعب",
                    color = ChessXTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SettingOptionButton(
                        label = "الأبيض",
                        selected = s.playerColor == PieceColor.WHITE,
                        onClick = { onUpdateSettings(s.copy(playerColor = PieceColor.WHITE)) },
                        modifier = Modifier.weight(1f)
                    )
                    SettingOptionButton(
                        label = "الأسود",
                        selected = s.playerColor == PieceColor.BLACK,
                        onClick = { onUpdateSettings(s.copy(playerColor = PieceColor.BLACK)) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = "عدد أنوية المعالج لمحرك Stockfish (أقوى ذكاء)",
                    color = ChessXTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(2, 4, 6, 8).forEach { threads ->
                        SettingOptionButton(
                            label = "$threads",
                            selected = s.stockfishThreads == threads,
                            onClick = { onUpdateSettings(s.copy(stockfishThreads = threads)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text(
                    text = "ذاكرة المحرك (Hash MB)",
                    color = ChessXTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(32, 64, 128).forEach { hashMb ->
                        SettingOptionButton(
                            label = "$hashMb MB",
                            selected = s.stockfishHashMb == hashMb,
                            onClick = { onUpdateSettings(s.copy(stockfishHashMb = hashMb)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text(
                    text = "عدد النقلات المرشحة المعروضة (MultiPV)",
                    color = ChessXTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(3, 4, 5).forEach { mp ->
                        SettingOptionButton(
                            label = "$mp نقلات",
                            selected = s.multiPvCount == mp,
                            onClick = { onUpdateSettings(s.copy(multiPvCount = mp)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text(
                    text = "مدة وعمق التحليل السريع (Quick Analysis)",
                    color = ChessXTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        Triple(2500L, 14, "2.5ث/د14"),
                        Triple(3500L, 16, "3.5ث/د16"),
                        Triple(5000L, 18, "5ث/د18")
                    ).forEach { (ms, depth, label) ->
                        SettingOptionButton(
                            label = label,
                            selected = s.quickAnalysisTimeMs == ms && s.quickAnalysisDepth == depth,
                            onClick = {
                                onUpdateSettings(
                                    s.copy(quickAnalysisTimeMs = ms, quickAnalysisDepth = depth)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text(
                    text = "مدة وعمق التحليل العميق (Deep Analysis)",
                    color = ChessXTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        Triple(6000L, 18, "6ث/د18"),
                        Triple(10000L, 22, "10ث/د22"),
                        Triple(15000L, 24, "15ث/د24")
                    ).forEach { (ms, depth, label) ->
                        SettingOptionButton(
                            label = label,
                            selected = s.deepAnalysisTimeMs == ms && s.deepAnalysisDepth == depth,
                            onClick = {
                                onUpdateSettings(
                                    s.copy(deepAnalysisTimeMs = ms, deepAnalysisDepth = depth)
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurface),
            border = BorderStroke(1.dp, ChessXBorder),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "أسلوب التدريب الافتراضي",
                    color = ChessXTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                CoachPlayStyle.entries.forEach { style ->
                    SettingOptionButton(
                        label = "${style.arabicTitle} — ${style.arabicDescription}",
                        selected = s.playStyle == style,
                        onClick = { onUpdateSettings(s.copy(playStyle = style)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurface),
            border = BorderStroke(1.dp, ChessXBorder),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("إظهار إحداثيات الرقعة (a-h / 1-8)", color = ChessXTextPrimary, fontSize = 14.sp)
                        Text("تتكيف تلقائياً عند تدوير الرقعة للأبيض أو الأسود", color = ChessXTextSecondary, fontSize = 11.sp)
                    }
                    Switch(
                        checked = s.showCoordinates,
                        onCheckedChange = { onUpdateSettings(s.copy(showCoordinates = it)) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("عرض أسهم النقلات المرشحة على الرقعة", color = ChessXTextPrimary, fontSize = 14.sp)
                        Text("يرسم أسهماً ملوّنة حسب علامة كل نقلة (بريلينت/أفضل/بلندر)", color = ChessXTextSecondary, fontSize = 11.sp)
                    }
                    Switch(
                        checked = s.showBestMoveArrow,
                        onCheckedChange = { onUpdateSettings(s.copy(showBestMoveArrow = it)) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("إظهار علامات جميع النقلات (بما فيها الجيدة •)", color = ChessXTextPrimary, fontSize = 14.sp)
                        Text("يعرض الشارة على الرقعة وعلى كل نقلة في السجل للطرفين", color = ChessXTextSecondary, fontSize = 11.sp)
                    }
                    Switch(
                        checked = s.showAllMoveMarks,
                        onCheckedChange = { onUpdateSettings(s.copy(showAllMoveMarks = it)) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("تحليل دور الخصم تلقائياً وعرض شرحه", color = ChessXTextPrimary, fontSize = 14.sp)
                        Text("يشرح تهديدات الخصم ويظهر علامة لعبته فور تنفيذها", color = ChessXTextSecondary, fontSize = 11.sp)
                    }
                    Switch(
                        checked = s.analyzeOpponentMoves,
                        onCheckedChange = { onUpdateSettings(s.copy(analyzeOpponentMoves = it)) }
                    )
                }
            }
        }

        // ChessX Move Classification & Brilliant Verification Thresholds
        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurface),
            border = BorderStroke(1.dp, ChessXBorder),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "عتبات تصنيف ChessX والتحقق من النقلات العبقرية",
                    color = ChessXGold,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    text = "تصنيفات خاصة بتطبيق ChessX مبنية على تغيّر تقييم Stockfish. أي نقلة دون حد العمق المطلوب تُعرض كـ \"يحتاج تحليل أعمق\".",
                    color = ChessXTextSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp
                )

                Text(
                    text = "الحد الأدنى لعمق التحقق (Depth)",
                    color = ChessXTextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(8, 10, 12, 14).forEach { depth ->
                        SettingOptionButton(
                            label = "عمق $depth",
                            selected = s.thresholds.minVerificationDepth == depth,
                            onClick = {
                                onUpdateSettings(
                                    s.copy(thresholds = s.thresholds.copy(minVerificationDepth = depth))
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text(
                    text = "صرامة عتبات الأخطاء (عدم الدقة / خطأ / خطأ فادح)",
                    color = ChessXTextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(
                        Triple(40, 100, 200) to "صارم",
                        Triple(50, 120, 250) to "متوازن",
                        Triple(70, 150, 300) to "مرن"
                    ).forEach { (preset, label) ->
                        val (inacc, mist, blund) = preset
                        val selected = s.thresholds.inaccuracyThresholdCp == inacc &&
                            s.thresholds.mistakeThresholdCp == mist &&
                            s.thresholds.blunderThresholdCp == blund
                        SettingOptionButton(
                            label = "$label ($inacc/$mist/$blund)",
                            selected = selected,
                            onClick = {
                                onUpdateSettings(
                                    s.copy(
                                        thresholds = s.thresholds.copy(
                                            inaccuracyThresholdCp = inacc,
                                            mistakeThresholdCp = mist,
                                            blunderThresholdCp = blund
                                        )
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingOptionButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) ChessXGold else ChessXBorder),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) ChessXGold.copy(alpha = 0.16f) else Color.Transparent,
            contentColor = if (selected) ChessXGold else ChessXTextPrimary
        )
    ) {
        Text(text = label, fontSize = 11.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}
