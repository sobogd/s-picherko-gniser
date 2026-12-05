package dev.sobogd.picherogniser

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.View.OnTouchListener
import android.view.WindowManager
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator

class FloatingOverlayButton(
    private val context: Context,
    private val onTap: () -> Unit,
    private val onInsert: () -> Unit = {},
    private val onReRecord: () -> Unit = {},
    private val onRetry: () -> Unit = {},
    private val onSwipeBack: () -> Unit = {}
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val params = WindowManager.LayoutParams()
    private var view: View? = null
    private var pulseAnimator: ValueAnimator? = null
    private var clipAnimator: ValueAnimator? = null
    private var swipeStartX = 0f

    private var state: State = State.IDLE

    enum class State { IDLE, RECORDING, RECOGNIZING, DONE, ERROR }

    init {
        params.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        params.format = PixelFormat.TRANSLUCENT
        params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        params.gravity = Gravity.TOP or Gravity.END
        params.width = WindowManager.LayoutParams.WRAP_CONTENT
        params.height = WindowManager.LayoutParams.WRAP_CONTENT
        params.x = 0
        params.y = 0
    }

    fun show() {
        if (view != null) return
        view = LayoutInflater.from(context).inflate(R.layout.overlay_button, null)
        setupSwipeGesture()
        applyHandleGeometry()
        applyState()
        try {
            windowManager.addView(view, params)
        } catch (_: Exception) {}
    }

    fun hide() {
        stopPulse()
        clipAnimator?.cancel()
        clipAnimator = null
        view?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {}
        }
        view = null
    }

    fun setIdle() {
        stopPulse()
        state = State.IDLE
        applyHandleGeometry()
        applyStateAndUpdateLayout()
    }

    fun setRecording() {
        state = State.RECORDING
        applyStateAndUpdateLayout()
        recStatusText().text = "Записываю…"
        startPulse()
        slideIn()
    }

    fun setRecognizing(status: String) {
        stopPulse()
        state = State.RECOGNIZING
        applyStateAndUpdateLayout()
        recStatusText().text = status
        startPulse()
    }

    fun setDone(text: String) {
        stopPulse()
        state = State.DONE
        applyStateAndUpdateLayout()
        recStatusText().text = text
        fitResultHeight()
    }

    fun setError(message: String) {
        stopPulse()
        state = State.ERROR
        applyStateAndUpdateLayout()
        recStatusText().text = message
    }

    fun currentState(): State = state

    private fun slideIn() {
        animateClip(from = screenWidth().toFloat(), to = handleLeft()) {
        }
    }

    fun collapse() {
        val visual = view?.findViewById<View>(R.id.overlayVisual)
        if (visual == null) {
            onSwipeBack()
            return
        }
        animateClip(from = 0f, to = handleLeft()) { onSwipeBack() }
    }

    private fun handleLeft(): Float = (touchWidth() - collapsedWidth()).toFloat()

    private fun animateClip(from: Float, to: Float, onEnd: () -> Unit) {
        val visual = view?.findViewById<View>(R.id.overlayVisual) ?: run { onEnd(); return }
        val w = screenWidth().toFloat()
        val h = visual.height.toFloat().coerceAtLeast(1f)
        visual.clipBounds = Rect(from.toInt(), 0, w.toInt(), h.toInt())
        clipAnimator = ValueAnimator.ofFloat(from, to).apply {
            duration = 200
            addUpdateListener {
                val left = (it.animatedValue as Float).toInt()
                visual.clipBounds = Rect(left, 0, w.toInt(), h.toInt())
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    visual.clipBounds = null
                    clipAnimator = null
                    onEnd()
                }
            })
            start()
        }
    }

    private fun isNight(): Boolean {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return night == Configuration.UI_MODE_NIGHT_YES
    }

    private fun surfaceColor(): Int = if (isNight()) Color.argb(240, 18, 18, 18) else Color.argb(240, 244, 245, 249)

    private fun textColor(): Int = if (isNight()) Color.rgb(232, 232, 232) else Color.rgb(28, 28, 30)

    private fun idleBackground(): GradientDrawable {
        val c = textColor()
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.setColor(Color.argb(240, Color.red(c), Color.green(c), Color.blue(c)))
        val r = dpToPx(14f)
        d.setCornerRadii(floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r))
        return d
    }

    private fun applyStateAndUpdateLayout() {
        applyState()
        view?.let {
            try {
                windowManager.updateViewLayout(it, params)
            } catch (_: Exception) {}
        }
    }

    private fun applyState() {
        val root = view ?: return
        val visual = root.findViewById<View>(R.id.overlayVisual)
        val fullRow = root.findViewById<View>(R.id.overlayFullRow)
        val dot = root.findViewById<View>(R.id.overlayDot)
        val reRecordIcon = root.findViewById<ImageView>(R.id.overlayReRecordIcon)
        val checkButton = root.findViewById<ImageView>(R.id.overlayCheckButton)
        val edgeTop = root.findViewById<View>(R.id.overlayEdgeTop)
        val edgeBottom = root.findViewById<View>(R.id.overlayEdgeBottom)
        val edgeColor = if (isNight()) Color.argb(70, 255, 255, 255) else Color.argb(70, 0, 0, 0)
        edgeTop?.setBackgroundColor(edgeColor)
        edgeBottom?.setBackgroundColor(edgeColor)

        fullRow.visibility = View.GONE
        visual.background = ColorDrawable(surfaceColor())
        recStatusText().setTextColor(textColor())

        when (state) {
            State.IDLE -> {
                dot.visibility = View.GONE
                params.width = touchWidth()
                root.setPadding(touchWidth() - collapsedWidth(), 0, 0, 0)
                visual.background = idleBackground()
            }
            State.RECORDING -> {
                setFullRow(visual, root)
                fullRow.visibility = View.VISIBLE
                dot.visibility = View.VISIBLE
                dot.setBackgroundResource(R.drawable.overlay_dot_recording)
                reRecordIcon.visibility = View.GONE
                checkButton.visibility = View.VISIBLE
                setThemeIcons(checkButton)
            }
            State.RECOGNIZING -> {
                setFullRow(visual, root)
                fullRow.visibility = View.VISIBLE
                dot.visibility = View.VISIBLE
                dot.setBackgroundResource(R.drawable.overlay_dot_recognizing)
                reRecordIcon.visibility = View.GONE
                checkButton.visibility = View.GONE
            }
            State.DONE -> {
                setFullRow(visual, root)
                fullRow.visibility = View.VISIBLE
                dot.visibility = View.GONE
                reRecordIcon.visibility = View.VISIBLE
                checkButton.visibility = View.VISIBLE
                setThemeIcons(reRecordIcon, checkButton)
            }
            State.ERROR -> {
                setFullRow(visual, root)
                fullRow.visibility = View.VISIBLE
                dot.visibility = View.GONE
                reRecordIcon.visibility = View.GONE
                checkButton.visibility = View.VISIBLE
                setThemeIcons(checkButton)
            }
        }
        if (state != State.DONE) {
            fullRow.layoutParams.height = baseRowHeight()
        }
    }

    private fun setFullRow(visual: View, root: View) {
        params.width = screenWidth()
        root.setPadding(0, 0, 0, 0)
    }

    private fun setThemeIcons(vararg icons: ImageView) {
        icons.forEach { it.setColorFilter(textColor()) }
    }

    private fun recStatusText(): TextView {
        return view?.findViewById(R.id.overlayRecStatus) ?: TextView(context)
    }

    private fun startPulse() {
        stopPulse()
        val dot = view?.findViewById<View>(R.id.overlayDot) ?: return
        dot.alpha = 1f
        pulseAnimator = ValueAnimator.ofFloat(1f, 0.3f).apply {
            duration = 600
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { animation ->
                dot.alpha = animation.animatedValue as Float
            }
            start()
        }
    }

    private fun stopPulse() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        view?.findViewById<View>(R.id.overlayDot)?.alpha = 1f
    }

    private fun inButtonBounds(event: MotionEvent, button: View?): Boolean {
        if (button == null || button.visibility != View.VISIBLE) return false
        val loc = IntArray(2)
        button.getLocationOnScreen(loc)
        val x = event.rawX.toInt()
        val y = event.rawY.toInt()
        return x >= loc[0] && x < loc[0] + button.width && y >= loc[1] && y < loc[1] + button.height
    }

    private fun baseRowHeight(): Int = dpToPx(AppPrefs.handleHeight(context).toFloat()).toInt()

    private fun fitResultHeight() {
        val root = view ?: return
        val row = root.findViewById<View>(R.id.overlayFullRow)
        val scroll = root.findViewById<ScrollView>(R.id.overlayTextScroll) ?: return
        if (row == null || scroll.width <= 0) return
        val tv = recStatusText()
        tv.measure(
            View.MeasureSpec.makeMeasureSpec(scroll.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val base = baseRowHeight()
        val maxBelowAnchor = context.resources.displayMetrics.heightPixels - params.y
        val max = minOf(base * 2, maxBelowAnchor)
        row.layoutParams.height = tv.measuredHeight.coerceIn(base, max)
        root.requestLayout()
    }

    private fun applyHandleGeometry() {
        val root = view ?: return
        val h = baseRowHeight()
        root.findViewById<View>(R.id.overlayVisual)?.layoutParams?.let { it.height = h }
        root.findViewById<View>(R.id.overlayFullRow)?.layoutParams?.let { it.height = h }
        val screenH = context.resources.displayMetrics.heightPixels
        val pos = AppPrefs.handlePos(context) / 100f
        params.y = ((screenH - h) * pos).toInt().coerceAtLeast(0)
        try {
            view?.let { windowManager.updateViewLayout(it, params) }
        } catch (_: Exception) {}
    }

    private fun dpToPx(dp: Float): Float = dp * context.resources.displayMetrics.density

    private fun screenWidth(): Int = context.resources.displayMetrics.widthPixels

    private fun collapsedWidth(): Int = dpToPx(AppPrefs.handleWidth(context).toFloat()).toInt()

    private fun touchWidth(): Int = dpToPx(32f).toInt()

    private val touchListener = OnTouchListener { _, event ->
        if (event != null) handleTouch(event)
        false
    }

    private fun handleTouch(event: MotionEvent) {
        if (state != State.IDLE) {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> swipeStartX = event.rawX
                MotionEvent.ACTION_UP -> {
                    if (event.rawX - swipeStartX > dpToPx(21f)) {
                        collapse()
                    } else {
                        when (state) {
                            State.RECORDING -> onTap()
                            State.DONE -> {
                                when {
                                    inButtonBounds(event, checkButtonRef()) -> onInsert()
                                    inButtonBounds(event, reRecordIconRef()) -> onReRecord()
                                }
                            }
                            State.ERROR -> onRetry()
                            else -> {}
                        }
                    }
                }
            }
            return
        }
        when (event.action) {
            MotionEvent.ACTION_DOWN -> swipeStartX = event.rawX
            MotionEvent.ACTION_UP -> {
                val dx = swipeStartX - event.rawX
                if (dx > dpToPx(21f)) onTap()
            }
        }
    }

    private fun checkButtonRef(): ImageView? = view?.findViewById(R.id.overlayCheckButton)

    private fun reRecordIconRef(): ImageView? = view?.findViewById(R.id.overlayReRecordIcon)

    private fun setupSwipeGesture() {
        view?.setOnTouchListener(touchListener)
        view?.findViewById<View>(R.id.overlayTextScroll)?.setOnTouchListener(touchListener)
    }
}
