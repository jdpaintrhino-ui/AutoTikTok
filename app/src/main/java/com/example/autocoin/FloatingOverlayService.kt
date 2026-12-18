package com.example.autocoin

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast

class FloatingOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (overlayView == null) {
            showOverlay()
        }
        return START_STICKY
    }

    private fun showOverlay() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val density = resources.displayMetrics.density
        val pad = (6 * density).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xCC000000.toInt())
            setPadding(pad, pad, pad, pad)
        }

        val startButton = Button(this).apply {
            text = "Start"
            setOnClickListener {
                val service = AutoClickAccessibilityService.instance
                if (service == null) {
                    Toast.makeText(
                        this@FloatingOverlayService,
                        "Chưa bật Trợ năng cho ứng dụng",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    service.startAuto()
                }
            }
        }

        val stopButton = Button(this).apply {
            text = "Stop"
            setOnClickListener {
                AutoClickAccessibilityService.instance?.stopAuto()
            }
        }

        val closeButton = Button(this).apply {
            text = "X"
            setOnClickListener {
                AutoClickAccessibilityService.instance?.stopAuto()
                stopSelf()
            }
        }

        container.addView(startButton)
        container.addView(stopButton)
        container.addView(closeButton)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 0
            y = (160 * density).toInt()
        }

        wm.addView(container, params)
        overlayView = container
    }

    override fun onDestroy() {
        overlayView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
                // View đã bị gỡ trước đó
            }
        }
        overlayView = null
        super.onDestroy()
    }
}
