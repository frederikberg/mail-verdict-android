package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.AssistantAllowance
import com.frederikberg.mailverdict.contract.AssistantKeyStatus
import com.frederikberg.mailverdict.contract.AssistantState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantAvailabilityTest {
    private fun state(
        available: Boolean = true,
        exhausted: Boolean = false,
    ) = AssistantState(
        allowance =
            AssistantAllowance(
                exhausted = exhausted,
                limited = true,
                resetsAt = "2027-01-01T00:00:00+00:00",
                usedFraction = 1.0,
            ),
        attachmentContentTypes = emptyList(),
        available = available,
        maxAttachmentBytes = 1,
        ownKey = AssistantKeyStatus(configured = false, applies = true),
        providerNoticePending = false,
        waitingChats = 0,
        webLookup = false,
    )

    @Test
    fun aChatNeedsTheAssistantToAnswerAndTheMonthsAllowanceToBeLeft() {
        assertTrue(state().canChat)
        assertFalse(state(exhausted = true).canChat)
        assertFalse(null.canChat)
    }

    @Test
    fun anAnsweringAssistantSetsUpAccountsEvenWithTheAllowanceUsedUp() {
        assertTrue(state().setsUpAccounts)
        assertTrue(state(exhausted = true).setsUpAccounts)
    }

    @Test
    fun anUnreadStateOrAnAssistantThatCannotAnswerSendsThePersonToTheForm() {
        assertFalse(null.setsUpAccounts)
        assertFalse(state(available = false).setsUpAccounts)
    }
}
