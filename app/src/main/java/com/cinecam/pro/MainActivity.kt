package com.cinecam.pro

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.view.TextureView
import android.widget.*
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private lateinit var texture: TextureView
    private lateinit var controller: CameraController
    private lateinit var status: TextView
    private lateinit var info: TextView
    private var rawEnabled = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.systemUiVisibility =
            android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO), 100)
        } else buildUi()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) buildUi()
        else Toast.makeText(this, "Cần cấp quyền camera để sử dụng ứng dụng", Toast.LENGTH_LONG).show()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.BLACK)
        }
        texture = TextureView(this)
        root.addView(texture, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 16, 18, 16)
            setBackgroundColor(Color.rgb(18, 20, 23))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        root.addView(panel, LinearLayout.LayoutParams(dp(250), LinearLayout.LayoutParams.MATCH_PARENT))

        val title = TextView(this).apply {
            text = "CINECAM PRO"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        panel.addView(title)
        info = TextView(this).apply {
            text = "Đang kiểm tra camera…"
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(12), 0, dp(12))
        }
        panel.addView(info)
        status = TextView(this).apply {
            text = "Khởi tạo camera…"
            textSize = 12f
            setTextColor(Color.rgb(128, 220, 190))
            setPadding(0, dp(8), 0, dp(12))
        }
        panel.addView(status)

        val rawSwitch = Switch(this).apply {
            text = "Lưu RAW + JPEG"
            setTextColor(Color.WHITE)
            isChecked = true
            setOnCheckedChangeListener { _, checked -> rawEnabled = checked }
        }
        panel.addView(rawSwitch)

        val manualSwitch = Switch(this).apply {
            text = "Manual exposure"
            setTextColor(Color.WHITE)
            setPadding(0, dp(12), 0, dp(4))
        }
        panel.addView(manualSwitch)

        val isoLabel = TextView(this).apply { text = "ISO: 400"; setTextColor(Color.WHITE) }
        panel.addView(isoLabel)
        val isoSeek = SeekBar(this).apply {
            max = 6400
            progress = 400
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val v = progress.coerceAtLeast(50)
                    isoLabel.text = "ISO: $v"
                    controller.iso = v
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        panel.addView(isoSeek)

        val shutterLabel = TextView(this).apply { text = "Shutter: 1/100 s"; setTextColor(Color.WHITE) }
        panel.addView(shutterLabel)
        val shutterSeek = SeekBar(this).apply {
            max = 100
            progress = 35
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val ns = (1_000_000_000L / (progress.coerceAtLeast(1) * 5L)).coerceAtLeast(100_000L)
                    controller.exposureNs = ns
                    shutterLabel.text = "Shutter: 1/${(1_000_000_000L / ns)} s"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        panel.addView(shutterSeek)

        manualSwitch.setOnCheckedChangeListener { _, checked -> controller.manualExposure = checked }

        val capture = Button(this).apply {
            text = "●  CHỤP ẢNH"
            textSize = 16f
            setOnClickListener { controller.capture(rawEnabled) }
        }
        val captureParams = LinearLayout.LayoutParams(-1, dp(58)).apply { topMargin = dp(20) }
        panel.addView(capture, captureParams)

        val refresh = Button(this).apply {
            text = "THÔNG TIN THIẾT BỊ"
            setOnClickListener { showCapabilities() }
        }
        panel.addView(refresh, LinearLayout.LayoutParams(-1, dp(48)))

        setContentView(root)
        controller = CameraController(this, texture) { msg -> runOnUiThread { status.text = msg } }
        showCapabilities()
        controller.open()
    }

    private fun showCapabilities() {
        val cameras = DeviceCapabilities.discover(this)
        info.text = cameras.joinToString("\n\n") { c ->
            "${c.label} · ${c.hardwareLevel}\nRAW: ${if (c.rawSupported) "Yes" else "No"} · Manual: ${if (c.manualSensor) "Yes" else "No"}\nJPEG: ${c.jpegSizes.maxByOrNull { it.width * it.height } ?: "N/A"}"
        }.ifBlank { "Không tìm thấy camera" }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        if (::controller.isInitialized) controller.close()
        super.onDestroy()
    }
}
