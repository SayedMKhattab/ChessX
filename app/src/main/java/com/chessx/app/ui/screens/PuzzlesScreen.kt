package com.chessx.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.chessx.app.chess.BoardState
import com.chessx.app.chess.CastlingRights
import com.chessx.app.chess.FenParser
import com.chessx.app.chess.Move
import com.chessx.app.chess.MoveGenerator
import com.chessx.app.chess.Piece
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.chess.SanFormatter
import com.chessx.app.chess.Square
import com.chessx.app.data.ChessPuzzle
import com.chessx.app.data.ChessUiState
import com.chessx.app.data.PuzzleDifficulty
import com.chessx.app.data.PuzzleSolveStatus
import com.chessx.app.ui.board.ChessBoardView
import com.chessx.app.ui.theme.ChessXBorder
import com.chessx.app.ui.theme.ChessXCrimson
import com.chessx.app.ui.theme.ChessXEmerald
import com.chessx.app.ui.theme.ChessXGold
import com.chessx.app.ui.theme.ChessXSurface
import com.chessx.app.ui.theme.ChessXSurfaceElevated
import com.chessx.app.ui.theme.ChessXTextPrimary
import com.chessx.app.ui.theme.ChessXTextSecondary

private fun pieceUnicode(piece: Piece): String = when (piece.color to piece.type) {
    PieceColor.WHITE to PieceType.KING -> "♔"
    PieceColor.WHITE to PieceType.QUEEN -> "♕"
    PieceColor.WHITE to PieceType.ROOK -> "♖"
    PieceColor.WHITE to PieceType.BISHOP -> "♗"
    PieceColor.WHITE to PieceType.KNIGHT -> "♘"
    PieceColor.WHITE to PieceType.PAWN -> "♙"
    PieceColor.BLACK to PieceType.KING -> "♚"
    PieceColor.BLACK to PieceType.QUEEN -> "♛"
    PieceColor.BLACK to PieceType.ROOK -> "♜"
    PieceColor.BLACK to PieceType.BISHOP -> "♝"
    PieceColor.BLACK to PieceType.KNIGHT -> "♞"
    PieceColor.BLACK to PieceType.PAWN -> "♟"
    else -> ""
}

private fun parseHexColor(hex: String): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex))
}.getOrDefault(ChessXGold)

private fun emptyPuzzleBoard(sideToMove: PieceColor): BoardState = BoardState(
    squares = List(64) { null },
    sideToMove = sideToMove,
    castlingRights = CastlingRights(
        whiteKingSide = false,
        whiteQueenSide = false,
        blackKingSide = false,
        blackQueenSide = false
    ),
    enPassantTarget = null,
    halfmoveClock = 0,
    fullmoveNumber = 1
)

@Composable
fun PuzzlesScreen(
    state: ChessUiState,
    onStartPuzzle: (ChessPuzzle) -> Unit,
    onNextPuzzle: () -> Unit,
    onResetPuzzle: () -> Unit,
    onTapPuzzleSquare: (Square) -> Unit,
    onConfirmPromotion: (PieceType) -> Unit,
    onCancelPromotion: () -> Unit,
    onShowHint: () -> Unit,
    onRevealSolution: () -> Unit,
    onCreatePuzzle: (
        title: String,
        fen: String,
        solution: String,
        theme: String,
        hint: String,
        difficulty: PuzzleDifficulty
    ) -> Result<ChessPuzzle>,
    onDeleteCustomPuzzle: (String) -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Solve, 1 = Create, 2 = Library

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Stats Card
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
                    text = "ألغاز الشطرنج التفاعلية",
                    color = ChessXGold,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PuzzleStatChip(
                        label = "تم حلها",
                        value = "${state.puzzleSolvedCount}/${state.puzzles.size}",
                        color = ChessXEmerald,
                        modifier = Modifier.weight(1f)
                    )
                    PuzzleStatChip(
                        label = "السلسلة",
                        value = "${state.puzzleStreak}",
                        color = ChessXGold,
                        modifier = Modifier.weight(1f)
                    )
                    PuzzleStatChip(
                        label = "ألغازك",
                        value = "${state.puzzles.count { !it.isBuiltIn }}",
                        color = Color(0xFF22D3EE),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Section Tabs (Solve / Create / My Puzzles)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChessXSurface, RoundedCornerShape(10.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("حل الألغاز", "إنشاء لغز", "ألغازي").forEachIndexed { idx, label ->
                val selected = activeTab == idx
                Button(
                    onClick = { activeTab = idx },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selected) ChessXGold else Color.Transparent,
                        contentColor = if (selected) Color(0xFF111827) else ChessXTextSecondary
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        when (activeTab) {
            0 -> SolvePuzzleTab(
                state = state,
                onTapPuzzleSquare = onTapPuzzleSquare,
                onConfirmPromotion = onConfirmPromotion,
                onCancelPromotion = onCancelPromotion,
                onShowHint = onShowHint,
                onRevealSolution = onRevealSolution,
                onResetPuzzle = onResetPuzzle,
                onNextPuzzle = onNextPuzzle,
                onStartPuzzle = onStartPuzzle,
                onOpenCreator = { activeTab = 1 }
            )
            1 -> CreatePuzzleTab(
                currentGameFen = state.positionId,
                onCreatePuzzle = { title, fen, sol, theme, hint, diff ->
                    val res = onCreatePuzzle(title, fen, sol, theme, hint, diff)
                    if (res.isSuccess) {
                        activeTab = 0
                    }
                    res
                }
            )
            else -> PuzzleLibraryTab(
                puzzles = state.puzzles,
                activePuzzleId = state.activePuzzle?.id,
                onPlayPuzzle = { p ->
                    onStartPuzzle(p)
                    activeTab = 0
                },
                onDeleteCustomPuzzle = onDeleteCustomPuzzle,
                onOpenCreator = { activeTab = 1 }
            )
        }
    }
}

@Composable
private fun PuzzleStatChip(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(ChessXSurfaceElevated, RoundedCornerShape(10.dp))
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = value, color = color, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Text(text = label, color = ChessXTextSecondary, fontSize = 11.sp)
    }
}

@Composable
private fun SolvePuzzleTab(
    state: ChessUiState,
    onTapPuzzleSquare: (Square) -> Unit,
    onConfirmPromotion: (PieceType) -> Unit,
    onCancelPromotion: () -> Unit,
    onShowHint: () -> Unit,
    onRevealSolution: () -> Unit,
    onResetPuzzle: () -> Unit,
    onNextPuzzle: () -> Unit,
    onStartPuzzle: (ChessPuzzle) -> Unit,
    onOpenCreator: () -> Unit
) {
    val puzzle = state.activePuzzle
    if (puzzle == null) {
        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurface),
            border = BorderStroke(1.dp, ChessXBorder),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("لا يوجد لغز محدد حالياً.", color = ChessXTextSecondary)
                Button(
                    onClick = onOpenCreator,
                    colors = ButtonDefaults.buttonColors(containerColor = ChessXGold, contentColor = Color(0xFF111827))
                ) {
                    Text("أنشئ لغزك الأول", fontWeight = FontWeight.Bold)
                }
            }
        }
        return
    }

    val diffColor = parseHexColor(puzzle.difficulty.badgeHex)
    val isInCheck = MoveGenerator.isKingInCheck(state.puzzleBoard, state.puzzleBoard.sideToMove)

    // Puzzle info banner
    Card(
        colors = CardDefaults.cardColors(containerColor = ChessXSurface),
        border = BorderStroke(1.dp, diffColor.copy(alpha = 0.55f)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = puzzle.title,
                        color = ChessXTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    if (puzzle.isSolved) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = ChessXEmerald
                        )
                    }
                }
                Text(
                    text = "${puzzle.themeArabic} · دور ${puzzle.sideToMove.arabicName}",
                    color = ChessXTextSecondary,
                    fontSize = 12.sp
                )
            }
            Box(
                modifier = Modifier
                    .background(diffColor.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = puzzle.difficulty.arabicLabel,
                    color = diffColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp
                )
            }
        }
    }

    // Status Feedback Banner
    val statusBg = when (state.puzzleStatus) {
        PuzzleSolveStatus.SOLVED -> ChessXEmerald.copy(alpha = 0.16f)
        PuzzleSolveStatus.WRONG_MOVE -> ChessXCrimson.copy(alpha = 0.16f)
        PuzzleSolveStatus.OPPONENT_REPLYING, PuzzleSolveStatus.SHOWING_SOLUTION -> Color(0xFF22D3EE).copy(alpha = 0.14f)
        else -> ChessXSurfaceElevated
    }
    val statusColor = when (state.puzzleStatus) {
        PuzzleSolveStatus.SOLVED -> ChessXEmerald
        PuzzleSolveStatus.WRONG_MOVE -> ChessXCrimson
        PuzzleSolveStatus.OPPONENT_REPLYING, PuzzleSolveStatus.SHOWING_SOLUTION -> Color(0xFF22D3EE)
        else -> ChessXGold
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(statusBg, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = state.puzzleFeedback ?: "دور ${puzzle.sideToMove.arabicName} — ابحث عن أفضل نقلة!",
            color = statusColor,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp
        )
    }

    // Puzzle Interactive Board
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
                    onSquareTapped = { sq -> onTapPuzzleSquare(sq) }
                }
            },
            update = { boardView ->
                boardView.onSquareTapped = { sq -> onTapPuzzleSquare(sq) }
                boardView.updateState(
                    board = state.puzzleBoard,
                    playerColor = puzzle.sideToMove,
                    selected = state.puzzleSelectedSquare,
                    legalMoves = state.puzzleLegalDestinations,
                    lastMove = state.puzzleLastMove,
                    bestMoveArrow = null,
                    showCoordinates = state.settings.showCoordinates,
                    isInCheck = isInCheck,
                    highlightedClass = null,
                    candidateArrows = emptyList(),
                    showAllMoveMarks = false
                )
            }
        )
    }

    // Promotion bar for puzzle pawns
    if (state.puzzlePendingPromotion != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ChessXSurfaceElevated, RoundedCornerShape(10.dp))
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("ترقية إلى:", color = ChessXGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            listOf(
                "وزير" to PieceType.QUEEN,
                "قلعة" to PieceType.ROOK,
                "فيل" to PieceType.BISHOP,
                "حصان" to PieceType.KNIGHT
            ).forEach { (label, type) ->
                Button(
                    onClick = { onConfirmPromotion(type) },
                    colors = ButtonDefaults.buttonColors(containerColor = ChessXSurface, contentColor = ChessXTextPrimary),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(label, fontSize = 11.sp)
                }
            }
            OutlinedButton(onClick = onCancelPromotion) {
                Text("إلغاء", fontSize = 11.sp, color = ChessXTextSecondary)
            }
        }
    }

    // Action Buttons
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        OutlinedButton(
            onClick = onShowHint,
            border = BorderStroke(1.dp, ChessXGold),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = ChessXGold),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Default.Lightbulb, contentDescription = null)
            Spacer(modifier = Modifier.width(3.dp))
            Text("تلميح", fontSize = 11.5.sp, maxLines = 1)
        }
        OutlinedButton(
            onClick = onResetPuzzle,
            border = BorderStroke(1.dp, ChessXBorder),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = ChessXTextPrimary),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null)
            Spacer(modifier = Modifier.width(3.dp))
            Text("إعادة", fontSize = 11.5.sp, maxLines = 1)
        }
        OutlinedButton(
            onClick = onRevealSolution,
            border = BorderStroke(1.dp, Color(0xFF22D3EE)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF22D3EE)),
            modifier = Modifier.weight(1f)
        ) {
            Icon(Icons.Default.Visibility, contentDescription = null)
            Spacer(modifier = Modifier.width(3.dp))
            Text("الحل", fontSize = 11.5.sp, maxLines = 1)
        }
        Button(
            onClick = onNextPuzzle,
            colors = ButtonDefaults.buttonColors(containerColor = ChessXGold, contentColor = Color(0xFF111827)),
            modifier = Modifier.weight(1.1f)
        ) {
            Text("التالي", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }

    // Compact horizontal selector of puzzles
    Text(
        text = "اختر لغزاً سريعاً:",
        color = ChessXTextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        state.puzzles.forEach { item ->
            val selected = item.id == puzzle.id
            val c = parseHexColor(item.difficulty.badgeHex)
            OutlinedButton(
                onClick = { onStartPuzzle(item) },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (selected) ChessXGold else ChessXBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (selected) ChessXGold.copy(alpha = 0.16f) else ChessXSurface,
                    contentColor = if (selected) ChessXGold else ChessXTextPrimary
                )
            ) {
                Text(
                    text = "${if (item.isSolved) "✓ " else ""}${item.title}",
                    fontSize = 11.5.sp,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "· ${item.difficulty.arabicLabel}",
                    color = c,
                    fontSize = 10.5.sp
                )
            }
        }
    }
}

@Composable
private fun CreatePuzzleTab(
    currentGameFen: String,
    onCreatePuzzle: (
        title: String,
        fen: String,
        solution: String,
        theme: String,
        hint: String,
        difficulty: PuzzleDifficulty
    ) -> Result<ChessPuzzle>
) {
    var editorMode by remember { mutableIntStateOf(0) } // 0 = Place Pieces, 1 = Record Solution Moves
    var builderBoard by remember { mutableStateOf(BoardState.standard()) }
    var selectedPalettePiece by remember { mutableStateOf<Piece?>(Piece(PieceType.QUEEN, PieceColor.WHITE)) }
    var eraseMode by remember { mutableStateOf(false) }

    // Recording solution state
    var recordBoard by remember { mutableStateOf(builderBoard) }
    var recordSelectedSquare by remember { mutableStateOf<Square?>(null) }
    var recordLegalDests by remember { mutableStateOf<List<Square>>(emptyList()) }
    var recordedUcis by remember { mutableStateOf<List<String>>(emptyList()) }
    var recordedSans by remember { mutableStateOf<List<String>>(emptyList()) }
    var recordLastMove by remember { mutableStateOf<Move?>(null) }

    var title by remember { mutableStateOf("") }
    var theme by remember { mutableStateOf("تكتيك مخصص") }
    var hint by remember { mutableStateOf("") }
    var difficulty by remember { mutableStateOf(PuzzleDifficulty.MEDIUM) }
    var manualFenInput by remember { mutableStateOf(builderBoard.toFen()) }
    var manualSolutionInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun syncFenFromBuilder(next: BoardState) {
        builderBoard = next
        manualFenInput = next.toFen()
        recordedUcis = emptyList()
        recordedSans = emptyList()
        manualSolutionInput = ""
        recordBoard = next
        recordSelectedSquare = null
        recordLegalDests = emptyList()
        recordLastMove = null
        errorMessage = null
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = ChessXSurface),
        border = BorderStroke(1.dp, ChessXBorder),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "اصنع لغزك خطوة بخطوة",
                color = ChessXGold,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )

            // Mode switch: Place pieces vs Record solution moves directly on board
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ChessXSurfaceElevated, RoundedCornerShape(8.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Button(
                    onClick = {
                        editorMode = 0
                        recordSelectedSquare = null
                        recordLegalDests = emptyList()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (editorMode == 0) ChessXGold else Color.Transparent,
                        contentColor = if (editorMode == 0) Color(0xFF111827) else ChessXTextSecondary
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("1. ترتيب القطع", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        val parsed = FenParser.parse(builderBoard.toFen())
                        if (parsed.isSuccess) {
                            editorMode = 1
                            if (recordedUcis.isEmpty()) {
                                recordBoard = parsed.getOrThrow()
                                recordLastMove = null
                            }
                            errorMessage = null
                        } else {
                            errorMessage = "تأكد من وجود ملك واحد أبيض وملك واحد أسود قبل تسجيل الحل!"
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (editorMode == 1) ChessXEmerald else Color.Transparent,
                        contentColor = if (editorMode == 1) Color(0xFF0F172A) else ChessXTextSecondary
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("2. تسجيل الحل", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (editorMode == 0) {
                // Quick board presets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(onClick = { syncFenFromBuilder(emptyPuzzleBoard(builderBoard.sideToMove)) }) {
                        Text("مسح الرقعة", fontSize = 11.sp, color = ChessXTextPrimary)
                    }
                    OutlinedButton(onClick = { syncFenFromBuilder(BoardState.standard()) }) {
                        Text("الوضع الافتتاحي", fontSize = 11.sp, color = ChessXTextPrimary)
                    }
                    OutlinedButton(onClick = {
                        FenParser.parse(currentGameFen).onSuccess { syncFenFromBuilder(it) }
                    }) {
                        Text("نسخ الموقف الحالي", fontSize = 11.sp, color = ChessXGold)
                    }
                }

                // Side to move selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("الدور على:", color = ChessXTextSecondary, fontSize = 12.sp)
                    PieceColor.entries.forEach { side ->
                        val active = builderBoard.sideToMove == side
                        OutlinedButton(
                            onClick = { syncFenFromBuilder(builderBoard.copy(sideToMove = side)) },
                            border = BorderStroke(1.dp, if (active) ChessXGold else ChessXBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (active) ChessXGold.copy(alpha = 0.16f) else Color.Transparent,
                                contentColor = if (active) ChessXGold else ChessXTextSecondary
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(side.arabicName, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }

                // Piece palette (White + Black + Erase)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PieceType.entries.forEach { pt ->
                            val p = Piece(pt, PieceColor.WHITE)
                            val sel = !eraseMode && selectedPalettePiece == p
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (sel) ChessXGold else ChessXSurfaceElevated,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        eraseMode = false
                                        selectedPalettePiece = p
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = pieceUnicode(p),
                                    fontSize = 22.sp,
                                    color = if (sel) Color(0xFF0F172A) else Color(0xFFF8FAFC)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .background(
                                    if (eraseMode) ChessXCrimson else ChessXSurfaceElevated,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { eraseMode = true }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text("مسح", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PieceType.entries.forEach { pt ->
                            val p = Piece(pt, PieceColor.BLACK)
                            val sel = !eraseMode && selectedPalettePiece == p
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (sel) ChessXGold else ChessXSurfaceElevated,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        eraseMode = false
                                        selectedPalettePiece = p
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = pieceUnicode(p),
                                    fontSize = 22.sp,
                                    color = if (sel) Color(0xFF0F172A) else Color(0xFFCBD5E1)
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (recordedSans.isEmpty()) {
                            "العب نقلة الحل (أو نقلات متتالية) مباشرة على الرقعة:"
                        } else {
                            "الحل المسجّل: ${recordedSans.joinToString(" ")}"
                        },
                        color = ChessXEmerald,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    if (recordedUcis.isNotEmpty()) {
                        OutlinedButton(onClick = {
                            recordedUcis = emptyList()
                            recordedSans = emptyList()
                            manualSolutionInput = ""
                            recordBoard = builderBoard
                            recordSelectedSquare = null
                            recordLegalDests = emptyList()
                            recordLastMove = null
                        }) {
                            Text("مسح", fontSize = 11.sp, color = ChessXCrimson)
                        }
                    }
                }
            }

            // Editor / Recorder 8x8 ChessBoardView
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                factory = { ctx ->
                    ChessBoardView(ctx)
                },
                update = { boardView ->
                    boardView.onSquareTapped = { sq ->
                        if (editorMode == 0) {
                            val updatedSquares = builderBoard.squares.toMutableList()
                            updatedSquares[sq.index] = if (eraseMode) {
                                null
                            } else {
                                if (updatedSquares[sq.index] == selectedPalettePiece) null else selectedPalettePiece
                            }
                            syncFenFromBuilder(builderBoard.copy(squares = updatedSquares))
                        } else {
                            val sel = recordSelectedSquare
                            if (sel != null && sq in recordLegalDests) {
                                val mv = MoveGenerator.generateLegalMoves(recordBoard, sel)
                                    .firstOrNull { it.to == sq && (it.promotion == null || it.promotion == PieceType.QUEEN) }
                                if (mv != null) {
                                    val san = SanFormatter.toSan(recordBoard, mv)
                                    recordBoard = MoveGenerator.applyMove(recordBoard, mv)
                                    recordedUcis = recordedUcis + mv.toUci()
                                    recordedSans = recordedSans + san
                                    manualSolutionInput = recordedSans.joinToString(" ")
                                    recordLastMove = mv
                                    recordSelectedSquare = null
                                    recordLegalDests = emptyList()
                                    errorMessage = null
                                }
                            } else {
                                val pc = recordBoard.pieceAt(sq)
                                if (pc != null && pc.color == recordBoard.sideToMove) {
                                    recordSelectedSquare = sq
                                    recordLegalDests = MoveGenerator.generateLegalMoves(recordBoard, sq).map { it.to }.distinct()
                                } else {
                                    recordSelectedSquare = null
                                    recordLegalDests = emptyList()
                                }
                            }
                        }
                    }
                    boardView.updateState(
                        board = if (editorMode == 0) builderBoard else recordBoard,
                        playerColor = builderBoard.sideToMove,
                        selected = if (editorMode == 1) recordSelectedSquare else null,
                        legalMoves = if (editorMode == 1) recordLegalDests else emptyList(),
                        lastMove = if (editorMode == 1) recordLastMove else null,
                        bestMoveArrow = null,
                        showCoordinates = true,
                        isInCheck = if (editorMode == 1) MoveGenerator.isKingInCheck(recordBoard, recordBoard.sideToMove) else false,
                        highlightedClass = null,
                        candidateArrows = emptyList(),
                        showAllMoveMarks = false
                    )
                }
            )

            HorizontalDivider(color = ChessXBorder)

            // Metadata inputs
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("اسم اللغز (مثال: شوكة سحرية)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = theme,
                onValueChange = { theme = it },
                label = { Text("الموضوع (مثال: مات في 1 · شوكة · تضحية)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = hint,
                onValueChange = { hint = it },
                label = { Text("تلميح اختياري للحل") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = manualFenInput,
                onValueChange = { value ->
                    manualFenInput = value
                    FenParser.parse(value.trim()).onSuccess {
                        builderBoard = it
                        recordBoard = it
                        errorMessage = null
                    }
                },
                label = { Text("موقف FEN (يتحدث تلقائياً من الرقعة)") },
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = manualSolutionInput,
                onValueChange = { manualSolutionInput = it },
                label = { Text("نقلات الحل (SAN أو UCI — مثال: Rd8# أو e2e8 d8e8 e1e8)") },
                modifier = Modifier.fillMaxWidth()
            )

            // Difficulty selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PuzzleDifficulty.entries.forEach { d ->
                    val sel = difficulty == d
                    val dc = parseHexColor(d.badgeHex)
                    OutlinedButton(
                        onClick = { difficulty = d },
                        border = BorderStroke(1.dp, if (sel) dc else ChessXBorder),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (sel) dc.copy(alpha = 0.16f) else Color.Transparent,
                            contentColor = if (sel) dc else ChessXTextSecondary
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(d.arabicLabel, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }

            if (errorMessage != null) {
                Text(
                    text = errorMessage!!,
                    color = ChessXCrimson,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Button(
                onClick = {
                    val sol = if (manualSolutionInput.isNotBlank()) manualSolutionInput else recordedUcis.joinToString(" ")
                    val res = onCreatePuzzle(title, manualFenInput, sol, theme, hint, difficulty)
                    res.onFailure { err ->
                        errorMessage = err.message ?: "تعذّر حفظ اللغز — تحقق من الموقف والنقلات."
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = ChessXGold, contentColor = Color(0xFF111827)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("حفظ اللغز والبدء في حله", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PuzzleLibraryTab(
    puzzles: List<ChessPuzzle>,
    activePuzzleId: String?,
    onPlayPuzzle: (ChessPuzzle) -> Unit,
    onDeleteCustomPuzzle: (String) -> Unit,
    onOpenCreator: () -> Unit
) {
    var filter by remember { mutableIntStateOf(0) } // 0 = All, 1 = Custom, 2 = Built-in

    val filtered = remember(puzzles, filter) {
        when (filter) {
            1 -> puzzles.filter { !it.isBuiltIn }
            2 -> puzzles.filter { it.isBuiltIn }
            else -> puzzles
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf("الكل (${puzzles.size})", "ألغازي (${puzzles.count { !it.isBuiltIn }})", "مدمجة (${puzzles.count { it.isBuiltIn }})")
            .forEachIndexed { idx, label ->
                val sel = filter == idx
                OutlinedButton(
                    onClick = { filter = idx },
                    border = BorderStroke(1.dp, if (sel) ChessXGold else ChessXBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (sel) ChessXGold.copy(alpha = 0.16f) else ChessXSurface,
                        contentColor = if (sel) ChessXGold else ChessXTextSecondary
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(label, fontSize = 11.sp, maxLines = 1)
                }
            }
    }

    if (filtered.isEmpty()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = ChessXSurface),
            border = BorderStroke(1.dp, ChessXBorder),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("لم تُنشئ ألغازاً مخصصة بعد.", color = ChessXTextSecondary)
                Button(
                    onClick = onOpenCreator,
                    colors = ButtonDefaults.buttonColors(containerColor = ChessXGold, contentColor = Color(0xFF111827))
                ) {
                    Text("إنشاء لغز جديد", fontWeight = FontWeight.Bold)
                }
            }
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        filtered.forEach { puzzle ->
            val diffColor = parseHexColor(puzzle.difficulty.badgeHex)
            val isCurrent = puzzle.id == activePuzzleId
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isCurrent) ChessXSurfaceElevated else ChessXSurface
                ),
                border = BorderStroke(1.dp, if (isCurrent) ChessXGold else ChessXBorder),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = puzzle.title,
                                color = ChessXTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            if (puzzle.isSolved) {
                                Text("✓ محلول", color = ChessXEmerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Text(
                            text = "${puzzle.themeArabic} · ${puzzle.sideToMove.arabicName} · ${puzzle.solutionUcis.size} نقلة",
                            color = ChessXTextSecondary,
                            fontSize = 11.5.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = puzzle.difficulty.arabicLabel,
                                color = diffColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (puzzle.isBuiltIn) "· مدمج" else "· لغزك الخاص",
                                color = ChessXTextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Button(
                        onClick = { onPlayPuzzle(puzzle) },
                        colors = ButtonDefaults.buttonColors(containerColor = ChessXGold, contentColor = Color(0xFF111827))
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Text("حل", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    if (!puzzle.isBuiltIn) {
                        IconButton(onClick = { onDeleteCustomPuzzle(puzzle.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "حذف اللغز", tint = ChessXCrimson)
                        }
                    }
                }
            }
        }
    }
}
