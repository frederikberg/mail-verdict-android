package com.frederikberg.mailverdict.mailboxes

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * One row in the overview's entries block, supplied by the navigation wiring so an area can add its
 * own way in without the overview knowing it. A [badge] of zero draws no chip; an [action] is the word
 * at the row's end that says what a tap does ("Set up").
 */
data class MailboxesEntry(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val badge: Int = 0,
    val action: String? = null,
)
