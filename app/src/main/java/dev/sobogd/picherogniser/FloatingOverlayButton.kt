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
import android.view.ViewGroup
import android.view.View.OnTouchListener
import android.view.WindowManager
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.os.Handler
import android.os.Looper
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.BackgroundColorSpan
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import kotlin.math.abs

class FloatingOverlayButton(
    private val context: Context,
    private val onTap: () -> Unit,
    private val onInsert: () -> Unit = {},
    private val onReRecord: () -> Unit = {},
    private val onRetry: () -> Unit = {},
    private val onClose: () -> Unit = {},
    private val onWordReplace: (start: Int, end: Int, replacement: String) -> Unit = { _, _, _ -> }
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val params = WindowManager.LayoutParams()
    private var view: View? = null
    private var pulseAnimator: ValueAnimator? = null
    private var clipAnimator: ValueAnimator? = null
    private var swipeStartX = 0f

    private var state: State = State.IDLE
    private var editing = false
    private var editStart = -1
    private var editEnd = -1
    private var doneText = ""
    private var textDownX = 0f
    private var textDownY = 0f
    private val imm by lazy { context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager }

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
        setupWordEditing()
        applyHandleGeometry()
        applyState()
        try {
            windowManager.addView(view, params)
        } catch (_: Exception) {}
    }

    fun hide() {
        stopPulse()
        exitEditMode()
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
        exitEditMode()
        state = State.IDLE
        applyHandleGeometry()
        applyStateAndUpdateLayout()
    }

    fun setRecording() {
        exitEditMode()
        state = State.RECORDING
        applyStateAndUpdateLayout()
        recStatusText().text = "Записываю…"
        startPulse()
        slideIn()
    }

    fun setRecognizing(status: String) {
        stopPulse()
        exitEditMode()
        state = State.RECOGNIZING
        applyStateAndUpdateLayout()
        recStatusText().text = status
        startPulse()
    }

    fun setDone(text: String) {
        stopPulse()
        exitEditMode()
        state = State.DONE
        doneText = text
        applyStateAndUpdateLayout()
        recStatusText().text = text
        fitResultHeight()
    }

    fun setError(message: String) {
        stopPulse()
        exitEditMode()
        state = State.ERROR
        applyStateAndUpdateLayout()
        recStatusText().text = message
    }

    fun currentState(): State = state

    private fun slideIn() {
        animateClip(from = screenWidth().toFloat(), to = handleLeft()) {
        }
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
        val closeButton = root.findViewById<ImageView>(R.id.overlayCloseButton)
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
        closeButton.visibility = if (state == State.IDLE) View.GONE else View.VISIBLE
        setThemeIcons(closeButton)
        if (state != State.DONE) {
            fullRow.layoutParams.height = baseRowHeight()
            visual.layoutParams.height = baseRowHeight()
        }
    }

    private fun setFullRow(visual: View, root: View) {
        params.width = screenWidth()
        root.setPadding(0, 0, 0, 0)
    }

    private fun setThemeIcons(vararg icons: ImageView?) {
        icons.forEach { it?.setColorFilter(textColor()) }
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
        val h = tv.measuredHeight.coerceIn(base, max)
        row.layoutParams.height = h
        root.findViewById<View>(R.id.overlayVisual)?.layoutParams?.let { it.height = h }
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
            if (event.action == MotionEvent.ACTION_UP) {
                when {
                    inButtonBounds(event, closeButtonRef()) -> onClose()
                    else -> when (state) {
                        State.RECORDING -> onTap()
                        State.DONE -> {
                            if (editing) {
                                when {
                                    inButtonBounds(event, wordOkRef()) -> applyWordEdit()
                                    inButtonBounds(event, wordCancelRef()) -> {
                                        exitEditMode()
                                        fitResultHeight()
                                    }
                                }
                            } else when {
                                inButtonBounds(event, checkButtonRef()) -> onInsert()
                                inButtonBounds(event, reRecordIconRef()) -> onReRecord()
                            }
                        }
                        State.ERROR -> onRetry()
                        else -> {}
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

    private fun closeButtonRef(): ImageView? = view?.findViewById(R.id.overlayCloseButton)

    private fun wordInputRef(): EditText? = view?.findViewById(R.id.overlayWordInput)

    private fun wordOkRef(): ImageView? = view?.findViewById(R.id.overlayWordOkButton)

    private fun wordCancelRef(): ImageView? = view?.findViewById(R.id.overlayWordCancelButton)

    private fun setupSwipeGesture() {
        view?.setOnTouchListener(touchListener)
        view?.findViewById<View>(R.id.overlayTextScroll)?.setOnTouchListener(touchListener)
    }

    private fun setupWordEditing() {
        view?.findViewById<TextView>(R.id.overlayRecStatus)?.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    textDownX = event.rawX
                    textDownY = event.rawY
                }
                MotionEvent.ACTION_UP -> {
                    val slop = dpToPx(10f)
                    if (abs(event.rawX - textDownX) < slop && abs(event.rawY - textDownY) < slop &&
                        state == State.DONE && !editing) {
                        selectWordAt(event)
                    }
                }
            }
            false
        }
        view?.findViewById<EditText>(R.id.overlayWordInput)?.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO) {
                applyWordEdit()
                true
            } else false
        }
    }

    private fun selectWordAt(event: MotionEvent) {
        val tv = view?.findViewById<TextView>(R.id.overlayRecStatus) ?: return
        val layout = tv.layout ?: return
        if (layout.height <= 0) return
        val loc = IntArray(2)
        tv.getLocationOnScreen(loc)
        val xInView = event.rawX - loc[0]
        val yInView = event.rawY - loc[1]
        val contentTop = tv.paddingTop +
            ((tv.height - tv.paddingTop - tv.paddingBottom - layout.height) / 2).coerceAtLeast(0)
        val y = yInView - contentTop
        val slack = dpToPx(6f)
        if (y < -slack || y > layout.height + slack) return
        val line = layout.getLineForVertical(y.coerceIn(0f, (layout.height - 1).toFloat()).toInt())
        val text = tv.text.toString()
        if (text.isEmpty()) return
        val offset = layout.getOffsetForHorizontal(line, (xInView - tv.paddingLeft).toFloat())
            .coerceIn(0, text.length)
        var start = offset
        var end = offset
        while (start > 0 && !text[start - 1].isWhitespace()) start--
        while (end < text.length && !text[end].isWhitespace()) end++
        while (start < end && !text[start].isLetterOrDigit()) start++
        while (end > start && !text[end - 1].isLetterOrDigit()) end--
        if (start >= end) return
        editStart = start
        editEnd = end
        val span = SpannableStringBuilder(text)
        span.setSpan(BackgroundColorSpan(highlightColor()), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        tv.text = span
        showEditPanel(text.substring(start, end))
    }

    private fun showEditPanel(selectedWord: String) {
        val root = view ?: return
        val input = wordInputRef() ?: return
        editing = true
        root.findViewById<ImageView>(R.id.overlayReRecordIcon)?.visibility = View.GONE
        root.findViewById<ImageView>(R.id.overlayCheckButton)?.visibility = View.GONE
        closeButtonRef()?.visibility = View.GONE
        root.findViewById<View>(R.id.overlayEditPanel)?.visibility = View.VISIBLE
        root.findViewById<View>(R.id.overlayVisual)?.layoutParams?.let {
            it.height = ViewGroup.LayoutParams.WRAP_CONTENT
        }
        input.setHint(selectedWord)
        val c = textColor()
        input.setTextColor(c)
        input.setHintTextColor(Color.argb(120, Color.red(c), Color.green(c), Color.blue(c)))
        val bg = GradientDrawable()
        bg.shape = GradientDrawable.RECTANGLE
        bg.cornerRadius = dpToPx(8f)
        val stroke = if (isNight()) Color.argb(90, 255, 255, 255) else Color.argb(90, 0, 0, 0)
        bg.setStroke(dpToPx(1f).toInt(), stroke)
        input.background = bg
        setThemeIcons(wordOkRef(), wordCancelRef())
        params.y = statusBarHeightPx()
        params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        try {
            windowManager.updateViewLayout(root, params)
        } catch (_: Exception) {}
        input.requestFocus()
        Handler(Looper.getMainLooper()).postDelayed({
            if (editing) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }, 150)
    }

    private fun applyWordEdit() {
        if (!editing) return
        val replacement = wordInputRef()?.text?.toString()?.trim() ?: ""
        val start = editStart
        val end = editEnd
        exitEditMode()
        if (start >= 0 && end > start) onWordReplace(start, end, replacement)
    }

    private fun exitEditMode() {
        if (!editing) return
        editing = false
        editStart = -1
        editEnd = -1
        view?.let { root ->
            root.findViewById<View>(R.id.overlayEditPanel)?.visibility = View.GONE
            wordInputRef()?.let { input ->
                imm.hideSoftInputFromWindow(input.windowToken, 0)
                input.setText("")
            }
            clearHighlight()
        }
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        applyState()
        view?.let { v ->
            try {
                windowManager.updateViewLayout(v, params)
            } catch (_: Exception) {}
        }
        applyHandleGeometry()
    }

    private fun clearHighlight() {
        val tv = view?.findViewById<TextView>(R.id.overlayRecStatus) ?: return
        if (doneText.isNotEmpty()) tv.text = doneText
    }

    private fun highlightColor(): Int =
        if (isNight()) Color.argb(120, 33, 150, 243) else Color.argb(120, 255, 193, 7)

    private fun statusBarHeightPx(): Int {
        val id = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else dpToPx(24f).toInt()
    }
}
