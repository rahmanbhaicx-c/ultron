package com.ultron.assistant.actions

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import android.view.KeyEvent
import com.ultron.assistant.accessibility.UltronAccessibilityService
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class PhoneActionExecutor(
    context: Context,
    private val onSetAutoVoice: (Boolean) -> Unit = {},
    private val onOpenUltronSettings: () -> Unit = {}
) {

    private val appContext = context.applicationContext
    private val notesPrefs: SharedPreferences =
        appContext.getSharedPreferences(NOTES_PREFS_NAME, Context.MODE_PRIVATE)

    fun executeTool(toolName: String, arguments: JSONObject): String {
        return when (toolName.trim().lowercase(Locale.ROOT)) {
            "open_app" -> openApp(
                arguments.firstNonBlank("app_name", "appName", "name")
            )
            "toggle_flashlight" -> {
                val enabled = if (arguments.has("enabled") && !arguments.isNull("enabled")) {
                    arguments.optBoolean("enabled", true)
                } else {
                    true
                }
                toggleFlashlight(enabled)
            }
            "set_alarm" -> {
                val hour = arguments.optInt("hour", -1)
                val minute = arguments.optInt("minute", 0)
                val label = arguments.firstNonBlank("label", "message").takeIf { it.isNotEmpty() }
                setAlarm(hour, minute, label)
            }
            "set_timer" -> {
                val seconds = arguments.optInt("seconds", -1)
                val label = arguments.firstNonBlank("label", "message").takeIf { it.isNotEmpty() }
                setTimer(seconds, label)
            }
            "dial_number" -> dialNumber(
                arguments.firstNonBlank("phone_number", "phoneNumber", "number")
            )
            "open_url_or_search" -> openUrlOrSearch(
                arguments.firstNonBlank("query_or_url", "queryOrUrl", "query", "url")
            )
            "open_maps" -> openMaps(
                arguments.firstNonBlank("location", "query", "place")
            )
            "control_volume" -> {
                val target = arguments.firstNonBlank("target", "stream").ifBlank { "media" }
                val action = arguments.firstNonBlank("action", "command")
                val percent = if (arguments.has("percent") && !arguments.isNull("percent")) {
                    arguments.optInt("percent", -1).takeIf { it in 0..100 }
                } else {
                    null
                }
                controlVolume(target, action, percent)
            }
            "control_media" -> controlMedia(
                arguments.firstNonBlank("command", "action")
            )
            "open_device_panel" -> openDevicePanel(
                arguments.firstNonBlank("panel", "target").ifBlank { "settings" }
            )
            "get_device_status" -> getDeviceStatus()
            "save_note" -> saveNote(
                arguments.firstNonBlank("note", "text", "content")
            )
            "get_notes" -> getNotes()
            "clear_notes" -> clearNotes()
            "set_auto_voice" -> {
                val enabled = if (arguments.has("enabled") && !arguments.isNull("enabled")) {
                    arguments.optBoolean("enabled", true)
                } else {
                    true
                }
                setAutoVoice(enabled)
            }
            "open_settings" -> openSettings()
            "perform_system_action" -> performSystemAction(
                arguments.firstNonBlank("action", "command")
            )
            else -> "Unknown tool \"$toolName\"."
        }
    }

    fun openApp(appName: String): String {
        val query = appName.trim()
        if (query.isEmpty()) {
            return "Error: app_name is required to open an application."
        }

        val pm = appContext.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }

        val candidates = activities.mapNotNull { info ->
            val activityInfo = info.activityInfo ?: return@mapNotNull null
            val pkg = activityInfo.packageName ?: return@mapNotNull null
            val cls = activityInfo.name ?: return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
            LaunchableApp(label = label, packageName = pkg, activityName = cls)
        }.distinctBy { "${it.packageName}/${it.activityName}" }

        if (candidates.isEmpty()) {
            return "No launchable applications were visible to PackageManager."
        }

        val match = findBestAppMatch(query, candidates)
            ?: return "Could not find an installed launchable app matching \"$query\"."

        val launchIntent = pm.getLaunchIntentForPackage(match.packageName)
            ?: Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setClassName(match.packageName, match.activityName)

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

        return try {
            appContext.startActivity(launchIntent)
            "Opened ${match.label} (${match.packageName})."
        } catch (e: ActivityNotFoundException) {
            "Found ${match.label}, but Android could not launch it: ${e.message ?: "activity not found"}."
        } catch (e: SecurityException) {
            "Permission denied when trying to open ${match.label}: ${e.message ?: "security restriction"}."
        }
    }

    fun toggleFlashlight(enabled: Boolean): String {
        val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return "Camera service is unavailable on this device."

        return try {
            val cameraIds = cameraManager.cameraIdList
            var rearTorchCameraId: String? = null
            var fallbackTorchCameraId: String? = null

            for (id in cameraIds) {
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (!hasFlash) continue
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    rearTorchCameraId = id
                    break
                } else if (fallbackTorchCameraId == null) {
                    fallbackTorchCameraId = id
                }
            }

            val targetCameraId = rearTorchCameraId ?: fallbackTorchCameraId
                ?: return "No camera flashlight hardware was detected on this device."

            cameraManager.setTorchMode(targetCameraId, enabled)
            "Flashlight turned ${if (enabled) "on" else "off"}."
        } catch (e: CameraAccessException) {
            "Unable to control flashlight: ${e.message ?: "camera hardware is currently in use"}."
        } catch (e: SecurityException) {
            "Permission denied when controlling flashlight: ${e.message ?: "security error"}."
        } catch (e: IllegalArgumentException) {
            "Flashlight unavailable: ${e.message ?: "invalid camera"}."
        }
    }

    fun setAlarm(hour: Int, minute: Int, label: String?): String {
        if (hour !in 0..23 || minute !in 0..59) {
            return "Invalid alarm time ($hour:$minute). Hour must be 0-23 and minute must be 0-59."
        }

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            if (!label.isNullOrBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            appContext.startActivity(intent)
            val formattedTime = String.format(Locale.US, "%02d:%02d", hour, minute)
            if (!label.isNullOrBlank()) {
                "Alarm set in Clock app for $formattedTime (label: \"${label.trim()}\")."
            } else {
                "Alarm set in Clock app for $formattedTime."
            }
        } catch (_: ActivityNotFoundException) {
            "No Clock app found on this device to set an alarm."
        } catch (e: SecurityException) {
            "Permission error while setting alarm: ${e.message ?: "SET_ALARM denied"}."
        }
    }

    fun setTimer(seconds: Int, label: String?): String {
        if (seconds <= 0) {
            return "Invalid timer duration ($seconds seconds). Duration must be greater than 0."
        }

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            if (!label.isNullOrBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            appContext.startActivity(intent)
            if (!label.isNullOrBlank()) {
                "Timer set in Clock app for $seconds seconds (label: \"${label.trim()}\")."
            } else {
                "Timer set in Clock app for $seconds seconds."
            }
        } catch (_: ActivityNotFoundException) {
            "No Clock app found on this device to start a timer."
        } catch (e: SecurityException) {
            "Permission error while setting timer: ${e.message ?: "SET_ALARM denied"}."
        }
    }

    fun dialNumber(phoneNumber: String): String {
        val raw = phoneNumber.trim()
        if (raw.isEmpty()) {
            return "Error: phone_number is required."
        }
        val dialable = raw.filter { it.isDigit() || it in charArrayOf('+', '*', '#', ',', ';', '-') }
        if (dialable.none { it.isDigit() || it == '*' || it == '#' }) {
            return "Invalid phone number: \"$raw\"."
        }

        val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", dialable, null)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            appContext.startActivity(intent)
            "Opened phone dialer with $dialable."
        } catch (_: ActivityNotFoundException) {
            "No Phone dialer app is available on this device."
        } catch (e: SecurityException) {
            "Unable to open dialer: ${e.message ?: "security restriction"}."
        }
    }

    fun openUrlOrSearch(queryOrUrl: String): String {
        val trimmed = queryOrUrl.trim()
        if (trimmed.isEmpty()) {
            return "Error: query_or_url is required."
        }

        val isWebUrl = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        val looksLikeBareDomain = !trimmed.contains(' ') &&
            BARE_DOMAIN_REGEX.matches(trimmed)

        val targetUri = when {
            isWebUrl -> trimmed
            looksLikeBareDomain -> "https://$trimmed"
            else -> "https://www.google.com/search?q=${Uri.encode(trimmed)}"
        }

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUri)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            appContext.startActivity(intent)
            if (isWebUrl || looksLikeBareDomain) {
                "Opened URL in browser: $targetUri"
            } else {
                "Opened Google search for \"$trimmed\"."
            }
        } catch (_: ActivityNotFoundException) {
            "No browser app found to open $targetUri."
        } catch (e: SecurityException) {
            "Unable to open browser: ${e.message ?: "security restriction"}."
        }
    }

    fun openMaps(location: String): String {
        val query = location.trim()
        if (query.isEmpty()) {
            return "Error: location is required."
        }

        val geoIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("geo:0,0?q=${Uri.encode(query)}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            appContext.startActivity(geoIntent)
            "Opened Maps for \"$query\"."
        } catch (_: ActivityNotFoundException) {
            val webMapsIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://maps.google.com/?q=${Uri.encode(query)}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                appContext.startActivity(webMapsIntent)
                "Opened Google Maps in browser for \"$query\"."
            } catch (_: ActivityNotFoundException) {
                "No Maps or browser app is available on this device."
            }
        }
    }

    fun controlVolume(target: String, action: String, percent: Int? = null): String {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return "Audio service is unavailable on this device."

        val normalizedTarget = target.trim().lowercase(Locale.ROOT)
        val (stream, streamLabel) = when (normalizedTarget) {
            "ring", "ringer", "ringtone" -> AudioManager.STREAM_RING to "Ring"
            "alarm", "alarms" -> AudioManager.STREAM_ALARM to "Alarm"
            "notification", "notifications" -> AudioManager.STREAM_NOTIFICATION to "Notification"
            else -> AudioManager.STREAM_MUSIC to "Media"
        }

        val normalizedAction = action.trim().lowercase(Locale.ROOT)
        val parsedPercent = percent ?: extractPercentFromText(normalizedAction)

        return try {
            when {
                normalizedAction == "up" || normalizedAction == "increase" || normalizedAction == "raise" -> {
                    audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                }
                normalizedAction == "down" || normalizedAction == "decrease" || normalizedAction == "lower" -> {
                    audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                }
                normalizedAction == "mute" -> {
                    audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                }
                normalizedAction == "unmute" -> {
                    audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                }
                normalizedAction.startsWith("set") || parsedPercent != null -> {
                    val targetPct = (parsedPercent ?: 50).coerceIn(0, 100)
                    val minVol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        audioManager.getStreamMinVolume(stream)
                    } else {
                        0
                    }
                    val maxVol = audioManager.getStreamMaxVolume(stream)
                    val targetIndex = minVol + ((maxVol - minVol) * (targetPct / 100f)).roundToInt()
                    audioManager.setStreamVolume(
                        stream,
                        targetIndex.coerceIn(minVol, maxVol),
                        AudioManager.FLAG_SHOW_UI
                    )
                }
                else -> {
                    return "Unsupported volume action \"$action\". Use up, down, mute, unmute, or set."
                }
            }

            val currentVol = audioManager.getStreamVolume(stream)
            val maxVol = audioManager.getStreamMaxVolume(stream).coerceAtLeast(1)
            val currentPct = ((currentVol.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
            "$streamLabel volume adjusted ($currentVol/$maxVol, ~$currentPct%)."
        } catch (_: SecurityException) {
            "Android Do Not Disturb settings prevented changing $streamLabel volume."
        }
    }

    fun controlMedia(command: String): String {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return "Audio service is unavailable on this device."

        val normalized = command.trim().lowercase(Locale.ROOT).replace('-', '_').replace(' ', '_')
        val keyCode = when (normalized) {
            "play_pause", "toggle" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "play", "resume" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> {
                return "Unsupported media command \"$command\". Use play_pause, next, previous, or stop."
            }
        }

        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        return "Sent media command: $normalized."
    }

    fun openDevicePanel(panel: String): String {
        val normalized = panel.trim().lowercase(Locale.ROOT).replace('-', '_').replace(' ', '_')
        val (primaryIntent, fallbackIntent, label) = when (normalized) {
            "wifi", "wi_fi" -> {
                val panelIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_WIFI)
                } else {
                    Intent(Settings.ACTION_WIFI_SETTINGS)
                }
                Triple(panelIntent, Intent(Settings.ACTION_WIFI_SETTINGS), "Wi-Fi panel")
            }
            "internet", "network", "mobile_data" -> {
                val panelIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                } else {
                    Intent(Settings.ACTION_WIRELESS_SETTINGS)
                }
                Triple(panelIntent, Intent(Settings.ACTION_WIRELESS_SETTINGS), "Internet connectivity panel")
            }
            "volume", "sound", "audio" -> {
                val panelIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_VOLUME)
                } else {
                    Intent(Settings.ACTION_SOUND_SETTINGS)
                }
                Triple(panelIntent, Intent(Settings.ACTION_SOUND_SETTINGS), "Volume panel")
            }
            "bluetooth", "bt" -> Triple(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
                "Bluetooth settings"
            )
            "display", "screen", "brightness" -> Triple(
                Intent(Settings.ACTION_DISPLAY_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
                "Display settings"
            )
            "accessibility" -> Triple(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
                "Accessibility settings"
            )
            else -> Triple(
                Intent(Settings.ACTION_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
                "Device Settings"
            )
        }

        return try {
            primaryIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(primaryIntent)
            "Opened $label."
        } catch (_: ActivityNotFoundException) {
            try {
                fallbackIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(fallbackIntent)
                "Opened $label (settings fallback)."
            } catch (_: ActivityNotFoundException) {
                "Unable to open $label on this device."
            }
        }
    }

    fun getDeviceStatus(): String {
        val batteryIntent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) {
            ((level * 100f) / scale.toFloat()).roundToInt()
        } else {
            val bm = appContext.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        }

        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val chargingLabel = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> {
                val source = when (plugged) {
                    BatteryManager.BATTERY_PLUGGED_AC -> "AC"
                    BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                    BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
                    else -> "Power"
                }
                "Charging ($source)"
            }
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            else -> "Unknown"
        }

        val nowText = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.getDefault())
            .format(Date())

        val accessibilityEnabled = UltronAccessibilityService.isServiceEnabled(appContext)
        val accessibilityConnected = UltronAccessibilityService.instance != null
        val accessibilityText = when {
            accessibilityConnected -> "Active (connected)"
            accessibilityEnabled -> "Enabled (awaiting system bind)"
            else -> "Not enabled"
        }

        val batteryText = if (batteryPct >= 0) "$batteryPct%" else "Unavailable"
        return "Battery: $batteryText ($chargingLabel) | Local Time: $nowText | ULTRON Accessibility Service: $accessibilityText"
    }

    fun saveNote(note: String): String {
        val clean = note.trim()
        if (clean.isEmpty()) {
            return "Error: note text cannot be empty."
        }
        val notes = readNotesArray()
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        notes.put(JSONObject().apply {
            put("text", clean)
            put("createdAt", timestamp)
        })
        notesPrefs.edit().putString(KEY_NOTES_JSON, notes.toString()).apply()
        return "Saved note #${notes.length()}: \"$clean\"."
    }

    fun getNotes(): String {
        val notes = readNotesArray()
        if (notes.length() == 0) {
            return "No saved notes found."
        }
        return buildString {
            append("Saved notes (${notes.length()}):")
            for (i in 0 until notes.length()) {
                val item = notes.optJSONObject(i) ?: continue
                val text = item.optString("text")
                val createdAt = item.optString("createdAt")
                append("\n${i + 1}. $text")
                if (createdAt.isNotBlank()) {
                    append(" ($createdAt)")
                }
            }
        }
    }

    fun clearNotes(): String {
        val count = readNotesArray().length()
        notesPrefs.edit().remove(KEY_NOTES_JSON).apply()
        return if (count == 0) {
            "Notes memory was already empty."
        } else {
            "Cleared $count saved note(s)."
        }
    }

    fun setAutoVoice(enabled: Boolean): String {
        onSetAutoVoice(enabled)
        return "Auto Voice set to ${if (enabled) "ON" else "OFF"}."
    }

    fun openSettings(): String {
        onOpenUltronSettings()
        return "Opened ULTRON Settings."
    }

    fun performSystemAction(action: String): String {
        val cleanAction = action.trim()
        if (cleanAction.isEmpty()) {
            return "Error: action is required (home, back, recents, notifications, quick_settings, lock_screen, screenshot)."
        }

        val service = UltronAccessibilityService.instance
        if (service != null) {
            val (_, message) = service.executeSystemAction(cleanAction)
            return message
        }

        val isEnabledInSettings = UltronAccessibilityService.isServiceEnabled(appContext)
        val openedSettings = UltronAccessibilityService.openAccessibilitySettings(appContext)

        return if (isEnabledInSettings) {
            if (openedSettings) {
                "ULTRON Accessibility Service is enabled in Settings but not connected right now. I opened Android Accessibility Settings so Boss can toggle 'ULTRON System Control' off and back on."
            } else {
                "ULTRON Accessibility Service is not connected right now. Please toggle 'ULTRON System Control' in Android Accessibility Settings."
            }
        } else {
            if (openedSettings) {
                "ULTRON Accessibility Service is not enabled yet, so I cannot perform '$cleanAction'. I opened Android Accessibility Settings — please enable 'ULTRON System Control' for Boss's system commands."
            } else {
                "ULTRON Accessibility Service is not enabled. Please open Android Settings > Accessibility and enable 'ULTRON System Control' to use '$cleanAction'."
            }
        }
    }

    private fun readNotesArray(): JSONArray {
        val raw = notesPrefs.getString(KEY_NOTES_JSON, null).orEmpty()
        if (raw.isBlank()) return JSONArray()
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    private fun JSONObject.firstNonBlank(vararg keys: String): String {
        for (key in keys) {
            if (has(key) && !isNull(key)) {
                val value = optString(key).trim()
                if (value.isNotEmpty()) return value
            }
        }
        return ""
    }

    internal data class LaunchableApp(
        val label: String,
        val packageName: String,
        val activityName: String
    )

    companion object {
        private const val NOTES_PREFS_NAME = "ultron_notes_prefs"
        private const val KEY_NOTES_JSON = "saved_notes_json"
        private val BARE_DOMAIN_REGEX =
            Regex("^[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}(/.*)?$")
        private val PERCENT_REGEX = Regex("(\\d{1,3})")

        internal fun extractPercentFromText(text: String): Int? {
            val match = PERCENT_REGEX.find(text) ?: return null
            return match.groupValues[1].toIntOrNull()?.coerceIn(0, 100)
        }

        internal fun findBestAppMatch(
            query: String,
            candidates: List<LaunchableApp>
        ): LaunchableApp? {
            val cleanQuery = query.trim()
            if (cleanQuery.isEmpty() || candidates.isEmpty()) return null
            val normQuery = normalizeForMatch(cleanQuery)

            // 1. Exact label or package match
            candidates.firstOrNull {
                it.label.equals(cleanQuery, ignoreCase = true) ||
                    it.packageName.equals(cleanQuery, ignoreCase = true)
            }?.let { return it }

            // 2. Normalized exact match (e.g. "whats app" -> "WhatsApp")
            if (normQuery.isNotEmpty()) {
                candidates.firstOrNull {
                    normalizeForMatch(it.label) == normQuery
                }?.let { return it }
            }

            // 3. Label starts with query
            candidates.filter {
                it.label.startsWith(cleanQuery, ignoreCase = true)
            }.minByOrNull { it.label.length }?.let { return it }

            // 4. Label or package contains query
            candidates.filter {
                it.label.contains(cleanQuery, ignoreCase = true) ||
                    it.packageName.contains(cleanQuery, ignoreCase = true)
            }.minByOrNull { it.label.length }?.let { return it }

            // 5. Normalized partial match
            if (normQuery.length >= 2) {
                candidates.filter {
                    val normLabel = normalizeForMatch(it.label)
                    val normPkg = normalizeForMatch(it.packageName)
                    normLabel.contains(normQuery) ||
                        (normLabel.length >= 3 && normQuery.contains(normLabel)) ||
                        normPkg.contains(normQuery)
                }.minByOrNull { it.label.length }?.let { return it }
            }

            // 6. Fuzzy Levenshtein match for minor typos (query length >= 4)
            if (normQuery.length >= 4) {
                val maxDistance = if (normQuery.length >= 7) 2 else 1
                var bestApp: LaunchableApp? = null
                var bestDistance = Int.MAX_VALUE
                for (app in candidates) {
                    val normLabel = normalizeForMatch(app.label)
                    if (normLabel.isEmpty()) continue
                    val dist = levenshteinDistance(normQuery, normLabel)
                    if (dist <= maxDistance && dist < bestDistance) {
                        bestDistance = dist
                        bestApp = app
                    }
                }
                if (bestApp != null) return bestApp
            }

            return null
        }

        private fun normalizeForMatch(input: String): String {
            return input.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
        }

        private fun levenshteinDistance(a: String, b: String): Int {
            if (a == b) return 0
            if (a.isEmpty()) return b.length
            if (b.isEmpty()) return a.length

            var prev = IntArray(b.length + 1) { it }
            var curr = IntArray(b.length + 1)

            for (i in 1..a.length) {
                curr[0] = i
                for (j in 1..b.length) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    curr[j] = minOf(
                        curr[j - 1] + 1,
                        prev[j] + 1,
                        prev[j - 1] + cost
                    )
                }
                val temp = prev
                prev = curr
                curr = temp
            }
            return prev[b.length]
        }
    }
}
