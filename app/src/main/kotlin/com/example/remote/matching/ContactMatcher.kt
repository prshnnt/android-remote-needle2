package com.example.remote.matching

data class Contact(val name: String, val number: String, val isMobile: Boolean = false)

sealed class ContactMatch {
    /** [exact] is false when the name was only close, so the caller should say who it picked. */
    data class Found(val contact: Contact, val exact: Boolean) : ContactMatch()

    data class Ambiguous(val names: List<String>) : ContactMatch()

    object NotFound : ContactMatch()
}

/** Finds a contact from a spoken name: exact first, then partial, then misspelt or similar sounding. */
object ContactMatcher {

    private const val MAX_LISTED = 4

    fun match(query: String, contacts: List<Contact>, book: AliasBook): ContactMatch {
        val variants = LinkedHashSet<String>()
        book.userTarget(query)?.let { variants.add(it) }
        variants.add(query)
        variants.addAll(BuiltInAliases.nicknamesFor(query))

        for (variant in variants) {
            val result = matchOne(variant, contacts)
            if (result !is ContactMatch.NotFound) return result
        }
        return ContactMatch.NotFound
    }

    private class Entry(val contact: Contact) {
        val key = Text.key(contact.name)
        val words = Text.words(contact.name)
    }

    private fun matchOne(query: String, contacts: List<Contact>): ContactMatch {
        val q = Text.key(query)
        if (q.isEmpty()) return ContactMatch.NotFound
        val queryWords = Text.words(query)
        val entries = contacts.filter { it.name.isNotBlank() }.map { Entry(it) }
        val tolerance = Text.tolerance(q.length)
        val queryPhonetics = queryWords.map { Text.phonetic(it) }

        val tiers: List<(Entry) -> Boolean> = listOf(
            // 0: the whole name
            { e -> e.key == q },
            // 1: every spoken word is a word of the name ("ravi" in "Ravi Kumar")
            { e -> e.words.containsAll(queryWords) },
            // 2: starts like the name
            { e -> q.length >= 2 && (e.key.startsWith(q) || e.words.any { it.startsWith(q) }) },
            // 3: appears inside the name
            { e -> q.length >= 3 && e.key.contains(q) },
            // 4: a typo or two away
            { e ->
                tolerance > 0 && (
                    Text.distance(q, e.key) <= tolerance ||
                        (queryWords.size == 1 && e.words.any { it.length >= 3 && Text.distance(q, it) <= tolerance })
                    )
            },
            // 5: sounds alike
            { e ->
                queryPhonetics.all { it.length >= 2 } &&
                    queryPhonetics.all { p -> e.words.any { Text.phonetic(it) == p } }
            }
        )

        for ((index, test) in tiers.withIndex()) {
            val hits = entries.filter(test)
            if (hits.isEmpty()) continue
            // The same person can have several numbers; different people are a real ambiguity.
            if (hits.distinctBy { it.key }.size > 1) {
                return ContactMatch.Ambiguous(hits.distinctBy { it.key }.take(MAX_LISTED).map { it.contact.name })
            }
            val numbers = hits.map { it.contact }
            val best = numbers.firstOrNull { it.isMobile } ?: numbers.first()
            return ContactMatch.Found(best, exact = index <= 1)
        }
        return ContactMatch.NotFound
    }
}
