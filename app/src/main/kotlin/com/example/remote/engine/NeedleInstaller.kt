package com.example.remote.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Finds, verifies and downloads the Needle engine (prefers in-process JNI over CLI exec). */
class NeedleInstaller(private val context: Context) {

    sealed class Status {
        data class Ready(val binary: File? = null, val isNative: Boolean = false) : Status()
        object Missing : Status()
        data class Incompatible(val reason: String) : Status()
    }

    val workDir: File
        get() = File(context.filesDir, "needle2").apply { mkdirs() }

    private val downloaded: File
        get() = File(workDir, "needle")

    private val downloadedModel: File
        get() = File(workDir, NeedleNative.BUNDLED_MODEL_ASSET)

    private val hasBundledModel: Boolean by lazy {
        try {
            context.assets.list("")?.contains(NeedleNative.BUNDLED_MODEL_ASSET) == true
        } catch (_: Exception) {
            false
        }
    }

    @Volatile
    private var blockedReason: String? = null

    @Volatile
    var isDownloading = false
        private set

    fun status(): Status {
        if (NeedleNative.isLibraryLoaded && (hasBundledModel || downloadedModel.exists())) {
            return Status.Ready(binary = null, isNative = true)
        }

        blockedReason?.let { return Status.Incompatible(it) }

        val bundled = File(context.applicationInfo.nativeLibraryDir, "libneedle_bin.so")
        val binary = when {
            bundled.exists() -> bundled
            else -> extractAsset() ?: downloaded.takeIf { it.exists() }
        } ?: return Status.Missing

        if (binary != bundled && !matchesDevice(binary)) {
            return Status.Incompatible("The Needle 2 binary does not match this phone's processor.")
        }
        if (!binary.canExecute()) binary.setExecutable(true, false)
        if (!binary.canExecute()) {
            return Status.Incompatible("Android will not let Needle 2 run on this phone.")
        }
        return Status.Ready(binary = binary, isNative = false)
    }

    /** Loads the bundled or downloaded .cact model into the in-process JNI engine. */
    fun ensureNativeLoaded(): String? {
        val externalFile = downloadedModel.takeIf { it.exists() }
        return NeedleNative.ensureLoaded(context, externalFile)
    }

    /** Remembers that Android refused to start the binary. */
    fun markBlocked(reason: String) {
        blockedReason = reason
    }

    /** Blocking. [onProgress] receives 0..100. */
    fun download(onProgress: (Int) -> Unit): Result<Unit> {
        synchronized(this) {
            if (isDownloading) return Result.failure(IllegalStateException("A download is already running."))
            isDownloading = true
        }
        val partial = File(workDir, "needle.part")
        return try {
            check(isOnline()) { "No internet connection." }
            val connection = (URL(downloadUrl()).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "RemoteAssistant/1.0 (Android)")
            }
            try {
                check(connection.responseCode == HttpURLConnection.HTTP_OK) {
                    "Download failed with HTTP ${connection.responseCode}."
                }
                copyWithProgress(connection, partial, onProgress)
            } finally {
                connection.disconnect()
            }
            check(matchesDevice(partial)) { "The downloaded file does not match this phone." }
            downloaded.delete()
            check(partial.renameTo(downloaded)) { "Could not save the download." }
            downloaded.setExecutable(true, false)
            blockedReason = null
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            partial.delete()
            isDownloading = false
        }
    }

    private fun copyWithProgress(connection: HttpURLConnection, target: File, onProgress: (Int) -> Unit) {
        val total = connection.contentLengthLong
        var done = 0L
        var lastPercent = -1
        connection.inputStream.use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    done += read
                    val percent = if (total > 0) (done * 100 / total).toInt() else 0
                    if (percent != lastPercent) {
                        lastPercent = percent
                        onProgress(percent)
                    }
                }
            }
        }
        check(total <= 0 || done == total) { "The download was interrupted." }
    }

    private fun downloadUrl(): String =
        "https://huggingface.co/Cactus-Compute/needle2/resolve/main/${abiFolder()}/needle"

    private fun abiFolder(): String {
        val primary = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        return when {
            primary.startsWith("armeabi") -> "android-armv7"
            primary == "riscv64" -> "android-riscv64"
            else -> "android-arm64"
        }
    }

    private fun isOnline(): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork ?: return false) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun extractAsset(): File? {
        return try {
            if (context.assets.list("")?.contains("needle") != true) return null
            val target = File(workDir, "needle-bundled")
            if (!target.exists()) {
                context.assets.open("needle").use { input ->
                    target.outputStream().use { input.copyTo(it) }
                }
            }
            target
        } catch (_: Exception) {
            null
        }
    }

    /** Checks the ELF header against the processor type. */
    private fun matchesDevice(file: File): Boolean {
        if (file.length() < 1_000_000L) return false
        val header = ByteArray(20)
        file.inputStream().use { it.read(header) }
        val isElf = header[0] == 0x7F.toByte() && header[1] == 'E'.code.toByte() &&
            header[2] == 'L'.code.toByte() && header[3] == 'F'.code.toByte()
        val machine = ((header[19].toInt() and 0xFF) shl 8) or (header[18].toInt() and 0xFF)
        val expected = when (abiFolder()) {
            "android-armv7" -> 0x28
            "android-riscv64" -> 0xF3
            else -> 0xB7
        }
        return isElf && machine == expected
    }
}
