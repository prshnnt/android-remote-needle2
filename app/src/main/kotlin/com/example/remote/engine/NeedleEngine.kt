package com.example.remote.engine

import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Runs one prompt through Needle (in-process JNI preferred, CLI fallback). */
class NeedleEngine(val installer: NeedleInstaller) {

    /** Blocking; call from a background thread. One at a time: both screens share the work files. */
    @Synchronized
    fun infer(prompt: String, tools: JSONArray): NeedleResult {
        val ready = when (val status = installer.status()) {
            is NeedleInstaller.Status.Ready -> status
            is NeedleInstaller.Status.Incompatible -> return NeedleResult(error = "App is incompatible: ${status.reason}")
            NeedleInstaller.Status.Missing ->
                return NeedleResult(error = "Needle 2 is not installed. Open Settings and download it.")
        }

        val rawOutput = if (ready.isNative) {
            val loadError = installer.ensureNativeLoaded()
            if (loadError != null) {
                return NeedleResult(error = "Could not load Needle model: $loadError")
            }
            val toolIndexPath = File(installer.workDir, "tools.idx").absolutePath
            NeedleNative.infer(
                systemPrompt = systemFacts(),
                toolsJson = tools.toString(),
                toolIndexPath = toolIndexPath,
                prompt = prompt
            )
        } else {
            val binary = ready.binary
                ?: return NeedleResult(error = "Needle binary is missing.")
            try {
                run(binary, prompt, tools)
            } catch (e: IOException) {
                return NeedleResult(error = "Could not run Needle 2: ${e.message}")
            }
        }

        val result = NeedleParser.parse(rawOutput)

        return if (result.functionCalls.isNotEmpty() && result.confidence < MIN_CONFIDENCE) {
            result.copy(functionCalls = emptyList(), reasoning = "I'm not sure what you meant. Please rephrase.")
        } else {
            result
        }
    }

    private fun run(binary: File, prompt: String, tools: JSONArray): String {
        val dir = installer.workDir
        val toolsFile = File(dir, "tools.json").apply { writeText(tools.toString()) }
        val systemFile = File(dir, "system.txt").apply { writeText(systemFacts()) }
        val outputFile = File(dir, "output.txt")

        // Output goes to a file so a chatty process can never block on a full pipe.
        val builder = ProcessBuilder(
            binary.absolutePath,
            "--tools", toolsFile.absolutePath,
            "--system", systemFile.absolutePath,
            "--tool-index", File(dir, "tools.idx").absolutePath,
            "--prompt", prompt
        ).directory(dir).redirectErrorStream(true).redirectOutput(outputFile)

        val process = try {
            builder.start()
        } catch (e: IOException) {
            installer.markBlocked("Android blocked Needle 2 from running.")
            throw e
        }
        if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            throw IOException("it took longer than $TIMEOUT_SECONDS seconds")
        }
        val output = outputFile.readText()
        if (process.exitValue() != 0 && !output.contains("{")) {
            throw IOException("exit code ${process.exitValue()}")
        }
        return output
    }

    private fun systemFacts(): String {
        val date = SimpleDateFormat("yyyy-MM-dd EEE HH:mm", Locale.US).format(Date())
        return "date: $date; locale: ${Locale.getDefault().toLanguageTag()}; device: phone; assistant: Remote"
    }

    private companion object {
        const val MIN_CONFIDENCE = 0.5
        const val TIMEOUT_SECONDS = 20L
    }
}
