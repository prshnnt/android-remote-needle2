package com.example.remote.tools

import android.content.Context
import android.content.Intent

object InstalledApps {

    /** Label and package of every app that has a launcher icon. */
    fun launchable(context: Context): List<Pair<String, String>> {
        val packages = context.packageManager
        return packages.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).map { it.loadLabel(packages).toString() to it.activityInfo.packageName }
    }
}
