package com.example.remote.matching

import android.content.SharedPreferences

/** The user's own shortcuts, written one per line as "alias = target". Work for apps and contacts. */
class AliasBook(userText: String = "") {

    private val user: Map<String, String> =
        pairs(userText).associate { (alias, target) -> Text.key(alias) to target }

    fun userTarget(spoken: String): String? = user[Text.key(spoken)]

    companion object {
        /** Lines that are not "alias = target" are ignored. */
        fun pairs(text: String): List<Pair<String, String>> {
            val out = mutableListOf<Pair<String, String>>()
            for (line in text.lines()) {
                val sep = line.indexOf('=')
                if (sep <= 0) continue
                val alias = line.substring(0, sep).trim()
                val target = line.substring(sep + 1).trim()
                if (Text.key(alias).isNotEmpty() && target.isNotEmpty()) out.add(alias to target)
            }
            return out
        }
    }
}

class AliasStore(private val prefs: SharedPreferences) {

    var text: String
        get() = prefs.getString("aliases", "") ?: ""
        set(value) = prefs.edit().putString("aliases", value).apply()

    fun book(): AliasBook = AliasBook(text)
}
