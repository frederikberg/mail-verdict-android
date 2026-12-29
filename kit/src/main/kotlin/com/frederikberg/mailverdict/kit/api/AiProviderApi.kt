package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.AiProvider
import com.frederikberg.mailverdict.contract.AiProviderAnswers
import com.frederikberg.mailverdict.kit.net.ApiClient
import kotlinx.serialization.builtins.ListSerializer

suspend fun ApiClient.listAiProviders(): List<AiProvider> =
    send(ListSerializer(AiProvider.serializer()), "/me/ai-providers")

/** Stores the person's yes or no by address and answers the list as it now stands. */
suspend fun ApiClient.answerAiProviders(answers: Map<String, Boolean>): List<AiProvider> =
    send(
        ListSerializer(AiProvider.serializer()),
        "/me/ai-providers",
        "PUT",
        body = encode(AiProviderAnswers.serializer(), AiProviderAnswers(answers)),
    )
