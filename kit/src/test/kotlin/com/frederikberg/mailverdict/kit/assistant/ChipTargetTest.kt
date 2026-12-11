package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.Chip
import com.frederikberg.mailverdict.contract.ChipKind
import org.junit.Assert.assertEquals
import org.junit.Test

class ChipTargetTest {
    private fun chip(
        kind: String,
        missing: Boolean = false,
        dav: Boolean = false,
        url: String? = null,
        accountId: String? = "a1",
    ) = Chip(ChipKind(kind), "id1", "Label", missing = missing, dav = dav, url = url, accountId = accountId)

    @Test
    fun aChipThatCannotOpenAnythingLeadsNowhere() {
        assertEquals(ChipTarget.None, ChipTarget.of(chip("mail", missing = true)))
        assertEquals(ChipTarget.None, ChipTarget.of(chip("bicycle")))
        assertEquals(ChipTarget.None, ChipTarget.of(chip("account", dav = true)))
        assertEquals(ChipTarget.None, ChipTarget.of(chip("link", url = "javascript:alert(1)")))
        assertEquals(ChipTarget.None, ChipTarget.of(chip("folder", accountId = null)))
        assertEquals(ChipTarget.None, ChipTarget.of(chip("secret")))
    }

    @Test
    fun aConversationOpensTheMessageItNames() {
        assertEquals(ChipTarget.Message("id1"), ChipTarget.of(chip("thread")))
        assertEquals(ChipTarget.Link("https://x.example"), ChipTarget.of(chip("link", url = "https://x.example")))
    }
}
