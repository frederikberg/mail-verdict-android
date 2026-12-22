package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.ContactResponse

/** The part of a contact a search matched; when several do, the first in this order is the one a row shows. */
enum class MatchField {
    Name,
    Company,
    Title,
    Email,
    Phone,
    Group,
    Website,
    Notes,
    Address,
}

/**
 * One contact a search found. [field] is what matched; when it is not the name, [text] is that field's
 * value (the matching address, number, note) for the row's second line. [highlight] is where the query
 * sits in [text], [nameHighlight] where it sits in the shown name; either is null where it does not.
 */
data class ContactMatch(
    val contact: ContactResponse,
    val field: MatchField,
    val text: String,
    val highlight: IntRange?,
    val nameHighlight: IntRange?,
)

/**
 * Search over every field of a contact, done on the phone: name, mail addresses, phone numbers (digits
 * compared, so spaces, dashes and a missing "+" do not matter), company, job title, notes, groups,
 * websites and postal addresses. Case and accents are ignored. Every word of the query has to be found
 * somewhere in the contact; contacts whose name starts with the query come first.
 */
internal class ContactSearchEntry(
    val contact: ContactResponse,
    groups: List<String>,
) {
    private val name = Folded(ContactNames.shown(contact))
    private val fields: List<Pair<MatchField, Folded>> =
        buildList {
            contact.organization?.let { add(MatchField.Company to Folded(it)) }
            contact.title?.let { add(MatchField.Title to Folded(it)) }
            contact.emails.forEach { add(MatchField.Email to Folded(it.email)) }
            contact.phones.forEach { add(MatchField.Phone to Folded(it.number)) }
            groups.forEach { add(MatchField.Group to Folded(it)) }
            contact.urls.forEach { add(MatchField.Website to Folded(it)) }
            contact.notes?.let { add(MatchField.Notes to Folded(it.replace('\n', ' '))) }
            contact.addresses.forEach { add(MatchField.Address to Folded(it.text.replace('\n', ' '))) }
        }
    private val phoneDigits = contact.phones.map { digitsOf(it.number) }

    /** Lower is better; null when the contact does not match. */
    fun match(query: SearchQuery): Pair<Int, ContactMatch>? {
        query.digits?.let { digits ->
            val index = phoneDigits.indexOfFirst { digits in it }
            if (index >= 0) {
                val number = contact.phones[index].number
                return RANK_OTHER to
                    ContactMatch(contact, MatchField.Phone, number, digitRange(number, digits), null)
            }
        }
        val words = query.words
        if (words.isEmpty()) return null
        val unmatchedInName = words.filter { name.find(it) == null }
        val other =
            if (unmatchedInName.isEmpty()) {
                null
            } else {
                // Each word missing from the name must be found in some other field.
                if (unmatchedInName.any { word -> fields.none { it.second.find(word) != null } }) return null
                val word = unmatchedInName.first()
                fields.first { it.second.find(word) != null }.let { (field, text) -> Triple(field, text, word) }
            }
        val nameHighlight = name.find(words.first())
        val match =
            if (other == null) {
                ContactMatch(contact, MatchField.Name, name.text, nameHighlight, nameHighlight)
            } else {
                val (field, text, word) = other
                ContactMatch(contact, field, text.text, text.find(word), nameHighlight)
            }
        return rank(query) to match
    }

    private fun rank(query: SearchQuery): Int =
        when {
            name.folded.startsWith(query.folded) -> RANK_NAME_START
            name.folded.split(' ').any { it.startsWith(query.words.first()) } -> RANK_NAME_WORD
            name.find(query.words.first()) != null -> RANK_NAME_INSIDE
            else -> RANK_OTHER
        }

    private companion object {
        const val RANK_NAME_START = 0
        const val RANK_NAME_WORD = 1
        const val RANK_NAME_INSIDE = 2
        const val RANK_OTHER = 3
    }
}

/** A query as the search compares it: folded words, and its digits when it reads as a phone number. */
internal class SearchQuery(
    raw: String,
) {
    val folded: String = ContactNames.fold(raw.trim())
    val words: List<String> = folded.split(' ').filter { it.isNotEmpty() }

    /**
     * At least three digits and nothing but what a written number holds. Leading zeros are dropped, so
     * "0171 555" finds "+49 171 555" whichever way the number was stored.
     */
    val digits: String? =
        digitsOf(raw)
            .trimStart('0')
            .takeIf { it.length >= MIN_PHONE_DIGITS && raw.trim().all { c -> c.isDigit() || c in PHONE_SIGNS } }

    private companion object {
        const val MIN_PHONE_DIGITS = 3
        const val PHONE_SIGNS = "+-()/. "
    }
}

private fun digitsOf(text: String): String = text.filter { it.isDigit() }

/** Where [digits] sit in [number], counted over the characters as written. */
private fun digitRange(
    number: String,
    digits: String,
): IntRange? {
    val positions = number.indices.filter { number[it].isDigit() }
    val start = digitsOf(number).indexOf(digits)
    if (start < 0) return null
    return positions[start]..positions[start + digits.length - 1]
}

/** A text and its folded form, with each folded character's position in the original kept for highlighting. */
internal class Folded(
    val text: String,
) {
    val folded: String
    private val origin: IntArray

    init {
        val out = StringBuilder()
        val positions = ArrayList<Int>()
        text.forEachIndexed { index, char ->
            // Most of an address book is plain ASCII, which needs no Unicode decomposition.
            val folded = if (char.code < ASCII_END) char.lowercase() else ContactNames.fold(char.toString())
            for (c in folded) {
                out.append(c)
                positions += index
            }
        }
        folded = out.toString()
        origin = positions.toIntArray()
    }

    /** Where [word] (already folded) sits in [text], or null. */
    fun find(word: String): IntRange? {
        val at = folded.indexOf(word)
        if (at < 0 || word.isEmpty()) return null
        return origin[at]..origin[at + word.length - 1]
    }
}

private const val ASCII_END = 128
