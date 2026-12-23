package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.ChatStarter
import com.frederikberg.mailverdict.contract.ChatStarterIntent
import com.frederikberg.mailverdict.contract.ChatStarterKind
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AssistantOpeningTest {
    private fun mail(intent: ChatStarterIntent?) = ChatStarter(ChatStarterKind.Mail, messageId = "m", intent = intent)

    @Test
    fun onlyTheMailEntriesThatAskForSomethingSpecificStartTheAssistantAtOnce() {
        listOf(
            ChatStarterIntent.Summarise,
            ChatStarterIntent.DraftReply,
            ChatStarterIntent.AddToCalendar,
            ChatStarterIntent.AddToContacts,
        ).forEach { assertNotNull(mail(it).openingText) }

        assertNull(mail(ChatStarterIntent.Ask).openingText)
        assertNull(mail(null).openingText)
        assertNull(ChatStarter(ChatStarterKind.Rule, messageId = "m", intent = ChatStarterIntent.Summarise).openingText)
        assertNull(ChatStarter().openingText)
    }
}
