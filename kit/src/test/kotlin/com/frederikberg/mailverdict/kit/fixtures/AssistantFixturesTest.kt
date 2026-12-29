package com.frederikberg.mailverdict.kit.fixtures

import com.frederikberg.mailverdict.contract.AssistantState
import com.frederikberg.mailverdict.contract.ChatDetail
import com.frederikberg.mailverdict.contract.ChatList
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.ItemsPage
import com.frederikberg.mailverdict.contract.UnknownItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The fixture chat is what the screenshots and fixture mode show: it must decode, and hold every kind. */
class AssistantFixturesTest {
    private val routes = AssistantFixtures.routes

    @Test
    fun theFixtureChatHoldsEveryKnownKindAndOneUnknown() {
        val page = ContractJson.decodeFromString(ItemsPage.serializer(), AssistantFixtures.itemsPage)
        val kinds = page.items.map { it::class.simpleName }.toSet()

        assertEquals(12, kinds.size)
        assertTrue(page.items.any { it is UnknownItem })
        assertEquals(page.items.sortedBy { it.seq }, page.items)
    }

    @Test
    fun everyOtherRouteDecodes() {
        ContractJson.decodeFromString(AssistantState.serializer(), routes.getValue("GET /api/assistant"))
        ContractJson.decodeFromString(ChatList.serializer(), routes.getValue("POST /api/assistant/chats/list"))
        ContractJson.decodeFromString(
            ChatDetail.serializer(),
            routes.getValue("GET /api/assistant/chats/${AssistantFixtures.CHAT}"),
        )
        ContractJson.decodeFromString(
            EventInstanceOut.serializer(),
            routes.getValue("GET /api/calendar/events/${AssistantFixtures.EVENT}"),
        )
        ContractJson.decodeFromString(
            ContactResponse.serializer(),
            routes.getValue("GET /api/contacts/${AssistantFixtures.CONTACT}"),
        )
    }
}
