package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.orders.isUnreachable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A read of the whole book under way: how many contacts it has read, and of how many when the server says. */
data class ContactReading(
    val read: Int,
    val total: Int?,
)

data class ContactsState(
    val book: ContactBook = ContactBook.EMPTY,
    /** The copy on the phone has been looked at; before that nothing is known, not even that the book is empty. */
    val opened: Boolean = false,
    /** A read of the whole book is running. */
    val reading: ContactReading? = null,
    /** When a read of the whole book last finished; null until one has, so an empty book is only empty once it is set. */
    val completeAtMs: Long? = null,
    /** The last refresh could not reach the server: what is shown is the copy saved at [completeAtMs]. */
    val unreachable: Boolean = false,
    /** The server's words when the last refresh failed for another reason; the list stays as it was. */
    val refreshError: String? = null,
    val filter: ContactFilter = ContactFilter.All,
) {
    /** Nothing to show and nothing coming: the address book is empty. */
    val isEmpty: Boolean get() = completeAtMs != null && reading == null && book.size == 0
}

/**
 * The whole address book on the phone. It opens from the copy kept in [copy] at once, then reads every
 * page of the book from the server in the background, keeping the copy current: rows appear as pages
 * arrive, a contact the read no longer finds is removed once the server confirms it is gone, and an
 * interrupted read goes on from its last page the next time. `contact.object` live events change single
 * contacts in between; a burst of them, an address book change or a resync reads the whole book again.
 *
 * A refresh reads the whole book because the server offers nothing narrower: no list of what changed
 * since a moment, nor of what was removed. Search, sections and group counts are worked out on the phone
 * from [ContactsState.book].
 */
class ContactStore(
    private val source: ContactBookSource,
    private val copy: ContactCopy,
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(ContactsState())
    val state: StateFlow<ContactsState> = _state.asStateFlow()

    private val lock = Mutex()
    private val contacts = LinkedHashMap<String, ContactResponse>()
    private var addressbooks: List<AddressbookSummaryResponse> = emptyList()
    private var groupCards: List<ContactGroupCard> = emptyList()
    private var completeAtMs: Long? = null
    private var progress: ContactReadProgress? = null

    /** Contacts removed by a live event while a read is under way, which a page read before the removal must not bring back. */
    private val removedDuringRead = HashSet<String>()

    private var opening: Job? = null
    private var reading: Job? = null

    /** The list's place per filter: the key of the row at the top and its offset, so coming back lands on the same contact. */
    val places = HashMap<ContactFilter, Pair<String, Int>>()

    private var started = false

    /**
     * Opens the saved copy and reads the book from the server, once for the store's life; afterwards
     * live events keep it current, so a return to the list reads nothing again. Safe to call on every visit.
     */
    fun start() {
        open()
        synchronized(this) {
            if (started) return
            started = true
        }
        refresh()
    }

    /** Reads the whole book from the server unless a read is already running. */
    fun refresh(): Job =
        synchronized(this) {
            reading?.takeIf { it.isActive } ?: scope
                .launch {
                    open().join()
                    readWholeBook()
                }.also { reading = it }
        }

    fun setFilter(filter: ContactFilter) = _state.update { it.copy(filter = filter) }

    /** Follows `contact.*` events and resyncs; a network path coming back retries a refresh that could not reach the server. */
    fun follow(
        events: Flow<List<LiveEvent>>,
        pathRestored: Flow<Unit>,
    ) {
        scope.launch { events.collect { batch -> apply(batch.map { it.invalidation }) } }
        scope.launch { pathRestored.collect { if (_state.value.unreachable) refresh() } }
    }

    private fun open(): Job =
        synchronized(this) {
            opening ?: scope
                .launch {
                    val saved = runCatching { copy.read() }.getOrNull()
                    lock.withLock {
                        if (saved != null) {
                            saved.contacts.forEach { contacts.putIfAbsent(it.id, it) }
                            addressbooks = saved.addressbooks
                            groupCards = saved.groupCards
                            completeAtMs = saved.completeAtMs
                            progress = saved.progress
                        }
                        publish { it.copy(opened = true, completeAtMs = completeAtMs) }
                    }
                }.also { opening = it }
        }

    private suspend fun readWholeBook() {
        try {
            val seen = HashSet<String>()
            var cursor: String? = null
            lock.withLock {
                removedDuringRead.clear()
                progress?.let {
                    seen += it.seen
                    cursor = it.cursor
                }
                _state.update { it.copy(reading = ContactReading(seen.size, null)) }
            }
            while (true) {
                val page = source.page(cursor)
                cursor = page.nextCursor
                val more = page.hasMore && cursor != null
                lock.withLock {
                    page.contacts.filterNot { it.id in removedDuringRead }.forEach {
                        contacts[it.id] = it
                        seen += it.id
                    }
                    progress = if (more) ContactReadProgress(cursor!!, seen.toList()) else null
                    publish { it.copy(reading = ContactReading(seen.size, page.total)) }
                    save()
                }
                if (!more) break
            }
            val books = source.addressbooks()
            val cards = source.groupCards()
            val cardIds = cards.map { it.id.substringAfter(':') }.toSet()
            val missing = lock.withLock { contacts.keys - seen }
            val gone = confirmGone(missing)
            lock.withLock {
                gone.forEach { contacts.remove(it) }
                cardIds.forEach { contacts.remove(it) }
                addressbooks = books
                groupCards = cards
                completeAtMs = nowMs()
                progress = null
                publish {
                    it.copy(reading = null, completeAtMs = completeAtMs, unreachable = false, refreshError = null)
                }
                save()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            lock.withLock {
                publish {
                    it.copy(
                        reading = null,
                        unreachable = e.isUnreachable(),
                        refreshError = if (e.isUnreachable()) null else e.userMessage,
                    )
                }
            }
        }
    }

    /**
     * Which of the contacts a read did not find are really gone. The server pages by an offset, so a
     * contact deleted during the read shifts the rest by one and one contact can be skipped; a few are
     * asked for one by one, while many missing at once is a removal in bulk and is taken as it is.
     */
    private suspend fun confirmGone(missing: Set<String>): Set<String> {
        if (missing.size > CHECK_ONE_BY_ONE) return missing
        return missing
            .filter { id ->
                val now = source.contact(id)
                if (now != null) lock.withLock { contacts[id] = now }
                now == null
            }.toSet()
    }

    private suspend fun apply(invalidations: List<LiveInvalidation>) {
        val changes = invalidations.filterIsInstance<LiveInvalidation.ContactChanged>()
        val whole =
            invalidations.any { it is LiveInvalidation.Resync || it is LiveInvalidation.AddressbooksChanged } ||
                changes.size > LIVE_ONE_BY_ONE ||
                changes.any { change -> groupCards.any { it.id.substringAfter(':') == change.contactId } }
        if (whole) {
            refresh()
            return
        }
        for (change in changes.distinctBy { it.contactId }) {
            val id = change.contactId ?: continue
            val now =
                if (change.op == DELETE) {
                    null
                } else {
                    try {
                        source.contact(id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: ApiError) {
                        // The next refresh reads it.
                        continue
                    }
                }
            lock.withLock {
                if (now == null) {
                    contacts.remove(id)
                    if (reading?.isActive == true) removedDuringRead += id
                } else {
                    contacts[id] = now
                }
                publish { it }
                save()
            }
        }
    }

    /** Rebuilds the book from what is held and applies [change]; called with [lock] held. */
    private fun publish(change: (ContactsState) -> ContactsState) {
        val book = ContactBook.of(contacts.values, groupCards, addressbooks)
        _state.update { current ->
            val next = change(current).copy(book = book)
            if (book.has(next.filter)) next else next.copy(filter = ContactFilter.All)
        }
    }

    /** Called with [lock] held. */
    private suspend fun save() {
        val saved = SavedContacts(contacts.values.toList(), addressbooks, groupCards, completeAtMs, progress)
        runCatching { copy.write(saved) }
    }

    private companion object {
        /** Up to this many contacts a read did not find are asked for one by one before they are removed. */
        const val CHECK_ONE_BY_ONE = 20

        /** Up to this many `contact.object` events in one delivery are read one by one; more read the whole book. */
        const val LIVE_ONE_BY_ONE = 25

        const val DELETE = "delete"
    }
}
