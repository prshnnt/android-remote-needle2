package com.example.remote.speech

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import com.example.remote.matching.AliasBook
import com.example.remote.matching.AliasStore
import com.example.remote.tools.InstalledApps

/**
 * Names the speech recogniser should expect: the user's shortcuts, contacts and app names.
 * Built in the background and read without waiting.
 */
class SpeechVocabulary(private val context: Context, private val aliases: AliasStore) {

    @Volatile
    private var cached: List<String> = emptyList()

    @Volatile
    private var builtAt = 0L

    fun hints(): List<String> = cached

    fun invalidate() {
        builtAt = 0L
    }

    /** Blocking; call from a background thread. */
    @Synchronized
    fun refresh() {
        val now = System.currentTimeMillis()
        if (cached.isNotEmpty() && now - builtAt < MAX_AGE_MS) return
        val names = LinkedHashSet<String>()
        try {
            for ((alias, target) in AliasBook.pairs(aliases.text)) {
                names.add(alias)
                names.add(target)
            }
            names.addAll(contactNames().take(MAX_CONTACTS))
            names.addAll(InstalledApps.launchable(context).map { it.first })
        } catch (_: Exception) {
            // Hints are optional; keep whatever was gathered.
        }
        cached = names.filter { it.isNotBlank() }.take(MAX_HINTS)
        builtAt = now
    }

    private fun contactNames(): List<String> {
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        val names = LinkedHashSet<String>()
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
            null, null, null
        )?.use { cursor ->
            while (cursor.moveToNext()) cursor.getString(0)?.let { names.add(it) }
        }
        return names.toList()
    }

    private companion object {
        const val MAX_AGE_MS = 10 * 60 * 1000L
        const val MAX_CONTACTS = 60
        const val MAX_HINTS = 100
    }
}
