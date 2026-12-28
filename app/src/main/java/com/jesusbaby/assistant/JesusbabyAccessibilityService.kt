package com.jesusbaby.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityNodeInfo

enum class AccessibilityAction {
    BACK,
    HOME,
    RECENTS,
    NOTIFICATIONS,
    QUICK_SETTINGS
}

class JesusbabyAccessibilityService : AccessibilityService() {
    companion object {
        var instance: JesusbabyAccessibilityService? = null
            private set

        fun perform(action: AccessibilityAction): Boolean {
            val service = instance ?: return false
            val globalAction = when (action) {
                AccessibilityAction.BACK -> GLOBAL_ACTION_BACK
                AccessibilityAction.HOME -> GLOBAL_ACTION_HOME
                AccessibilityAction.RECENTS -> GLOBAL_ACTION_RECENTS
                AccessibilityAction.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS
                AccessibilityAction.QUICK_SETTINGS -> GLOBAL_ACTION_QUICK_SETTINGS
            }
            return service.performGlobalAction(globalAction)
        }
    }

    override fun onServiceConnected() {
        instance = this
        serviceInfo = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityServiceInfo.TYPE_WINDOW_STATE_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            notificationTimeout = 100
        }
    }

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun tapText(label: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findNode(root, label) ?: return false
        var target: AccessibilityNodeInfo? = node
        while (target != null) {
            if (target.isClickable) return target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            target = target.parent
        }
        return false
    }

    private fun findNode(node: AccessibilityNodeInfo, label: String): AccessibilityNodeInfo? {
        val text = node.text?.toString().orEmpty()
        val description = node.contentDescription?.toString().orEmpty()
        val viewId = node.viewIdResourceName.orEmpty()
        val wanted = label.lowercase()
        if (text.lowercase().contains(wanted) ||
            description.lowercase().contains(wanted) ||
            viewId.lowercase().contains(wanted)
        ) return node

        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            val match = findNode(child, label)
            if (match != null) return match
        }
        return null
    }
}
