package com.chessx.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.chessx.app.chess.PieceColor
import com.chessx.app.overlay.FloatingAssistantService
import com.chessx.app.ui.screens.BoardScreen
import com.chessx.app.ui.screens.BrilliantMovesScreen
import com.chessx.app.ui.screens.HistoryAndGuideScreen
import com.chessx.app.ui.screens.HomeScreen
import com.chessx.app.ui.screens.PuzzlesScreen
import com.chessx.app.ui.screens.SettingsScreen
import com.chessx.app.ui.theme.ChessXBg
import com.chessx.app.ui.theme.ChessXGold
import com.chessx.app.ui.theme.ChessXSurface
import com.chessx.app.ui.theme.ChessXSurfaceElevated
import com.chessx.app.ui.theme.ChessXTextPrimary
import com.chessx.app.ui.theme.ChessXTextSecondary
import com.chessx.app.ui.theme.ChessXTheme

class MainActivity : ComponentActivity() {

    private val controller by lazy { (application as ChessXApplication).controller }

    private var hasOverlayPermissionState by mutableStateOf(false)
    private var overlayDeniedState by mutableStateOf(false)

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val granted = Settings.canDrawOverlays(this)
        hasOverlayPermissionState = granted
        overlayDeniedState = !granted
        if (granted) {
            requestNotificationAndStartService()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        startFloatingServiceInternal()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hasOverlayPermissionState = Settings.canDrawOverlays(this)

        setContent {
            ChessXTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    val uiState by controller.uiState.collectAsState()
                    var selectedTab by remember { mutableIntStateOf(0) }
                    var showColorPickerDialog by remember { mutableStateOf(false) }

                    Scaffold(
                        containerColor = ChessXBg,
                        bottomBar = {
                            NavigationBar(containerColor = ChessXSurface) {
                                val navColors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ChessXGold,
                                    selectedTextColor = ChessXGold,
                                    unselectedIconColor = ChessXTextSecondary,
                                    unselectedTextColor = ChessXTextSecondary,
                                    indicatorColor = ChessXSurfaceElevated
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                                    label = { Text("الرئيسية") },
                                    colors = navColors
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 1,
                                    onClick = {
                                        selectedTab = 1
                                        controller.triggerAnalysisIfUserTurn(deep = false)
                                    },
                                    icon = { Icon(Icons.Default.GridOn, contentDescription = null) },
                                    label = { Text("الرقعة") },
                                    colors = navColors
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 2,
                                    onClick = { selectedTab = 2 },
                                    icon = { Icon(Icons.Default.Extension, contentDescription = null) },
                                    label = { Text("الألغاز") },
                                    colors = navColors
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 3,
                                    onClick = { selectedTab = 3 },
                                    icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                                    label = { Text("العبقرية") },
                                    colors = navColors
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 4,
                                    onClick = { selectedTab = 4 },
                                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                    label = { Text("الإعدادات") },
                                    colors = navColors
                                )
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            when (selectedTab) {
                                0 -> HomeScreen(
                                    state = uiState,
                                    hasOverlayPermission = hasOverlayPermissionState,
                                    overlayPermissionDenied = overlayDeniedState,
                                    onRequestOverlayPermission = { launchOverlayPermissionScreen() },
                                    onStartFloating = { handleStartFloatingClick() },
                                    onStopFloating = { stopFloatingServiceInternal() },
                                    onStartNewGameWithColorPrompt = { showColorPickerDialog = true },
                                    onSelectColor = { color -> controller.setPlayerColor(color) },
                                    onRetryEngine = { controller.retryEngineInit() },
                                    onOpenPracticeBoard = {
                                        selectedTab = 1
                                        controller.triggerAnalysisIfUserTurn(deep = false)
                                    },
                                    onOpenPuzzles = { selectedTab = 2 },
                                    onOpenHistory = { selectedTab = 5 }
                                )
                                1 -> BoardScreen(
                                    state = uiState,
                                    onSquareTap = { sq -> controller.selectSquare(sq) },
                                    onConfirmPromotion = { type -> controller.confirmPromotion(type) },
                                    onCancelPromotion = { controller.cancelPromotion() },
                                    onUndo = { controller.undoMove() },
                                    onRestartWithColorPrompt = { showColorPickerDialog = true },
                                    onSelectMode = { mode -> controller.setAnalysisMode(mode) },
                                    onSelectPlayStyle = { style -> controller.setPlayStyle(style) },
                                    onSelectCandidatePreview = { uci -> controller.selectCandidatePreview(uci) },
                                    onJumpToWorstBlunder = { controller.jumpToWorstBlunderForComeback() },
                                    onRequestDeeper = { controller.requestDeeperAnalysis() },
                                    onStepBackward = { controller.stepReviewBackward() },
                                    onStepForward = { controller.stepReviewForward() },
                                    onGoToMoveIndex = { idx -> controller.goToReviewIndex(idx) },
                                    onVerifyLastMove = { controller.verifyLastMoveWithStockfish() },
                                    onReplayCombination = { rec -> controller.replayCombination(rec) },
                                    onStopReplay = { controller.stopCombinationReplay() },
                                    onOpenBrilliantMoves = { selectedTab = 3 },
                                    onImportFenOrPgn = { raw -> controller.importFenOrPgn(raw) },
                                    onExportFen = { controller.exportCurrentFen() },
                                    onToggleColor = { color -> controller.setPlayerColor(color) }
                                )
                                2 -> PuzzlesScreen(
                                    state = uiState,
                                    onStartPuzzle = { p -> controller.startPuzzle(p) },
                                    onNextPuzzle = { controller.startNextPuzzle() },
                                    onResetPuzzle = { controller.resetActivePuzzle() },
                                    onTapPuzzleSquare = { sq -> controller.tapPuzzleSquare(sq) },
                                    onConfirmPromotion = { type -> controller.confirmPuzzlePromotion(type) },
                                    onCancelPromotion = { controller.cancelPuzzlePromotion() },
                                    onShowHint = { controller.showPuzzleHint() },
                                    onRevealSolution = { controller.revealPuzzleSolution() },
                                    onCreatePuzzle = { title, fen, sol, theme, hint, diff ->
                                        controller.createCustomPuzzle(title, fen, sol, theme, hint, diff)
                                    },
                                    onDeleteCustomPuzzle = { id -> controller.deleteCustomPuzzle(id) }
                                )
                                3 -> BrilliantMovesScreen(
                                    state = uiState,
                                    onAnalyzePgn = { raw -> controller.analyzePgnForBrilliantMoves(raw) },
                                    onAnalyzeCurrentGame = { controller.analyzeCurrentGameForBrilliantMoves() },
                                    onCancelReview = { controller.cancelPgnReview() },
                                    onNavigateToMove = { rec, fromPgn ->
                                        controller.navigateToBrilliantMove(rec, fromPgn)
                                        selectedTab = 1
                                    },
                                    onReplayCombination = { rec ->
                                        controller.replayCombination(rec)
                                        selectedTab = 1
                                    },
                                    onClearSavedBrilliantMoves = { controller.clearSavedBrilliantMoves() }
                                )
                                4 -> SettingsScreen(
                                    state = uiState,
                                    onUpdateSettings = { updated -> controller.updateSettings(updated) }
                                )
                                5 -> HistoryAndGuideScreen(
                                    state = uiState,
                                    onLoadHistoryEntry = { entry ->
                                        controller.loadHistoryEntry(entry)
                                        selectedTab = 1
                                    },
                                    onClearHistory = { controller.clearAnalysisHistory() }
                                )
                            }
                        }

                        if (showColorPickerDialog) {
                            NewGameColorDialog(
                                onDismiss = { showColorPickerDialog = false },
                                onChooseColor = { chosen ->
                                    showColorPickerDialog = false
                                    controller.startNewGame(chosen)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasOverlayPermissionState = Settings.canDrawOverlays(this)
        if (hasOverlayPermissionState) {
            overlayDeniedState = false
        }
    }

    private fun handleStartFloatingClick() {
        if (!Settings.canDrawOverlays(this)) {
            launchOverlayPermissionScreen()
            return
        }
        requestNotificationAndStartService()
    }

    private fun launchOverlayPermissionScreen() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        overlayPermissionLauncher.launch(intent)
    }

    private fun requestNotificationAndStartService() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        startFloatingServiceInternal()
    }

    private fun startFloatingServiceInternal() {
        val intent = Intent(this, FloatingAssistantService::class.java).apply {
            action = FloatingAssistantService.ACTION_START
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun stopFloatingServiceInternal() {
        val intent = Intent(this, FloatingAssistantService::class.java).apply {
            action = FloatingAssistantService.ACTION_STOP
        }
        startService(intent)
    }
}

@Composable
private fun NewGameColorDialog(
    onDismiss: () -> Unit,
    onChooseColor: (PieceColor) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ChessXSurface,
        title = {
            Text(
                text = "اختر لون قطعك في الدور الجديد",
                color = ChessXGold,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "ستظهر قطعك المختارة دائماً في أسفل الرقعة مع تدوير الإحداثيات تلقائياً.",
                    color = ChessXTextSecondary
                )
                Button(
                    onClick = { onChooseColor(PieceColor.WHITE) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFF8F5EE),
                        contentColor = Color(0xFF111827)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("اللعب بالأبيض (القطع البيضاء في الأسفل)", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { onChooseColor(PieceColor.BLACK) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ChessXSurfaceElevated,
                        contentColor = ChessXTextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("اللعب بالأسود (القطع السوداء في الأسفل)", fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء", color = ChessXTextSecondary)
            }
        }
    )
}
