package com.example.remote.ui

import android.app.Activity
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.example.remote.R
import com.example.remote.agent.RemoteRuntime
import com.example.remote.engine.NeedleInstaller
import com.example.remote.matching.AliasBook
import com.example.remote.mcp.McpLocalhostClient
import com.example.remote.service.AssistDiagnostics
import com.example.remote.service.DeviceControlAccessibilityService

/** Engine download, device access and both MCP directions. */
class SettingsActivity : Activity() {

    private lateinit var runtime: RemoteRuntime

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        runtime = RemoteRuntime.get(this)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnDownload).setOnClickListener { download() }
        bindVoiceSwitches()
        bindShortcuts()
        findViewById<EditText>(R.id.etMcpUrl).setText(runtime.mcpClient.endpointUrl)
        findViewById<View>(R.id.btnConnect).setOnClickListener { connectMcp() }
        findViewById<Switch>(R.id.switchServer).setOnCheckedChangeListener { _, checked -> setServer(checked) }
        findViewById<View>(R.id.btnCopy).setOnClickListener { copyServerDetails() }

        val tools = runtime.mcpClient.getCachedTools()
        findViewById<TextView>(R.id.tvMcpState).text =
            if (tools.isEmpty()) "Not connected" else "Connected: ${tools.size} tools"
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun bindVoiceSwitches() {
        findViewById<Switch>(R.id.switchVoiceInput).apply {
            isChecked = runtime.voice.inputEnabled
            setOnCheckedChangeListener { _, checked ->
                runtime.voice.inputEnabled = checked
                if (!checked) runtime.speaker.stop()
            }
        }
        findViewById<Switch>(R.id.switchSpokenReplies).apply {
            isChecked = runtime.voice.repliesEnabled
            setOnCheckedChangeListener { _, checked ->
                runtime.voice.repliesEnabled = checked
                if (!checked) runtime.speaker.stop()
            }
        }
    }

    private fun bindShortcuts() {
        val input = findViewById<EditText>(R.id.etAliases)
        val state = findViewById<TextView>(R.id.tvAliasState)
        input.setText(runtime.aliases.text)
        state.text = shortcutSummary(runtime.aliases.text)
        findViewById<View>(R.id.btnSaveAliases).setOnClickListener {
            val text = input.text.toString()
            runtime.aliases.text = text
            // Speech hints include the shortcuts, so rebuild them.
            runtime.vocabulary.invalidate()
            Thread { runtime.vocabulary.refresh() }.start()
            state.text = "Saved. " + shortcutSummary(text)
        }
    }

    private fun shortcutSummary(text: String): String {
        val saved = AliasBook.pairs(text).size
        val ignored = text.lines().count { it.isNotBlank() } - saved
        return buildString {
            append(if (saved == 1) "1 shortcut" else "$saved shortcuts")
            if (ignored > 0) append(", $ignored line(s) ignored. Write them as name = target.")
        }
    }

    private fun refresh() {
        refreshEngine()
        refreshAccess()
        refreshServer()
    }

    private fun refreshEngine() {
        val status = runtime.installer.status()
        val downloading = runtime.installer.isDownloading
        findViewById<TextView>(R.id.tvEngineState).text = when {
            downloading -> "Downloading…"
            status is NeedleInstaller.Status.Ready -> "Ready"
            status is NeedleInstaller.Status.Incompatible -> "App is incompatible: ${status.reason}"
            else -> "Not installed (about 15 MB)"
        }
        findViewById<View>(R.id.btnDownload).visibility =
            if (downloading || status is NeedleInstaller.Status.Ready) View.GONE else View.VISIBLE
    }

    private fun refreshAccess() {
        val missing = AppPermissions.missing(this)
        row(
            R.id.rowPermissions, R.string.access_permissions,
            if (missing.isEmpty()) "All allowed" else "Missing: " + missing.joinToString { AppPermissions.label(it) },
            R.string.allow
        ) {
            if (missing.isEmpty()) openAppDetails() else requestPermissions(missing, 1)
        }
        row(
            R.id.rowBrightness, R.string.access_brightness,
            if (Settings.System.canWrite(this)) "Allowed" else "Needed for brightness",
            R.string.open
        ) {
            open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        }
        row(
            R.id.rowScreenshot, R.string.access_screenshot,
            if (DeviceControlAccessibilityService.instance != null) "On" else "Off",
            R.string.open
        ) {
            open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        row(R.id.rowAssistant, R.string.access_assistant, assistantState(), R.string.open) {
            open(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
        }
        row(
            R.id.rowPopup, R.string.access_popup,
            "Opens the same pop-up the Home gesture shows. There is also a Quick Settings tile called Ask Remote.",
            R.string.open
        ) {
            startActivity(Intent(this, AssistActivity::class.java))
        }
    }

    private fun assistantState(): String {
        val head = if (isSelectedAssistant()) {
            "Remote is your assistant."
        } else {
            "Not set. Choose Remote as the digital assistant app."
        }
        return head + "\n" + AssistDiagnostics.summary(this)
    }

    private fun isSelectedAssistant(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT)
        }
        val current = Settings.Secure.getString(contentResolver, "voice_interaction_service")
        return current != null && current.startsWith(packageName)
    }

    private fun row(id: Int, title: Int, state: String, action: Int, onClick: () -> Unit) {
        val row = findViewById<View>(id)
        row.findViewById<TextView>(R.id.rowTitle).setText(title)
        row.findViewById<TextView>(R.id.rowState).text = state
        row.findViewById<TextView>(R.id.rowAction).apply {
            setText(action)
            setOnClickListener { onClick() }
        }
    }

    private fun download() {
        val progress = findViewById<ProgressBar>(R.id.progressDownload)
        progress.progress = 0
        progress.visibility = View.VISIBLE
        findViewById<View>(R.id.btnDownload).visibility = View.GONE
        findViewById<TextView>(R.id.tvEngineState).text = "Downloading…"
        Thread {
            val result = runtime.installer.download { percent ->
                runOnUiThread { progress.progress = percent }
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                progress.visibility = View.GONE
                refreshEngine()
                result.exceptionOrNull()?.let {
                    findViewById<TextView>(R.id.tvEngineState).text = "Download failed: ${it.message}"
                }
            }
        }.start()
    }

    private fun connectMcp() {
        val input = findViewById<EditText>(R.id.etMcpUrl)
        var url = input.text.toString().trim().ifEmpty { McpLocalhostClient.DEFAULT_ENDPOINT }
        if (!url.contains("://")) url = "http://$url"
        input.setText(url)
        runtime.saveMcpUrl(url)
        val state = findViewById<TextView>(R.id.tvMcpState)
        state.text = "Connecting…"
        Thread {
            val result = runtime.mcpClient.connectAndListTools()
            runOnUiThread {
                state.text = result.fold(
                    onSuccess = { tools -> "Connected: ${tools.joinToString { it.name }}" },
                    onFailure = { "Failed: ${it.message}" }
                )
            }
        }.start()
    }

    private fun setServer(run: Boolean) {
        if (run == runtime.server.isRunning) return
        if (run) {
            runtime.server.start().exceptionOrNull()?.let {
                Toast.makeText(this, "Could not start server: ${it.message}", Toast.LENGTH_LONG).show()
            }
        } else {
            runtime.server.stop()
        }
        refreshServer()
    }

    private fun refreshServer() {
        val running = runtime.server.isRunning
        findViewById<Switch>(R.id.switchServer).isChecked = running
        findViewById<TextView>(R.id.tvServerDetails).apply {
            visibility = if (running) View.VISIBLE else View.GONE
            text = serverDetails()
        }
        findViewById<View>(R.id.btnCopy).visibility = if (running) View.VISIBLE else View.GONE
    }

    private fun serverDetails(): String =
        "${runtime.server.url}\nAuthorization: Bearer ${runtime.serverToken}"

    private fun copyServerDetails() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Remote MCP", serverDetails()))
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    private fun openAppDetails() {
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }
}
