package com.frederikberg.mailverdict.assistant

import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.contract.ChatStarter
import com.frederikberg.mailverdict.kit.assistant.AssistantChatStore
import com.frederikberg.mailverdict.kit.assistant.AssistantChatsStore
import com.frederikberg.mailverdict.kit.assistant.AssistantSettingsStore
import com.frederikberg.mailverdict.kit.session.Connection

/** The chat list and the assistant's state of [connection], kept current from the live stream while it lasts. */
fun AppGraph.assistantChatsStore(connection: Connection): AssistantChatsStore =
    connectionStores.get(connection, AssistantChatsStore::class) { scope ->
        AssistantChatsStore(connection.api, scope).also { it.follow(connection.liveEventHub.events) }
    }

/** The person's own assistant settings and notes. */
fun AppGraph.assistantSettingsStore(connection: Connection): AssistantSettingsStore =
    connectionStores.get(connection, AssistantSettingsStore::class) { scope ->
        AssistantSettingsStore(connection.api, scope).also { it.follow(connection.liveEventHub.events) }
    }

/**
 * One chat, by its id; a chat not opened yet by [draftKey], which names the one draft its screen holds
 * until the first message creates it.
 */
fun AppGraph.assistantChatStore(
    connection: Connection,
    chatId: String?,
    draftKey: String,
    starter: ChatStarter,
): AssistantChatStore =
    connectionStores.get(connection, "assistant-chat:${chatId ?: "draft:$draftKey"}") { scope ->
        AssistantChatStore(connection.api, scope, chatId, starter).also { it.follow(connection.liveEventHub.events) }
    }
