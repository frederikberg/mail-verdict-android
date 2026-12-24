package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.contract.AddressbookSummaryResponse
import com.frederikberg.mailverdict.contract.ContactCreateRequest
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContactUpdateRequest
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
    /** When the book was last brought up to date with the server; null until a whole read has finished once. */
    val completeAtMs: Long? = null,
    /** The last refresh could not reach the server: what is shown is the copy saved at [completeAtMs]. */
    val unreachable: Boolean = false,
    /** The server's words when the last refresh failed for another reason; the list stays as it was. */
    val refreshError: String? = null,
    val filter: ContactFilter = ContactFilter.All,
    /** The contacts last mailed with that are in the book, most recent first. */
    val recent: List<ContactResponse> = emptyList(),
) {
    /** Nothing to show and nothing coming: the address book is empty. */
    val isEmpty: Boolean get() = completeAtMs != null && reading == null && book.size == 0
}

/**
 * The whole address book on the phone. It opens from the copy kept in [copy] at once. The first time, it
 * reads every page of the book in the background (rows appear as pages arrive; an interrupted read goes on
 * from its last page); after that a refresh asks the server only what changed and what was removed since
 * the token the last one ended on, and reads the whole book again only when the server asks for that.
 * `contact.object` live events change single contacts in between; a burst of them, an address book change
 * or a resync refresh. The answers to the app's own writes are kept at once, so a save shows before its
 * live event arrives.
 *
 * Search, sections and group counts are worked out on the phone from [ContactsState.book].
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
    private var syncToken: String? = null
    private var recent: List<String> = emptyList()

    /** Contacts removed by a live event or a delete while a read is under way, which a page read before must not bring back. */
    private val removedDuringRead = HashSet<String>()

    private var opening: Job? = null
    private var reading: Job? = null

    /** The list's place per filter: the key of the row at the top and its offset, so coming back lands on the same contact. */
    val places = HashMap<ContactFilter, Pair<String, Int>>()

    private var started = false

    /**
     * Opens the saved copy and refreshes from the server, once for the store's life; afterwards live events
     * keep it current, so a return to the list reads nothing again. Safe to call on every visit.
     */
    fun start() {
        open()
        synchronized(this) {
            if (started) return
            started = true
        }
        refresh()
    }

    /** Brings the book up to date with the server unless a refresh is already running. */
    fun refresh(): Job =
        synchronized(this) {
            reading?.takeIf { it.isActive } ?: scope
                .launch {
                    open().join()
                    try {
                        // A book that holds nobody costs one page to read whole, and the whole read is what brings
                        // back contacts the changes feed does not name: address books that left the server (a
                        // refused sign-in reads as none) and came back.
                        val (token, books) =
                            lock.withLock {
                                syncToken.takeIf {
                                    progress == null && completeAtMs != null && contacts.isNotEmpty()
                                } to
                                    addressbooks.map { it.id }.toSet()
                            }
                        val whole = token == null || !readChanges(token)
                        if (whole) readWholeBook()
                        readAround()
                        if (!whole && lock.withLock { addressbooks.map { it.id }.toSet() } != books) readWholeBook()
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

    /** Creates a contact and keeps the server's answer. Throws the server's refusal. */
    suspend fun create(request: ContactCreateRequest): ContactResponse = source.create(request).also { keep(it) }

    /** Changes a contact and keeps the server's answer. Throws the server's refusal. */
    suspend fun update(
        id: String,
        request: ContactUpdateRequest,
    ): ContactResponse = source.update(id, request).also { keep(it) }

    /** Deletes a contact and takes it out of the book. Throws the server's refusal. */
    suspend fun delete(id: String) {
        source.delete(id)
        lock.withLock {
            contacts.remove(id)
            if (reading?.isActive == true) removedDuringRead += id
            publish { it }
            save()
        }
    }

    private suspend fun keep(contact: ContactResponse) =
        lock.withLock {
            contacts[contact.id] = contact
            publish { it }
            save()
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
                            syncToken = saved.syncToken
                            recent = saved.recent
                        }
                        publish { it.copy(opened = true, completeAtMs = completeAtMs) }
                    }
                }.also { opening = it }
        }

    /** Applies what changed since [token]; false when the server asks for the whole book instead. */
    private suspend fun readChanges(token: String): Boolean {
        val changes = source.changes(token) ?: return false
        lock.withLock {
            applyChanges(changes)
            completeAtMs = nowMs()
            publish { it.copy(completeAtMs = completeAtMs, unreachable = false, refreshError = null) }
            save()
        }
        return true
    }

    /** Called with [lock] held. */
    private fun applyChanges(changes: ContactChangeSet) {
        changes.changed.forEach { contacts[it.id] = it }
        changes.removed.forEach { contacts.remove(it) }
        syncToken = changes.syncToken
    }

    /**
     * Reads every page, going on from where an interrupted read stopped. The pages are ordered by a key, so
     * a contact held but not read was deleted, unless the changes since the read began (asked right after
     * it) say it was moved or renamed under the read.
     */
    private suspend fun readWholeBook() {
        val seen = HashSet<String>()
        var cursor: String? = null
        var total: Int? = null
        var token: String? = null
        lock.withLock {
            removedDuringRead.clear()
            progress?.let {
                seen += it.seen
                cursor = it.cursor
                total = it.total
                token = it.syncToken
            }
            _state.update { it.copy(reading = ContactReading(seen.size, total)) }
        }
        while (true) {
            val page = source.page(cursor)
            if (cursor == null) {
                total = page.total
                token = page.syncToken
            }
            cursor = page.nextCursor
            val more = page.hasMore && cursor != null
            lock.withLock {
                page.contacts.filterNot { it.id in removedDuringRead }.forEach {
                    contacts[it.id] = it
                    seen += it.id
                }
                progress = if (more) ContactReadProgress(cursor, seen.toList(), total, token) else null
                publish { it.copy(reading = ContactReading(seen.size, total)) }
                save()
            }
            if (!more) break
        }
        val during = token?.let { source.changes(it) }
        lock.withLock {
            // Taken out first and put back by the changes since the read began: a contact renamed so that it
            // sorted behind the cursor was not read, but is among them.
            (contacts.keys - seen).forEach { contacts.remove(it) }
            if (during != null) applyChanges(during) else syncToken = token
            completeAtMs = nowMs()
            progress = null
            publish {
                it.copy(reading = null, completeAtMs = completeAtMs, unreachable = false, refreshError = null)
            }
            save()
        }
    }

    /** The address books, the group cards and the contacts last mailed with, read after the contacts. */
    private suspend fun readAround() {
        val books = source.addressbooks()
        val cards = source.groupCards()
        val lastMailed =
            try {
                source.recent().map { it.id }
            } catch (e: CancellationException) {
                throw e
            } catch (_: ApiError) {
                // The row is a convenience: without an answer it keeps what it showed.
                null
            }
        val cardIds = cards.map { it.id.substringAfter(':') }.toSet()
        lock.withLock {
            cardIds.forEach { contacts.remove(it) }
            addressbooks = books
            groupCards = cards
            lastMailed?.let { recent = it }
            publish { it }
            save()
        }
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
        val lastMailed = recent.mapNotNull { book.contact(it) }
        _state.update { current ->
            val next = change(current).copy(book = book, recent = lastMailed)
            if (book.has(next.filter)) next else next.copy(filter = ContactFilter.All)
        }
    }

    /** Called with [lock] held. */
    private suspend fun save() {
        val saved =
            SavedContacts(
                contacts.values.toList(),
                addressbooks,
                groupCards,
                completeAtMs,
                progress,
                syncToken,
                recent,
            )
        runCatching { copy.write(saved) }
    }

    private companion object {
        /** Up to this many `contact.object` events in one delivery are read one by one; more refresh. */
        const val LIVE_ONE_BY_ONE = 25

        const val DELETE = "delete"
    }
}
