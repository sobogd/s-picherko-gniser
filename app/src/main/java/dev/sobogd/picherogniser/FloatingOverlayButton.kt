package dev.sobogd.picherogniser

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.View.OnTouchListener
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import android.animation.ValueAnimator

class FloatingOverlayButton(
    private val context: Context,
    private val onTap: () -> Unit,
    private val onInsert: () -> Unit = {},
    private val onImprove: () -> Unit = {},
    private val onReRecord: () -> Unit = {},
    private val onCancel: () -> Unit = {}
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val params = WindowManager.LayoutParams()
    private var view: View? = null
    private var pulseAnimator: ValueAnimator? = null
    private var swipeStartX = 0f
    private var canImprove = false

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
    }

    fun setRecognizing(status: String) {
        stopPulse()
        state = State.RECOGNIZING
        applyStateAndUpdateLayout()
        recStatusText().text = status
    }

    fun setDone(text: String, canImprove: Boolean = false) {
        stopPulse()
        state = State.DONE
        this.canImprove = canImprove
        applyStateAndUpdateLayout()
        recStatusText().text = text
    }

    fun setError(message: String) {
        stopPulse()
        state = State.ERROR
        applyStateAndUpdateLayout()
        recStatusText().text = message
    }

    fun currentState(): State = state

    private fun isNight(): Boolean {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return night == Configuration.UI_MODE_NIGHT_YES
    }

    private fun surfaceColor(): Int = if (isNight()) Color.rgb(18, 18, 18) else Color.rgb(244, 245, 249)

    private fun textColor(): Int = if (isNight()) Color.rgb(232, 232, 232) else Color.rgb(28, 28, 30)

    private fun idleBackground(): GradientDrawable {
        val c = textColor()
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.setColor(Color.argb(170, Color.red(c), Color.green(c), Color.blue(c)))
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
        val improveIcon = root.findViewById<ImageView>(R.id.overlayImproveIcon)
        val reRecordIcon = root.findViewById<ImageView>(R.id.overlayReRecordIcon)
        val checkButton = root.findViewById<ImageView>(R.id.overlayCheckButton)
        val closeFull = root.findViewById<ImageView>(R.id.overlayCloseFull)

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
                improveIcon.visibility = View.GONE
                reRecordIcon.visibility = View.GONE
                checkButton.visibility = View.VISIBLE
                closeFull.visibility = View.VISIBLE
                setThemeIcons(improveIcon, checkButton, closeFull)
            }
            State.RECOGNIZING -> {
                setFullRow(visual, root)
                fullRow.visibility = View.VISIBLE
                dot.visibility = View.GONE
                improveIcon.visibility = View.GONE
                reRecordIcon.visibility = View.GONE
                checkButton.visibility = View.GONE
                closeFull.visibility = View.GONE
            }
            State.DONE -> {
                setFullRow(visual, root)
                fullRow.visibility = View.VISIBLE
                dot.visibility = View.GONE
                improveIcon.visibility = if (canImprove) View.VISIBLE else View.GONE
                reRecordIcon.visibility = View.VISIBLE
                checkButton.visibility = View.VISIBLE
                closeFull.visibility = View.VISIBLE
                setThemeIcons(improveIcon, reRecordIcon, checkButton, closeFull)
            }
            State.ERROR -> {
                setFullRow(visual, root)
                fullRow.visibility = View.VISIBLE
                dot.visibility = View.GONE
                improveIcon.visibility = View.GONE
                reRecordIcon.visibility = View.GONE
                checkButton.visibility = View.GONE
                closeFull.visibility = View.GONE
            }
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

    private fun applyHandleGeometry() {
        val root = view ?: return
        val h = dpToPx(AppPrefs.handleHeight(context).toFloat()).toInt()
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

    private fun setupSwipeGesture() {
        val closeFull = view?.findViewById<ImageView>(R.id.overlayCloseFull)
        val checkButton = view?.findViewById<ImageView>(R.id.overlayCheckButton)
        val improveIcon = view?.findViewById<ImageView>(R.id.overlayImproveIcon)
        val reRecordIcon = view?.findViewById<ImageView>(R.id.overlayReRecordIcon)
        view?.setOnTouchListener(object : OnTouchListener {
            override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                event ?: return false
                if (state != State.IDLE) {
                    if (event.action == MotionEvent.ACTION_UP) {
                        when (state) {
                            State.RECORDING -> {
                                if (inButtonBounds(event, closeFull)) onCancel()
                                else onTap()
                            }
                            State.DONE -> {
                                when {
                                    inButtonBounds(event, checkButton) -> onInsert()
                                    inButtonBounds(event, improveIcon) -> onImprove()
                                    inButtonBounds(event, reRecordIcon) -> onReRecord()
                                    inButtonBounds(event, closeFull) -> onCancel()
                                }
                            }
                            State.ERROR -> onTap()
                            else -> {}
                        }
                    }
                    return true
                }
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> swipeStartX = event.rawX
                    MotionEvent.ACTION_UP -> {
                        val dx = swipeStartX - event.rawX
                        if (dx > dpToPx(21f)) onTap()
                    }
                }
                return true
            }
        })
    }
}
