package com.frederikberg.mailverdict.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R

object WaysInCardTags {
    const val CARD = "ways-in-card"
    const val OPEN = "ways-in-card-open"
    const val LATER = "ways-in-card-later"
}

/** The one card about ways back in, on the overview while only one is proven. */
@Composable
fun WaysInCard(
    onOpen: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag(WaysInCardTags.CARD),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
        ) {
            Text(stringResource(R.string.ways_in_card_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.ways_in_card_text), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onOpen, modifier = Modifier.testTag(WaysInCardTags.OPEN)) {
                    Text(stringResource(R.string.ways_in_card_open))
                }
                TextButton(onClick = onLater, modifier = Modifier.testTag(WaysInCardTags.LATER)) {
                    Text(stringResource(R.string.ways_in_card_later))
                }
            }
        }
    }
}
