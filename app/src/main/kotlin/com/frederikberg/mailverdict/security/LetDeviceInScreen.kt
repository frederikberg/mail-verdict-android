package com.frederikberg.mailverdict.security

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.WaitingDevice
import com.frederikberg.mailverdict.kit.unlock.LettingIn
import com.frederikberg.mailverdict.kit.unlock.WaysInStore
import com.frederikberg.mailverdict.kit.unlock.shownName
import kotlinx.coroutines.launch

object LetDeviceInTags {
    const val DIGITS = "let-in-digits"
    const val CONFIRM = "let-in-confirm"
    const val REFUSE = "let-in-refuse"
    const val LATER = "let-in-later"
}

/** [problem] stands under the digits; [over] says the request ended, so there is nothing to type any more. */
data class LetDeviceInState(
    val device: WaitingDevice,
    val digits: String = "",
    val isBusy: Boolean = false,
    val problem: String? = null,
    val over: Boolean = false,
)

/** Another device asks to be let in: the two digits it shows, typed and never chosen, then the person's confirmation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LetDeviceInScreen(
    state: LetDeviceInState,
    onDigits: (String) -> Unit,
    onLetIn: () -> Unit,
    onRefuse: () -> Unit,
    onLater: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // The field is off while the server is asked and loses the keyboard with it: wrong digits are typed again at once.
    LaunchedEffect(state.over, state.isBusy) { if (!state.over && !state.isBusy) focus.requestFocus() }
    BackHandler(enabled = !state.isBusy, onBack = onLater)
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.let_in_title)) },
                navigationIcon = {
                    TextButton(
                        onClick = onLater,
                        enabled = !state.isBusy,
                        modifier = Modifier.testTag(LetDeviceInTags.LATER),
                    ) { Text(stringResource(if (state.over) R.string.let_in_done else R.string.let_in_later)) }
                },
            )
        },
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Text(state.device.shownName, style = MaterialTheme.typography.headlineSmall)
            if (state.device.visit) {
                Text(
                    stringResource(R.string.let_in_visit),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            if (state.over) {
                Text(stringResource(R.string.let_in_over), style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            Text(stringResource(R.string.let_in_warning), style = MaterialTheme.typography.bodyLarge)
            OutlinedTextField(
                value = state.digits,
                onValueChange = { typed ->
                    val two = typed.filter { it in '0'..'9' }.take(2)
                    onDigits(two)
                    // What comes next is under the number pad, which nothing else puts away.
                    if (two.length == 2) keyboard?.hide()
                },
                enabled = !state.isBusy,
                singleLine = true,
                isError = state.problem != null,
                label = { Text(stringResource(R.string.let_in_digits)) },
                supportingText = state.problem?.let { { Text(it) } },
                textStyle =
                    MaterialTheme.typography.displayMedium.copy(
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    ),
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done,
                    ),
                keyboardActions = KeyboardActions(onDone = { if (state.digits.length == 2) onLetIn() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag(LetDeviceInTags.DIGITS),
            )
            MainButton(
                stringResource(R.string.let_in_confirm),
                onLetIn,
                Modifier.testTag(LetDeviceInTags.CONFIRM),
                enabled = state.digits.length == 2,
                busy = state.isBusy,
            )
            Card {
                ActionRow(
                    stringResource(R.string.let_in_refuse),
                    icon = null,
                    onClick = onRefuse,
                    modifier = Modifier.testTag(LetDeviceInTags.REFUSE),
                    enabled = !state.isBusy,
                    destructive = true,
                )
            }
        }
    }
}

/**
 * Shows the question by itself over whatever is on screen when a device asks, and never twice for one the person put
 * off. Something being written is never covered ([busyWriting]); the question waits until it is closed. [onSaid] tells
 * the person how it ended.
 */
@Composable
fun LetDeviceInOverlay(
    store: WaysInStore,
    busyWriting: Boolean,
    onSaid: (String) -> Unit,
) {
    val waysIn by store.state.collectAsState()
    var state by remember { mutableStateOf<LetDeviceInState?>(null) }
    var digits by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current

    // The question keeps the device itself, so a request that ends elsewhere does not pull it away from under the person.
    LaunchedEffect(waysIn.asking, busyWriting, state == null) {
        val asking = waysIn.asking
        if (state == null && !busyWriting && asking != null) {
            digits = ""
            state = LetDeviceInState(asking)
        }
    }
    val shown = state ?: return

    fun close(message: String?) {
        store.putOff(shown.device)
        state = null
        if (message != null) onSaid(message)
    }
    LetDeviceInScreen(
        state = shown.copy(digits = digits),
        onDigits = {
            digits = it
            if (it.length == 1) state = shown.copy(problem = null)
        },
        onLetIn = {
            state = shown.copy(isBusy = true, problem = null)
            scope.launch {
                val outcome = store.letIn(shown.device, digits)
                state = shown.copy(isBusy = false, problem = null)
                when (outcome) {
                    LettingIn.LetIn -> close(resources.getString(R.string.let_in_is_in, shown.device.shownName))
                    LettingIn.WrongDigits -> {
                        digits = ""
                        state = shown.copy(problem = resources.getString(R.string.let_in_wrong))
                    }
                    LettingIn.Over -> state = shown.copy(problem = null, over = true)
                    LettingIn.NotConfirmed -> Unit
                    is LettingIn.Failed -> state = shown.copy(problem = outcome.sentence)
                }
            }
        },
        onRefuse = {
            state = shown.copy(isBusy = true, problem = null)
            scope.launch {
                if (store.refuse(shown.device)) {
                    close(resources.getString(R.string.let_in_not_in, shown.device.shownName))
                } else {
                    state = shown.copy(problem = resources.getString(R.string.let_in_refuse_failed))
                }
            }
        },
        onLater = { close(null) },
    )
}
