package com.frederikberg.mailverdict.kit.compose

import com.frederikberg.mailverdict.contract.ContactSearchHitOut
import com.frederikberg.mailverdict.contract.NotificationResponse
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.session.Connection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * The composer's stores for one connection: one [ComposerStore] per open composer, so a rotation
 * keeps what was typed, and the undo-send store, which outlives every composer.
 */
class ComposeArea(
    connection: Connection,
    private val scope: CoroutineScope,
    /** Null in a run that keeps nothing on the device. */
    private val recovery: ComposeRecovery?,
    private val backend: ApiComposerBackend = ApiComposerBackend(connection.api),
    /** Who an address typed so far may be: the server's match, or a fixture run's canned people narrowed to it. */
    private val searchContacts: suspend (String) -> List<ContactSearchHitOut> = backend::searchContacts,
    private val hasNetwork: () -> Boolean = { connection.reachability.value != Reachability.Offline },
) {
    private val composers = HashMap<String, ComposerStore>()

    /** What a mail held inside its undo window was taken up from, for the composer an Undo opens. */
    private val held = HashMap<String, ServerLink>()

    /** What the person began to write and has not sent. */
    val unsent = UnsentMailStore(recovery)
    private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** What a closed composer tells the person ("Draft saved", "Send cancelled"), shown wherever they are. */
    val notices: SharedFlow<String> = _notices.asSharedFlow()

    val undoSend: UndoSendStore =
        UndoSendStore(backend, scope).also {
            it.follow(connection.liveEventHub.events)
        }

    /** A kept mail that is open under another composer already is that composer: two of them would write one text. */
    @Synchronized
    fun composer(intent: ComposeIntent): ComposerStore =
        composers[intent.id] ?: writerOf(intent) ?: open(intent).also { composers[intent.id] = it }

    private fun writerOf(intent: ComposeIntent): ComposerStore? =
        if (intent.kind == ComposeIntent.Kind.Unsent) composers.values.firstOrNull { it.keptId == intent.id } else null

    @Synchronized
    private fun isOpen(keptId: String): Boolean = composers.values.any { it.keptId == keptId }

    private fun open(intent: ComposeIntent): ComposerStore {
        val restoration =
            (intent.kind as? ComposeIntent.Kind.UndoRestore)?.let {
                undoSend.restoration(
                    it.pendingSendId,
                )
            }
        return ComposerStore(
            intent,
            backend,
            scope,
            recovery,
            restoration,
            hasNetwork = hasNetwork,
            isOpenElsewhere = ::isOpen,
            restoredLink = (intent.kind as? ComposeIntent.Kind.UndoRestore)?.let { held[it.pendingSendId] },
            onHeld = { pendingSendId, link -> synchronized(this) { held[pendingSendId] = link } },
        ).also { it.startRecovery() }
    }

    /** Suggestions live in the screen's own [screenScope], so they end with it. */
    fun suggestions(
        screenScope: CoroutineScope,
    ): RecipientSuggestions = RecipientSuggestions(searchContacts, screenScope)

    /** Drops a closed composer, and the files a restored send was holding for it. */
    @Synchronized
    fun close(intent: ComposeIntent) {
        (composers[intent.id] ?: writerOf(intent))?.let { closed ->
            closed.stop()
            composers.values.removeAll { it === closed }
        }
        unsent.refresh()
        (intent.kind as? ComposeIntent.Kind.UndoRestore)?.let { undoSend.forget(it.pendingSendId) }
    }

    /** Ties the server's notices to the mails kept here that are the same ones. */
    fun link(notifications: List<NotificationResponse>) = unsent.link(notifications, ::isOpen)

    /** The composer on the text of a message the server gave up, or why it cannot be had. */
    suspend fun takeUp(outboxId: String): TakenUp {
        val recovery = recovery ?: return TakenUp.Refused(NOT_HERE)
        return when (val result = UnsentReopen(backend, recovery).takeUp(outboxId)) {
            is UnsentReopen.Result.Ready -> {
                unsent.refresh()
                TakenUp.Open(ComposeIntent(ComposeIntent.Kind.Unsent, result.id))
            }

            is UnsentReopen.Result.Failed -> {
                TakenUp.Refused(result.message)
            }
        }
    }

    sealed interface TakenUp {
        data class Open(
            val intent: ComposeIntent,
        ) : TakenUp

        data class Refused(
            val message: String,
        ) : TakenUp
    }

    /** What a start of the app has to say about mails that were cut off. */
    fun takeUnsentNews(): UnsentMailStore.News? = unsent.takeNews(::isOpen)

    fun notify(message: String) {
        _notices.tryEmit(message)
    }

    private companion object {
        const val NOT_HERE = "This app keeps nothing on the phone, so it cannot open the message."
    }
}
