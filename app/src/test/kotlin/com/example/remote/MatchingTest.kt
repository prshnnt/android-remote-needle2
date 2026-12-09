package com.example.remote

import com.example.remote.agent.PromptCleaner
import com.example.remote.agent.QuickCommands
import com.example.remote.matching.AliasBook
import com.example.remote.matching.BuiltInAliases
import com.example.remote.matching.Contact
import com.example.remote.matching.ContactMatch
import com.example.remote.matching.ContactMatcher
import com.example.remote.tools.AppMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchingTest {

    private val contacts = listOf(
        Contact("Ravi Kumar", "111"),
        Contact("Ravi Sharma", "222"),
        Contact("Samantha Lee", "333"),
        Contact("Sam Carter", "444"),
        Contact("Priya Nair", "555"),
        Contact("Rahul Verma", "666"),
        Contact("Mom", "777")
    )

    private fun found(query: String, book: AliasBook = AliasBook()): ContactMatch.Found =
        ContactMatcher.match(query, contacts, book) as ContactMatch.Found

    @Test
    fun capitalisesNamesForNeedle() {
        assertEquals("Open Snapchat", PromptCleaner.clean("please open snapchat."))
        assertEquals("Call Ravi Kumar", PromptCleaner.clean("can you call ravi kumar?"))
        assertEquals("Text Ravi saying i am late", PromptCleaner.clean("text ravi saying i am late"))
        assertEquals("Call mom and open youtube", PromptCleaner.clean("call mom and open youtube"))
    }

    @Test
    fun quickCommandsIgnoreCase() {
        val open = QuickCommands.parse("open snapchat")!!
        assertEquals("open_app", open.name)
        assertEquals("Snapchat", open.arguments.getString("app_name"))
        assertEquals("open_app", QuickCommands.parse("OPEN gallery")!!.name)
        assertEquals("open_gemini", QuickCommands.parse("open gemini")!!.name)

        val call = QuickCommands.parse("call ravi")!!
        assertEquals("call_contact", call.name)
        assertEquals("Ravi", call.arguments.getString("target"))

        val sms = QuickCommands.parse("text ravi saying i am late")!!
        assertEquals("send_sms", sms.name)
        assertEquals("Ravi", sms.arguments.getString("recipient"))
        assertEquals("i am late", sms.arguments.getString("message"))
    }

    @Test
    fun quickCommandsLeaveHardRequestsToNeedle() {
        assertNull(QuickCommands.parse("set volume to 50"))
        assertNull(QuickCommands.parse("call mom and open youtube"))
        assertNull(QuickCommands.parse("open wifi settings"))
    }

    @Test
    fun findsContactsWhateverTheCase() {
        assertEquals("Ravi Kumar", found("ravi kumar").contact.name)
        assertEquals("Rahul Verma", found("RAHUL").contact.name)
        assertEquals("Sam Carter", found("sam").contact.name)
    }

    @Test
    fun refusesToGuessBetweenPeople() {
        val result = ContactMatcher.match("Ravi", contacts, AliasBook())
        assertTrue(result is ContactMatch.Ambiguous)
        assertEquals(listOf("Ravi Kumar", "Ravi Sharma"), (result as ContactMatch.Ambiguous).names)
    }

    @Test
    fun toleratesMisheardNames() {
        val rahul = found("raahul")
        assertEquals("Rahul Verma", rahul.contact.name)
        assertFalse(rahul.exact)
        assertEquals("Priya Nair", found("priyaa").contact.name)
        assertEquals(ContactMatch.NotFound, ContactMatcher.match("zzzzzz", contacts, AliasBook()))
    }

    @Test
    fun usesShortcutsAndNicknames() {
        assertEquals("Priya Nair", found("Boss", AliasBook("boss = Priya Nair")).contact.name)
        assertEquals("Mom", found("mummy").contact.name)
    }

    @Test
    fun prefersTheMobileNumber() {
        val twoNumbers = listOf(Contact("Dev Patel", "1"), Contact("Dev Patel", "2", isMobile = true))
        val result = ContactMatcher.match("dev patel", twoNumbers, AliasBook()) as ContactMatch.Found
        assertEquals("2", result.contact.number)
    }

    @Test
    fun matchesAppsLoosely() {
        assertEquals(0, AppMatcher.bestMatch("snapchatt", listOf("Snapchat", "Chrome")))
        val labels = listOf("AI Gallery", "Chrome")
        assertEquals(-1, AppMatcher.exactIndex("gallery", labels))
        assertEquals(0, AppMatcher.bestMatch("gallery", labels))
        assertEquals("gallery", AppMatcher.clean("the Gallery app"))
    }

    @Test
    fun knowsEverydayAppNames() {
        assertEquals("android.intent.category.APP_GALLERY", BuiltInAliases.appFor("Photos")!!.category)
        assertTrue(BuiltInAliases.appFor("insta")!!.labels.contains("Instagram"))
        assertNotNull(BuiltInAliases.appFor("Calculator"))
        assertNull(BuiltInAliases.appFor("zzz"))
    }

    @Test
    fun readsShortcutLines() {
        val pairs = AliasBook.pairs("Mom = Mother\nbad line\n= x\ny =\ngallery=Photos")
        assertEquals(listOf("Mom" to "Mother", "gallery" to "Photos"), pairs)
        assertEquals("Mother", AliasBook("Mom = Mother").userTarget("MOM"))
    }
}
