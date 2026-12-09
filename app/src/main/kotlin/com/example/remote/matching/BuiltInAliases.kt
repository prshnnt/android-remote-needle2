package com.example.remote.matching

/**
 * Other names for an app. [category] and [action] find the phone's default app of that kind,
 * whatever it is called; [labels] are tried by name when there is none.
 */
data class AppAlias(
    val labels: List<String> = emptyList(),
    val category: String? = null,
    val action: String? = null
)

/** Everyday names that should just work, before the user adds any of their own. */
object BuiltInAliases {

    private const val CATEGORY = "android.intent.category."

    private val apps: Map<String, AppAlias> = HashMap<String, AppAlias>().also { map ->
        fun add(alias: AppAlias, vararg names: String) {
            for (name in names) map[Text.key(name)] = alias
        }

        add(
            AppAlias(listOf("Gallery", "Photos", "Google Photos", "AI Gallery"), category = CATEGORY + "APP_GALLERY"),
            "gallery", "photos", "pictures", "photo gallery", "images", "my photos"
        )
        add(
            AppAlias(listOf("Camera"), action = "android.media.action.STILL_IMAGE_CAMERA"),
            "camera", "cam"
        )
        add(
            AppAlias(listOf("Chrome", "Browser", "Internet", "Firefox"), category = CATEGORY + "APP_BROWSER"),
            "browser", "web browser", "internet", "web"
        )
        add(AppAlias(listOf("Calculator"), category = CATEGORY + "APP_CALCULATOR"), "calculator", "calc")
        add(AppAlias(listOf("Calendar"), category = CATEGORY + "APP_CALENDAR"), "calendar", "schedule")
        add(AppAlias(listOf("Contacts"), category = CATEGORY + "APP_CONTACTS"), "contacts", "phonebook", "address book")
        add(
            AppAlias(listOf("Messages", "Messaging"), category = CATEGORY + "APP_MESSAGING"),
            "messages", "messaging", "sms", "texts", "text messages"
        )
        add(AppAlias(listOf("Gmail", "Email", "Mail"), category = CATEGORY + "APP_EMAIL"), "email", "mail", "emails")
        add(
            AppAlias(listOf("Maps", "Google Maps"), category = CATEGORY + "APP_MAPS"),
            "maps", "map", "navigation", "directions"
        )
        add(
            AppAlias(listOf("Music", "YouTube Music", "Spotify"), category = CATEGORY + "APP_MUSIC"),
            "music", "songs", "music player"
        )
        add(
            AppAlias(listOf("Play Store", "Google Play Store"), category = CATEGORY + "APP_MARKET"),
            "store", "app store", "market", "google play"
        )
        add(AppAlias(listOf("Phone", "Dialer"), action = "android.intent.action.DIAL"), "phone", "dialer", "keypad")
        add(AppAlias(listOf("Clock"), action = "android.intent.action.SHOW_ALARMS"), "clock", "alarms", "alarm clock")
        add(AppAlias(listOf("Settings"), action = "android.settings.SETTINGS"), "settings", "setting")
        add(
            AppAlias(listOf("Files", "My Files", "File Manager", "Files by Google")),
            "files", "file manager", "file explorer", "my files"
        )
        add(
            AppAlias(listOf("Notes", "Google Keep", "Keep Notes", "Samsung Notes")),
            "notes", "keep", "notepad"
        )
        add(AppAlias(listOf("Instagram")), "insta", "ig", "gram")
        add(AppAlias(listOf("Facebook")), "fb", "face book")
        add(AppAlias(listOf("YouTube")), "yt", "you tube")
        add(AppAlias(listOf("WhatsApp")), "wa", "whats up")
        add(AppAlias(listOf("Telegram")), "tg")
        add(AppAlias(listOf("Snapchat")), "snap")
        add(AppAlias(listOf("Google Pay", "GPay")), "gpay", "g pay")
        add(AppAlias(listOf("X", "Twitter")), "x", "twitter", "tweet")
        add(AppAlias(listOf("Gemini", "Google Gemini")), "gemini", "google gemini")
    }

    /** Words people use for the same relative; each group is tried when a contact is not found. */
    private val nicknameGroups: List<Set<String>> = listOf(
        setOf("mom", "mother", "mummy", "mum", "mama", "amma", "maa", "mommy", "mata"),
        setOf("dad", "father", "papa", "daddy", "pa", "appa", "baba", "pita"),
        setOf("sister", "sis", "didi", "behen"),
        setOf("brother", "bro", "bhai", "bhaiya"),
        setOf("wife", "wifey"),
        setOf("husband", "hubby"),
        setOf("grandma", "grandmother", "nani", "dadi", "granny"),
        setOf("grandpa", "grandfather", "dada", "dadaji", "grandad")
    )

    fun appFor(spoken: String): AppAlias? = apps[Text.key(spoken)]

    fun nicknamesFor(spoken: String): List<String> {
        val key = Text.key(spoken)
        val group = nicknameGroups.firstOrNull { key in it } ?: return emptyList()
        return group.filter { it != key }
    }
}
