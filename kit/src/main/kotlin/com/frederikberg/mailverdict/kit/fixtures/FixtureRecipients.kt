package com.frederikberg.mailverdict.kit.fixtures

import com.frederikberg.mailverdict.contract.ContactSearchHitOut

/** A fixture run's address suggestions: the canned people whose name or address holds what was typed. */
object FixtureRecipients {
    fun matching(
        hits: List<ContactSearchHitOut>,
        typed: String,
    ): List<ContactSearchHitOut> {
        val words = typed.trim()
        return hits.filter { it.name.contains(words, ignoreCase = true) || it.email.contains(words, ignoreCase = true) }
    }
}
