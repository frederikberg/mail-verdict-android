package com.frederikberg.mailverdict.ui

import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.frederikberg.mailverdict.contacts.largeText

/** An area's round create button; at the largest text sizes the small one, so it covers less of the rows' words. */
@Composable
fun CreateButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (largeText()) {
        SmallFloatingActionButton(onClick = onClick, modifier = modifier, content = content)
    } else {
        FloatingActionButton(onClick = onClick, modifier = modifier, content = content)
    }
}
