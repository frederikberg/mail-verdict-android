package com.frederikberg.mailverdict.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.AiProvider
import com.frederikberg.mailverdict.contract.AiPurpose
import com.frederikberg.mailverdict.kit.ai.AiProviderWords
import com.frederikberg.mailverdict.kit.ai.AiProvidersState
import com.frederikberg.mailverdict.kit.session.Connection
import kotlinx.coroutines.launch

object AiProviderTags {
    const val QUESTION = "ai-question"
    const val YES = "ai-question-yes"
    const val NO = "ai-question-no"
    const val OFF = "ai-off"
    const val ALLOW = "ai-allow"
}

/** The answer a tap gives for some providers, as the screens pass it on. */
typealias AiAnswer = (providers: List<AiProvider>, agreed: Boolean) -> Unit

/** What a screen needs to ask about AI providers and take the answer. */
class AiProvidersUi(
    val state: AiProvidersState,
    val onAnswer: AiAnswer,
)

/** The connection's answers about AI providers; a tap stores in the app's scope, so leaving the screen loses nothing. */
@Composable
fun rememberAiProviders(
    graph: AppGraph,
    connection: Connection,
): AiProvidersUi {
    val state by connection.aiProviders.state.collectAsState()
    return AiProvidersUi(state) { providers, agreed ->
        graph.appScope.launch { connection.aiProviders.answer(providers, agreed) }
    }
}

/** The one question, asked above the mail until it is answered for every open address at once. */
@Composable
fun AiProviderQuestion(
    ai: AiProvidersUi,
    modifier: Modifier = Modifier,
) {
    val open = ai.state.open
    if (open.isEmpty()) return
    AiCard(modifier.testTag(AiProviderTags.QUESTION)) {
        Text(AiProviderWords.question(open), style = MaterialTheme.typography.bodyMedium)
        ai.state.problem?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { ai.onAnswer(open, true) },
                enabled = !ai.state.isAnswering,
                modifier = Modifier.testTag(AiProviderTags.YES),
            ) { Text(stringResource(R.string.ai_yes)) }
            TextButton(
                onClick = { ai.onAnswer(open, false) },
                enabled = !ai.state.isAnswering,
                modifier = Modifier.testTag(AiProviderTags.NO),
            ) { Text(stringResource(R.string.ai_no)) }
        }
    }
}

/** Where the assistant's answer would be: the question, or after a no the way back. Nothing once it is allowed. */
@Composable
fun AssistantAiNotice(
    ai: AiProvidersUi,
    modifier: Modifier = Modifier,
) {
    if (ai.state.open.any { AiPurpose.Assistant in it.purposes }) {
        AiProviderQuestion(ai, modifier)
        return
    }
    val refused = ai.state.withoutAgreement(AiPurpose.Assistant)
    if (refused.isEmpty()) return
    AiCard(modifier.testTag(AiProviderTags.OFF)) {
        Text(
            stringResource(R.string.ai_assistant_off, AiProviderWords.label(refused.first())),
            style = MaterialTheme.typography.bodyMedium,
        )
        ai.state.problem?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        TextButton(
            onClick = { ai.onAnswer(refused, true) },
            enabled = !ai.state.isAnswering,
            modifier = Modifier.testTag(AiProviderTags.ALLOW),
        ) { Text(stringResource(R.string.ai_allow)) }
    }
}

@Composable
private fun AiCard(
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
        ) { content() }
    }
}
