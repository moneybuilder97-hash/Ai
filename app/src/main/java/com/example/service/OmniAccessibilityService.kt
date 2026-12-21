package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.agent.InstalledAppsProvider
import com.example.agent.ScreenSnapshot
import com.example.agent.UiNodeInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class OmniAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // UI snapshots are captured on-demand for sub-second latency.
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        _isConnected.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        _isConnected.value = false
        super.onDestroy()
    }

    fun scanCurrentScreen(): ScreenSnapshot {
        val (width, height) = getScreenSize()
        val activeRoot = findBestActiveRoot()
        val pkgName = activeRoot?.packageName?.toString().orEmpty()
        val collected = mutableListOf<UiNodeInfo>()
        if (activeRoot != null) {
            traverseNode(activeRoot, collected, maxNodes = 95)
        }
        return ScreenSnapshot(
            packageName = pkgName,
            screenWidth = width,
            screenHeight = height,
            nodes = collected,
        )
    }

    suspend fun captureScreenBitmap(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { cont ->
            runCatching {
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    mainExecutor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(screenshot: ScreenshotResult) {
                            val bmp = runCatching {
                                val hwBitmap = Bitmap.wrapHardwareBuffer(
                                    screenshot.hardwareBuffer,
                                    screenshot.colorSpace,
                                )
                                val swBitmap = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                                hwBitmap?.recycle()
                                screenshot.hardwareBuffer.close()
                                swBitmap
                            }.getOrNull()
                            if (cont.isActive) cont.resume(bmp)
                        }

                        override fun onFailure(errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }
                    },
                )
            }.onFailure {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    fun openApp(rawPackageOrName: String): Boolean {
        val resolvedPkg = InstalledAppsProvider.resolvePackageName(this, rawPackageOrName)
            ?: return false
        val launchIntent = packageManager.getLaunchIntentForPackage(resolvedPkg) ?: return false
        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,
        )
        return runCatching {
            startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    suspend fun clickTarget(targetText: String, x: Int, y: Int): Boolean {
        val root = findBestActiveRoot()
        if (root != null && targetText.isNotBlank()) {
            val matchingNode = findNodeByTextDescOrId(root, targetText)
            if (matchingNode != null) {
                // 1. Try ACTION_CLICK on node itself
                if (matchingNode.isClickable && matchingNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                // 2. Try ACTION_CLICK on nearest clickable parent
                val clickableParent = findClickableAncestor(matchingNode)
                if (clickableParent != null && clickableParent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                // 3. Immediate dual fallback: dispatch touch tap at node's exact screen center
                val rect = Rect()
                matchingNode.getBoundsInScreen(rect)
                if (!rect.isEmpty && rect.centerX() > 0 && rect.centerY() > 0) {
                    if (dispatchTap(rect.centerX().toFloat(), rect.centerY().toFloat())) {
                        return true
                    }
                }
            }
        }
        // 4. Coordinate fallback if provided
        if (x > 0 || y > 0) {
            return dispatchTap(x.toFloat(), y.toFloat())
        }
        return false
    }

    suspend fun typeIntoTarget(targetText: String, inputText: String, submit: Boolean): Boolean {
        val root = findBestActiveRoot() ?: return false
        val editNode = findEditableNode(root, targetText) ?: return false

        // Ensure focus & tap activation so virtual input fields open cleanly
        val rect = Rect()
        editNode.getBoundsInScreen(rect)
        if (!editNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) && !rect.isEmpty) {
            dispatchTap(rect.centerX().toFloat(), rect.centerY().toFloat())
        }
        editNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        delay(80L)

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, inputText)
        }
        var setSuccess = editNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)

        // Fallback for custom Compose / WebView edit fields that reject ACTION_SET_TEXT
        if (!setSuccess) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("omni_input", inputText))
            setSuccess = editNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }

        if (submit) {
            delay(80L)
            var submitted = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                submitted = editNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            }
            if (!submitted) {
                val freshRoot = findBestActiveRoot() ?: root
                val sendLabels = listOf("Search", "Send", "Submit", "Go", "Done", "Next", "Post")
                for (label in sendLabels) {
                    val btn = findNodeByTextDescOrId(freshRoot, label) ?: continue
                    if (btn == editNode) continue
                    val clickable = findClickableAncestor(btn)
                    if (clickable != null && clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        submitted = true
                        break
                    }
                    val btnRect = Rect()
                    btn.getBoundsInScreen(btnRect)
                    if (!btnRect.isEmpty && dispatchTap(btnRect.centerX().toFloat(), btnRect.centerY().toFloat())) {
                        submitted = true
                        break
                    }
                }
            }
        }
        return setSuccess
    }

    suspend fun scrollScreen(direction: String): Boolean {
        val (width, height) = getScreenSize()
        val cx = width * 0.5f
        val cy = height * 0.5f

        val (startX, startY, endX, endY) = when (direction.uppercase().trim()) {
            "DOWN" -> listOf(cx, height * 0.75f, cx, height * 0.25f)
            "UP" -> listOf(cx, height * 0.25f, cx, height * 0.75f)
            "LEFT" -> listOf(width * 0.2f, cy, width * 0.85f, cy)
            "RIGHT" -> listOf(width * 0.8f, cy, width * 0.15f, cy)
            else -> listOf(cx, height * 0.75f, cx, height * 0.25f)
        }

        // Always prioritize smooth 300ms swipe gesture so YouTube, Facebook, Chrome & Compose scroll reliably
        if (dispatchSwipe(startX, startY, endX, endY, durationMs = 300L)) {
            return true
        }

        val root = findBestActiveRoot() ?: return false
        val scrollable = findScrollableNode(root) ?: return false
        val action = when (direction.uppercase()) {
            "UP", "LEFT" -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        }
        return scrollable.performAction(action)
    }

    fun executeSystemCommand(command: String): Boolean {
        return when (command.uppercase().trim()) {
            "BACK" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "HOME" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "RECENTS" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "NOTIFICATIONS" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "END_CALL" -> CallController.endActiveCall(this)
            "BRIGHTNESS_UP" -> SystemActionController.adjustBrightness(this, +50)
            "BRIGHTNESS_DOWN" -> SystemActionController.adjustBrightness(this, -50)
            "WIFI_SETTINGS", "WIFI" -> SystemActionController.openWifiControls(this)
            "BLUETOOTH_SETTINGS", "BLUETOOTH" -> SystemActionController.openBluetoothControls(this)
            "DND_ON" -> SystemActionController.setDoNotDisturb(this, true)
            "DND_OFF" -> SystemActionController.setDoNotDisturb(this, false)
            else -> false
        }
    }

    private fun findBestActiveRoot(): AccessibilityNodeInfo? {
        rootInActiveWindow?.let { root ->
            if (root.packageName?.toString() != packageName) return root
        }
        val windowList = runCatching { windows }.getOrDefault(emptyList())
        return windowList
            .firstOrNull { w ->
                val r = w.root
                r != null &&
                    r.packageName?.toString() != packageName &&
                    w.type == AccessibilityWindowInfo.TYPE_APPLICATION
            }?.root ?: rootInActiveWindow
    }

    private fun traverseNode(
        node: AccessibilityNodeInfo,
        out: MutableList<UiNodeInfo>,
        maxNodes: Int,
    ) {
        if (out.size >= maxNodes) return

        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val viewId = node.viewIdResourceName?.substringAfterLast('/')?.trim().orEmpty()
        val isInteractive = node.isClickable || node.isEditable || node.isScrollable || node.isCheckable

        if (node.isVisibleToUser && (text.isNotEmpty() || desc.isNotEmpty() || isInteractive)) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (!rect.isEmpty && rect.width() > 0 && rect.height() > 0) {
                val shortClass = node.className?.toString()?.substringAfterLast('.') ?: "View"
                out.add(
                    UiNodeInfo(
                        index = out.size,
                        className = shortClass,
                        text = text,
                        contentDescription = desc,
                        viewId = viewId,
                        centerX = rect.centerX(),
                        centerY = rect.centerY(),
                        clickable = node.isClickable,
                        editable = node.isEditable,
                        scrollable = node.isScrollable,
                        checked = node.isChecked,
                        focused = node.isFocused,
                    ),
                )
            }
        }

        for (i in 0 until node.childCount) {
            if (out.size >= maxNodes) break
            val child = node.getChild(i) ?: continue
            traverseNode(child, out, maxNodes)
        }
    }

    private fun findNodeByTextDescOrId(root: AccessibilityNodeInfo, query: String): AccessibilityNodeInfo? {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return null

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var partialMatch: AccessibilityNodeInfo? = null

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val t = node.text?.toString()?.trim()?.lowercase().orEmpty()
            val d = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val id = node.viewIdResourceName?.substringAfterLast('/')?.trim()?.lowercase().orEmpty()

            if (t == needle || d == needle || id == needle) {
                if (node.isVisibleToUser) return node
            }
            if (partialMatch == null && node.isVisibleToUser &&
                (t.contains(needle) || d.contains(needle) || id.contains(needle))
            ) {
                partialMatch = node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return partialMatch
    }

    private fun findClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 7) {
            if (current.isClickable) return current
            current = current.parent
            depth++
        }
        return null
    }

    private fun findEditableNode(root: AccessibilityNodeInfo, hintQuery: String): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var focusedEditable: AccessibilityNodeInfo? = null
        var firstEditable: AccessibilityNodeInfo? = null
        val needle = hintQuery.trim().lowercase()

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val isEditClass = node.className?.toString()?.contains("EditText", ignoreCase = true) == true
            if ((node.isEditable || isEditClass) && node.isVisibleToUser) {
                val t = node.text?.toString()?.lowercase().orEmpty()
                val d = node.contentDescription?.toString()?.lowercase().orEmpty()
                val id = node.viewIdResourceName?.substringAfterLast('/')?.lowercase().orEmpty()
                val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    node.hintText?.toString()?.lowercase().orEmpty()
                } else {
                    ""
                }
                if (needle.isNotEmpty() &&
                    (t.contains(needle) || d.contains(needle) || hint.contains(needle) || id.contains(needle))
                ) {
                    return node
                }
                if (node.isFocused && focusedEditable == null) focusedEditable = node
                if (firstEditable == null) firstEditable = node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return focusedEditable ?: firstEditable
    }

    private fun findScrollableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.isScrollable && node.isVisibleToUser) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private suspend fun dispatchTap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x.coerceAtLeast(1f), y.coerceAtLeast(1f)) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 55L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGestureAwait(gesture)
    }

    private suspend fun dispatchSwipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long,
    ): Boolean {
        val path = Path().apply {
            moveTo(startX.coerceAtLeast(1f), startY.coerceAtLeast(1f))
            lineTo(endX.coerceAtLeast(1f), endY.coerceAtLeast(1f))
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGestureAwait(gesture)
    }

    private suspend fun dispatchGestureAwait(gesture: GestureDescription): Boolean =
        suspendCancellableCoroutine { cont ->
            val dispatched = dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null,
            )
            if (!dispatched && cont.isActive) {
                cont.resume(false)
            }
        }

    private fun getScreenSize(): Pair<Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    companion object {
        @Volatile
        var instance: OmniAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    }
}
