package com.example.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.data.local.AuraLocalDb
import com.example.data.local.ScreenActionLogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

data class ScreenElementNode(
    val text: String,
    val contentDesc: String,
    val viewId: String,
    val clickable: Boolean,
    val editable: Boolean,
    val bounds: Rect
)

data class AutomationStatus(
    val serviceConnected: Boolean = false,
    val running: Boolean = false,
    val paused: Boolean = false,
    val emergencyStopped: Boolean = false,
    val currentActionLabel: String = "Idle",
    val lastScreenTextPreview: String = "",
    val detectedNodesCount: Int = 0
)

object AuraAutomationController {
    private val _status = MutableStateFlow(AutomationStatus())
    val status: StateFlow<AutomationStatus> = _status.asStateFlow()

    private var serviceRef: WeakReference<AuraAccessibilityService>? = null

    fun attachService(service: AuraAccessibilityService) {
        serviceRef = WeakReference(service)
        _status.value = _status.value.copy(serviceConnected = true)
    }

    fun detachService() {
        serviceRef = null
        _status.value = _status.value.copy(serviceConnected = false, running = false)
    }

    fun pauseAutomation() {
        _status.value = _status.value.copy(paused = true, currentActionLabel = "Paused by user")
    }

    fun resumeAutomation() {
        _status.value = _status.value.copy(paused = false, emergencyStopped = false, currentActionLabel = "Resumed")
    }

    fun emergencyStop() {
        _status.value = _status.value.copy(
            running = false,
            paused = false,
            emergencyStopped = true,
            currentActionLabel = "EMERGENCY STOP TRIGGERED"
        )
    }

    fun resetEmergencyStop() {
        _status.value = _status.value.copy(emergencyStopped = false, currentActionLabel = "Idle")
    }

    fun updatePreview(label: String, preview: String, nodeCount: Int) {
        _status.value = _status.value.copy(
            currentActionLabel = label,
            lastScreenTextPreview = preview,
            detectedNodesCount = nodeCount
        )
    }

    fun setRunning(running: Boolean, label: String) {
        _status.value = _status.value.copy(running = running, currentActionLabel = label)
    }

    fun getService(): AuraAccessibilityService? = serviceRef?.get()

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

class AuraAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onServiceConnected() {
        super.onServiceConnected()
        AuraAutomationController.attachService(this)
        postPersistentIndicator("AURA Screen Controller Connected", "Visible automation indicator active. Tap Emergency Stop anytime.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Passive observation only when user enables automation or requests screen inspection
        val root = rootInActiveWindow ?: return
        val nodes = collectVisibleElements(root)
        val preview = nodes.mapNotNull {
            it.text.ifBlank { it.contentDesc }.takeIf { t -> t.isNotBlank() }
        }.take(12).joinToString(" | ")
        AuraAutomationController.updatePreview(
            label = AuraAutomationController.status.value.currentActionLabel,
            preview = preview,
            nodeCount = nodes.size
        )
    }

    override fun onInterrupt() {
        AuraAutomationController.pauseAutomation()
    }

    override fun onDestroy() {
        super.onDestroy()
        AuraAutomationController.detachService()
    }

    fun readScreenElements(): List<ScreenElementNode> {
        val root = rootInActiveWindow ?: return emptyList()
        val nodes = collectVisibleElements(root)
        logAction("READ_SCREEN", "Active Window", "Extracted ${nodes.size} UI nodes", "SUCCESS", nodes.take(5).joinToString(" | ") { it.text })
        return nodes
    }

    fun performTapAt(x: Float, y: Float, label: String): Boolean {
        if (AuraAutomationController.status.value.emergencyStopped || AuraAutomationController.status.value.paused) {
            logAction("TAP", label, "Blocked by Pause/Emergency Stop", "STOPPED")
            return false
        }
        AuraAutomationController.setRunning(true, "Tapping $label")
        postPersistentIndicator("AURA Automation Active", "Tapping: $label")
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 60L))
            .build()
        val ok = dispatchGesture(gesture, null, null)
        logAction("TAP", label, "Coords ($x, $y)", if (ok) "SUCCESS" else "FAILED")
        AuraAutomationController.setRunning(false, "Tap complete")
        return ok
    }

    fun performSwipe(direction: String): Boolean {
        if (AuraAutomationController.status.value.emergencyStopped || AuraAutomationController.status.value.paused) {
            logAction("SWIPE", direction, "Blocked by Pause/Emergency Stop", "STOPPED")
            return false
        }
        val dm = resources.displayMetrics
        val cx = dm.widthPixels / 2f
        val cy = dm.heightPixels / 2f
        val (sx, sy, ex, ey) = when (direction.uppercase()) {
            "UP" -> listOf(cx, cy + 350f, cx, cy - 350f)
            "DOWN" -> listOf(cx, cy - 350f, cx, cy + 350f)
            "LEFT" -> listOf(cx + 300f, cy, cx - 300f, cy)
            else -> listOf(cx - 300f, cy, cx + 300f, cy)
        }
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 280L))
            .build()
        val ok = dispatchGesture(gesture, null, null)
        logAction("SWIPE", direction, "Swipe $direction", if (ok) "SUCCESS" else "FAILED")
        return ok
    }

    fun performInputTextByMatch(queryText: String, inputValue: String): Boolean {
        if (AuraAutomationController.status.value.emergencyStopped || AuraAutomationController.status.value.paused) {
            logAction("SET_TEXT", queryText, "Blocked by Emergency Stop", "STOPPED")
            return false
        }
        val root = rootInActiveWindow ?: return false
        val target = findEditableOrMatchingNode(root, queryText) ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, inputValue)
        }
        val ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        logAction("SET_TEXT", queryText, "Entered ${inputValue.length} chars", if (ok) "SUCCESS" else "FAILED")
        return ok
    }

    private fun collectVisibleElements(node: AccessibilityNodeInfo, out: MutableList<ScreenElementNode> = mutableListOf()): List<ScreenElementNode> {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val txt = node.text?.toString().orEmpty()
        val desc = node.contentDescription?.toString().orEmpty()
        if (txt.isNotBlank() || desc.isNotBlank() || node.isClickable || node.isEditable) {
            out += ScreenElementNode(
                text = txt,
                contentDesc = desc,
                viewId = node.viewIdResourceName.orEmpty(),
                clickable = node.isClickable,
                editable = node.isEditable,
                bounds = rect
            )
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collectVisibleElements(it, out) }
        }
        return out
    }

    private fun findEditableOrMatchingNode(node: AccessibilityNodeInfo, hint: String): AccessibilityNodeInfo? {
        if (node.isEditable) {
            val combined = "${node.text} ${node.contentDescription} ${node.hintText}"
            if (hint.isBlank() || combined.contains(hint, ignoreCase = true)) return node
        }
        for (i in 0 until node.childCount) {
            val found = node.getChild(i)?.let { findEditableOrMatchingNode(it, hint) }
            if (found != null) return found
        }
        return null
    }

    private fun logAction(type: String, target: String, details: String, outcome: String, preview: String = "") {
        scope.launch {
            AuraLocalDb.getInstance(applicationContext).screenActionLogDao().insert(
                ScreenActionLogEntity(
                    actionType = type,
                    targetLabel = target,
                    details = details,
                    outcome = outcome,
                    screenshotSummary = preview
                )
            )
        }
    }

    private fun postPersistentIndicator(title: String, body: String) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel("aura_automation_channel", "AURA Screen Automation", NotificationManager.IMPORTANCE_LOW)
                nm.createNotificationChannel(ch)
            }
            val notif = NotificationCompat.Builder(this, "aura_automation_channel")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(body)
                .setOngoing(false)
                .build()
            nm.notify(9401, notif)
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }
}
