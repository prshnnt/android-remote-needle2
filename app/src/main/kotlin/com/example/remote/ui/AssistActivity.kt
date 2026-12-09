package com.example.remote.ui

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import com.example.remote.MainActivity
import com.example.remote.R
import com.example.remote.agent.ExecutionReport
import com.example.remote.service.AssistSessionHolder

/** The bottom pop-up shown over other apps by the assistant gesture. Listens as soon as it opens. */
class AssistActivity : PromptActivity() {

    private var listenOnFocus = false
    private var micDialog: AlertDialog? = null
    private var micDialogText: TextView? = null
    private val dismiss = Runnable { finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Toast.makeText(this,"assistant",1000).show()
        setContentView(R.layout.activity_assist)
        bindPromptViews()

        findViewById<View>(R.id.scrim).setOnClickListener { finish() }
        findViewById<View>(R.id.btnClose).setOnClickListener { finish() }
        findViewById<View>(R.id.btnExpand).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
        }
        listenOnFocus = true
    }

    /** The gesture was used again while the pop-up was open. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        window.decorView.removeCallbacks(dismiss)
        listenOnFocus = true
        if (hasWindowFocus()) {
            listenOnFocus = false
            listen()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The microphone is only available once the window is really in front.
        if (hasFocus && listenOnFocus) {
            listenOnFocus = false
            window.decorView.postDelayed({ listen() }, 120)
        }
    }

    override fun onVoiceSessionStarted() {
        if (isFinishing || isDestroyed) return
        val existing = micDialog
        if (existing != null && existing.isShowing) {
            micDialogText?.text = "Listening…"
            return
        }
        val tv = TextView(this).apply {
            text = "Listening…"
            textSize = 15f
            setTextColor(getColor(R.color.text_primary))
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad / 2)
        }
        micDialogText = tv
        micDialog = AlertDialog.Builder(this)
            .setTitle("Remote Mic")
            .setView(tv)
            .setNegativeButton("Cancel") { _, _ -> stopListening() }
            .setOnDismissListener {
                micDialog = null
                micDialogText = null
            }
            .create()
            .also { it.show() }
    }

    override fun onSpeechStatus(status: String?) {
        super.onSpeechStatus(status)
        if (status != null) {
            micDialogText?.text = status
        }
    }

    override fun onVoiceSessionFinished() {
        micDialog?.let { dialog ->
            if (dialog.isShowing) dialog.dismiss()
        }
        micDialog = null
        micDialogText = null
    }

    override fun onReport(report: ExecutionReport) {
        // Get out of the way of whatever was just opened.
        if (report.openedScreen) window.decorView.postDelayed(dismiss, 1200)
    }

    override fun onStop() {
        super.onStop()
        onVoiceSessionFinished()
        // A pop-up should not linger in the background.
        if (!isChangingConfigurations) finish()
    }

    override fun onDestroy() {
        onVoiceSessionFinished()
        window.decorView.removeCallbacks(dismiss)
        // Let Android know the assistant is done, now that the pop-up has closed.
        AssistSessionHolder.hide()
        super.onDestroy()
    }

    companion object {
        const val ACTION_ASSISTANT_WAKE = "com.example.remote.ASSISTANT_WAKE"
    }
}
