package com.example.remote.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.util.concurrent.atomic.AtomicInteger

/** Counts screens opened by tools, so the assistant pop-up knows when to close. */
object ScreenLaunches {
    private val counter = AtomicInteger()

    val count: Int
        get() = counter.get()

    internal fun record() {
        counter.incrementAndGet()
    }
}

internal fun Context.launchExternal(intent: Intent) {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    ScreenLaunches.record()
}

/** For intents that do their work without showing anything. */
internal fun Context.launchSilently(intent: Intent) {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

internal fun Context.hasPermission(permission: String): Boolean =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
