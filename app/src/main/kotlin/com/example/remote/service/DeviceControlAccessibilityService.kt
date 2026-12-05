package com.example.remote.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Accessibility Service used to perform system-wide actions such as taking screenshots
 * (GLOBAL_ACTION_TAKE_SCREENSHOT) when triggered by the Needle 2 assistant.
 */
class DeviceControlAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: DeviceControlAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // No event monitoring required; only global actions are used.
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) {
            instance = null
        }
    }
}
