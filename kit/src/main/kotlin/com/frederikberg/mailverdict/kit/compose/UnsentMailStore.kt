package com.frederikberg.mailverdict.kit.compose

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The unsent mails of the person signed in, as Mailboxes lists them. The one rule: a mail that was begun leaves only
 * by being sent, by being saved as a draft, or by a question answered with yes.
 */
class UnsentMailStore(
    private val recovery: ComposeRecovery?,
) {
    /** What a start of the app has to say about mails that were cut off; [mail] where it is about one alone. */
    data class News(
        val message: String,
        val mail: UnsentMail?,
    )

    private val _mails = MutableStateFlow(recovery?.all().orEmpty())
    val mails: StateFlow<List<UnsentMail>> = _mails.asStateFlow()

    fun refresh() {
        _mails.value = recovery?.all().orEmpty()
    }

    /** After the person said yes. */
    fun remove(mail: UnsentMail) {
        recovery?.clear(mail.id)
        refresh()
    }

    /** Once per mail; the mail itself stays listed. One that [isOpen] in a composer is on screen already. */
    fun takeNews(isOpen: (id: String) -> Boolean = { false }): News? {
        val recovery = recovery ?: return null
        refresh()
        val news = _mails.value.filter { !it.isKnown && !isOpen(it.id) }
        val newest = news.firstOrNull() ?: return null
        news.forEach { recovery.markKnown(it.id) }
        refresh()
        return if (news.size > 1) {
            News("${news.size} messages were not sent", null)
        } else {
            News("Not sent: ${newest.title}", newest)
        }
    }
}

/**
 * Which folder under [base] (one per server) holds the unsent mail of one person. Signing out leaves the folder where
 * it is, for that person's next sign-in and nobody else's.
 *
 * A person is known by the server's id for them. Starting over gives them a new one, so the folder also remembers the
 * address they sign in with, and a new id with the same address takes the mails along.
 */
class UnsentMailFolders(
    private val base: File,
) {
    /**
     * [userId] is null where the phone cannot say who it is. Nobody signed in meanwhile, so it is whoever it was last.
     */
    fun store(userId: String?): FileComposeRecovery {
        val latest = File(base, LATEST)
        val name =
            if (userId != null) {
                val name = safe(userId)
                write(latest, name)
                name
            } else {
                runCatching { latest.readText() }.getOrNull() ?: "unnamed"
            }
        return FileComposeRecovery(File(base, name))
    }

    /** The server said who is signed in: takes along what the same person began under an earlier id. */
    fun recognise(
        userId: String,
        email: String?,
    ) {
        val address = email?.lowercase()?.ifEmpty { null } ?: return
        val own = File(base, safe(userId))
        val store = FileComposeRecovery(own)
        base
            .listFiles()
            .orEmpty()
            .filter { it != own && runCatching { File(it, ADDRESS).readText() }.getOrNull() == address }
            .forEach { store.adoptAll(FileComposeRecovery(it)) }
        write(File(own, ADDRESS), address)
    }

    private fun safe(userId: String) = userId.lowercase().replace(Regex("[^a-z0-9-]"), "_")

    private fun write(
        target: File,
        text: String,
    ) {
        runCatching {
            target.parentFile.mkdirs()
            val temporary = File(target.parentFile, target.name + ".tmp")
            temporary.writeText(text)
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private companion object {
        const val ADDRESS = "address"
        const val LATEST = "latest"
    }
}
