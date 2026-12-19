package com.chessx.app.overlay

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.chessx.app.ChessXApplication
import com.chessx.app.MainActivity
import com.chessx.app.R
import com.chessx.app.chess.Move
import com.chessx.app.chess.PieceColor
import com.chessx.app.chess.PieceType
import com.chessx.app.coach.ChessXMoveClass
import com.chessx.app.coach.CoachPlayStyle
import com.chessx.app.data.ChessUiState
import com.chessx.app.data.ChessXController
import com.chessx.app.engine.AnalysisMode
import com.chessx.app.engine.EngineStatus
import com.chessx.app.ui.board.CandidateBoardArrow
import com.chessx.app.ui.board.ChessBoardView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingAssistantService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var windowManager: WindowManager
    private lateinit var controller: ChessXController

    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    private var boardWindowView: View? = null
    private var boardWindowParams: WindowManager.LayoutParams? = null

    private var chessBoardView: ChessBoardView? = null
    private var turnBadgeText: TextView? = null
    private var evalBadgeText: TextView? = null
    private var bestMoveHeaderText: TextView? = null
    private var coachBestMoveText: TextView? = null
    private var coachStyleText: TextView? = null
    private var coachWhyText: TextView? = null
    private var coachThreatText: TextView? = null
    private var coachReplyText: TextView? = null
    private var coachPlanText: TextView? = null
    private var coachCandidatesContainer: LinearLayout? = null
    private var statusBannerText: TextView? = null
    private var colorSwitchButton: TextView? = null
    private var styleCycleButton: TextView? = null
    private var comebackButton: TextView? = null
    private var undoButton: TextView? = null
    private var promotionBar: LinearLayout? = null

    private var currentWindowScaleIndex = 1 // 0 = Compact, 1 = Standard, 2 = Large
    private var customBoardSizePx: Int? = null
    private var lastBubbleX: Int? = null
    private var lastBubbleY: Int? = null
    private var lastBoardX: Int? = null
    private var lastBoardY: Int? = null
    private var lastRenderedCandidatesKey: String = ""

    private val overlayPrefs by lazy {
        getSharedPreferences("chessx_overlay_prefs", Context.MODE_PRIVATE)
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        controller = (application as ChessXApplication).controller
        loadSavedPositions()
        createNotificationChannel()
    }

    private fun loadSavedPositions() {
        if (overlayPrefs.contains(KEY_BUBBLE_X) && overlayPrefs.contains(KEY_BUBBLE_Y)) {
            lastBubbleX = overlayPrefs.getInt(KEY_BUBBLE_X, 0)
            lastBubbleY = overlayPrefs.getInt(KEY_BUBBLE_Y, 0)
        }
        if (overlayPrefs.contains(KEY_BOARD_X) && overlayPrefs.contains(KEY_BOARD_Y)) {
            lastBoardX = overlayPrefs.getInt(KEY_BOARD_X, 0)
            lastBoardY = overlayPrefs.getInt(KEY_BOARD_Y, 0)
        }
    }

    private fun saveBubblePosition(x: Int, y: Int) {
        lastBubbleX = x
        lastBubbleY = y
        overlayPrefs.edit()
            .putInt(KEY_BUBBLE_X, x)
            .putInt(KEY_BUBBLE_Y, y)
            .apply()
    }

    private fun saveBoardPosition(x: Int, y: Int) {
        lastBoardX = x
        lastBoardY = y
        overlayPrefs.edit()
            .putInt(KEY_BOARD_X, x)
            .putInt(KEY_BOARD_Y, y)
            .apply()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_STOP -> {
                stopAssistantAndClose()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_WINDOW -> {
                ensureForegroundStarted()
                if (boardWindowView == null) showBoardWindow() else minimizeToBubble()
                return START_STICKY
            }
            ACTION_EXPAND_WINDOW -> {
                ensureForegroundStarted()
                showBoardWindow()
                return START_STICKY
            }
            else -> {
                ensureForegroundStarted()
                if (bubbleView == null && boardWindowView == null) {
                    showBubble()
                }
                observeState()
                return START_STICKY
            }
        }
    }

    private fun ensureForegroundStarted() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun observeState() {
        scope.launch {
            controller.uiState.collect { state ->
                renderUiState(state)
            }
        }
    }

    private fun overlayLayoutType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    @SuppressLint("ClickableViewAccessibility", "RtlHardcoded")
    private fun showBubble() {
        removeBoardWindowOnly()
        if (bubbleView != null) return

        val dm = resources.displayMetrics
        val sizePx = dp(58)
        val maxX = (dm.widthPixels - sizePx).coerceAtLeast(0)
        val maxY = (dm.heightPixels - sizePx).coerceAtLeast(0)

        val container = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0B111E"))
                setStroke(dp(2), Color.parseColor("#E2B94B"))
            }
            elevation = dp(8).toFloat()
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.chessx_logo)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.BLACK)
            }
        }
        container.addView(
            logo,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val initialX = (lastBubbleX ?: dp(16)).coerceIn(0, maxX)
        val initialY = (lastBubbleY ?: dp(180)).coerceIn(0, maxY)

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayLayoutType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = initialX
            y = initialY
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        container.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        moved = true
                    }
                    params.x = (startX + dx).coerceIn(0, maxX)
                    params.y = (startY + dy).coerceIn(0, maxY)
                    lastBubbleX = params.x
                    lastBubbleY = params.y
                    runCatching { windowManager.updateViewLayout(container, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        showBoardWindow()
                    } else {
                        saveBubblePosition(params.x, params.y)
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = container
        bubbleParams = params
        windowManager.addView(container, params)
        controller.setFloatingState(running = true, expanded = false)
    }

    @SuppressLint("ClickableViewAccessibility", "RtlHardcoded")
    private fun showBoardWindow() {
        removeBubbleOnly()
        if (boardWindowView != null) {
            renderUiState(controller.uiState.value)
            return
        }

        val dm = resources.displayMetrics
        val defaultWidth = customBoardSizePx ?: when (currentWindowScaleIndex) {
            0 -> (dm.widthPixels * 0.78f).toInt()
            2 -> (dm.widthPixels * 0.96f).toInt()
            else -> (dm.widthPixels * 0.88f).toInt()
        }.coerceIn(dp(260), dm.widthPixels - dp(16))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#0A101D"))
                setStroke(dp(1), Color.parseColor("#2A3950"))
            }
            elevation = dp(12).toFloat()
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }

        val maxBoardX = (dm.widthPixels - defaultWidth).coerceAtLeast(0)
        val maxBoardY = (dm.heightPixels - dp(180)).coerceAtLeast(0)
        val params = WindowManager.LayoutParams(
            defaultWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayLayoutType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = (lastBoardX ?: ((dm.widthPixels - defaultWidth) / 2)).coerceIn(0, maxBoardX)
            y = (lastBoardY ?: dp(48)).coerceIn(0, maxBoardY)
        }

        // 1. Header bar (draggable)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(6))
        }

        val miniLogo = ImageView(this).apply {
            setImageResource(R.drawable.chessx_logo)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        header.addView(miniLogo, LinearLayout.LayoutParams(dp(24), dp(24)))

        val titleView = TextView(this).apply {
            text = "ChessX · مدرب يدوي"
            setTextColor(Color.parseColor("#F8FAFC"))
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(6), 0, dp(6), 0)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        header.addView(titleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val resizeBtn = makeHeaderActionButton("حجم", "#1E293B", "#E2E8F0") {
            currentWindowScaleIndex = (currentWindowScaleIndex + 1) % 3
            customBoardSizePx = null
            val nextWidth = when (currentWindowScaleIndex) {
                0 -> (dm.widthPixels * 0.78f).toInt()
                2 -> (dm.widthPixels * 0.96f).toInt()
                else -> (dm.widthPixels * 0.88f).toInt()
            }.coerceIn(dp(260), dm.widthPixels - dp(16))
            params.width = nextWidth
            params.x = params.x.coerceIn(0, (dm.widthPixels - nextWidth).coerceAtLeast(0))
            saveBoardPosition(params.x, params.y)
            updateBoardDimension(nextWidth - dp(20))
            runCatching { windowManager.updateViewLayout(root, params) }
        }
        header.addView(resizeBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(28)).apply {
            marginEnd = dp(4)
        })

        val minBtn = makeHeaderActionButton("تصغير", "#1E293B", "#E2B94B") {
            minimizeToBubble()
        }
        header.addView(minBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(28)).apply {
            marginEnd = dp(4)
        })

        val closeBtn = makeHeaderActionButton("إغلاق", "#3F151D", "#FCA5A5") {
            stopAssistantAndClose()
        }
        header.addView(closeBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(28)))

        // Dragging on header moves the floating window
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        header.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val curMaxX = (dm.widthPixels - params.width).coerceAtLeast(0)
                    params.x = (startX + (event.rawX - downRawX).toInt()).coerceIn(0, curMaxX)
                    params.y = (startY + (event.rawY - downRawY).toInt()).coerceIn(0, dm.heightPixels - dp(120))
                    lastBoardX = params.x
                    lastBoardY = params.y
                    runCatching { windowManager.updateViewLayout(root, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    saveBoardPosition(params.x, params.y)
                    true
                }
                else -> false
            }
        }
        root.addView(header)

        // 2. Fair-play compliance & status row
        val complianceNote = TextView(this).apply {
            text = "وضع التدريب والتحليل اليدوي — المساعدة التلقائية للمباريات المصنفة المباشرة معطّلة"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 10f
            setPadding(dp(6), dp(3), dp(6), dp(5))
        }
        root.addView(complianceNote)

        // 3. Turn, Color Switch, and Evaluation row
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }

        val turnText = TextView(this).apply {
            setTextColor(Color.parseColor("#F8FAFC"))
            textSize = 12f
            setTypeface(typeface, Typeface.BOLD)
        }
        turnBadgeText = turnText
        statusRow.addView(turnText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val colorBtn = makeHeaderActionButton("لوني: الأبيض", "#172236", "#E2B94B") {
            val next = controller.uiState.value.playerColor.opposite()
            controller.setPlayerColor(next)
        }
        colorSwitchButton = colorBtn
        statusRow.addView(colorBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(26)).apply {
            marginEnd = dp(6)
        })

        val evalText = TextView(this).apply {
            setTextColor(Color.parseColor("#22C55E"))
            textSize = 12f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        }
        evalBadgeText = evalText
        statusRow.addView(evalText)
        root.addView(statusRow)

        // 4. Interactive ChessBoardView
        val boardView = ChessBoardView(this).apply {
            onSquareTapped = { square ->
                controller.selectSquare(square)
            }
        }
        chessBoardView = boardView
        val boardPx = (defaultWidth - dp(20)).coerceAtMost((dm.heightPixels * 0.42f).toInt())
        root.addView(
            boardView,
            LinearLayout.LayoutParams(boardPx, boardPx).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        )

        // 5. Pawn Promotion Bar (hidden unless pawn reaches final rank)
        val promoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, dp(6), 0, dp(2))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.parseColor("#162033"))
            }
        }
        val promoChoices = listOf(
            "وزير" to PieceType.QUEEN,
            "قلعة" to PieceType.ROOK,
            "فيل" to PieceType.BISHOP,
            "حصان" to PieceType.KNIGHT
        )
        for ((label, type) in promoChoices) {
            val pBtn = makeHeaderActionButton(label, "#24344D", "#E2B94B") {
                controller.confirmPromotion(type)
            }
            promoRow.addView(pBtn, LinearLayout.LayoutParams(0, dp(30), 1f).apply {
                setMargins(dp(3), dp(3), dp(3), dp(3))
            })
        }
        promotionBar = promoRow
        root.addView(promoRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) })

        // 6. Control buttons row (Undo, Restart, Deeper Analysis, Paste FEN/PGN)
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(6))
        }
        val undoBtn = makeHeaderActionButton("تراجع", "#162033", "#E2E8F0") {
            controller.undoMove()
        }
        undoButton = undoBtn
        actionsRow.addView(undoBtn, LinearLayout.LayoutParams(0, dp(30), 1f).apply { marginEnd = dp(4) })

        val restartBtn = makeHeaderActionButton("إعادة", "#162033", "#E2E8F0") {
            controller.restartGame()
        }
        actionsRow.addView(restartBtn, LinearLayout.LayoutParams(0, dp(30), 1f).apply { marginEnd = dp(4) })

        val deepBtn = makeHeaderActionButton("تحليل أعمق", "#173326", "#4ADE80") {
            controller.requestDeeperAnalysis()
        }
        actionsRow.addView(deepBtn, LinearLayout.LayoutParams(0, dp(30), 1.25f).apply { marginEnd = dp(4) })

        val pasteBtn = makeHeaderActionButton("لصق FEN", "#1E293B", "#E2B94B") {
            pasteFromClipboard()
        }
        actionsRow.addView(pasteBtn, LinearLayout.LayoutParams(0, dp(30), 1.1f))
        root.addView(actionsRow)

        // 6b. Play style goal cycle & comeback recovery row
        val styleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }
        val styleBtn = makeHeaderActionButton("أسلوب: أقوى لعب", "#1A2740", "#93C5FD") {
            val styles = CoachPlayStyle.entries
            val currentIdx = styles.indexOf(controller.uiState.value.settings.playStyle).coerceAtLeast(0)
            val nextStyle = styles[(currentIdx + 1) % styles.size]
            controller.setPlayStyle(nextStyle)
        }
        styleCycleButton = styleBtn
        styleRow.addView(styleBtn, LinearLayout.LayoutParams(0, dp(28), 1.5f).apply { marginEnd = dp(4) })

        val comebackBtn = makeHeaderActionButton("رجوع لأكبر خطأ", "#3B1920", "#FCA5A5") {
            controller.jumpToWorstBlunderForComeback()
        }
        comebackBtn.visibility = View.GONE
        comebackButton = comebackBtn
        styleRow.addView(comebackBtn, LinearLayout.LayoutParams(0, dp(28), 1f))
        root.addView(styleRow)

        // 7. Coach Feedback & MultiPV-5 Arabic Analysis Scroll Card
        val statusBanner = TextView(this).apply {
            textSize = 11f
            setTextColor(Color.parseColor("#FBBF24"))
            visibility = View.GONE
            setPadding(0, 0, 0, dp(4))
        }
        statusBannerText = statusBanner
        root.addView(statusBanner)

        val coachScroll = ScrollView(this).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#0F182A"))
                setStroke(dp(1), Color.parseColor("#1E293B"))
            }
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val coachContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        bestMoveHeaderText = makeCoachLabel("#E2B94B", 12.5f, bold = true)
        coachBestMoveText = makeCoachLabel("#F8FAFC", 11f, bold = false)
        coachStyleText = makeCoachLabel("#93C5FD", 11f, bold = false)
        coachWhyText = makeCoachLabel("#CBD5E1", 11f, bold = false)
        coachThreatText = makeCoachLabel("#FCA5A5", 11f, bold = false)
        coachReplyText = makeCoachLabel("#93C5FD", 11f, bold = false)
        coachPlanText = makeCoachLabel("#86EFAC", 11f, bold = false)
        val candidatesBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(2))
        }
        coachCandidatesContainer = candidatesBox

        coachContent.addView(bestMoveHeaderText)
        coachContent.addView(coachBestMoveText)
        coachContent.addView(coachStyleText)
        coachContent.addView(coachWhyText)
        coachContent.addView(coachThreatText)
        coachContent.addView(coachReplyText)
        coachContent.addView(coachPlanText)
        coachContent.addView(candidatesBox)
        coachScroll.addView(coachContent)

        val scrollHeight = (dm.heightPixels * 0.25f).toInt().coerceIn(dp(135), dp(260))
        root.addView(
            coachScroll,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, scrollHeight)
        )

        // 8. Corner resize drag bar at bottom
        val resizeHandle = TextView(this).apply {
            text = "اسحب هنا لتغيير حجم النافذة ↘"
            gravity = Gravity.CENTER
            textSize = 10f
            setTextColor(Color.parseColor("#64748B"))
            setPadding(0, dp(4), 0, 0)
        }
        var resizeStartRawX = 0f
        var resizeStartWidth = 0
        resizeHandle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    resizeStartRawX = event.rawX
                    resizeStartWidth = params.width
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val delta = (event.rawX - resizeStartRawX).toInt()
                    val newWidth = (resizeStartWidth + delta).coerceIn(dp(250), dm.widthPixels - dp(12))
                    customBoardSizePx = newWidth
                    params.width = newWidth
                    params.x = params.x.coerceIn(0, (dm.widthPixels - newWidth).coerceAtLeast(0))
                    updateBoardDimension(newWidth - dp(20))
                    runCatching { windowManager.updateViewLayout(root, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    saveBoardPosition(params.x, params.y)
                    true
                }
                else -> false
            }
        }
        root.addView(resizeHandle)

        boardWindowView = root
        boardWindowParams = params
        lastRenderedCandidatesKey = ""
        windowManager.addView(root, params)
        controller.setFloatingState(running = true, expanded = true)
        renderUiState(controller.uiState.value)
    }

    private fun updateBoardDimension(maxBoardPx: Int) {
        val dm = resources.displayMetrics
        val capped = maxBoardPx.coerceAtMost((dm.heightPixels * 0.45f).toInt()).coerceAtLeast(dp(180))
        val bv = chessBoardView ?: return
        bv.layoutParams = (bv.layoutParams as LinearLayout.LayoutParams).apply {
            width = capped
            height = capped
        }
        bv.requestLayout()
    }

    private fun renderUiState(state: ChessUiState) {
        val boardView = chessBoardView ?: return
        val allowAnySide = state.analysisMode == AnalysisMode.REVIEW || state.settings.analyzeOpponentMoves
        val showArrows = state.settings.showBestMoveArrow &&
            (allowAnySide || state.board.sideToMove == state.playerColor)
        val advice = state.advice
        val primaryUci = state.selectedCandidateUci ?: advice?.stylePickUci ?: state.analysis?.bestMoveUci
        val boardCandidateArrows = if (showArrows && advice != null) {
            advice.candidateMoves.mapNotNull { cand ->
                val mv = Move.fromUci(cand.uci) ?: return@mapNotNull null
                CandidateBoardArrow(
                    move = mv,
                    moveClass = cand.classification,
                    isPrimary = cand.uci == primaryUci
                )
            }
        } else {
            emptyList()
        }
        val bestMove = if (showArrows && boardCandidateArrows.isEmpty()) {
            state.analysis?.let { Move.fromUci(it.bestMoveUci) }
        } else {
            null
        }

        boardView.updateState(
            board = state.board,
            playerColor = state.playerColor,
            selected = state.selectedSquare,
            legalMoves = state.legalDestinations,
            lastMove = state.lastMove,
            bestMoveArrow = bestMove,
            showCoordinates = state.settings.showCoordinates,
            isInCheck = state.isInCheck,
            highlightedClass = state.currentMoveEvaluation?.classification,
            candidateArrows = boardCandidateArrows,
            showAllMoveMarks = state.settings.showAllMoveMarks
        )

        setVisibilityIfChanged(promotionBar, if (state.pendingPromotion != null) View.VISIBLE else View.GONE)
        undoButton?.isEnabled = state.canUndo
        undoButton?.alpha = if (state.canUndo) 1f else 0.45f
        setTextIfChanged(colorSwitchButton, "لوني: ${state.playerColor.arabicName}")
        setTextIfChanged(styleCycleButton, "أسلوب: ${state.settings.playStyle.shortChipLabel}")

        val hasBlunder = state.moveClassifications.values.any {
            it.classification == ChessXMoveClass.BLUNDER || it.classification == ChessXMoveClass.MISTAKE
        }
        setVisibilityIfChanged(comebackButton, if (hasBlunder) View.VISIBLE else View.GONE)

        setTextIfChanged(
            turnBadgeText,
            when {
                state.gameResult.isTerminal -> state.gameResult.arabicDescription
                state.analysisMode == AnalysisMode.REVIEW -> "مراجعة: ${state.board.sideToMove.arabicName}"
                state.board.sideToMove == state.playerColor -> "دورك الآن (${state.playerColor.arabicName})"
                else -> "دور الخصم (${state.board.sideToMove.arabicName})"
            }
        )

        val viewerColor = if (allowAnySide) {
            state.board.sideToMove
        } else {
            state.playerColor
        }
        val depthLabel = state.analysis?.let { " · د${it.depth} (${it.recommendationStatus.arabicLabel})" } ?: ""
        setTextIfChanged(
            evalBadgeText,
            state.analysis?.formatEvaluationArabic(viewerColor)?.plus(depthLabel)
                ?: when (state.engineStatus) {
                    is EngineStatus.Initializing -> "تجهيز المحرك..."
                    is EngineStatus.Analyzing -> "يحلل..."
                    is EngineStatus.Error -> "خطأ محرك"
                    else -> "—"
                }
        )

        val moveEval = state.currentMoveEvaluation
        if (!state.feedbackMessage.isNullOrBlank()) {
            setVisibilityIfChanged(statusBannerText, View.VISIBLE)
            statusBannerText?.setTextColor(Color.parseColor("#FBBF24"))
            setTextIfChanged(statusBannerText, state.feedbackMessage)
        } else if (moveEval?.classification == ChessXMoveClass.BRILLIANT) {
            setVisibilityIfChanged(statusBannerText, View.VISIBLE)
            statusBannerText?.setTextColor(Color.parseColor("#22D3EE"))
            setTextIfChanged(statusBannerText, "!! نقلة عبقرية (${moveEval.moveSan}) — ${moveEval.reasonType?.arabicTitle ?: "تكتيك دقيق"}")
        } else if (moveEval?.classification == ChessXMoveClass.BLUNDER) {
            setVisibilityIfChanged(statusBannerText, View.VISIBLE)
            statusBannerText?.setTextColor(Color.parseColor("#FCA5A5"))
            val actor = if (moveEval.moverColor == state.playerColor) "نقلتك" else "نقلة الخصم"
            setTextIfChanged(statusBannerText, "?? خطأ فادح من $actor (${moveEval.moveSan}): ${moveEval.evalBeforeLabel} ← ${moveEval.evalAfterLabel}")
        } else if (moveEval?.classification == ChessXMoveClass.MISTAKE) {
            setVisibilityIfChanged(statusBannerText, View.VISIBLE)
            statusBannerText?.setTextColor(Color.parseColor("#FDBA74"))
            val actor = if (moveEval.moverColor == state.playerColor) "نقلتك" else "نقلة الخصم"
            setTextIfChanged(statusBannerText, "? خطأ من $actor (${moveEval.moveSan}): ${moveEval.evalBeforeLabel} ← ${moveEval.evalAfterLabel}")
        } else if (state.engineStatus is EngineStatus.Error) {
            setVisibilityIfChanged(statusBannerText, View.VISIBLE)
            statusBannerText?.setTextColor(Color.parseColor("#FBBF24"))
            setTextIfChanged(statusBannerText, state.engineStatus.arabicMessage)
        } else {
            setVisibilityIfChanged(statusBannerText, View.GONE)
        }

        val candidatesBox = coachCandidatesContainer
        val lastMoveSummary = moveEval?.let {
            val actorLabel = if (it.moverColor == state.playerColor) "نقلتك" else "نقلة الخصم"
            "$actorLabel ${it.moveSan}: ${it.classification.symbol} ${it.classification.arabicLabel} (${it.evalBeforeLabel} ← ${it.evalAfterLabel})"
        }

        when {
            state.gameResult.isTerminal -> {
                if (lastRenderedCandidatesKey.isNotEmpty()) {
                    candidatesBox?.removeAllViews()
                    lastRenderedCandidatesKey = ""
                }
                setTextIfChanged(bestMoveHeaderText, state.gameResult.arabicDescription)
                setTextIfChanged(coachBestMoveText, lastMoveSummary ?: "اضغط على (إعادة) لبدء تدريب جديد.")
                setVisibilityIfChanged(coachStyleText, View.GONE)
                setTextIfChanged(coachWhyText, moveEval?.whyExceptionalArabic ?: "")
                setTextIfChanged(coachThreatText, "")
                setTextIfChanged(coachReplyText, "")
                setTextIfChanged(coachPlanText, "")
            }
            !allowAnySide && state.board.sideToMove != state.playerColor -> {
                if (lastRenderedCandidatesKey.isNotEmpty()) {
                    candidatesBox?.removeAllViews()
                    lastRenderedCandidatesKey = ""
                }
                setTextIfChanged(bestMoveHeaderText, lastMoveSummary ?: "في انتظار نقلة الخصم")
                setTextIfChanged(
                    coachBestMoveText,
                    moveEval?.whyExceptionalArabic
                        ?: "ChessX يوصي بالنقلات للونك فقط (${state.playerColor.arabicName}). فعّل (تحليل دور الخصم) من الإعدادات لرؤية تحليل الخصم."
                )
                setVisibilityIfChanged(coachStyleText, View.GONE)
                setTextIfChanged(coachWhyText, moveEval?.tacticalContinuationSan?.takeIf { it.isNotBlank() }?.let { "التفريعة: $it" } ?: "")
                setTextIfChanged(coachThreatText, "")
                setTextIfChanged(coachReplyText, "")
                setTextIfChanged(coachPlanText, "")
            }
            advice != null -> {
                val turnPrefix = if (advice.isOpponentTurn) {
                    "تحليل دور الخصم (${advice.sideToMove.arabicName})"
                } else {
                    "أفضل نقلة"
                }
                val recMark = "${advice.recommendedClassification.symbol} ${advice.recommendedClassification.arabicLabel}"
                setTextIfChanged(bestMoveHeaderText, "$turnPrefix: ${advice.bestMoveSan} [$recMark] · ${advice.status.arabicLabel}")

                setTextIfChanged(
                    coachBestMoveText,
                    buildString {
                        if (lastMoveSummary != null) {
                            append(lastMoveSummary)
                            append("\n")
                        }
                        append(advice.bestMoveText)
                        if (!advice.changeReason.isNullOrBlank()) {
                            append("\n")
                            append(advice.changeReason)
                        }
                    }
                )

                val styleLines = buildList {
                    if (advice.styleAdviceText.isNotBlank()) {
                        add("${advice.playStyle.arabicTitle}: ${advice.styleAdviceText}")
                    }
                    if (!advice.comebackPlanText.isNullOrBlank()) {
                        add("خطة العودة: ${advice.comebackPlanText}")
                    }
                }
                if (styleLines.isNotEmpty()) {
                    setVisibilityIfChanged(coachStyleText, View.VISIBLE)
                    setTextIfChanged(coachStyleText, styleLines.joinToString("\n"))
                } else {
                    setVisibilityIfChanged(coachStyleText, View.GONE)
                }

                setTextIfChanged(coachWhyText, "لماذا؟ ${advice.whyBetterText}")
                setTextIfChanged(
                    coachThreatText,
                    if (advice.tacticalWarnings.isNotEmpty()) {
                        "تحذيرات الأمان: ${advice.tacticalWarnings.joinToString(" • ")}"
                    } else {
                        "الأمان التكتيكي: ${advice.threatText}"
                    }
                )
                val replyPrefix = if (advice.isOpponentTurn) "ردك الأقوى المتوقع" else "رد الخصم المتوقع"
                setTextIfChanged(coachReplyText, "$replyPrefix: ${advice.opponentReplySan ?: "—"} — ${advice.opponentReplyWhyStrong}")
                setTextIfChanged(coachPlanText, "المتابعة: ${advice.myNextMoveSan ?: "—"} · ${advice.followUpPlanText}\nالخطة: ${advice.longTermPlanText}")

                val nextCandKey = buildString {
                    append(advice.positionId).append('|')
                    append(primaryUci).append('|')
                    append(advice.playStyle.name).append('|')
                    advice.candidateMoves.forEach { c ->
                        append(c.uci).append(':').append(c.classification.name).append(':').append(c.evaluationLabel).append(':').append(c.styleBadgeArabic.orEmpty()).append(';')
                    }
                }
                if (candidatesBox != null && advice.candidateMoves.isNotEmpty() && nextCandKey != lastRenderedCandidatesKey) {
                    lastRenderedCandidatesKey = nextCandKey
                    candidatesBox.removeAllViews()
                    val sectionTitle = makeCoachLabel("#E2B94B", 11.5f, bold = true).apply {
                        text = "أفضل ${advice.candidateMoves.size} نقلات مرشحة (اضغط لرسم السهم):"
                        setPadding(0, dp(4), 0, dp(2))
                    }
                    candidatesBox.addView(sectionTitle)

                    for (cand in advice.candidateMoves) {
                        val isSelected = cand.uci == primaryUci
                        val badgeHex = cand.classification.badgeHex
                        val card = LinearLayout(this).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dp(7), dp(5), dp(7), dp(5))
                            background = GradientDrawable().apply {
                                cornerRadius = dp(7).toFloat()
                                setColor(Color.parseColor(if (isSelected) "#192942" else "#0B1322"))
                                setStroke(
                                    dp(1),
                                    Color.parseColor(if (isSelected) badgeHex else "#1E293B")
                                )
                            }
                            setOnClickListener {
                                controller.selectCandidatePreview(cand.uci)
                            }
                        }

                        val headerRow = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                        }
                        val moveTitle = TextView(this).apply {
                            text = "${cand.rank}. ${cand.san} (${cand.evaluationLabel})"
                            setTextColor(Color.parseColor("#F8FAFC"))
                            textSize = 11f
                            setTypeface(typeface, Typeface.BOLD)
                        }
                        headerRow.addView(moveTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

                        val badgeView = TextView(this).apply {
                            text = "${cand.classification.symbol} ${cand.classification.arabicLabel}"
                            setTextColor(Color.parseColor(badgeHex))
                            textSize = 10f
                            setTypeface(typeface, Typeface.BOLD)
                            setPadding(dp(5), dp(1), dp(5), dp(1))
                            background = GradientDrawable().apply {
                                cornerRadius = dp(5).toFloat()
                                setColor(Color.parseColor("#162033"))
                            }
                        }
                        headerRow.addView(badgeView)
                        card.addView(headerRow)

                        if (!cand.styleBadgeArabic.isNullOrBlank()) {
                            val styleTag = TextView(this).apply {
                                text = cand.styleBadgeArabic
                                setTextColor(Color.parseColor("#93C5FD"))
                                textSize = 9.5f
                                setPadding(0, dp(1), 0, 0)
                            }
                            card.addView(styleTag)
                        }

                        if (cand.continuationSan.isNotBlank()) {
                            val pvLine = TextView(this).apply {
                                text = cand.continuationSan
                                setTextColor(Color.parseColor("#94A3B8"))
                                textSize = 9.5f
                                setTypeface(Typeface.MONOSPACE, Typeface.NORMAL)
                                setPadding(0, dp(1), 0, 0)
                            }
                            card.addView(pvLine)
                        }

                        val explain = TextView(this).apply {
                            text = cand.explanation
                            setTextColor(Color.parseColor("#CBD5E1"))
                            textSize = 10.5f
                            setPadding(0, dp(2), 0, 0)
                        }
                        card.addView(explain)

                        candidatesBox.addView(
                            card,
                            LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                            ).apply {
                                bottomMargin = dp(4)
                            }
                        )
                    }
                } else if (candidatesBox != null && advice.candidateMoves.isEmpty() && lastRenderedCandidatesKey.isNotEmpty()) {
                    lastRenderedCandidatesKey = ""
                    candidatesBox.removeAllViews()
                }
            }
            state.engineStatus is EngineStatus.Error -> {
                if (lastRenderedCandidatesKey.isNotEmpty()) {
                    candidatesBox?.removeAllViews()
                    lastRenderedCandidatesKey = ""
                }
                setTextIfChanged(bestMoveHeaderText, "تعذّر تشغيل Stockfish")
                setTextIfChanged(coachBestMoveText, state.engineStatus.arabicMessage)
                setVisibilityIfChanged(coachStyleText, View.GONE)
                setTextIfChanged(coachWhyText, "")
                setTextIfChanged(coachThreatText, "")
                setTextIfChanged(coachReplyText, "")
                setTextIfChanged(coachPlanText, "")
            }
            else -> {
                if (lastRenderedCandidatesKey.isNotEmpty()) {
                    candidatesBox?.removeAllViews()
                    lastRenderedCandidatesKey = ""
                }
                setTextIfChanged(bestMoveHeaderText, "جاري تحليل الموقف عبر Stockfish...")
                setTextIfChanged(coachBestMoveText, lastMoveSummary ?: "تظهر التوصية المبدئية فور وصول المحرك لأول عمق مستقر.")
                setVisibilityIfChanged(coachStyleText, View.GONE)
                setTextIfChanged(coachWhyText, "")
                setTextIfChanged(coachThreatText, "")
                setTextIfChanged(coachReplyText, "")
                setTextIfChanged(coachPlanText, "")
            }
        }
    }

    private fun setTextIfChanged(view: TextView?, value: String) {
        if (view != null && view.text?.toString() != value) {
            view.text = value
        }
    }

    private fun setVisibilityIfChanged(view: View?, targetVisibility: Int) {
        if (view != null && view.visibility != targetVisibility) {
            view.visibility = targetVisibility
        }
    }

    private fun pasteFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (text.isBlank()) {
            statusBannerText?.visibility = View.VISIBLE
            statusBannerText?.text = "الحافظة فارغة — انسخ FEN أو PGN أولاً"
            return
        }
        controller.importFenOrPgn(text)
    }

    private fun minimizeToBubble() {
        removeBoardWindowOnly()
        showBubble()
    }

    private fun stopAssistantAndClose() {
        removeBubbleOnly()
        removeBoardWindowOnly()
        controller.setFloatingState(running = false, expanded = false)
        controller.engine.stopAnalysis()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun removeBubbleOnly() {
        bubbleParams?.let { saveBubblePosition(it.x, it.y) }
        bubbleView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        bubbleView = null
        bubbleParams = null
    }

    private fun removeBoardWindowOnly() {
        boardWindowParams?.let { saveBoardPosition(it.x, it.y) }
        boardWindowView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        boardWindowView = null
        boardWindowParams = null
        chessBoardView = null
        lastRenderedCandidatesKey = ""
    }

    private fun makeHeaderActionButton(
        label: String,
        bgHex: String,
        textHex: String,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 11f
            setTextColor(Color.parseColor(textHex))
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = GradientDrawable().apply {
                cornerRadius = dp(7).toFloat()
                setColor(Color.parseColor(bgHex))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun makeCoachLabel(hex: String, sizeSp: Float, bold: Boolean): TextView {
        return TextView(this).apply {
            setTextColor(Color.parseColor(hex))
            textSize = sizeSp
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(3))
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val toggleIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FloatingAssistantService::class.java).apply { action = ACTION_TOGGLE_WINDOW },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, FloatingAssistantService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_piece_wn)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.action_toggle_board), toggleIntent)
            .addAction(0, getString(R.string.action_stop_service), stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        removeBubbleOnly()
        removeBoardWindowOnly()
        controller.setFloatingState(running = false, expanded = false)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "chessx_floating_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.chessx.app.action.START"
        const val ACTION_STOP = "com.chessx.app.action.STOP"
        const val ACTION_TOGGLE_WINDOW = "com.chessx.app.action.TOGGLE"
        const val ACTION_EXPAND_WINDOW = "com.chessx.app.action.EXPAND"
        private const val KEY_BUBBLE_X = "bubble_x"
        private const val KEY_BUBBLE_Y = "bubble_y"
        private const val KEY_BOARD_X = "board_x"
        private const val KEY_BOARD_Y = "board_y"
    }
}
