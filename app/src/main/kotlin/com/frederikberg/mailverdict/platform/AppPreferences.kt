package com.frederikberg.mailverdict.platform

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import com.frederikberg.mailverdict.kit.session.ServerAddressStore
import com.frederikberg.mailverdict.kit.share.ShareAccountMemory
import com.frederikberg.mailverdict.kit.share.ShareAttemptMark
import com.frederikberg.mailverdict.kit.stores.mailboxes.CollapseStore
import com.frederikberg.mailverdict.kit.unlock.WaysInCardMemory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Which colour scheme the app uses; [System] follows the device. */
enum class ThemeChoice { System, Light, Dark }

/**
 * Everything the app remembers that is not a credential: the server address, which overview sections
 * are collapsed, the theme and whether it darkens mail. A fixture run gets its own file so canned data never leaks into the real
 * settings.
 */
class AppPreferences(
    context: Context,
    fixtureMode: Boolean,
) : ServerAddressStore,
    CollapseStore,
    ShareAttemptMark,
    ShareAccountMemory,
    WaysInCardMemory {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(if (fixtureMode) FIXTURE_FILE else FILE, Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(readTheme())
    val theme: StateFlow<ThemeChoice> = _theme.asStateFlow()

    fun setTheme(choice: ThemeChoice) {
        prefs.edit().putString(THEME, choice.name).apply()
        _theme.value = choice
    }

    private val _darkensMail = MutableStateFlow(prefs.getBoolean(DARKENS_MAIL, true))

    /** Whether the dark theme also draws mail in dark; off, every mail keeps its original colours on white. */
    val darkensMail: StateFlow<Boolean> = _darkensMail.asStateFlow()

    fun setDarkensMail(darkens: Boolean) {
        prefs.edit().putBoolean(DARKENS_MAIL, darkens).apply()
        _darkensMail.value = darkens
    }

    private fun readTheme(): ThemeChoice =
        ThemeChoice.entries.firstOrNull { it.name == prefs.getString(THEME, null) } ?: ThemeChoice.System

    override fun read(): String? = prefs.getString(SERVER, null)

    override fun write(address: String) {
        prefs.edit().putString(SERVER, address).apply()
    }

    override fun collapsedKeys(): Set<String> = prefs.getStringSet(COLLAPSED, emptySet()).orEmpty().toSet()

    @Synchronized
    override fun setCollapsed(
        key: String,
        collapsed: Boolean,
    ) {
        val keys = collapsedKeys().toMutableSet()
        if (collapsed) keys += key else keys -= key
        prefs.edit().putStringSet(COLLAPSED, keys).apply()
    }

    override fun isShareAttemptSet(): Boolean = prefs.getBoolean(SHARE_ATTEMPT, false)

    /** Setting it is written at once: the mark has to be on disk before the process can die in the send it guards. */
    @SuppressLint("ApplySharedPref")
    override fun setShareAttempt(inProgress: Boolean) {
        val edit = prefs.edit().putBoolean(SHARE_ATTEMPT, inProgress)
        if (inProgress) edit.commit() else edit.apply()
    }

    override fun lastDraftAccount(): String? = prefs.getString(SHARE_DRAFT_ACCOUNT, null)

    override fun rememberDraftAccount(accountId: String) {
        prefs.edit().putString(SHARE_DRAFT_ACCOUNT, accountId).apply()
    }

    override fun hiddenUntilMs(serverOrigin: String): Long = prefs.getLong(WAYS_IN_CARD + serverOrigin, 0)

    override fun hideUntil(
        serverOrigin: String,
        atMs: Long,
    ) {
        prefs.edit().putLong(WAYS_IN_CARD + serverOrigin, atMs).apply()
    }

    private companion object {
        const val FILE = "mailverdict"
        const val FIXTURE_FILE = "mailverdict_fixture"
        const val SERVER = "server_url"
        const val COLLAPSED = "mailboxes_collapsed"
        const val THEME = "theme"
        const val WAYS_IN_CARD = "ways_in_card_hidden_until:"
        const val DARKENS_MAIL = "theme_darkens_mail"
        const val SHARE_ATTEMPT = "share_attempt_in_progress"
        const val SHARE_DRAFT_ACCOUNT = "share_last_draft_account"
    }
}
