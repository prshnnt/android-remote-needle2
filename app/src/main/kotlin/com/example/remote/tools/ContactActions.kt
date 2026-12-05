package com.example.remote.tools

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telephony.SmsManager
import org.json.JSONObject

/** Phone calls and SMS. */
class ContactActions(private val context: Context) {

    fun call(args: JSONObject): String {
        val target = args.optString("target").trim()
        if (target.isBlank()) return "Who would you like me to call?"
        val number = phoneNumber(target) ?: return "Could not find a phone number for $target."
        val direct = context.hasPermission(Manifest.permission.CALL_PHONE)
        val action = if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL
        context.launchExternal(Intent(action, Uri.parse("tel:${Uri.encode(number)}")))
        return if (direct) "Calling $target." else "Opening the dialer for $target."
    }

    fun sms(args: JSONObject): String {
        val recipient = args.optString("recipient").trim()
        val message = args.optString("message").trim()
        if (recipient.isBlank() || message.isBlank()) return "I need both a recipient and a message."
        val number = phoneNumber(recipient) ?: return "Could not find a phone number for $recipient."

        if (!context.hasPermission(Manifest.permission.SEND_SMS)) {
            context.launchExternal(
                Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).putExtra("sms_body", message)
            )
            return "Opened your SMS app with the message ready."
        }
        val manager: SmsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }
        manager.sendMultipartTextMessage(number, null, manager.divideMessage(message), null, null)
        return "SMS handed to the network for $recipient."
    }

    private fun phoneNumber(target: String): String? {
        val digits = target.replace(Regex("[\\s\\-().]"), "")
        if (Regex("^\\+?\\d{3,15}$").matches(digits)) return digits
        if (!context.hasPermission(Manifest.permission.READ_CONTACTS)) return null

        val matches = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$target%"),
            null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                matches.add((cursor.getString(0) ?: "") to (cursor.getString(1) ?: ""))
            }
        }
        // Prefer an exact name so "Sam" does not call "Samantha".
        val best = matches.firstOrNull { it.first.equals(target, ignoreCase = true) } ?: matches.firstOrNull()
        return best?.second?.takeIf { it.isNotBlank() }
    }
}
