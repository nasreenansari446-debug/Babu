package com.espos.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import com.espos.desktop.BootScreenView
import com.espos.desktop.DesktopActivity

class MainActivity : AppCompatActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var launched = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val boot = BootScreenView(this, "Initializing ESP OS 1.0...")
        setContentView(boot)

        handler.postDelayed({
            if (!launched && !isFinishing) {
                launched = true
                startActivity(Intent(this, DesktopActivity::class.java))
                finish()
            }
        }, 1200L)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
