@file:Suppress("DEPRECATION")

package com.example.remote.tools

import android.content.ContentValues
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.Camera
import android.os.Build
import android.provider.MediaStore
import com.example.remote.media.MediaItem
import com.example.remote.media.MediaLog
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Takes a still photo without opening a camera app. Uses the legacy Camera API,
 * which needs no preview view. Call from a background thread.
 */
object PhotoCapture {

    fun capture(context: Context, front: Boolean, log: MediaLog): String {
        var camera: Camera? = null
        var texture: SurfaceTexture? = null
        return try {
            val wanted = if (front) Camera.CameraInfo.CAMERA_FACING_FRONT else Camera.CameraInfo.CAMERA_FACING_BACK
            val info = Camera.CameraInfo()
            var id = -1
            for (i in 0 until Camera.getNumberOfCameras()) {
                Camera.getCameraInfo(i, info)
                if (info.facing == wanted) {
                    id = i
                    break
                }
            }
            if (id < 0) return "No ${if (front) "front" else "back"} camera found."

            camera = Camera.open(id)
            texture = SurfaceTexture(10)
            camera.setPreviewTexture(texture)
            val params = camera.parameters
            val largest = params.supportedPictureSizes.maxByOrNull { it.width.toLong() * it.height }
            if (largest != null) params.setPictureSize(largest.width, largest.height)
            params.setRotation(info.orientation)
            camera.parameters = params
            camera.startPreview()
            Thread.sleep(1200) // let exposure and focus settle

            val latch = CountDownLatch(1)
            var jpeg: ByteArray? = null
            camera.takePicture(null, null, Camera.PictureCallback { data, _ ->
                jpeg = data
                latch.countDown()
            })
            latch.await(8, TimeUnit.SECONDS)
            val bytes = jpeg ?: return "The camera did not return a picture."
            save(context, bytes, log)
        } catch (e: Exception) {
            "Could not take a photo: ${e.message}"
        } finally {
            try {
                camera?.release()
            } catch (_: Exception) {
            }
            texture?.release()
        }
    }

    private fun save(context: Context, bytes: ByteArray, log: MediaLog): String {
        val name = "remote_${System.currentTimeMillis()}.jpg"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Remote")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return "Could not save the photo."
            try {
                val stream = resolver.openOutputStream(uri) ?: throw IllegalStateException("No output stream")
                stream.use { it.write(bytes) }
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                return "Could not save the photo: ${e.message}"
            }
            log.add(
                MediaItem(
                    id = UUID.randomUUID().toString(),
                    kind = MediaItem.Kind.PHOTO,
                    name = name,
                    uri = uri.toString(),
                    createdAt = System.currentTimeMillis()
                )
            )
            return "Photo saved to Pictures/Remote."
        }
        val file = File(context.getExternalFilesDir(null) ?: context.filesDir, name)
        file.writeBytes(bytes)
        log.add(
            MediaItem(
                id = UUID.randomUUID().toString(),
                kind = MediaItem.Kind.PHOTO,
                name = name,
                uri = "",
                createdAt = System.currentTimeMillis(),
                path = file.absolutePath
            )
        )
        return "Photo saved to ${file.absolutePath}."
    }
}
