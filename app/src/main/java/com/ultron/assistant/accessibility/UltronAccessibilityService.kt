package com.ultron.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import java.lang.ref.WeakReference
import java.util.Locale

class UltronAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Global actions only; no window content scraping is performed.
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        clearInstanceIfMatches(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        clearInstanceIfMatches(this)
        super.onDestroy()
    }

    fun executeSystemAction(action: String): Pair<Boolean, String> {
        val normalized = normalizeAction(action)
        return when (normalized) {
            "home" -> performActionWithResult(GLOBAL_ACTION_HOME, "Returned to Home screen.")
            "back" -> performActionWithResult(GLOBAL_ACTION_BACK, "Navigated back.")
            "recents", "recent", "recent_apps", "overview" ->
                performActionWithResult(GLOBAL_ACTION_RECENTS, "Opened recent apps.")
            "notifications", "notification", "notification_shade" ->
                performActionWithResult(GLOBAL_ACTION_NOTIFICATIONS, "Opened notification shade.")
            "quick_settings", "quicksettings", "control_center" ->
                performActionWithResult(GLOBAL_ACTION_QUICK_SETTINGS, "Opened Quick Settings.")
            "lock_screen", "lock", "lockscreen" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performActionWithResult(GLOBAL_ACTION_LOCK_SCREEN, "Locked the screen.")
                } else {
                    false to "Lock screen requires Android 9 (API 28) or higher."
                }
            }
            "screenshot", "take_screenshot" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performActionWithResult(GLOBAL_ACTION_TAKE_SCREENSHOT, "Captured a screenshot.")
                } else {
                    false to "Screenshot action requires Android 9 (API 28) or higher."
                }
            }
            else -> {
                false to "Unsupported system action \"$action\". Supported actions: home, back, recents, notifications, quick_settings, lock_screen, screenshot."
            }
        }
    }

    private fun performActionWithResult(globalAction: Int, successMessage: String): Pair<Boolean, String> {
        val executed = performGlobalAction(globalAction)
        return if (executed) {
            true to successMessage
        } else {
            false to "System rejected the global action right now."
        }
    }

    companion object {
        @Volatile
        private var instanceRef: WeakReference<UltronAccessibilityService>? = null

        val instance: UltronAccessibilityService?
            get() = instanceRef?.get()

        private fun clearInstanceIfMatches(service: UltronAccessibilityService) {
            if (instanceRef?.get() === service) {
                instanceRef = null
            }
        }

        internal fun normalizeAction(action: String): String {
            return action.trim()
                .lowercase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_')
        }

        fun isServiceEnabled(context: Context): Boolean {
            if (instance != null) return true

            val appContext = context.applicationContext
            val expectedComponent = ComponentName(appContext, UltronAccessibilityService::class.java)

            val accessibilityManager =
                appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            val enabledByManager = accessibilityManager
                ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?.any { info ->
                    val serviceInfo = info.resolveInfo?.serviceInfo
                    serviceInfo != null &&
                        serviceInfo.packageName == appContext.packageName &&
                        serviceInfo.name == UltronAccessibilityService::class.java.name
                } == true

            if (enabledByManager) return true

            val enabledServices = Settings.Secure.getString(
                appContext.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()

            val flatLong = expectedComponent.flattenToString()
            val flatShort = expectedComponent.flattenToShortString()
            return enabledServices.split(':').any { entry ->
                entry.equals(flatLong, ignoreCase = true) ||
                    entry.equals(flatShort, ignoreCase = true)
            }
        }

        fun openAccessibilitySettings(context: Context): Boolean {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.applicationContext.startActivity(intent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
    }
}
