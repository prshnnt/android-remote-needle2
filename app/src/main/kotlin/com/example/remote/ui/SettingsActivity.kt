package com.example.remote.ui

import android.app.Activity
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.example.remote.R
import com.example.remote.agent.RemoteRuntime
import com.example.remote.engine.NeedleInstaller
import com.example.remote.matching.AliasBook
import com.example.remote.mcp.McpLocalhostClient
import com.example.remote.media.ActivityEntry
import com.example.remote.service.AssistDiagnostics
import com.example.remote.service.DeviceControlAccessibilityService

/** Permissions, voice toggles, live Activity History, Needle engine, and MCP controls. */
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
            if (tools.isEmpty()) "Not connected" else "Connected · ${tools.size} tools"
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
        val voiceState = findViewById<TextView>(R.id.tvVoiceInputState)
        findViewById<Switch>(R.id.switchVoiceInput).apply {
            isChecked = runtime.voice.inputEnabled
            updateVoiceInputLabel(voiceState, isChecked)
            setOnCheckedChangeListener { _, checked ->
                runtime.voice.inputEnabled = checked
                updateVoiceInputLabel(voiceState, checked)
                if (!checked) runtime.speaker.stop()
            }
        }

        val repliesState = findViewById<TextView>(R.id.tvSpokenRepliesState)
        findViewById<Switch>(R.id.switchSpokenReplies).apply {
            isChecked = runtime.voice.repliesEnabled
            updateSpokenRepliesLabel(repliesState, isChecked)
            setOnCheckedChangeListener { _, checked ->
                runtime.voice.repliesEnabled = checked
                updateSpokenRepliesLabel(repliesState, checked)
                if (!checked) runtime.speaker.stop()
            }
        }
    }

    private fun updateVoiceInputLabel(label: TextView, enabled: Boolean) {
        label.text = if (enabled) "Allowed · Ambient voice" else "Disabled · Voice off"
        label.setTextColor(getColor(if (enabled) R.color.secondary else R.color.on_surface_variant))
    }

    private fun updateSpokenRepliesLabel(label: TextView, enabled: Boolean) {
        label.text = if (enabled) "Enabled · Spoken responses" else "Muted · Text only"
        label.setTextColor(getColor(if (enabled) R.color.secondary else R.color.on_surface_variant))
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
            state.text = "Saved · " + shortcutSummary(text)
        }
    }

    private fun shortcutSummary(text: String): String {
        val saved = AliasBook.pairs(text).size
        val ignored = text.lines().count { it.isNotBlank() } - saved
        return buildString {
            append(if (saved == 1) "1 shortcut" else "$saved shortcuts")
            if (ignored > 0) append(", $ignored line(s) ignored (use name = target)")
        }
    }

    private fun refresh() {
        refreshEngine()
        refreshAccess()
        refreshHistory()
        refreshServer()
    }

    private fun refreshEngine() {
        val status = runtime.installer.status()
        val downloading = runtime.installer.isDownloading
        val stateTv = findViewById<TextView>(R.id.tvEngineState)
        val badgeTv = findViewById<TextView>(R.id.tvEngineBadge)

        when {
            downloading -> {
                stateTv.text = "Downloading…"
                badgeTv.visibility = View.GONE
            }
            status is NeedleInstaller.Status.Ready -> {
                stateTv.text = if (status.isNative) "In-process JNI · Zero-copy" else "Bundled CLI binary"
                stateTv.setTextColor(getColor(R.color.secondary))
                badgeTv.visibility = View.VISIBLE
                badgeTv.text = "Ready"
                badgeTv.setBackgroundResource(R.drawable.bg_badge_success)
                badgeTv.setTextColor(getColor(R.color.on_secondary_container))
            }
            status is NeedleInstaller.Status.Incompatible -> {
                stateTv.text = status.reason
                stateTv.setTextColor(getColor(R.color.error))
                badgeTv.visibility = View.VISIBLE
                badgeTv.text = "Blocked"
                badgeTv.setBackgroundResource(R.drawable.bg_badge_error)
                badgeTv.setTextColor(getColor(R.color.on_error))
            }
            else -> {
                stateTv.text = "Not installed (about 15 MB)"
                stateTv.setTextColor(getColor(R.color.on_surface_variant))
                badgeTv.visibility = View.GONE
            }
        }
        findViewById<View>(R.id.btnDownload).visibility =
            if (downloading || status is NeedleInstaller.Status.Ready) View.GONE else View.VISIBLE
    }

    private fun refreshAccess() {
        val missing = AppPermissions.missing(this)
        val permGranted = missing.isEmpty()
        row(
            id = R.id.rowPermissions,
            iconRes = R.drawable.ic_camera,
            title = R.string.access_permissions,
            state = if (permGranted) "Allowed · Camera, Contacts & Phone" else "Missing · " + missing.joinToString { AppPermissions.label(it) },
            isAllowed = permGranted,
            action = R.string.allow
        ) {
            if (permGranted) openAppDetails() else requestPermissions(missing, 1)
        }

        val canWrite = Settings.System.canWrite(this)
        row(
            id = R.id.rowBrightness,
            iconRes = R.drawable.ic_settings,
            title = R.string.access_brightness,
            state = if (canWrite) "Allowed · System brightness" else "Needed for brightness control",
            isAllowed = canWrite,
            action = R.string.open
        ) {
            open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        }

        val a11yOn = DeviceControlAccessibilityService.instance != null
        row(
            id = R.id.rowScreenshot,
            iconRes = R.drawable.ic_open_in_new,
            title = R.string.access_screenshot,
            state = if (a11yOn) "Allowed · Screen capture active" else "Off · Enable accessibility service",
            isAllowed = a11yOn,
            action = R.string.open
        ) {
            open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        val isDefaultAssist = isSelectedAssistant()
        row(
            id = R.id.rowAssistant,
            iconRes = R.drawable.ic_check_circle,
            title = R.string.access_assistant,
            state = assistantState(isDefaultAssist),
            isAllowed = isDefaultAssist,
            action = R.string.open
        ) {
            open(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
        }

        row(
            id = R.id.rowPopup,
            iconRes = R.drawable.ic_mic,
            title = R.string.access_popup,
            state = "Launch ambient voice overlay",
            isAllowed = true,
            action = R.string.open
        ) {
            startActivity(Intent(this, AssistActivity::class.java))
        }
    }

    private fun assistantState(selected: Boolean): String {
        val head = if (selected) {
            "Allowed · Active digital assistant"
        } else {
            "Not set · Choose Remote as assistant"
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

    private fun row(
        id: Int,
        iconRes: Int,
        title: Int,
        state: String,
        isAllowed: Boolean,
        action: Int,
        onClick: () -> Unit
    ) {
        val row = findViewById<View>(id)
        row.findViewById<ImageView>(R.id.rowIcon).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(
                getColor(if (isAllowed) R.color.primary else R.color.on_surface_variant)
            )
        }
        row.findViewById<TextView>(R.id.rowTitle).setText(title)
        row.findViewById<TextView>(R.id.rowState).apply {
            text = state
            setTextColor(getColor(if (isAllowed) R.color.secondary else R.color.on_surface_variant))
        }
        row.findViewById<TextView>(R.id.rowAction).apply {
            setText(action)
            setOnClickListener { onClick() }
        }
    }

    private fun refreshHistory() {
        val entries = runtime.activityLog.recent(10)
        val total = runtime.activityLog.count()
        findViewById<TextView>(R.id.tvHistoryCount).text =
            if (total == 1) "1 execution" else "$total executions"

        val emptyTv = findViewById<View>(R.id.tvNoHistory)
        val container = findViewById<LinearLayout>(R.id.historyContainer)
        container.removeAllViews()

        if (entries.isEmpty()) {
            emptyTv.visibility = View.VISIBLE
            container.visibility = View.GONE
            return
        }

        emptyTv.visibility = View.GONE
        container.visibility = View.VISIBLE
        for (entry in entries) {
            container.addView(buildHistoryCard(entry))
        }
    }

    private fun buildHistoryCard(entry: ActivityEntry): View {
        val dp = resources.displayMetrics.density
        fun px(value: Int) = (value * dp).toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_bubble_reply)
            setPadding(px(16), px(16), px(16), px(16))
        }

        val iconView = ImageView(this).apply {
            setBackgroundResource(R.drawable.bg_circle_icon_high)
            setImageResource(iconForTool(entry.toolName))
            imageTintList = ColorStateList.valueOf(
                getColor(if (entry.isSuccess) R.color.primary else R.color.error)
            )
            setPadding(px(10), px(10), px(10), px(10))
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        card.addView(iconView, LinearLayout.LayoutParams(px(40), px(40)))

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        textCol.addView(TextView(this).apply {
            text = entry.title
            setTextAppearance(R.style.TextAppearance_App_TitleMd)
            maxLines = 1
        })
        val timeText = DateUtils.formatDateTime(
            this,
            entry.createdAt,
            DateUtils.FORMAT_SHOW_TIME
        )
        val detailSnippet = entry.detail.replace('\n', ' ').trim().take(48)
        textCol.addView(TextView(this).apply {
            text = if (detailSnippet.isNotEmpty()) "$timeText · $detailSnippet" else timeText
            setTextAppearance(R.style.TextAppearance_App_MonoSm)
            maxLines = 1
        })
        val colLp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = px(12)
            marginEnd = px(8)
        }
        card.addView(textCol, colLp)

        val badge = TextView(this).apply {
            text = entry.status
            setTextAppearance(R.style.TextAppearance_App_LabelSm)
            setPadding(px(12), px(4), px(12), px(4))
            if (entry.isSuccess) {
                setBackgroundResource(R.drawable.bg_badge_success)
                setTextColor(getColor(R.color.on_secondary_container))
            } else {
                setBackgroundResource(R.drawable.bg_badge_error)
                setTextColor(getColor(R.color.on_error))
            }
        }
        card.addView(badge)

        return card.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = px(12) }
        }
    }

    private fun iconForTool(toolName: String): Int = when (toolName) {
        "set_alarm", "set_timer" -> R.drawable.ic_alarm
        "set_volume" -> R.drawable.ic_volume
        "take_photo" -> R.drawable.ic_camera
        "record_audio" -> R.drawable.ic_mic
        "web_search" -> R.drawable.ic_search
        "take_screenshot", "open_app", "open_gemini", "open_settings" -> R.drawable.ic_open_in_new
        else -> R.drawable.ic_check_circle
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
                    onSuccess = { tools -> "Connected · ${tools.joinToString { it.name }}" },
                    onFailure = { "Failed · ${it.message}" }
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
