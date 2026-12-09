package com.example.remote

import android.content.Intent
import android.os.Bundle
import android.view.View
import com.example.remote.engine.NeedleInstaller
import com.example.remote.ui.AppPermissions
import com.example.remote.ui.AssistActivity
import com.example.remote.ui.PromptActivity
import com.example.remote.ui.SettingsActivity

/** The full Command Mode & Quick Actions screen, opened from the launcher. */
class MainActivity : PromptActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        bindPromptViews()

        findViewById<View>(R.id.btnVoiceOverlay).setOnClickListener {
            startActivity(Intent(this, AssistActivity::class.java))
        }
        findViewById<View>(R.id.btnSettings).setOnClickListener { openAppSettings() }
        findViewById<View>(R.id.tvBanner).setOnClickListener { openAppSettings() }

        val quickTiles = mapOf(
            R.id.tileAlarm to R.string.tile_alarm_cmd,
            R.id.tileVolume to R.string.tile_volume_cmd,
            R.id.tileApp to R.string.tile_app_cmd,
            R.id.tilePhoto to R.string.tile_photo_cmd,
            R.id.tileCaptures to R.string.tile_captures_cmd,
            R.id.tileSearch to R.string.tile_search_cmd
        )
        for ((viewId, cmdRes) in quickTiles) {
            findViewById<View>(viewId).setOnClickListener {
                submit(getString(cmdRes))
            }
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
