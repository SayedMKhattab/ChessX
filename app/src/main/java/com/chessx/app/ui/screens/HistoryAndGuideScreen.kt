package com.chessx.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chessx.app.coach.ArabicChessConcepts
import com.chessx.app.data.AnalysisHistoryEntry
import com.chessx.app.data.ChessUiState
import com.chessx.app.ui.theme.ChessXBorder
import com.chessx.app.ui.theme.ChessXCrimson
import com.chessx.app.ui.theme.ChessXEmerald
import com.chessx.app.ui.theme.ChessXGold
import com.chessx.app.ui.theme.ChessXSurface
import com.chessx.app.ui.theme.ChessXTextPrimary
import com.chessx.app.ui.theme.ChessXTextSecondary

@Composable
fun HistoryAndGuideScreen(
    state: ChessUiState,
    onLoadHistoryEntry: (AnalysisHistoryEntry) -> Unit,
    onClearHistory: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "سجل التحليلات المحفوظة",
                color = ChessXGold,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
            if (state.historyEntries.isNotEmpty()) {
                TextButton(onClick = onClearHistory) {
                    Text("مسح السجل", color = ChessXCrimson, fontSize = 12.sp)
                }
            }
        }

        if (state.historyEntries.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = ChessXSurface),
                border = BorderStroke(1.dp, ChessXBorder),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = "لا توجد تحليلات محفوظة بعد. عند تحليل أي وضعية عبر Stockfish سيتم حفظ ملخصها هنا للرجوع إليها ومراجعتها لاحقاً.",
                    color = ChessXTextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            state.historyEntries.forEach { entry ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = ChessXSurface),
                    border = BorderStroke(1.dp, ChessXBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onLoadHistoryEntry(entry) }
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "أفضل نقلة: ${entry.bestMoveSan} (${entry.playerColor.arabicName})",
                                color = ChessXGold,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = entry.evaluationLabel,
                                color = ChessXEmerald,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                        Text(
                            text = entry.summary,
                            color = ChessXTextPrimary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                        Text(
                            text = "اضغط لإعادة تحميل هذه الوضعية على الرقعة",
                            color = ChessXTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        Text(
            text = "دليل أساسيات الشطرنج للمبتدئين والمتوسطين",
            color = ChessXGold,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 6.dp)
        )

        ArabicChessConcepts.allConcepts.forEach { concept ->
            Card(
                colors = CardDefaults.cardColors(containerColor = ChessXSurface),
                border = BorderStroke(1.dp, ChessXBorder),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = concept.title,
                        color = ChessXTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = concept.subtitle,
                        color = ChessXEmerald,
                        fontSize = 12.sp
                    )
                    Text(
                        text = concept.explanation,
                        color = ChessXTextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        }
    }
}
