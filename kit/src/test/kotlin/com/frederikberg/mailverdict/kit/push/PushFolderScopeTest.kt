package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.contract.FolderKind
import com.frederikberg.mailverdict.contract.FolderResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PushFolderScopeTest {
    private fun folder(
        id: String,
        specialUse: String? = null,
    ) = FolderResponse(id = id, accountId = "a", imapName = id, specialUse = specialUse)

    private val groups =
        listOf(
            PushFolderGroup("a", "Private", listOf(folder("inbox", "inbox"), folder("sent", "sent"), folder("news"))),
            PushFolderGroup("b", "Work", listOf(folder("work-inbox", "inbox"), folder("trash", "trash"))),
        )

    @Test
    fun withoutAScopeTheFoldersMailArrivesInNotify() {
        assertEquals(setOf("inbox", "news", "work-inbox"), PushFolderScope.enabledIds(null, groups))
    }

    @Test
    fun tickingAFolderKeepsTheRestAndUntickingItAgainReturnsToTheDefault() {
        val ticked = PushFolderScope.toggling("sent", true, null, groups)
        assertEquals(listOf("inbox", "sent", "news", "work-inbox"), ticked)
        assertNull(PushFolderScope.toggling("sent", false, ticked, groups))
    }

    @Test
    fun theAccountSwitchTicksItsArrivalFoldersOrClearsItsWholeChecklist() {
        val off = PushFolderScope.settingAccount("a", false, null, groups)
        assertEquals(listOf("work-inbox"), off)
        assertFalse(PushFolderScope.isAccountEnabled("a", off, groups))
        assertNull(PushFolderScope.settingAccount("a", true, off, groups))
    }

    @Test
    fun selectAllThenDeselectAll() {
        val all = PushFolderScope.togglingAll(null, groups)
        assertTrue(PushFolderScope.allEnabled(all, groups))
        assertEquals(emptyList<String>(), PushFolderScope.togglingAll(all, groups))
    }

    @Test
    fun aFolderHiddenSinceItWasChosenStaysInTheScope() {
        val scope = PushFolderScope.toggling("sent", true, listOf("inbox", "hidden-one"), groups)
        assertEquals(listOf("inbox", "sent", "hidden-one"), scope)
    }

    @Test
    fun theChecklistLeavesOutHiddenFoldersTheGlacierAndAccountsWithNothingToPick() {
        val accounts =
            listOf("a", "b").map {
                com.frederikberg.mailverdict.contract.AccountResponse(
                    id = it,
                    name = it,
                    imapHost = "h",
                    imapPort = 993,
                    imapUser = "u",
                    state = "active",
                    createdAt = "2026-01-01T00:00:00+00:00",
                    updatedAt = "2026-01-01T00:00:00+00:00",
                )
            }
        val built =
            PushFolderScope.groups(
                accounts,
                mapOf(
                    "a" to
                        listOf(
                            folder("zeta"),
                            folder("inbox", "inbox"),
                            FolderResponse("h", "a", "Hidden", isVisible = false),
                            FolderResponse("g", "a", "Glacier", kind = FolderKind.Glacier),
                        ),
                    "b" to listOf(FolderResponse("h2", "b", "Hidden", isVisible = false)),
                ),
            )
        assertEquals(listOf("a"), built.map { it.accountId })
        assertEquals(listOf("inbox", "zeta"), built.single().folders.map { it.id })
    }
}
