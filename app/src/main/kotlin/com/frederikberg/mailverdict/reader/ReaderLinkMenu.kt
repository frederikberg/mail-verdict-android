package com.frederikberg.mailverdict.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R

object ReaderLinkMenuTags {
    const val MENU = "reader-link-menu"
    const val SHOW_PERSON = "reader-link-show-person"
    const val NEW_MESSAGE = "reader-link-new-message"
    const val COPY = "reader-link-copy"
    const val COPY_ALL = "reader-link-copy-all"
    const val CALL = "reader-link-call"
    const val MESSAGE = "reader-link-message"
    const val ADD_TO_A_CONTACT = "reader-link-add-to-a-contact"
    const val OWNER = "reader-link-owner"
}

/**
 * One line of the menu: its words, its icon, and what it does; [leads] marks the line that opens the person's
 * page, the one line in the accent colour.
 */
class LinkMenuLine(
    val label: String,
    val tag: String,
    val icon: @Composable () -> Painter,
    val leads: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * What a tapped address or phone number in a message offers, under the address or number itself and, for a
 * contact's number, whose it is ([subtitle]): the person's page first, then what the address or number can do.
 * Every line closes the menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderLinkMenu(
    title: String,
    lines: List<LinkMenuLine>,
    onDismiss: () -> Unit,
    subtitle: String? = null,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag(ReaderLinkMenuTags.MENU),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            )
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 24.dp, end = 24.dp, bottom = 8.dp)
                            .testTag(ReaderLinkMenuTags.OWNER),
                )
            }
            lines.forEach { line ->
                val color = if (line.leads) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable {
                            onDismiss()
                            line.onClick()
                        }.padding(horizontal = 24.dp)
                        .testTag(line.tag),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        line.icon(),
                        contentDescription = null,
                        tint = if (line.leads) color else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.width(16.dp))
                    Text(line.label, style = MaterialTheme.typography.bodyLarge, color = color)
                }
            }
        }
    }
}

/** The icons the menu's lines use. */
object LinkMenuIcons {
    val person: @Composable () -> Painter = { rememberVectorPainter(Icons.Outlined.Person) }
    val mail: @Composable () -> Painter = { rememberVectorPainter(Icons.Outlined.Email) }
    val copy: @Composable () -> Painter = { painterResource(R.drawable.ic_contact_copy) }
    val call: @Composable () -> Painter = { rememberVectorPainter(Icons.Outlined.Call) }
    val message: @Composable () -> Painter = { painterResource(R.drawable.ic_contact_message) }
    val add: @Composable () -> Painter = { painterResource(R.drawable.ic_contact_add) }
}
