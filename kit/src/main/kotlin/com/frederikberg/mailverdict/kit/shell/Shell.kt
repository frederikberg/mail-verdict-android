package com.frederikberg.mailverdict.kit.shell

import com.frederikberg.mailverdict.kit.dav.CalendarContactsSwitch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.URI

/** The three areas the bottom bar switches between, each with its own root screen and its own back stack. */
enum class RootArea { Mail, Calendar, Contacts }

/** Where the screen on show stands, as far as the bar is concerned. */
enum class ShellPlace {
    /** An area's own root: Mailboxes, the calendar, the contacts list. */
    Root,

    /**
     * A mail list or the Orders list. The bar stays there on Android: neither has a bottom toolbar, and their
     * selection actions sit in the top bar.
     */
    List,

    /** Anything pushed on top: the reader, the composer, a page, a form, search, settings. */
    Pushed,
}

/** What a tap on a tab asks for. */
sealed interface BarTap {
    /** Another area: shown where it was left. */
    data class Open(
        val area: RootArea,
    ) : BarTap

    /** The area already on show: back to its root, and on the root to its top (in Calendar, to today). */
    data object BackToTop : BarTap
}

/** What the phone remembers about the shell across starts. */
data class ShellMemory(
    /** The area the person was last in. */
    val area: RootArea = RootArea.Mail,
    /** Whether the person had a calendar server when this phone last asked; null when it never asked. */
    val hasCalendarServer: Boolean? = null,
    /** "Not interested" was pressed on this phone. */
    val setupRowDismissed: Boolean = false,
    /** The first time the bar showed was announced. */
    val barAnnounced: Boolean = false,
    /** What the server last listed in `features` of who is signed in; empty when it never answered. */
    val serverFeatures: Set<String> = emptySet(),
    /** The bell's count on Mailboxes as the server last gave it; null when it never answered for who is signed in. */
    val bellCount: Int? = null,
)

/** Where [ShellMemory] is kept. */
interface ShellMemoryStore {
    fun read(): ShellMemory

    fun write(memory: ShellMemory)
}

class InMemoryShellMemoryStore(
    var memory: ShellMemory = ShellMemory(),
) : ShellMemoryStore {
    override fun read(): ShellMemory = memory

    override fun write(memory: ShellMemory) {
        this.memory = memory
    }
}

/** The shell's state: the build's switch, and what this phone knows and remembers. */
data class ShellState(
    val switchOn: Boolean,
    val memory: ShellMemory,
) {
    /** The build and the server, as last heard from, both offer the areas. */
    val offered: Boolean get() = CalendarContactsSwitch.areasAreOffered(memory.serverFeatures, switchOn)

    val hasCalendarServer: Boolean? get() = memory.hasCalendarServer

    /** The bar and the areas behind it: offered, and the person has a calendar server. */
    val reachable: Boolean
        get() = CalendarContactsSwitch.areasAreReachable(offered, hasCalendarServer == true)

    /** The bar shows on an area's root and on a mail list, never while several things are being selected there. */
    fun barShows(
        place: ShellPlace,
        selecting: Boolean,
    ): Boolean = reachable && !selecting && place != ShellPlace.Pushed

    /** "Calendar and contacts: Set up" on Mailboxes: offered, known to have no calendar server, and not put away here. */
    val showsSetupRow: Boolean get() = offered && hasCalendarServer == false && !memory.setupRowDismissed

    /** "Calendar and contacts" in Settings: wherever the areas are offered, so the way in is never lost. */
    val showsSettingsRow: Boolean get() = offered

    /** Where the Settings row leads: the calendar servers once there is one, the set-up page before. */
    val settingsRowLeadsToServers: Boolean get() = hasCalendarServer == true

    /**
     * The Mail tab's dot: something waits behind the bell, by the bell's own count as last heard (remembered across
     * starts). No dot while the count is unknown.
     */
    val mailTabDot: Boolean get() = (memory.bellCount ?: 0) > 0
}

/**
 * The shell's decisions: which area a tap or a tap from outside opens, when the bar shows, the set-up row, the
 * first-time announcement, and what a cold start reopens. The back stack itself is the navigation's; every
 * method here takes where the person is and answers where to go, so with the areas off nothing moves.
 */
class Shell(
    private val store: ShellMemoryStore,
    /** The build switch as this run sees it ([CalendarContactsSwitch.ON] in a released build). */
    switchOn: Boolean = CalendarContactsSwitch.ON,
) {
    private val _state = MutableStateFlow(ShellState(switchOn, store.read()))
    val state: StateFlow<ShellState> = _state.asStateFlow()

    private val _backToTop = MutableSharedFlow<RootArea>(extraBufferCapacity = 1)

    /** An area's root asked to go back to its top: the list to its first row, the calendar to today. */
    val backToTop: SharedFlow<RootArea> = _backToTop.asSharedFlow()

    /**
     * The build's switch, fixed for the process: whether the navigation holds the areas' screens at all. Whether
     * they are offered also takes the server's word, which can arrive or change while the app runs.
     */
    val mounted: Boolean = switchOn

    val offered: Boolean get() = _state.value.offered

    /** A tab was pressed while [current] shows; null where the areas are not reachable and nothing happens. */
    fun tap(
        tapped: RootArea,
        current: RootArea,
    ): BarTap? {
        if (!_state.value.reachable) return null
        return if (tapped == current) BarTap.BackToTop else BarTap.Open(tapped)
    }

    /** The root of [area] is on show and the person pressed its tab again. */
    fun askBackToTop(area: RootArea) {
        _backToTop.tryEmit(area)
    }

    /**
     * Something from outside (a notification, a shortcut, a link) asks for a screen of [target] while [current]
     * shows: the area to open first, or null when the path is taken exactly as it would be without the areas.
     */
    fun land(
        target: RootArea,
        current: RootArea,
    ): RootArea? = target.takeIf { _state.value.reachable && it != current }

    /** [area] shows now; a cold start reopens it while the areas stay reachable. */
    fun entered(area: RootArea) {
        if (!_state.value.reachable) return
        remember { it.copy(area = area) }
    }

    /** The area a cold start opens, other than Mail; null to open on Mailboxes as always. */
    fun coldStartArea(): RootArea? =
        _state.value
            .takeIf { it.reachable }
            ?.memory
            ?.area
            ?.takeIf { it != RootArea.Mail }

    /**
     * The calendar servers as last read, while [current] shows. True when the person must be put on Mail: the
     * last server went, and with it the areas.
     */
    fun serversRead(
        hasCalendarServer: Boolean,
        current: RootArea,
    ): Boolean {
        remember { it.copy(hasCalendarServer = hasCalendarServer) }
        if (_state.value.reachable) return false
        remember { it.copy(area = RootArea.Mail) }
        return current != RootArea.Mail
    }

    /**
     * The server's answer to who is signed in, each time it arrives, while [current] shows. True when the person
     * must be put on Mail: a server that stops offering the areas takes them away as the last calendar server going
     * does.
     */
    fun serverAnswered(
        features: Collection<String>,
        current: RootArea,
    ): Boolean {
        remember { it.copy(serverFeatures = features.toSet()) }
        if (_state.value.reachable) return false
        remember { it.copy(area = RootArea.Mail) }
        return current != RootArea.Mail
    }

    /** True once: the first time Mailboxes shows with the bar. */
    fun takeAnnouncement(
        current: RootArea,
        place: ShellPlace,
        selecting: Boolean,
    ): Boolean {
        val state = _state.value
        if (state.memory.barAnnounced || current != RootArea.Mail || place != ShellPlace.Root) return false
        if (!state.barShows(place, selecting)) return false
        remember { it.copy(barAnnounced = true) }
        return true
    }

    /** The server answered the bell's count; the Mail tab's dot follows it and the next start begins from it. */
    fun bellCountRead(count: Int) {
        remember { it.copy(bellCount = count) }
    }

    /** Takes every count the bell is given ([counts], null while unknown) for as long as [scope] lasts. */
    fun followBell(
        counts: Flow<Int?>,
        scope: CoroutineScope,
    ) {
        scope.launch { counts.filterNotNull().collect(::bellCountRead) }
    }

    /** "Not interested": the row leaves Mailboxes on this phone for good. */
    fun dismissSetupRow() {
        remember { it.copy(setupRowDismissed = true) }
    }

    /**
     * Signed out: the next person's server, calendar servers and bell are not known yet, so their app opens on
     * Mailboxes without a dot. What this phone was told ("Not interested", the announcement) stays.
     */
    fun signedOut() {
        remember {
            it.copy(area = RootArea.Mail, hasCalendarServer = null, serverFeatures = emptySet(), bellCount = null)
        }
    }

    private fun remember(change: (ShellMemory) -> ShellMemory) {
        _state.update { state ->
            val memory = change(state.memory)
            if (memory != state.memory) store.write(memory)
            state.copy(memory = memory)
        }
    }
}

/**
 * What the one slot above the bar shows. A toast is alone in it for as long as it shows; otherwise the
 * offline capsule and Today sit side by side, the capsule shortened while Today is beside it, so being
 * offline never takes Today away. At a large text size the capsule is short alone too, so it covers less of
 * the rows being read.
 */
data class ShellSlot(
    val showsCapsule: Boolean,
    val showsToday: Boolean,
    /** The capsule's short form: its symbol and the save time. */
    val shortCapsule: Boolean,
) {
    companion object {
        /** From this font scale on, the capsule takes its short form. */
        const val LARGE_TEXT_SCALE = 1.5f

        fun layout(
            toastShowing: Boolean,
            todayWanted: Boolean,
            fontScale: Float = 1f,
        ): ShellSlot =
            if (toastShowing) {
                ShellSlot(showsCapsule = false, showsToday = false, shortCapsule = false)
            } else {
                ShellSlot(
                    showsCapsule = true,
                    showsToday = todayWanted,
                    shortCapsule = todayWanted || fontScale >= LARGE_TEXT_SCALE,
                )
            }
    }
}

/**
 * What a person without a calendar server is offered: the assistant's set-up chat where the assistant can set
 * accounts up, otherwise the server's own web page, so the page always has something to press.
 */
sealed interface AreasSetupOffer {
    data object Assistant : AreasSetupOffer

    data class Web(
        val url: String,
    ) : AreasSetupOffer

    /** Neither: the assistant cannot set accounts up and the server's address is not a web page. */
    data object Unavailable : AreasSetupOffer

    companion object {
        fun make(
            assistantCanSetUpAccounts: Boolean,
            serverUrl: String,
        ): AreasSetupOffer {
            if (assistantCanSetUpAccounts) return Assistant
            val trimmed = serverUrl.trim()
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return Unavailable
            val web = uri.scheme?.lowercase() in setOf("https", "http") && !uri.host.isNullOrEmpty()
            return if (web) Web(trimmed) else Unavailable
        }
    }
}

/** The Calendar tab's badge: the number of invitation items that wait, none at zero. */
object ShellBadge {
    fun text(count: Int?): String? =
        when {
            count == null || count <= 0 -> null
            count > 99 -> "99+"
            else -> count.toString()
        }
}
