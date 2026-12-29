package com.frederikberg.mailverdict.security

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.OperatorView
import com.frederikberg.mailverdict.ui.SectionTitle

object OperatorViewTags {
    const val LIST = "operator-view"
    const val NOW = "operator-now"

    fun details(id: String) = "operator-details:$id"
}

/** The server's own sentences, shown as they come. Beside them stands what holds of every server: who the operator is, and that mail text goes to the AI provider they chose. */
@Composable
fun OperatorViewScreen(
    view: OperatorView?,
    problem: String?,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(topBar = { BackBar(stringResource(R.string.operator_title), onBack) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                view != null -> Parts(view)
                problem != null ->
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Problem(problem)
                        TextButton(onClick = onRetry) { Text(stringResource(R.string.setup_try_again)) }
                    }
                else -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
        }
    }
}

@Composable
private fun Parts(view: OperatorView) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding =
            androidx.compose.foundation.layout
                .PaddingValues(16.dp),
        modifier = Modifier.fillMaxSize().testTag(OperatorViewTags.LIST),
    ) {
        item(key = "who") { Note(stringResource(R.string.operator_who)) }
        item(key = "summary") { Text(view.summary, style = MaterialTheme.typography.bodyLarge) }
        view.now?.let {
            item(key = "now") {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth().testTag(OperatorViewTags.NOW),
                ) { Text(it, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(16.dp)) }
            }
        }
        item(key = "ai") { Text(stringResource(R.string.operator_ai), style = MaterialTheme.typography.bodyLarge) }
        items(view.parts, key = { "part:${it.id}" }) { Part(it, view) }
        if (view.beyond.isNotEmpty()) {
            item(key = "beyond") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle(stringResource(R.string.operator_beyond))
                    view.beyond.forEach { Bullet(it) }
                }
            }
        }
    }
}

@Composable
private fun Part(
    part: OperatorView.Part,
    view: OperatorView,
) {
    var open by rememberSaveable(part.id) { mutableStateOf(false) }
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(part.title, style = MaterialTheme.typography.titleMedium)
            Labelled(R.string.operator_locked, part.locked)
            Labelled(R.string.operator_seen, part.seen)
            if (part.canOpen.isNotEmpty()) {
                Text(view.canOpenMeans, style = MaterialTheme.typography.bodyMedium)
                part.canOpen.forEach { Bullet(it) }
            }
        }
        if (part.details.isEmpty()) return@Card
        HorizontalDivider()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { open = !open }
                    .testTag(OperatorViewTags.details(part.id))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                stringResource(R.string.operator_details),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            Icon(
                if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        if (open) {
            Column(
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                part.details.forEach { detail ->
                    Text(detail.about, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    detail.visible.forEach { Bullet(it) }
                }
                if (part.compares) Note(view.comparesMeans)
            }
        }
    }
}

@Composable
private fun Labelled(
    label: Int,
    text: String?,
) {
    if (text == null) return
    Column {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Bullet(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("•", style = MaterialTheme.typography.bodyMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
