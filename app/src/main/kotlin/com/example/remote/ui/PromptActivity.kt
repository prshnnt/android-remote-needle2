package com.example.remote.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import com.example.remote.R
import com.example.remote.agent.ExecutionReport
import com.example.remote.agent.RemoteRuntime
import com.example.remote.speech.SpeechInput
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Behaviour shared by the full screen and the assistant pop-up: typing, speaking,
 * running prompts and confirming actions. Layouts must contain the ids used by [bindPromptViews].
 */
abstract class PromptActivity : Activity(), SpeechInput.Listener {

    protected lateinit var runtime: RemoteRuntime
    private lateinit var speech: SpeechInput
    private lateinit var chat: ChatView
    private lateinit var etPrompt: EditText
    private lateinit var tvStatus: TextView
    private lateinit var btnMic: ImageButton
    private val worker = Executors.newSingleThreadExecutor()
    private var runningPrompts = 0
    private var listenAfterPermission = false
    private val screenshotHook: () -> Unit = { runOnUiThread { moveTaskToBack(true) } }

    /** Call after setContentView. */
    protected fun bindPromptViews() {
        runtime = RemoteRuntime.get(this)
        speech = SpeechInput(this, this)
        chat = ChatView(findViewById(R.id.scrollChat), findViewById(R.id.messages), findViewById(R.id.emptyState))
        etPrompt = findViewById(R.id.etPrompt)
        tvStatus = findViewById(R.id.tvStatus)
        btnMic = findViewById(R.id.btnMic)

        btnMic.setOnClickListener { if (speech.isListening) speech.stop() else listen() }
        findViewById<View>(R.id.btnSend).setOnClickListener { submitTyped() }
        etPrompt.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitTyped()
                true
            } else {
                false
            }
        }
    }

    /** Called on the main thread after a reply has been shown. */
    protected open fun onReport(report: ExecutionReport) {}

    /** Hook for showing a dedicated listening dialog when speech input starts. */
    protected open fun onVoiceSessionStarted() {}

    /** Hook for updating or closing the listening dialog when speech input finishes. */
    protected open fun onVoiceSessionFinished() {}

    override fun onResume() {
        super.onResume()
        runtime.executor.capture.beforeScreenshot = screenshotHook
        btnMic.visibility = if (runtime.voice.inputEnabled) View.VISIBLE else View.GONE
    }

    override fun onStop() {
        super.onStop()
        speech.stop()
    }

    override fun onDestroy() {
        // Another screen may have registered since; only remove our own hook.
        if (runtime.executor.capture.beforeScreenshot === screenshotHook) {
            runtime.executor.capture.beforeScreenshot = null
        }
        speech.stop()
        worker.shutdown()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val denied = permissions.filterIndexed { i, _ ->
            grantResults.getOrNull(i) != PackageManager.PERMISSION_GRANTED
        }
        if (denied.isNotEmpty()) {
            chat.addError("Not allowed: " + denied.joinToString { AppPermissions.label(it) })
        }
        if (requestCode == REQUEST_MIC && listenAfterPermission) {
            listenAfterPermission = false
            if (Manifest.permission.RECORD_AUDIO !in denied) listen()
        }
    }

    override fun onSpeechStatus(status: String?) {
        btnMic.imageTintList = getColorStateList(if (status == null) R.color.text_primary else R.color.accent)
        showStatus(status)
        if (status == null) onVoiceSessionFinished()
    }

    override fun onSpeechText(text: String) {
        onVoiceSessionFinished()
        submit(text)
    }

    override fun onSpeechError(message: String) {
        onVoiceSessionFinished()
        chat.addError(message)
    }

    protected fun listen() {
        if (isDestroyed || isFinishing || speech.isListening || !runtime.voice.inputEnabled) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            listenAfterPermission = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            return
        }
        runtime.speaker.stop()
        if (!speech.start()) {
            onVoiceSessionFinished()
            chat.addError("No speech recogniser found. Install or enable the Google app.")
            return
        }
        onVoiceSessionStarted()
    }

    protected fun stopListening() {
        speech.stop()
        onVoiceSessionFinished()
    }

    private fun submitTyped() {
        val text = etPrompt.text.toString().trim()
        if (text.isEmpty()) return
        etPrompt.setText("")
        speech.stop()
        submit(text)
    }

    protected fun submit(prompt: String) {
        chat.addUser(prompt)
        runningPrompts++
        showStatus(null)
        worker.execute {
            val report = try {
                runtime.controller.handlePrompt(prompt) { question -> confirm(question) }
            } catch (e: Exception) {
                ExecutionReport("Error: ${e.message}", isError = true)
            }
            if (!report.isError && runtime.voice.repliesEnabled) runtime.speaker.speak(report.message)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                runningPrompts--
                showStatus(null)
                if (report.isError) chat.addError(report.message) else chat.addReply(report.message)
                onReport(report)
            }
        }
    }

    private fun showStatus(speechStatus: String?) {
        val text = speechStatus ?: if (runningPrompts > 0) "Working…" else null
        tvStatus.text = text
        tvStatus.visibility = if (text == null) View.GONE else View.VISIBLE
    }

    /** Blocks the worker thread until the user answers; no answer means no. */
    private fun confirm(question: String): Boolean {
        val latch = CountDownLatch(1)
        var allowed = false
        var dialog: AlertDialog? = null
        runOnUiThread {
            if (isFinishing || isDestroyed) {
                latch.countDown()
            } else {
                dialog = AlertDialog.Builder(this)
                    .setTitle("Confirm")
                    .setMessage(question)
                    .setPositiveButton("Yes") { _, _ -> allowed = true }
                    .setNegativeButton("No", null)
                    .setOnDismissListener { latch.countDown() }
                    .show()
            }
        }
        // Close an unanswered dialog so a late tap cannot look like it worked.
        if (!latch.await(60, TimeUnit.SECONDS)) runOnUiThread { dialog?.dismiss() }
        return allowed
    }

    private companion object {
        const val REQUEST_MIC = 8
    }
}
