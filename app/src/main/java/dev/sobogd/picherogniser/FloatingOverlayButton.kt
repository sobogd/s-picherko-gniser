package dev.sobogd.picherogniser

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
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
    private var swipeBaseProgress = 0f
    private var swipeProgress = 0f
    private var expanded = false
    private var closeTouch = false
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
        expanded = false
        resetSwipe()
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

    private fun isNightMode(): Boolean {
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return night == Configuration.UI_MODE_NIGHT_YES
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
        val idle = root.findViewById<View>(R.id.overlayIdle)
        val fullRow = root.findViewById<View>(R.id.overlayFullRow)
        val dot = root.findViewById<View>(R.id.overlayDot)
        val micIcon = root.findViewById<ImageView>(R.id.overlayMicIcon)
        val barLabel = root.findViewById<TextView>(R.id.overlayBarLabel)
        val closeButton = root.findViewById<ImageView>(R.id.overlayCloseButton)
        val improveIcon = root.findViewById<ImageView>(R.id.overlayImproveIcon)
        val reRecordIcon = root.findViewById<ImageView>(R.id.overlayReRecordIcon)
        val checkButton = root.findViewById<ImageView>(R.id.overlayCheckButton)
        val closeFull = root.findViewById<ImageView>(R.id.overlayCloseFull)

        idle.visibility = View.GONE
        fullRow.visibility = View.GONE

        when (state) {
            State.IDLE -> {
                idle.visibility = View.VISIBLE
                dot.visibility = View.GONE
                params.width = if (expanded) screenWidth() else touchWidth()
                root.setPadding(if (expanded) 0 else touchWidth() - collapsedWidth(), 0, 0, 0)
                applyPillBackground(expanded)
                val accent = if (isNightMode()) Color.WHITE else Color.rgb(43, 108, 176)
                micIcon.setColorFilter(accent)
                barLabel.setTextColor(accent)
                closeButton.setColorFilter(accent)
            }
            State.RECORDING -> {
                setFullRow(visual, root)
                visual.setBackgroundResource(R.drawable.overlay_button_active_bg_recording)
                fullRow.visibility = View.VISIBLE
                dot.visibility = View.VISIBLE
                improveIcon.visibility = View.GONE
                reRecordIcon.visibility = View.GONE
                checkButton.visibility = View.VISIBLE
                closeFull.visibility = View.VISIBLE
                setWhiteIcons(improveIcon, checkButton, closeFull)
            }
            State.RECOGNIZING -> {
                setFullRow(visual, root)
                visual.setBackgroundResource(R.drawable.overlay_button_active_bg_recording)
                fullRow.visibility = View.VISIBLE
                dot.visibility = View.GONE
                improveIcon.visibility = View.GONE
                reRecordIcon.visibility = View.GONE
                checkButton.visibility = View.GONE
                closeFull.visibility = View.GONE
            }
            State.DONE -> {
                setFullRow(visual, root)
                visual.setBackgroundResource(R.drawable.overlay_button_active_bg_recording)
                fullRow.visibility = View.VISIBLE
                dot.visibility = View.GONE
                improveIcon.visibility = if (canImprove) View.VISIBLE else View.GONE
                reRecordIcon.visibility = View.VISIBLE
                checkButton.visibility = View.VISIBLE
                closeFull.visibility = View.VISIBLE
                setWhiteIcons(improveIcon, reRecordIcon, checkButton, closeFull)
            }
            State.ERROR -> {
                setFullRow(visual, root)
                visual.setBackgroundResource(R.drawable.overlay_button_active_bg_error)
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

    private fun setWhiteIcons(vararg icons: ImageView) {
        icons.forEach { it.setColorFilter(Color.WHITE) }
    }

    private fun recStatusText(): TextView {
        return view?.findViewById(R.id.overlayRecStatus) ?: TextView(context)
    }

    private fun applyPillBackground(solid: Boolean) {
        val visual = view?.findViewById<View>(R.id.overlayVisual) ?: return
        val night = isNightMode()
        visual.setBackgroundResource(
            when {
                solid && night -> R.drawable.overlay_pill_dark_solid
                solid -> R.drawable.overlay_pill_light_solid
                night -> R.drawable.overlay_pill_dark
                else -> R.drawable.overlay_pill_light
            }
        )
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
        val idle = view?.findViewById<View>(R.id.overlayIdle) ?: return
        val h = dpToPx(AppPrefs.handleHeight(context).toFloat()).toInt()
        idle.layoutParams?.let { it.height = h }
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
        val closeButton = view?.findViewById<ImageView>(R.id.overlayCloseButton)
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
                    MotionEvent.ACTION_DOWN -> {
                        if (expanded && inButtonBounds(event, closeButton)) {
                            closeTouch = true
                            return true
                        }
                        closeTouch = false
                        swipeStartX = event.rawX
                        swipeBaseProgress = swipeProgress
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (closeTouch) return true
                        val dx = swipeStartX - event.rawX
                        setSwipeProgress((swipeBaseProgress + dx / dpToPx(60f)).coerceIn(0f, 1f))
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (closeTouch) {
                            closeTouch = false
                            resetSwipe()
                            expanded = false
                            return true
                        }
                        val dx = swipeStartX - event.rawX
                        if (expanded && kotlin.math.abs(dx) < dpToPx(8f)) {
                            expanded = false
                            onTap()
                            return true
                        }
                        if (swipeProgress > 0.35f) {
                            setSwipeProgress(1f)
                            expanded = true
                            onTap()
                        } else {
                            resetSwipe()
                            expanded = false
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        closeTouch = false
                        resetSwipe()
                        expanded = false
                        return true
                    }
                }
                return false
            }
        })
    }

    private fun setSwipeProgress(progress: Float) {
        swipeProgress = progress
        val root = view ?: return
        val icon = root.findViewById<ImageView>(R.id.overlayMicIcon) ?: return
        val base = touchWidth()
        val targetWidth = (base + (screenWidth() - base) * progress).toInt()
        params.width = targetWidth
        root.setPadding(((touchWidth() - collapsedWidth()) * (1f - progress)).toInt(), 0, 0, 0)
        val targetIconSize = dpToPx(7f + 17f * progress).toInt()
        icon.alpha = progress
        icon.layoutParams?.let {
            it.width = targetIconSize
            it.height = targetIconSize
        }
        root.findViewById<View>(R.id.overlayBarLabel)?.alpha = progress
        root.findViewById<View>(R.id.overlayCloseButton)?.alpha = progress
        applyPillBackground(progress >= 1f)
        try {
            windowManager.updateViewLayout(root, params)
        } catch (_: Exception) {}
    }

    private fun resetSwipe() {
        swipeProgress = 0f
        val root = view ?: return
        params.width = touchWidth()
        root.setPadding(touchWidth() - collapsedWidth(), 0, 0, 0)
        val icon = root.findViewById<ImageView>(R.id.overlayMicIcon) ?: return
        val targetIconSize = dpToPx(7f).toInt()
        icon.alpha = 0f
        icon.layoutParams?.let {
            it.width = targetIconSize
            it.height = targetIconSize
        }
        root.findViewById<View>(R.id.overlayBarLabel)?.alpha = 0f
        root.findViewById<View>(R.id.overlayCloseButton)?.alpha = 0f
        applyPillBackground(false)
        try {
            windowManager.updateViewLayout(root, params)
        } catch (_: Exception) {}
    }
}
