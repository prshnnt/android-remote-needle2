package com.example.remote.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.ImageButton
import android.widget.TextView
import com.example.remote.MainActivity
import com.example.remote.R
import com.example.remote.agent.ExecutionReport
import com.example.remote.service.AssistSessionHolder
import com.example.remote.tools.ToolCatalog

/**
 * Full-screen Voice Assistant Overlay with organic pulsing orb, ambient status pill,
 * live spoken transcript headline, floating execution cards, and minimal bottom voice dock.
 */
class AssistActivity : PromptActivity() {

    private var listenOnFocus = false
    private lateinit var voiceOrb: VoiceOrbView
    private lateinit var listeningDot: View
    private lateinit var listeningStatus: TextView
    private lateinit var tvSpokenTranscript: TextView
    private lateinit var btnMicDock: ImageButton
    private lateinit var overlayInputBar: View
    private val dismiss = Runnable { finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_assist)
        bindPromptViews()

        voiceOrb = findViewById(R.id.voiceOrb)
        listeningDot = findViewById(R.id.listeningDot)
        listeningStatus = findViewById(R.id.listeningStatus)
        tvSpokenTranscript = findViewById(R.id.tvSpokenTranscript)
        btnMicDock = findViewById(R.id.btnMic)
        overlayInputBar = findViewById(R.id.overlayInputBar)

        val totalTools = ToolCatalog.withMcp(runtime.mcpClient.getCachedTools()).length()
        findViewById<TextView>(R.id.tvToolCount).text = getString(R.string.tools_count_fmt, totalTools)

        findViewById<View>(R.id.scrim).setOnClickListener { finish() }
        findViewById<View>(R.id.btnClose).setOnClickListener { finish() }
        findViewById<View>(R.id.btnExpand).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
        }
        findViewById<View>(R.id.btnToggleKeyboard).setOnClickListener {
            toggleKeyboardInput()
        }

        setListeningVisualState(active = true)
        listenOnFocus = true
    }

    private fun toggleKeyboardInput() {
        val show = overlayInputBar.visibility != View.VISIBLE
        overlayInputBar.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            stopListening()
            val et = findViewById<View>(R.id.etPrompt)
            et.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun setListeningVisualState(active: Boolean) {
        voiceOrb.setPaused(!active)
        listeningStatus.text = getString(if (active) R.string.ambient_listening else R.string.listening_paused)
        listeningDot.setBackgroundResource(if (active) R.drawable.bg_dot_slate else R.drawable.bg_dot_outline)
        btnMicDock.setImageResource(if (active) R.drawable.ic_mic else R.drawable.ic_mic_off)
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
        setListeningVisualState(active = true)
    }

    override fun updateMicTint(listening: Boolean) {
        btnMicDock.imageTintList = getColorStateList(R.color.on_primary)
    }

    override fun onSpeechStatus(status: String?) {
        super.onSpeechStatus(status)
        if (status != null) {
            listeningStatus.text = status
            setListeningVisualState(active = true)
        } else {
            setListeningVisualState(active = false)
        }
    }

    override fun onSpeechText(text: String) {
        tvSpokenTranscript.text = text
        super.onSpeechText(text)
    }

    override fun onVoiceSessionFinished() {
        setListeningVisualState(active = false)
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
