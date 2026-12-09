package com.example.remote.tools

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telephony.SmsManager
import com.example.remote.matching.AliasStore
import com.example.remote.matching.Contact
import com.example.remote.matching.ContactMatch
import com.example.remote.matching.ContactMatcher
import org.json.JSONObject

/** Phone calls and SMS. */
class ContactActions(private val context: Context, private val aliases: AliasStore) {

    private sealed class Target {
        data class Ready(val label: String, val number: String) : Target()
        data class Failed(val message: String) : Target()
    }

    fun call(args: JSONObject): String {
        val target = args.optString("target").trim()
        if (target.isBlank()) return "Who would you like me to call?"
        val resolved = resolve(target)
        if (resolved is Target.Failed) return resolved.message
        val ready = resolved as Target.Ready

        val direct = context.hasPermission(Manifest.permission.CALL_PHONE)
        val action = if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL
        context.launchExternal(Intent(action, Uri.parse("tel:${Uri.encode(ready.number)}")))
        return if (direct) "Calling ${ready.label}." else "Opening the dialer for ${ready.label}."
    }

    fun sms(args: JSONObject): String {
        val recipient = args.optString("recipient").trim()
        val message = args.optString("message").trim()
        if (recipient.isBlank() || message.isBlank()) return "I need both a recipient and a message."
        val resolved = resolve(recipient)
        if (resolved is Target.Failed) return resolved.message
        val ready = resolved as Target.Ready

        if (!context.hasPermission(Manifest.permission.SEND_SMS)) {
            context.launchExternal(
                Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(ready.number)}"))
                    .putExtra("sms_body", message)
            )
            return "Opened your SMS app with the message ready."
        }
        val manager: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }
        manager.sendMultipartTextMessage(ready.number, null, manager.divideMessage(message), null, null)
        return "SMS handed to the network for ${ready.label}."
    }

    /**
     * The question to ask before calling or texting, naming the contact that was actually found.
     * Returns null when nothing will happen anyway (no match), so the user is not asked first.
     */
    fun confirmation(toolName: String, args: JSONObject): String? {
        val recipient = args.optString(if (toolName == "call_contact") "target" else "recipient").trim()
        val message = args.optString("message").trim()
        return try {
            val ready = resolve(recipient) as? Target.Ready ?: return null
            if (toolName == "call_contact") {
                "Call ${display(ready)}?"
            } else {
                if (message.isBlank()) return null
                "Send SMS to ${display(ready)}:\n\n$message"
            }
        } catch (e: Exception) {
            // Never skip the question just because looking the name up failed.
            if (toolName == "call_contact") "Call $recipient?" else "Send SMS to $recipient:\n\n$message"
        }
    }

    private fun display(ready: Target.Ready): String =
        if (ready.label == ready.number) ready.number else "${ready.label} (${ready.number})"

    private fun resolve(target: String): Target {
        val digits = target.replace(Regex("[\\s\\-().]"), "")
        if (Regex("^\\+?\\d{3,15}$").matches(digits)) return Target.Ready(digits, digits)
        if (!context.hasPermission(Manifest.permission.READ_CONTACTS)) {
            return Target.Failed("Allow the Contacts permission in Settings so I can find $target.")
        }
        return when (val match = ContactMatcher.match(target, loadContacts(), aliases.book())) {
            is ContactMatch.Found -> Target.Ready(match.contact.name, match.contact.number)
            is ContactMatch.Ambiguous ->
                Target.Failed("More than one contact matches $target: ${match.names.joinToString()}. Say the full name.")
            ContactMatch.NotFound -> Target.Failed("Could not find a contact called $target.")
        }
    }

    private fun loadContacts(): List<Contact> {
        val contacts = mutableListOf<Contact>()
        context.contentResolver.query(
            Phone.CONTENT_URI,
            arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE),
            null, null, null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(0) ?: continue
                val number = cursor.getString(1) ?: continue
                if (number.isBlank()) continue
                contacts.add(Contact(name, number, cursor.getInt(2) == Phone.TYPE_MOBILE))
            }
        }
        return contacts
    }
}
