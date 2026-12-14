package com.frederikberg.mailverdict.settings

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.MeResponse
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.settings.AdminSettingsCategory
import com.frederikberg.mailverdict.kit.settings.AdminSettingsStore
import com.frederikberg.mailverdict.kit.settings.AdminValue
import kotlinx.coroutines.launch

/**
 * One server-wide category as a form, for an administrator. A person who is not one, or a category this
 * version does not know, gets a sentence instead: a restored back stack or an old link can land here
 * without the settings list ever having offered it.
 */
@Composable
fun AdminSettingsRoute(
    category: AdminSettingsCategory?,
    store: AdminSettingsStore?,
    me: MeResponse?,
    onBack: () -> Unit,
) {
    when {
        category == null || store == null ->
            AdminSettingsMessageScreen(
                stringResource(R.string.settings_group_admin),
                stringResource(R.string.adminsettings_unknown),
                onBack,
            )
        me?.isAdmin != true ->
            AdminSettingsMessageScreen(category.title, stringResource(R.string.adminsettings_admins_only), onBack)
        else -> AdminSettingsForm(store, category, onBack)
    }
}

@Composable
private fun AdminSettingsForm(
    store: AdminSettingsStore,
    category: AdminSettingsCategory,
    onBack: () -> Unit,
) {
    val state by store.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val keyFailure = stringResource(R.string.adminsettings_could_not_save_key)

    fun report(outcome: WriteOutcome) {
        if (outcome is WriteOutcome.Failed) scope.launch { snackbar.showSnackbar(outcome.message) }
    }
    LaunchedEffect(store) { store.load() }
    AdminSettingsScreen(
        category = category,
        state = state,
        snackbar = snackbar,
        callbacks =
            AdminSettingsCallbacks(
                onBack = onBack,
                onRetry = { scope.launch { store.load() } },
                onUpdate = { key: String, value: AdminValue -> scope.launch { report(store.update(key, value)) } },
                onProvider = { key, provider -> scope.launch { report(store.changeProvider(key, provider)) } },
                onProviderKey = { provider, secret, done ->
                    scope.launch {
                        val outcome = store.setProviderKey(provider, secret)
                        if (outcome is WriteOutcome.Failed) {
                            snackbar.showSnackbar(keyFailure.format(provider.label, outcome.message))
                        }
                        done(outcome.isDone)
                    }
                },
            ),
    )
}
