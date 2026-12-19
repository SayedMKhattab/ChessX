package com.chessx.app.ui.board

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.chessx.app.R
import com.chessx.app.chess.BoardState
import com.chessx.app.chess.Move
import com.chessx.app.chess.Piece
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.chess.Square
import android.graphics.Typeface
import com.chessx.app.coach.ChessXMoveClass
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class CandidateBoardArrow(
    val move: Move,
    val moveClass: ChessXMoveClass,
    val isPrimary: Boolean
)

class ChessBoardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onSquareTapped: ((Square) -> Unit)? = null

    private var boardState: BoardState = BoardState.standard()
    private var lastBoardFen: String = boardState.toFen()
    private var orientationColor: PieceColor = PieceColor.WHITE
    private var selectedSquare: Square? = null
    private var legalTargets: Set<Square> = emptySet()
    private var lastMove: Move? = null
    private var bestMoveArrow: Move? = null
    private var candidateArrows: List<CandidateBoardArrow> = emptyList()
    private var showCoordinates: Boolean = true
    private var isInCheck: Boolean = false
    private var highlightedClass: ChessXMoveClass? = null
    private var showAllMoveMarks: Boolean = true

    private val arrowPath = Path()
    private var lastCheckShaderKey: String = ""
    private var lastBrilliantShaderKey: String = ""

    private val lightSquarePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E6DFCF")
    }
    private val darkSquarePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#355245")
    }
    private val lastMovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(95, 226, 185, 75)
    }
    private val brilliantFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 34, 211, 238)
    }
    private val brilliantBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#22D3EE")
        style = Paint.Style.STROKE
    }
    private val brilliantGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val selectedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(145, 226, 185, 75)
    }
    private val legalDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(165, 34, 197, 94)
        style = Paint.Style.FILL
    }
    private val legalRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 34, 197, 94)
        style = Paint.Style.STROKE
    }
    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val coordPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFakeBoldText = true
    }
    private val arrowLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 226, 185, 75)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arrowHeadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 226, 185, 75)
        style = Paint.Style.FILL
    }

    private val pieceDrawables: Map<Pair<PieceColor, PieceType>, Drawable?> by lazy {
        mapOf(
            (PieceColor.WHITE to PieceType.KING) to ContextCompat.getDrawable(context, R.drawable.ic_piece_wk),
            (PieceColor.WHITE to PieceType.QUEEN) to ContextCompat.getDrawable(context, R.drawable.ic_piece_wq),
            (PieceColor.WHITE to PieceType.ROOK) to ContextCompat.getDrawable(context, R.drawable.ic_piece_wr),
            (PieceColor.WHITE to PieceType.BISHOP) to ContextCompat.getDrawable(context, R.drawable.ic_piece_wb),
            (PieceColor.WHITE to PieceType.KNIGHT) to ContextCompat.getDrawable(context, R.drawable.ic_piece_wn),
            (PieceColor.WHITE to PieceType.PAWN) to ContextCompat.getDrawable(context, R.drawable.ic_piece_wp),
            (PieceColor.BLACK to PieceType.KING) to ContextCompat.getDrawable(context, R.drawable.ic_piece_bk),
            (PieceColor.BLACK to PieceType.QUEEN) to ContextCompat.getDrawable(context, R.drawable.ic_piece_bq),
            (PieceColor.BLACK to PieceType.ROOK) to ContextCompat.getDrawable(context, R.drawable.ic_piece_br),
            (PieceColor.BLACK to PieceType.BISHOP) to ContextCompat.getDrawable(context, R.drawable.ic_piece_bb),
            (PieceColor.BLACK to PieceType.KNIGHT) to ContextCompat.getDrawable(context, R.drawable.ic_piece_bn),
            (PieceColor.BLACK to PieceType.PAWN) to ContextCompat.getDrawable(context, R.drawable.ic_piece_bp)
        )
    }

    fun updateState(
        board: BoardState,
        playerColor: PieceColor,
        selected: Square?,
        legalMoves: List<Square>,
        lastMove: Move?,
        bestMoveArrow: Move?,
        showCoordinates: Boolean,
        isInCheck: Boolean,
        highlightedClass: ChessXMoveClass? = null,
        candidateArrows: List<CandidateBoardArrow> = emptyList(),
        showAllMoveMarks: Boolean = true
    ) {
        val incomingFen = board.toFen()
        val incomingLegal = if (legalMoves.isEmpty()) emptySet() else legalMoves.toSet()
        if (incomingFen == this.lastBoardFen &&
            playerColor == this.orientationColor &&
            selected == this.selectedSquare &&
            incomingLegal == this.legalTargets &&
            lastMove == this.lastMove &&
            bestMoveArrow == this.bestMoveArrow &&
            candidateArrows == this.candidateArrows &&
            showCoordinates == this.showCoordinates &&
            isInCheck == this.isInCheck &&
            highlightedClass == this.highlightedClass &&
            showAllMoveMarks == this.showAllMoveMarks
        ) {
            return
        }
        this.boardState = board
        this.lastBoardFen = incomingFen
        this.orientationColor = playerColor
        this.selectedSquare = selected
        this.legalTargets = incomingLegal
        this.lastMove = lastMove
        this.bestMoveArrow = bestMoveArrow
        this.candidateArrows = candidateArrows
        this.showCoordinates = showCoordinates
        this.isInCheck = isInCheck
        this.highlightedClass = highlightedClass
        this.showAllMoveMarks = showAllMoveMarks
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val size = when {
            width > 0 && height > 0 -> min(width, height)
            width > 0 -> width
            else -> height
        }
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val boardSize = min(width, height).toFloat()
        if (boardSize <= 0f) return
        val sqSize = boardSize / 8f

        val checkKingSquare = if (isInCheck) boardState.findKing(boardState.sideToMove) else null
        val isBrilliantMove = highlightedClass == ChessXMoveClass.BRILLIANT

        for (visualRow in 0..7) {
            for (visualCol in 0..7) {
                val square = visualToSquare(visualRow, visualCol)
                val left = visualCol * sqSize
                val top = visualRow * sqSize
                val right = left + sqSize
                val bottom = top + sqSize

                val isLightSquare = (square.file + square.rank) % 2 != 0
                canvas.drawRect(
                    left,
                    top,
                    right,
                    bottom,
                    if (isLightSquare) lightSquarePaint else darkSquarePaint
                )

                // Last move highlight (cyan glow for Brilliant Move, warm gold otherwise)
                if (lastMove?.from == square || lastMove?.to == square) {
                    if (isBrilliantMove) {
                        canvas.drawRect(left, top, right, bottom, brilliantFillPaint)
                        if (lastMove?.to == square) {
                            val cx = left + sqSize / 2f
                            val cy = top + sqSize / 2f
                            val shaderKey = "${square.index}_${sqSize.toInt()}_$orientationColor"
                            if (lastBrilliantShaderKey != shaderKey) {
                                lastBrilliantShaderKey = shaderKey
                                brilliantGlowPaint.shader = RadialGradient(
                                    cx,
                                    cy,
                                    sqSize * 0.6f,
                                    Color.argb(170, 34, 211, 238),
                                    Color.TRANSPARENT,
                                    Shader.TileMode.CLAMP
                                )
                            }
                            canvas.drawRect(left, top, right, bottom, brilliantGlowPaint)
                            brilliantBorderPaint.strokeWidth = sqSize * 0.06f
                            canvas.drawRect(
                                left + sqSize * 0.03f,
                                top + sqSize * 0.03f,
                                right - sqSize * 0.03f,
                                bottom - sqSize * 0.03f,
                                brilliantBorderPaint
                            )
                        }
                    } else {
                        canvas.drawRect(left, top, right, bottom, lastMovePaint)
                    }
                }

                // Selected square highlight
                if (selectedSquare == square) {
                    canvas.drawRect(left, top, right, bottom, selectedPaint)
                }

                // Check radial glow
                if (checkKingSquare == square) {
                    val cx = left + sqSize / 2f
                    val cy = top + sqSize / 2f
                    val checkKey = "${square.index}_${sqSize.toInt()}_$orientationColor"
                    if (lastCheckShaderKey != checkKey) {
                        lastCheckShaderKey = checkKey
                        checkPaint.shader = RadialGradient(
                            cx,
                            cy,
                            sqSize * 0.55f,
                            Color.argb(220, 239, 68, 68),
                            Color.TRANSPARENT,
                            Shader.TileMode.CLAMP
                        )
                    }
                    canvas.drawRect(left, top, right, bottom, checkPaint)
                }

                // Coordinates along left column and bottom row
                if (showCoordinates) {
                    coordPaint.textSize = sqSize * 0.21f
                    coordPaint.color = if (isLightSquare) {
                        Color.parseColor("#355245")
                    } else {
                        Color.parseColor("#E6DFCF")
                    }
                    if (visualCol == 0) {
                        val rankChar = ('1' + square.rank).toString()
                        canvas.drawText(
                            rankChar,
                            left + sqSize * 0.08f,
                            top + sqSize * 0.25f,
                            coordPaint
                        )
                    }
                    if (visualRow == 7) {
                        val fileChar = ('a' + square.file).toString()
                        val textW = coordPaint.measureText(fileChar)
                        canvas.drawText(
                            fileChar,
                            right - textW - sqSize * 0.08f,
                            bottom - sqSize * 0.08f,
                            coordPaint
                        )
                    }
                }

                // Piece drawable
                val piece = boardState.pieceAt(square)
                if (piece != null) {
                    drawPiece(canvas, piece, left, top, sqSize)
                }

                // Legal destination indicator
                if (square in legalTargets) {
                    val cx = left + sqSize / 2f
                    val cy = top + sqSize / 2f
                    if (piece != null) {
                        legalRingPaint.strokeWidth = sqSize * 0.09f
                        canvas.drawCircle(cx, cy, sqSize * 0.42f, legalRingPaint)
                    } else {
                        canvas.drawCircle(cx, cy, sqSize * 0.16f, legalDotPaint)
                    }
                }

                // Classification corner badge on destination square of lastMove (shows ALL marks including GOOD)
                val cls = highlightedClass
                val shouldDrawCls = cls != null &&
                    lastMove?.to == square &&
                    cls != ChessXMoveClass.NEEDS_DEEPER &&
                    (showAllMoveMarks || cls != ChessXMoveClass.GOOD)
                if (shouldDrawCls) {
                    drawClassificationBadge(canvas, cls!!, right, top, sqSize)
                }
            }
        }

        // Draw candidate arrows (secondary first, primary on top) with their ChessX mark colors
        if (candidateArrows.isNotEmpty()) {
            candidateArrows.filter { !it.isPrimary }.forEach { arrow ->
                drawColoredArrow(
                    canvas = canvas,
                    move = arrow.move,
                    sqSize = sqSize,
                    hexColor = arrow.moveClass.badgeHex,
                    alpha = 125,
                    widthFactor = 0.085f
                )
            }
            candidateArrows.filter { it.isPrimary }.forEach { arrow ->
                drawColoredArrow(
                    canvas = canvas,
                    move = arrow.move,
                    sqSize = sqSize,
                    hexColor = arrow.moveClass.badgeHex,
                    alpha = 230,
                    widthFactor = 0.135f
                )
                if (arrow.moveClass != ChessXMoveClass.NEEDS_DEEPER) {
                    val (toCol, toRow) = squareToVisual(arrow.move.to)
                    val destRight = (toCol + 1) * sqSize
                    val destTop = toRow * sqSize
                    drawClassificationBadge(canvas, arrow.moveClass, destRight, destTop, sqSize)
                }
            }
        } else {
            // Fallback single Stockfish recommended move arrow
            bestMoveArrow?.let { move ->
                drawBestMoveArrow(canvas, move, sqSize)
            }
        }
    }

    private fun drawClassificationBadge(
        canvas: Canvas,
        moveClass: ChessXMoveClass,
        right: Float,
        top: Float,
        sqSize: Float
    ) {
        val radius = sqSize * 0.19f
        val cx = right - radius - sqSize * 0.04f
        val cy = top + radius + sqSize * 0.04f
        badgeBgPaint.color = Color.parseColor(moveClass.badgeHex)
        canvas.drawCircle(cx, cy, radius, badgeBgPaint)

        badgeTextPaint.color = if (moveClass == ChessXMoveClass.BRILLIANT || moveClass == ChessXMoveClass.INACCURACY) {
            Color.parseColor("#0F172A")
        } else {
            Color.WHITE
        }
        badgeTextPaint.textSize = radius * 1.15f
        val textY = cy - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
        canvas.drawText(moveClass.symbol, cx, textY, badgeTextPaint)
    }

    private fun drawPiece(canvas: Canvas, piece: Piece, left: Float, top: Float, sqSize: Float) {
        val drawable = pieceDrawables[piece.color to piece.type] ?: return
        val pad = (sqSize * 0.07f).toInt()
        drawable.setBounds(
            left.toInt() + pad,
            top.toInt() + pad,
            (left + sqSize).toInt() - pad,
            (top + sqSize).toInt() - pad
        )
        drawable.draw(canvas)
    }

    private fun drawBestMoveArrow(canvas: Canvas, move: Move, sqSize: Float) {
        drawColoredArrow(
            canvas = canvas,
            move = move,
            sqSize = sqSize,
            hexColor = "#E2B94B",
            alpha = 225,
            widthFactor = 0.13f
        )
    }

    private fun drawColoredArrow(
        canvas: Canvas,
        move: Move,
        sqSize: Float,
        hexColor: String,
        alpha: Int,
        widthFactor: Float
    ) {
        val (fromCol, fromRow) = squareToVisual(move.from)
        val (toCol, toRow) = squareToVisual(move.to)

        val startX = (fromCol + 0.5f) * sqSize
        val startY = (fromRow + 0.5f) * sqSize
        val endX = (toCol + 0.5f) * sqSize
        val endY = (toRow + 0.5f) * sqSize

        val angle = atan2((endY - startY).toDouble(), (endX - startX).toDouble())
        val headLength = sqSize * (if (widthFactor > 0.1f) 0.34f else 0.27f)
        val headAngle = Math.toRadians(28.0)

        val lineEndX = endX - (headLength * 0.72f * cos(angle)).toFloat()
        val lineEndY = endY - (headLength * 0.72f * sin(angle)).toFloat()

        val baseColor = Color.parseColor(hexColor)
        val translucentColor = Color.argb(
            alpha,
            Color.red(baseColor),
            Color.green(baseColor),
            Color.blue(baseColor)
        )
        arrowLinePaint.color = translucentColor
        arrowHeadPaint.color = translucentColor
        arrowLinePaint.strokeWidth = sqSize * widthFactor
        canvas.drawLine(startX, startY, lineEndX, lineEndY, arrowLinePaint)

        val x1 = endX - (headLength * cos(angle - headAngle)).toFloat()
        val y1 = endY - (headLength * sin(angle - headAngle)).toFloat()
        val x2 = endX - (headLength * cos(angle + headAngle)).toFloat()
        val y2 = endY - (headLength * sin(angle + headAngle)).toFloat()

        arrowPath.reset()
        arrowPath.moveTo(endX, endY)
        arrowPath.lineTo(x1, y1)
        arrowPath.lineTo(x2, y2)
        arrowPath.close()
        canvas.drawPath(arrowPath, arrowHeadPaint)
    }

    private fun visualToSquare(visualRow: Int, visualCol: Int): Square {
        return if (orientationColor == PieceColor.WHITE) {
            Square(file = visualCol, rank = 7 - visualRow)
        } else {
            Square(file = 7 - visualCol, rank = visualRow)
        }
    }

    private fun squareToVisual(square: Square): Pair<Int, Int> {
        return if (orientationColor == PieceColor.WHITE) {
            square.file to (7 - square.rank)
        } else {
            (7 - square.file) to square.rank
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val boardSize = min(width, height).toFloat()
        if (boardSize <= 0f) return false
        val sqSize = boardSize / 8f

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                return true
            }
            MotionEvent.ACTION_UP -> {
                val col = (event.x / sqSize).toInt().coerceIn(0, 7)
                val row = (event.y / sqSize).toInt().coerceIn(0, 7)
                val tapped = visualToSquare(row, col)
                onSquareTapped?.invoke(tapped)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
