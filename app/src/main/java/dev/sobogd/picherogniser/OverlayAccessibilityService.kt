package dev.sobogd.picherogniser

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction

class OverlayAccessibilityService : AccessibilityService() {

    private var controller: OverlayRecognitionController? = null

    companion object {
        private var instance: OverlayAccessibilityService? = null

        @Volatile
        var overlayEnabled = false

        fun setOverlayEnabledFlag(enabled: Boolean) {
            overlayEnabled = enabled
            instance?.applyOverlayEnabled(enabled)
        }

        fun setText(text: String): Boolean {
            val service = instance ?: return false
            return service.insertText(text)
        }

        fun isEnabled(): Boolean = instance != null

    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        if (overlayEnabled && controller == null) {
            controller = OverlayRecognitionController(applicationContext) { }
            controller?.show()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        controller?.onThemeChanged()
    }

    override fun onInterrupt() {}

    private fun applyOverlayEnabled(enabled: Boolean) {
        overlayEnabled = enabled
        if (enabled) {
            if (controller == null) controller = OverlayRecognitionController(applicationContext) { }
            controller?.show()
        } else {
            controller?.hide()
            controller = null
        }
    }

    override fun onDestroy() {
        instance = null
        controller?.hide()
        controller = null
        super.onDestroy()
    }

    private fun insertText(text: String): Boolean {
        if (text.isBlank()) return false
        val root = rootInActiveWindow ?: return false
        try {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
            if (focused != null) {
                try {
                    if (focused.isEditable) {
                        val args = Bundle()
                        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                        if (focused.performAction(AccessibilityAction.ACTION_SET_TEXT.id, args)) return true
                    }
                } finally {
                    focused.recycle()
                }
            }

            val editable = findEditable(root)
            if (editable != null) {
                try {
                    val args = Bundle()
                    args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                    if (editable.performAction(AccessibilityAction.ACTION_SET_TEXT.id, args)) return true
                } finally {
                    editable.recycle()
                }
            }

            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("voice", text))
            val pasteTarget = findEditable(root)
            if (pasteTarget != null) {
                try {
                    val success = pasteTarget.performAction(AccessibilityAction.ACTION_PASTE.id)
                    if (success) return true
                } finally {
                    pasteTarget.recycle()
                }
            }
            return false
        } finally {
            root.recycle()
        }
    }

    private fun findEditable(node: AccessibilityNodeInfo, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > 200) return null
        if (node.isEditable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                val found = findEditable(child, depth + 1)
                if (found != null) return found
            } finally {
                child.recycle()
            }
        }
        return null
    }
}
