package com.example.remote.engine

import android.content.Context
import android.content.res.AssetManager
import java.io.File

/**
 * In-process JNI bridge to Cactus/Needle (libcactus.a).
 * Runs inference inside the app process without calling execve(), avoiding Android's W^X / SELinux exec blocks.
 */
object NeedleNative {

    const val BUNDLED_MODEL_ASSET = "needle3.cact"
    private const val DEFAULT_MAX_NEW_TOKENS = 512

    val isLibraryLoaded: Boolean
    val libraryLoadError: String?

    @Volatile
    private var modelLoaded = false

    init {
        var loaded = false
        var error: String? = null
        try {
            System.loadLibrary("needle_jni")
            loaded = true
        } catch (t: UnsatisfiedLinkError) {
            error = t.message ?: "Could not load libneedle_jni.so"
        }
        isLibraryLoaded = loaded
        libraryLoadError = error
    }

    /** Blocking; call from a background thread. Returns null on success or an error message. */
    @Synchronized
    fun ensureLoaded(context: Context, externalModelFile: File? = null): String? {
        if (!isLibraryLoaded) {
            return libraryLoadError ?: "Native Needle library is not loaded."
        }
        if (modelLoaded) return null

        val err = if (externalModelFile != null && externalModelFile.isFile && externalModelFile.length() > 0L) {
            nativeLoadFromFile(externalModelFile.absolutePath)
        } else {
            nativeLoadFromAsset(context.assets, BUNDLED_MODEL_ASSET)
        }

        if (err == null) {
            modelLoaded = true
        }
        return err
    }

    /** Blocking; call from a background thread after [ensureLoaded] succeeds. */
    fun infer(
        systemPrompt: String,
        toolsJson: String,
        toolIndexPath: String,
        prompt: String,
        maxNewTokens: Int = DEFAULT_MAX_NEW_TOKENS
    ): String = nativeInfer(systemPrompt, toolsJson, toolIndexPath, prompt, maxNewTokens)

    private external fun nativeLoadFromAsset(assetManager: AssetManager, assetName: String): String?
    private external fun nativeLoadFromFile(path: String): String?
    private external fun nativeInfer(
        systemPrompt: String,
        toolsJson: String,
        toolIndexPath: String,
        prompt: String,
        maxNewTokens: Int
    ): String
}
