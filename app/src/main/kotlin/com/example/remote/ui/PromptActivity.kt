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
import com.example.remote.media.MediaItem
import com.example.remote.speech.SpeechInput
import com.example.remote.tools.AudioRecorderManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Behaviour shared by the full screen and the assistant pop-up: typing, speaking,
 * running prompts, confirming actions, and showing recordings and photos in the chat.
 * Layouts must contain the ids used by [bindPromptViews].
 */
abstract class PromptActivity : Activity(), SpeechInput.Listener {

    protected lateinit var runtime: RemoteRuntime
    private lateinit var speech: SpeechInput
    private lateinit var chat: ChatView
    private lateinit var cards: MediaCards
    private lateinit var etPrompt: EditText
    private lateinit var tvStatus: TextView
    private lateinit var btnMic: ImageButton
    private val worker = Executors.newSingleThreadExecutor()
    private var runningPrompts = 0
    private var listenAfterPermission = false

    /** The recording was paused so the microphone could hear a command. */
    private var voicePausedRecording = false
    private var recordingCard: RecordingCard? = null

    /** Files already shown as cards here, so history is not dumped into a new chat. */
    private val shownMedia = HashSet<String>()
    private val screenshotHook: () -> Unit = { runOnUiThread { moveTaskToBack(true) } }
    private val recorderListener: (AudioRecorderManager.State) -> Unit = { runOnUiThread { syncRecordingCard() } }
    private val mediaListener: (MediaItem) -> Unit = { item -> runOnUiThread { showNewMedia(item) } }

    /** Call after setContentView. */
    protected fun bindPromptViews() {
        runtime = RemoteRuntime.get(this)
        speech = SpeechInput(this, this)
        chat = ChatView(findViewById(R.id.scrollChat), findViewById(R.id.messages), findViewById(R.id.emptyState))
        cards = MediaCards(this, runtime.executor.capture)
        etPrompt = findViewById(R.id.etPrompt)
        tvStatus = findViewById(R.id.tvStatus)
        btnMic = findViewById(R.id.btnMic)
        runtime.mediaLog.all().forEach { shownMedia.add(it.id) }

        btnMic.setOnClickListener {
            if (speech.isListening) {
                stopListening()
            } else {
                listen()
            }
        }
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
        // Contact and app names for the recogniser; quick when already fresh.
        Thread { runtime.vocabulary.refresh() }.start()

        runtime.executor.capture.recorder.addListener(recorderListener)
        runtime.mediaLog.addListener(mediaListener)
        syncRecordingCard()
        // Anything saved while this screen was away, for example a recording stopped from the notification.
        for (item in runtime.mediaLog.all()) showNewMedia(item)
    }

    override fun onPause() {
        super.onPause()
        runtime.executor.capture.recorder.removeListener(recorderListener)
        runtime.mediaLog.removeListener(mediaListener)
    }

    override fun onStop() {
        super.onStop()
        speech.stop()
        AudioPlayback.stop()
        resumeVoicePause()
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

    protected open fun updateMicTint(listening: Boolean) {
        btnMic.imageTintList = getColorStateList(if (listening) R.color.secondary else R.color.on_surface_variant)
    }

    override fun onSpeechStatus(status: String?) {
        updateMicTint(status != null)
        showStatus(status)
        if (status == null) onVoiceSessionFinished()
    }

    override fun onSpeechText(text: String) {
        onVoiceSessionFinished()
        // The recording stays paused until the command has run, so it never records the command's side effects.
        submit(text)
    }

    override fun onSpeechError(message: String) {
        onVoiceSessionFinished()
        resumeVoicePause()
        val recording = runtime.executor.capture.recorder.state != AudioRecorderManager.State.IDLE
        chat.addError(
            if (recording) {
                "$message The microphone may be busy with the recording. Use the card's buttons or type the command."
            } else {
                message
            }
        )
    }

    protected fun listen() {
        if (isDestroyed || isFinishing || speech.isListening || !runtime.voice.inputEnabled) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            listenAfterPermission = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            return
        }
        runtime.speaker.stop()
        // Two things cannot use the microphone at once, so a recording waits while the command is heard.
        if (runtime.executor.capture.pauseForVoice()) voicePausedRecording = true
        if (!speech.start(runtime.vocabulary.hints())) {
            onVoiceSessionFinished()
            resumeVoicePause()
            chat.addError("No speech recogniser found. Install or enable the Google app.")
            return
        }
        onVoiceSessionStarted()
    }

    protected fun stopListening() {
        speech.stop()
        onVoiceSessionFinished()
        resumeVoicePause()
    }

    /** Continues a recording that was only paused to listen. A pause the user chose stays paused. */
    private fun resumeVoicePause() {
        if (!voicePausedRecording) return
        voicePausedRecording = false
        runtime.executor.capture.resumeAfterVoice()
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
                for (item in report.media) chat.addCard(cards.file(item))
                resumeVoicePause()
                onReport(report)
            }
        }
    }

    /** Shows the live recording card while a recording exists, and updates or retires it. */
    private fun syncRecordingCard() {
        if (isDestroyed) return
        val state = runtime.executor.capture.recorder.state
        var card = recordingCard
        if (state != AudioRecorderManager.State.IDLE && card == null) {
            card = cards.recording(::stopRecordingFromCard)
            recordingCard = card
            chat.addCard(card.view)
        }
        card?.render(state)
        if (state == AudioRecorderManager.State.IDLE) recordingCard = null
    }

    private fun stopRecordingFromCard() {
        Thread {
            val message = runtime.executor.capture.stopRecording()
            runOnUiThread { if (!isDestroyed) chat.addReply(message) }
        }.start()
    }

    private fun showNewMedia(item: MediaItem) {
        if (isDestroyed) return
        if (shownMedia.add(item.id)) chat.addCard(cards.file(item))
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
