package com.frederikberg.mailverdict.kit.reader

import com.frederikberg.mailverdict.contract.BodyAppearance
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Which of an adaptive body's two drawings a page shows: the sender's colours, or their dark counterparts. */
enum class MailScheme {
    Light,
    Dark,
    ;

    val other: MailScheme get() = if (this == Dark) Light else Dark

    companion object {
        /** What a message shows without a choice of its own: dark only in the dark theme, and only while that darkens mail. */
        fun forTheme(
            darkTheme: Boolean,
            darkensMail: Boolean,
        ): MailScheme = if (darkTheme && darkensMail) Dark else Light
    }
}

/** Which form of a body the reader asks for, decided by the web view that will draw it. */
object ReaderAppearance {
    /** The first Chromium release whose CSS has `light-dark()`, which every colour of an adaptive body is written in. */
    const val FIRST_ADAPTIVE_ENGINE = 123

    /**
     * Adaptive when the web view's major version ([engineVersion], e.g. `"131.0.6778.39"`) draws `light-dark()`;
     * otherwise, and when the version cannot be read, the body as written, which an older engine draws correctly
     * on white.
     */
    fun requested(engineVersion: String?): BodyAppearance {
        val major = engineVersion?.substringBefore('.')?.trim()?.toIntOrNull()
        return if (major != null && major >= FIRST_ADAPTIVE_ENGINE) BodyAppearance.Adaptive else BodyAppearance.Plain
    }
}

/** Where the per-message scheme choices are kept between runs. */
interface SchemeChoiceStorage {
    /** Oldest first. */
    fun load(): List<Pair<String, MailScheme>>

    fun save(choices: List<Pair<String, MailScheme>>)
}

object NoSchemeChoiceStorage : SchemeChoiceStorage {
    override fun load(): List<Pair<String, MailScheme>> = emptyList()

    override fun save(choices: List<Pair<String, MailScheme>>) = Unit
}

/**
 * The scheme someone chose for one message's adaptive body. Kept per message rather than per sender, as on
 * the web: how a message reads is a property of its own markup. Only a choice that differs from what the
 * theme shows is kept, so a message switched back follows the theme again. Capped, so the record cannot
 * grow with the mailbox.
 */
class SchemeChoices(
    private val storage: SchemeChoiceStorage,
) {
    private val _choices = MutableStateFlow(storage.load().takeLast(CAPACITY).toMap())

    /** Message id to the scheme chosen for it; a message absent here shows the theme's scheme. */
    val choices: StateFlow<Map<String, MailScheme>> = _choices.asStateFlow()

    /** Switches [messageId] to the other scheme from the one it shows now ([showing]). */
    @Synchronized
    fun toggle(
        messageId: String,
        showing: MailScheme,
        themeScheme: MailScheme,
    ) {
        val next = showing.other
        val others = (_choices.value - messageId).toList()
        val entries = if (next == themeScheme) others else others + (messageId to next)
        val kept = entries.takeLast(CAPACITY)
        _choices.value = kept.toMap()
        storage.save(kept)
    }

    companion object {
        const val CAPACITY = 2000
    }
}
