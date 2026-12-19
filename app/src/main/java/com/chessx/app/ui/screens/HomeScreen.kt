package com.chessx.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chessx.app.R
import com.chessx.app.chess.PieceColor
import com.chessx.app.data.ChessUiState
import com.chessx.app.engine.EngineStatus
import com.chessx.app.ui.theme.ChessXBorder
import com.chessx.app.ui.theme.ChessXCrimson
import com.chessx.app.ui.theme.ChessXEmerald
import com.chessx.app.ui.theme.ChessXGold
import com.chessx.app.ui.theme.ChessXSurface
import com.chessx.app.ui.theme.ChessXSurfaceElevated
import com.chessx.app.ui.theme.ChessXTextPrimary
import com.chessx.app.ui.theme.ChessXTextSecondary

@Composable
fun HomeScreen(
    state: ChessUiState,
    hasOverlayPermission: Boolean,
    overlayPermissionDenied: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onStartFloating: () -> Unit,
    onStopFloating: () -> Unit,
    onStartNewGameWithColorPrompt: () -> Unit,
    onSelectColor: (PieceColor) -> Unit,
    onRetryEngine: () -> Unit,
    onOpenPracticeBoard: () -> Unit,
    onOpenPuzzles: () -> Unit,
    onOpenHistory: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Brand Hero Card
        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurface),
            border = BorderStroke(1.dp, ChessXBorder),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(R.drawable.chessx_logo),
                    contentDescription = "شعار ChessX",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ChessX",
                        color = ChessXGold,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "المدرب الشخصي العائم للشطرنج",
                        color = ChessXTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "تحليل فوري بمحرك Stockfish وشرح عربي تفاعلي أثناء التدريب ومراجعة الأدوار.",
                        color = ChessXTextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
            }
        }

        // Overlay Permission Alert if missing
        if (!hasOverlayPermission) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF231418)),
                border = BorderStroke(1.dp, ChessXCrimson.copy(alpha = 0.6f)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = ChessXCrimson)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (overlayPermissionDenied) {
                                "تم رفض إذن الظهور فوق التطبيقات"
                            } else {
                                "مطلوب إذن الظهور فوق التطبيقات الأخرى"
                            },
                            color = ChessXTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                    Text(
                        text = "لتشغيل أيقونة ChessX العائمة فوق Chrome وتطبيقاتك الأخرى، فعّل إذن \"الظهور فوق التطبيقات الأخرى\" من إعدادات أندرويد.",
                        color = ChessXTextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                    Button(
                        onClick = onRequestOverlayPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = ChessXGold, contentColor = Color(0xFF111827)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("منح إذن الظهور فوق التطبيقات", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Floating Assistant Launch Controls
        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurface),
            border = BorderStroke(1.dp, ChessXBorder),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Layers, contentDescription = null, tint = ChessXGold)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "المساعد العائم (Floating ChessX)",
                        color = ChessXTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Text(
                    text = if (state.isFloatingRunning) {
                        "الحالة: الأيقونة العائمة نشطة الآن — يمكنك التبديل إلى Chrome وفتح نافذة التدريب في أي وقت."
                    } else {
                        "الحالة: المساعد العائم متوقف حالياً."
                    },
                    color = if (state.isFloatingRunning) ChessXEmerald else ChessXTextSecondary,
                    fontSize = 13.sp
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onStartFloating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ChessXEmerald,
                            contentColor = Color(0xFF052E16)
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("تشغيل المساعد", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onStopFloating,
                        enabled = state.isFloatingRunning,
                        border = BorderStroke(1.dp, if (state.isFloatingRunning) ChessXCrimson else ChessXBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ChessXCrimson),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("إيقاف المساعد", fontWeight = FontWeight.Bold)
                    }
                }

                OutlinedButton(
                    onClick = onOpenPracticeBoard,
                    border = BorderStroke(1.dp, ChessXGold.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ChessXGold),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("فتح رقعة التدريب داخل التطبيق")
                }
            }
        }

        // Player Color & Orientation Selection Card
        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurface),
            border = BorderStroke(1.dp, ChessXBorder),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "اختيار لون اللعب واتجاه الرقعة",
                    color = ChessXTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = "تظهر قطعك المختارة دائماً في أسفل الرقعة، ويوصي المدرب بالنقلات للونك فقط.",
                    color = ChessXTextSecondary,
                    fontSize = 12.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    ColorChoiceChip(
                        label = "اللعب بالأبيض",
                        selected = state.playerColor == PieceColor.WHITE,
                        onClick = { onSelectColor(PieceColor.WHITE) },
                        modifier = Modifier.weight(1f)
                    )
                    ColorChoiceChip(
                        label = "اللعب بالأسود",
                        selected = state.playerColor == PieceColor.BLACK,
                        onClick = { onSelectColor(PieceColor.BLACK) },
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedButton(
                    onClick = onStartNewGameWithColorPrompt,
                    border = BorderStroke(1.dp, ChessXBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ChessXTextPrimary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("بدء دور تدريبي جديد مع اختيار اللون")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenPuzzles,
                        border = BorderStroke(1.dp, ChessXGold),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ChessXGold),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("ألغاز الشطرنج (${state.puzzleSolvedCount}/${state.puzzles.size})", fontSize = 11.5.sp, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenHistory,
                        border = BorderStroke(1.dp, ChessXBorder),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ChessXTextSecondary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("السجل والدليل", fontSize = 11.5.sp, maxLines = 1)
                    }
                }
            }
        }

        // Stockfish Engine Status Card
        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurface),
            border = BorderStroke(1.dp, ChessXBorder),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "حالة محرك Stockfish (UCI)",
                    color = ChessXTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                when (val status = state.engineStatus) {
                    is EngineStatus.Ready -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = ChessXEmerald, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "جاهز: ${status.engineName} (${state.settings.stockfishThreads} أنوية · ${state.settings.stockfishHashMb} MB)",
                                color = ChessXEmerald,
                                fontSize = 13.sp
                            )
                        }
                    }
                    is EngineStatus.Analyzing -> {
                        Text(
                            text = "يحسب الآن: ${status.engineName} — العمق الحالي ${status.depth}",
                            color = ChessXGold,
                            fontSize = 13.sp
                        )
                    }
                    is EngineStatus.Initializing -> {
                        Text(
                            text = "جاري تشغيل محرك Stockfish في الخلفية...",
                            color = ChessXGold,
                            fontSize = 13.sp
                        )
                    }
                    is EngineStatus.Idle -> {
                        Text(
                            text = "المحرك في وضع الاستعداد.",
                            color = ChessXTextSecondary,
                            fontSize = 13.sp
                        )
                    }
                    is EngineStatus.Error -> {
                        Text(
                            text = status.arabicMessage,
                            color = ChessXCrimson,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                        OutlinedButton(
                            onClick = onRetryEngine,
                            border = BorderStroke(1.dp, ChessXGold),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ChessXGold)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("إعادة محاولة تشغيل المحرك")
                        }
                    }
                }
            }
        }

        // Chess.com & Fair Play Compliance Card
        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurfaceElevated),
            border = BorderStroke(1.dp, ChessXBorder),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = ChessXGold, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "التوافق مع Chess.com وقواعد اللعب النظيف",
                        color = ChessXTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
                Text(
                    text = "• يعمل ChessX كنافذة مستقلة ولا يقرأ شاشة Chrome أو بيانات Chess.com الخاصة.\n" +
                        "• المساعدة التلقائية أثناء المباريات المصنفة المباشرة غير مفعّلة.\n" +
                        "• مخصص للتدريب اليدوي، ومحاكاة الوضعيات يدوياً، واستيراد FEN/PGN لتحليل ما بعد المباراة.",
                    color = ChessXTextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 19.sp
                )
            }
        }
    }
}

@Composable
private fun ColorChoiceChip(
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
        Text(text = label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}
