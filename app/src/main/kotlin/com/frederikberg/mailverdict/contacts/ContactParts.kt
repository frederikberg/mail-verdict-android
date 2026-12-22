package com.frederikberg.mailverdict.contacts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.ContactPhotoKind
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.kit.avatars.AvatarPhotoSource
import com.frederikberg.mailverdict.kit.contacts.ContactNames

/** A pill's tone: red for today, blue for soon, grey for plain information. */
enum class PillTone { Today, Soon, Plain }

/** A small rounded label with the birthday cake in front, as rows and the person's page mark a birthday. */
@Composable
fun BirthdayPill(
    text: String,
    tone: PillTone,
    modifier: Modifier = Modifier,
    withIcon: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val (container, content) =
        when (tone) {
            PillTone.Today -> colors.errorContainer to colors.onErrorContainer
            PillTone.Soon -> colors.primaryContainer to colors.onPrimaryContainer
            PillTone.Plain -> colors.surfaceContainerHighest to colors.onSurfaceVariant
        }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = container, contentColor = content, modifier = modifier) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (withIcon) {
                Icon(painterResource(R.drawable.ic_contact_birthday), contentDescription = null, Modifier.size(14.dp))
            }
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** [text] with [range] drawn on a highlight, as a search shows where it matched. */
@Composable
fun highlighted(
    text: String,
    range: IntRange?,
): AnnotatedString {
    val background = MaterialTheme.colorScheme.tertiaryContainer
    return highlighted(text, range, background)
}

fun highlighted(
    text: String,
    range: IntRange?,
    background: Color,
): AnnotatedString =
    buildAnnotatedString {
        append(text)
        if (range != null && range.first >= 0 && range.last < text.length) {
            addStyle(SpanStyle(background = background), range.first, range.last + 1)
        }
    }

/** The contact's own photo on this server, by its version; a photo elsewhere is never fetched as is. */
val ContactResponse.photoSource: AvatarPhotoSource?
    get() = photo?.takeIf { it.kind == ContactPhotoKind.Embedded }?.let { AvatarPhotoSource.Embedded(id, it.version) }

/** The address an avatar's colour is picked by, so a person has the same colour here as beside their mail. */
val ContactResponse.avatarIdentity: String
    get() = emails.firstOrNull()?.email ?: ContactNames.shown(this)
