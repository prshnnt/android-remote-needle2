package com.example.remote.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager

/** The runtime permissions the device tools use. */
object AppPermissions {

    private val labels = linkedMapOf(
        Manifest.permission.RECORD_AUDIO to "Microphone",
        Manifest.permission.CAMERA to "Camera",
        Manifest.permission.CALL_PHONE to "Phone",
        Manifest.permission.SEND_SMS to "SMS",
        Manifest.permission.READ_CONTACTS to "Contacts"
    )

    fun missing(context: Context): Array<String> = labels.keys
        .filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        .toTypedArray()

    fun label(permission: String): String = labels[permission] ?: permission
}
