package com.eshan.swiminatorbot

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var tvPermStatus: TextView
    private lateinit var tvCalibStatus: TextView
    private lateinit var etStartStep: EditText
    private lateinit var etTakeProfit: EditText
    private lateinit var etStopLoss: EditText
    private lateinit var cbDryRun: CheckBox

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            startBotService(result.resultCode, result.data!!)
        } else {
            Toast.makeText(this, "Screen capture permission is required!", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvPermStatus = findViewById(R.id.tvPermStatus)
        tvCalibStatus = findViewById(R.id.tvCalibStatus)
        etStartStep = findViewById(R.id.etStartStep)
        etTakeProfit = findViewById(R.id.etTakeProfit)
        etStopLoss = findViewById(R.id.etStopLoss)
        cbDryRun = findViewById(R.id.cbDryRun)

        findViewById<Button>(R.id.btnOverlayPerm).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } else {
                Toast.makeText(this, "Overlay permission already granted!", Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<Button>(R.id.btnAccessibilityPerm).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnLaunchOverlay).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Grant Floating Overlay permission first!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (BotAccessibilityService.instance == null && !cbDryRun.isChecked) {
                Toast.makeText(this, "Enable Accessibility Auto-Tap Service first!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val mpManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            screenCaptureLauncher.launch(mpManager.createScreenCaptureIntent())
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatusLabels()
    }

    private fun updateStatusLabels() {
        val overlayOk = Settings.canDrawOverlays(this)
        val accOk = BotAccessibilityService.instance != null
        tvPermStatus.text = "Overlay: ${if (overlayOk) "GRANTED" else "MISSING"}  |  Auto-Tap Service: ${if (accOk) "ENABLED" else "DISABLED"}"

        val savedBoxes = CalibrationStore.load(this)
        tvCalibStatus.text = if (savedBoxes != null) {
            "Calibration: Saved (4 boxes ready)"
        } else {
            "Calibration: Not calibrated yet (Tap CALIBRATE on floating bar)"
        }
    }

    private fun startBotService(resultCode: Int, data: Intent) {
        val step = etStartStep.text.toString().toIntOrNull()?.coerceIn(1, 33) ?: 1
        val tp = etTakeProfit.text.toString().toDoubleOrNull() ?: Double.NaN
        val sl = etStopLoss.text.toString().toDoubleOrNull() ?: Double.NaN

        val serviceIntent = Intent(this, BotForegroundService::class.java).apply {
            putExtra(BotForegroundService.EXTRA_RESULT_CODE, resultCode)
            putExtra(BotForegroundService.EXTRA_RESULT_DATA, data)
            putExtra(BotForegroundService.EXTRA_START_STEP, step)
            putExtra(BotForegroundService.EXTRA_TAKE_PROFIT, tp)
            putExtra(BotForegroundService.EXTRA_STOP_LOSS, sl)
            putExtra(BotForegroundService.EXTRA_DRY_RUN, cbDryRun.isChecked)
        }
        ContextCompat.startForegroundService(this, serviceIntent)
        Toast.makeText(this, "Floating controller launched! Open Chrome now.", Toast.LENGTH_LONG).show()
    }
}
