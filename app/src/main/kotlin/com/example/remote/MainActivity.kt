package com.example.remote

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import com.example.remote.engine.NeedleInstaller
import com.example.remote.ui.AppPermissions
import com.example.remote.ui.PromptActivity
import com.example.remote.ui.SettingsActivity

/** The full prompt screen, opened from the launcher. */
class MainActivity : PromptActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        bindPromptViews()

        findViewById<View>(R.id.btnSettings).setOnClickListener { openAppSettings() }
        findViewById<View>(R.id.tvBanner).setOnClickListener { openAppSettings() }
        for (id in intArrayOf(
            R.id.exampleVolume, R.id.exampleAlarm, R.id.exampleApp, R.id.exampleSearch, R.id.exampleCaptures
        )) {
            val chip = findViewById<TextView>(id)
            chip.setOnClickListener { submit(chip.text.toString()) }
        }

        if (savedInstanceState == null) {
            val missing = AppPermissions.missing(this)
            if (missing.isNotEmpty()) requestPermissions(missing, REQUEST_STARTUP)
        }
    }

    override fun onResume() {
        super.onResume()
        val ready = runtime.installer.status() is NeedleInstaller.Status.Ready
        findViewById<View>(R.id.tvBanner).visibility = if (ready) View.GONE else View.VISIBLE
    }

    private fun openAppSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private companion object {
        const val REQUEST_STARTUP = 7
    }
}
