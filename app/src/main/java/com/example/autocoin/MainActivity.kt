package com.example.autocoin

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var statusView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pad = (24 * resources.displayMetrics.density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
        }

        statusView = TextView(this).apply {
            textSize = 15f
            setPadding(0, 0, 0, pad)
        }

        val accessibilityButton = Button(this).apply {
            text = "1. Bật Trợ năng (Accessibility)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        val overlayButton = Button(this).apply {
            text = "2. Bật nút nổi Start / Stop"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(
                        this@MainActivity,
                        "Hãy cấp quyền hiển thị trên ứng dụng khác",
                        Toast.LENGTH_LONG
                    ).show()
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                } else {
                    startService(Intent(this@MainActivity, FloatingOverlayService::class.java))
                    Toast.makeText(
                        this@MainActivity,
                        "Đã bật nút nổi. Hãy mở Telegram + TikTok ở chế độ chia đôi màn hình.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        root.addView(statusView)
        root.addView(accessibilityButton)
        root.addView(overlayButton)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        val accessibilityOn = AutoClickAccessibilityService.instance != null
        val overlayOn = Settings.canDrawOverlays(this)
        statusView.text = buildString {
            appendLine("Trợ năng: " + if (accessibilityOn) "ĐÃ BẬT" else "CHƯA BẬT")
            appendLine("Quyền nút nổi: " + if (overlayOn) "ĐÃ CẤP" else "CHƯA CẤP")
            appendLine()
            appendLine("Cách dùng: bật 2 mục bên dưới, mở Telegram và TikTok ở chế độ chia đôi màn hình, rồi bấm Start ở nút nổi.")
        }
    }
}
