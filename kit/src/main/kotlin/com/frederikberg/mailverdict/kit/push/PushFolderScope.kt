package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.contract.FolderKind
import com.frederikberg.mailverdict.contract.FolderResponse
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesSupport

/** One account's folders in the notification checklist. */
data class PushFolderGroup(
    val accountId: String,
    val accountName: String,
    val folders: List<FolderResponse>,
)

/**
 * Which folders raise a notification on this phone. A scope of `null` is the arrival-folder default:
 * everything mail arrives in, so not Sent, Drafts, Trash or Junk. Every change that lands back on exactly
 * that set collapses to `null` again, so a folder created later notifies by default instead of being
 * silently left out.
 */
object PushFolderScope {
    fun isArrivalFolder(specialUse: String?) = specialUse == null || specialUse == "inbox"

    /**
     * The checklist: real, visible folders only, grouped by account in the accounts' order, with the
     * special-use folders leading each account. An account without one is left out.
     */
    fun groups(
        accounts: List<AccountResponse>,
        foldersByAccount: Map<String, List<FolderResponse>>,
    ): List<PushFolderGroup> =
        accounts.mapNotNull { account ->
            val folders =
                MailboxesSupport.leadOrdered(
                    foldersByAccount[account.id].orEmpty().filter { it.isVisible && it.kind == FolderKind.Imap },
                    FolderResponse::specialUse,
                    FolderResponse::imapName,
                )
            if (folders.isEmpty()) null else PushFolderGroup(account.id, account.name, folders)
        }

    fun defaultIds(groups: List<PushFolderGroup>): List<String> =
        groups.flatMap { it.folders }.filter { isArrivalFolder(it.specialUse) }.map { it.id }

    fun enabledIds(
        scope: List<String>?,
        groups: List<PushFolderGroup>,
    ): Set<String> = (scope ?: defaultIds(groups)).toSet()

    fun isAccountEnabled(
        accountId: String,
        scope: List<String>?,
        groups: List<PushFolderGroup>,
    ): Boolean {
        val enabled = enabledIds(scope, groups)
        return groups.firstOrNull { it.accountId == accountId }?.folders?.any { it.id in enabled } == true
    }

    fun allEnabled(
        scope: List<String>?,
        groups: List<PushFolderGroup>,
    ): Boolean {
        val all = groups.flatMap { it.folders }.map { it.id }
        return all.isNotEmpty() && enabledIds(scope, groups).containsAll(all)
    }

    fun toggling(
        folderId: String,
        on: Boolean,
        scope: List<String>?,
        groups: List<PushFolderGroup>,
    ): List<String>? {
        val enabled = enabledIds(scope, groups)
        return collapse(if (on) enabled + folderId else enabled - folderId, groups)
    }

    /** The account's switch: on ticks its arrival folders, off clears every folder it has. */
    fun settingAccount(
        accountId: String,
        on: Boolean,
        scope: List<String>?,
        groups: List<PushFolderGroup>,
    ): List<String>? {
        val group = groups.firstOrNull { it.accountId == accountId } ?: return scope
        val enabled = enabledIds(scope, groups)
        val next =
            if (on) {
                enabled + group.folders.filter { isArrivalFolder(it.specialUse) }.map { it.id }
            } else {
                enabled - group.folders.map { it.id }.toSet()
            }
        return collapse(next, groups)
    }

    /** Select All, or Deselect All when everything is already ticked. */
    fun togglingAll(
        scope: List<String>?,
        groups: List<PushFolderGroup>,
    ): List<String>? =
        if (allEnabled(
                scope,
                groups,
            )
        ) {
            emptyList()
        } else {
            collapse(groups.flatMap { it.folders }.map { it.id }.toSet(), groups)
        }

    /** `null` when [enabled] is exactly the default; otherwise the ids in checklist order. */
    private fun collapse(
        enabled: Set<String>,
        groups: List<PushFolderGroup>,
    ): List<String>? {
        if (enabled == defaultIds(groups).toSet()) return null
        val ordered = groups.flatMap { it.folders }.map { it.id }.filter { it in enabled }
        // A scope can name a folder that is hidden now; keep it rather than dropping it unasked.
        return ordered + (enabled - ordered.toSet()).sorted()
    }
}
