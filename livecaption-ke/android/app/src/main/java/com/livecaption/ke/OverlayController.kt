package com.livecaption.ke

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

/** 화면 위에 떠 있는 반투명 자막 창 (이동·크기조절·투명도 조절 가능) */
class OverlayController(context: Context, private val p: Prefs, private val cb: Callbacks) {

    interface Callbacks {
        fun toggleLanguage()
        fun toggleMic()
        fun toggleSystemAudio()
        fun togglePause()
        fun openSettings()
        fun stop()
        fun saveNow()
        fun openHistory()
    }

    private val ctx = ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault)
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Float) = (v * density).roundToInt()
    private fun sp(v: Float) = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, v, ctx.resources.displayMetrics)

    private val frame = FrameLayout(ctx)
    private val panel = LinearLayout(ctx)
    private val panelBg = GradientDrawable()
    private val toolbarScroll = HorizontalScrollView(ctx)
    private val toolbar = LinearLayout(ctx)
    private val srcView = FixedLinesView(ctx)
    private val trView = FixedLinesView(ctx)
    private val divider = View(ctx)
    private val statusView = TextView(ctx)
    private val handle = ResizeHandle(ctx)
    private lateinit var btnLang: TextView
    private lateinit var btnSys: TextView
    private lateinit var btnMic: TextView
    private lateinit var btnPause: TextView
    private lateinit var btnLines: TextView
    private lateinit var btnMode: TextView
    private val params: WindowManager.LayoutParams
    private var shown = false
    var paused = false

    init {
        panel.orientation = LinearLayout.VERTICAL
        panelBg.cornerRadius = dp(12f).toFloat()
        panel.background = panelBg
        panel.setPadding(dp(14f), dp(8f), dp(14f), dp(8f))

        toolbar.orientation = LinearLayout.HORIZONTAL
        toolbar.gravity = Gravity.CENTER_VERTICAL
        toolbarScroll.isHorizontalScrollBarEnabled = false
        toolbarScroll.addView(toolbar)
        toolbarScroll.visibility = View.GONE
        buildToolbar()
        panel.addView(toolbarScroll, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4f) })

        panel.addView(srcView, LinearLayout.LayoutParams(-1, -2))
        divider.setBackgroundColor(Color.argb(80, 255, 255, 255))
        panel.addView(divider, LinearLayout.LayoutParams(-1, dp(1f)).apply { topMargin = dp(5f); bottomMargin = dp(5f) })
        panel.addView(trView, LinearLayout.LayoutParams(-1, -2))
        frame.addView(panel, FrameLayout.LayoutParams(-1, -2))

        statusView.setTextColor(Color.rgb(255, 190, 120))
        statusView.textSize = 11f
        statusView.setShadowLayer(3f, 1f, 1f, Color.BLACK)
        statusView.maxLines = 2
        statusView.setPadding(dp(6f), dp(2f), dp(6f), dp(2f))
        statusView.background = GradientDrawable().apply { cornerRadius = dp(6f).toFloat(); setColor(Color.argb(160, 0, 0, 0)) }
        statusView.visibility = View.GONE
        frame.addView(statusView, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { leftMargin = dp(8f); bottomMargin = dp(4f); rightMargin = dp(40f) })

        frame.addView(handle, FrameLayout.LayoutParams(dp(30f), dp(30f), Gravity.BOTTOM or Gravity.END))

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        initGeometry()
        setupDrag()
        setupResize()
        applyPrefs()
    }

    // ---------------- 툴바 ----------------
    private fun btn(label: String, onClick: () -> Unit): TextView {
        val t = TextView(ctx)
        t.text = label
        t.setTextColor(Color.WHITE)
        t.textSize = 14f
        t.gravity = Gravity.CENTER
        t.setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
        t.minWidth = dp(36f)
        val sl = StateListDrawable()
        sl.addState(intArrayOf(android.R.attr.state_pressed), GradientDrawable().apply { cornerRadius = dp(6f).toFloat(); setColor(Color.argb(90, 255, 255, 255)) })
        sl.addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
        t.background = sl
        t.isClickable = true
        t.setOnClickListener { onClick() }
        toolbar.addView(t)
        return t
    }

    private fun sep() {
        val v = View(ctx)
        v.setBackgroundColor(Color.argb(80, 255, 255, 255))
        toolbar.addView(v, LinearLayout.LayoutParams(dp(1f), dp(18f)).apply { leftMargin = dp(4f); rightMargin = dp(4f) })
    }

    private fun buildToolbar() {
        btnLang = btn("EN→KO") { cb.toggleLanguage() }
        btnLang.setTypeface(null, android.graphics.Typeface.BOLD)
        sep()
        btnSys = btn("🔊") { cb.toggleSystemAudio() }
        btnMic = btn("🎤") { cb.toggleMic() }
        btnPause = btn("⏸") { cb.togglePause() }
        sep()
        btnLines = btn("2줄") { p.lines = if (p.lines == 2) 3 else 2; applyPrefs() }
        btnMode = btn("원문+번역") { p.displayMode = (p.displayMode + 1) % 3; applyPrefs() }
        btn("A−") { p.fontSp = (p.fontSp - 1f).coerceIn(10f, 48f); applyPrefs() }
        btn("A+") { p.fontSp = (p.fontSp + 1f).coerceIn(10f, 48f); applyPrefs() }
        sep()
        val icon = TextView(ctx).apply { text = "◐"; setTextColor(Color.WHITE); textSize = 15f; setPadding(dp(6f), 0, dp(2f), 0) }
        toolbar.addView(icon)
        val seek = SeekBar(ctx)
        seek.max = 100
        seek.progress = (p.bgOpacity * 100).roundToInt()
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, v: Int, fromUser: Boolean) {
                if (fromUser) { p.bgOpacity = v / 100f; applyBackground() }
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        toolbar.addView(seek, LinearLayout.LayoutParams(dp(120f), -2))
        sep()
        btn("💾") { cb.saveNow() }
        btn("📋") { cb.openHistory() }
        btn("⚙") { cb.openSettings() }
        btn("✕") { cb.stop() }
    }

    fun updateButtons() {
        btnLang.text = if (p.sourceLang == "ko") "KO→EN" else "EN→KO"
        val on = Color.rgb(120, 230, 150)
        val off = Color.argb(120, 255, 255, 255)
        btnSys.setTextColor(if (p.useSystemAudio) on else off)
        btnSys.alpha = if (p.useSystemAudio) 1f else 0.45f
        btnMic.alpha = if (p.useMic) 1f else 0.45f
        btnPause.text = if (paused) "▶" else "⏸"
        btnLines.text = "${p.lines}줄"
        btnMode.text = when (p.displayMode) { 1 -> "번역만"; 2 -> "원문만"; else -> "원문+번역" }
    }

    // ---------------- 표시 ----------------
    private fun applyBackground() {
        panelBg.setColor(Color.argb((p.bgOpacity * 255).roundToInt().coerceIn(0, 255), 0, 0, 0))
    }

    private fun parseColor(s: String, d: Int) = try { Color.parseColor(s) } catch (e: Exception) { d }

    fun applyPrefs() {
        applyBackground()
        val px = sp(p.fontSp)
        for (v in listOf(srcView, trView)) { v.textSizePx = px; v.lines = p.lines }
        srcView.textColor = parseColor(p.srcColor, Color.WHITE)
        trView.textColor = parseColor(p.trColor, Color.rgb(255, 232, 115))
        srcView.visibility = if (p.displayMode == 1) View.GONE else View.VISIBLE
        trView.visibility = if (p.displayMode == 2) View.GONE else View.VISIBLE
        divider.visibility = if (p.displayMode == 0) View.VISIBLE else View.GONE
        updateButtons()
        if (shown) wm.updateViewLayout(frame, params)
    }

    fun setCaptions(src: String, tr: String) {
        srcView.text = src.takeLast(800)
        trView.text = tr.takeLast(800)
    }

    fun setStatus(s: String) {
        statusView.text = s
        statusView.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE
    }

    // ---------------- 위치/크기 ----------------
    private fun screenSize(): Pair<Int, Int> {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            return b.width() to b.height()
        }
        val dm = ctx.resources.displayMetrics
        return dm.widthPixels to dm.heightPixels
    }

    private fun initGeometry() {
        val (sw, sh) = screenSize()
        val w = if (p.widthPx > 0) p.widthPx else minOf(sw - dp(16f), dp(760f))
        params.width = w.coerceIn(dp(240f), sw)
        params.x = if (p.posX >= 0) p.posX else (sw - params.width) / 2
        params.y = if (p.posY >= 0) p.posY else (sh * 0.62f).toInt()
        clamp()
    }

    private fun clamp() {
        val (sw, sh) = screenSize()
        params.width = params.width.coerceIn(dp(240f), sw)
        params.x = params.x.coerceIn(0, maxOf(0, sw - params.width))
        params.y = params.y.coerceIn(0, maxOf(0, sh - dp(60f)))
    }

    /** 폴드 화면 접기/펼치기, 회전 시 화면 안으로 다시 맞춤 */
    fun onScreenChanged() {
        clamp()
        if (shown) wm.updateViewLayout(frame, params)
    }

    private fun save() {
        p.posX = params.x; p.posY = params.y; p.widthPx = params.width
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDrag() {
        val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var dragging = false
        panel.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) dragging = true
                    if (dragging) {
                        params.x = startX + dx.roundToInt()
                        params.y = startY + dy.roundToInt()
                        clamp()
                        wm.updateViewLayout(frame, params)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) save()
                    else toolbarScroll.visibility = if (toolbarScroll.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                }
            }
            true
        }
    }

    /** 오른쪽 아래 손잡이: 가로 → 창 너비, 세로 → 줄 수는 유지하고 글자 크기 조절 */
    @SuppressLint("ClickableViewAccessibility")
    private fun setupResize() {
        var downX = 0f; var downY = 0f; var startW = 0; var startFont = 0f; var startH = 1
        handle.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startW = frame.width; startFont = p.fontSp
                    startH = maxOf(1, (if (srcView.visibility == View.VISIBLE) srcView.height else 0) + (if (trView.visibility == View.VISIBLE) trView.height else 0))
                }
                MotionEvent.ACTION_MOVE -> {
                    params.width = startW + (e.rawX - downX).roundToInt()
                    val f = startFont * (startH + (e.rawY - downY)) / startH
                    p.fontSp = ((f * 2).roundToInt() / 2f).coerceIn(10f, 48f)
                    clamp()
                    applyPrefs()
                }
                MotionEvent.ACTION_UP -> save()
            }
            true
        }
    }

    fun show() {
        if (!shown) { wm.addView(frame, params); shown = true }
    }

    fun remove() {
        if (shown) { try { wm.removeView(frame) } catch (_: Exception) {}; shown = false }
    }

    private class ResizeHandle(ctx: Context) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, 255, 255, 255); strokeWidth = 2.5f * ctx.resources.displayMetrics.density; strokeCap = Paint.Cap.ROUND
        }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val m = w * 0.25f
            c.drawLine(w - m, h * 0.45f, w * 0.45f, h - m, paint)
            c.drawLine(w - m, h * 0.7f, w * 0.7f, h - m, paint)
        }
    }
}
