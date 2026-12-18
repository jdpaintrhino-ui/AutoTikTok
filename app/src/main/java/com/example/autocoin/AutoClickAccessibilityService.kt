package com.example.autocoin

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import kotlin.random.Random

class AutoClickAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: AutoClickAccessibilityService? = null

        const val TELEGRAM_PACKAGE = "org.telegram.messenger"
        val TIKTOK_PACKAGES = listOf("com.ss.android.ugc.trill", "com.zhiliaoapp.musically")

        private const val TAG = "AutoCoin"
        private const val SCAN_INTERVAL_MS = 1500L
        private const val POLL_INTERVAL_MS = 1000L
        private const val NO_BOX_TIMEOUT_MS = 15_000L
        private const val BOX_MAX_WAIT_MS = 180_000L
        private const val COOLDOWN_MS = 3_000L
        private const val BOX_RETAP_MS = 4_000L
        private const val MAX_SEEN_LINKS = 500

        private val LINK_REGEX = Regex("""https?://(?:[A-Za-z0-9-]+\.)*tiktok\.com/[^\s<>"')\]]+""")
        private val COUNTDOWN_REGEX = Regex("""^\d{1,2}:\d{2}$""")
        private val TOKEN_SPLIT_REGEX = Regex("[^\\p{L}\\p{N}]+")
        private val BOX_KEYWORDS = setOf("rương", "xu", "coin", "treasure", "chest")
        private val ACTION_WORDS = setOf("mở", "nhận", "mở ngay", "nhận ngay", "open", "claim", "collect")
    }

    private enum class State { SCANNING_TELEGRAM, WAIT_TIKTOK_LOAD, POLLING_BOX, COOLDOWN }

    private data class NodeEntry(
        val text: String,
        val bounds: Rect,
        val node: AccessibilityNodeInfo
    )

    private val handler = Handler(Looper.getMainLooper())
    private val seenLinks = LinkedHashSet<String>()

    @Volatile
    private var running = false
    private var state = State.SCANNING_TELEGRAM
    private var stateSince = 0L
    private var nextDelay = SCAN_INTERVAL_MS
    private var baselinePending = false
    private var loadWaitMs = 4000L
    private var boxSeen = false
    private var lastBoxTap = 0L

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!running) return
            try {
                tick()
            } catch (e: Exception) {
                Log.e(TAG, "Lỗi trong tick", e)
            }
            if (running) handler.postDelayed(this, nextDelay)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Vòng lặp tick() tự quét cửa sổ, không cần xử lý từng sự kiện.
    }

    override fun onInterrupt() {
        stopAuto()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        stopAuto()
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopAuto()
        instance = null
        super.onDestroy()
    }

    // ---------------------------------------------------------------- điều khiển

    fun startAuto() {
        if (running) return
        running = true
        baselinePending = true
        goScanning(SystemClock.uptimeMillis())
        toast("Bắt đầu: đang quét Telegram")
        handler.post(tickRunnable)
    }

    fun stopAuto() {
        if (!running) return
        running = false
        handler.removeCallbacks(tickRunnable)
        toast("Đã dừng")
    }

    private fun goScanning(now: Long) {
        state = State.SCANNING_TELEGRAM
        stateSince = now
        nextDelay = SCAN_INTERVAL_MS
    }

    private fun tick() {
        val now = SystemClock.uptimeMillis()
        when (state) {
            State.SCANNING_TELEGRAM -> {
                nextDelay = SCAN_INTERVAL_MS
                scanTelegram(now)
            }
            State.WAIT_TIKTOK_LOAD -> {
                nextDelay = 500L
                if (now - stateSince >= loadWaitMs) {
                    state = State.POLLING_BOX
                    stateSince = now
                    boxSeen = false
                    lastBoxTap = 0L
                    nextDelay = POLL_INTERVAL_MS
                }
            }
            State.POLLING_BOX -> {
                nextDelay = POLL_INTERVAL_MS
                pollBox(now)
            }
            State.COOLDOWN -> {
                nextDelay = 500L
                if (now - stateSince >= COOLDOWN_MS) goScanning(now)
            }
        }
    }

    // ---------------------------------------------------------------- Telegram

    private fun scanTelegram(now: Long) {
        val root = findWindowRoot(listOf(TELEGRAM_PACKAGE)) ?: return

        val entries = ArrayList<NodeEntry>()
        collect(root, entries, 0)

        val links = ArrayList<String>()
        for (entry in entries) {
            for (match in LINK_REGEX.findAll(entry.text)) {
                val link = match.value.trimEnd('.', ',', ';', '!', '?')
                if (!links.contains(link)) links.add(link)
            }
        }

        if (baselinePending) {
            // Lần quét đầu: ghi nhớ các link cũ để không mở lại.
            links.forEach { rememberLink(it) }
            baselinePending = false
            return
        }

        val newLinks = links.filter { !seenLinks.contains(it) }
        if (newLinks.isEmpty()) return

        newLinks.forEach { rememberLink(it) }
        val target = newLinks.last() // link mới nhất nằm dưới cùng khung chat

        if (openInTikTok(target)) {
            Log.d(TAG, "Mở link: $target")
            loadWaitMs = Random.nextLong(3000L, 5001L)
            state = State.WAIT_TIKTOK_LOAD
            stateSince = now
            nextDelay = 500L
        }
    }

    private fun rememberLink(link: String) {
        seenLinks.add(link)
        while (seenLinks.size > MAX_SEEN_LINKS) {
            val oldest = seenLinks.iterator().next()
            seenLinks.remove(oldest)
        }
    }

    private fun openInTikTok(url: String): Boolean {
        for (pkg in TIKTOK_PACKAGES) {
            if (packageManager.getLaunchIntentForPackage(pkg) == null) continue
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
            }
            try {
                startActivity(intent)
                return true
            } catch (e: ActivityNotFoundException) {
                Log.w(TAG, "Không mở được link bằng $pkg", e)
            }
        }
        toast("Không tìm thấy TikTok để mở link")
        return false
    }

    // ---------------------------------------------------------------- TikTok

    private fun pollBox(now: Long) {
        val elapsed = now - stateSince
        val root = findWindowRoot(TIKTOK_PACKAGES)

        if (root == null) {
            if (elapsed >= NO_BOX_TIMEOUT_MS) goScanning(now)
            return
        }

        val entries = ArrayList<NodeEntry>()
        collect(root, entries, 0)

        // 1) Nút Mở / Nhận (khi rương đã sẵn sàng)
        val actionEntry = entries.firstOrNull { entry ->
            entry.text.lowercase().trim() in ACTION_WORDS && entry.bounds.width() > 0
        }
        if (actionEntry != null) {
            tap(actionEntry.bounds.centerX(), actionEntry.bounds.centerY())
            Log.d(TAG, "Đã bấm: ${actionEntry.text}")
            state = State.COOLDOWN
            stateSince = now
            return
        }

        // 2) Rương ở góc trên bên trái cửa sổ TikTok
        val windowBounds = Rect()
        root.getBoundsInScreen(windowBounds)
        val limitX = windowBounds.left + (windowBounds.width() * 0.45f).toInt()
        val limitY = windowBounds.top + (windowBounds.height() * 0.40f).toInt()

        val boxEntries = entries.filter { entry ->
            entry.text.length <= 30 &&
                entry.bounds.centerX() <= limitX &&
                entry.bounds.centerY() <= limitY &&
                (isBoxText(entry.text) || COUNTDOWN_REGEX.matches(entry.text.trim()))
        }

        if (boxEntries.isNotEmpty()) {
            boxSeen = true
            val hasCountdown = boxEntries.any { COUNTDOWN_REGEX.matches(it.text.trim()) }
            if (!hasCountdown && now - lastBoxTap >= BOX_RETAP_MS) {
                val target = boxEntries.first()
                tap(target.bounds.centerX(), target.bounds.centerY())
                lastBoxTap = now
                Log.d(TAG, "Bấm vào rương: ${target.text}")
            }
        }

        val limit = if (boxSeen) BOX_MAX_WAIT_MS else NO_BOX_TIMEOUT_MS
        if (elapsed >= limit) {
            Log.d(TAG, "Hết thời gian chờ rương, quay lại quét Telegram")
            goScanning(now)
        }
    }

    private fun isBoxText(text: String): Boolean {
        val tokens = text.lowercase().split(TOKEN_SPLIT_REGEX).filter { it.isNotEmpty() }
        return tokens.any { it in BOX_KEYWORDS }
    }

    // ---------------------------------------------------------------- tiện ích

    private fun findWindowRoot(packages: List<String>): AccessibilityNodeInfo? {
        for (window in windows) {
            val root = window.root ?: continue
            if (root.packageName?.toString() in packages) return root
        }
        val active = rootInActiveWindow
        if (active != null && active.packageName?.toString() in packages) return active
        return null
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<NodeEntry>, depth: Int) {
        if (node == null || depth > 40) return

        val text = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
        if (text.isNotEmpty()) {
            val bounds = Rect()
            node.getBoundsInScreen(bounds)
            out.add(NodeEntry(text, bounds, node))
        }

        for (i in 0 until node.childCount) {
            collect(node.getChild(i), out, depth + 1)
        }
    }

    private fun tap(x: Int, y: Int) {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun toast(message: String) {
        handler.post {
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
        }
    }
}
