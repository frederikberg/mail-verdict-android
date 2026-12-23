package com.frederikberg.mailverdict.contacts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.ContactPhotoKind
import com.frederikberg.mailverdict.contract.ContactResponse
import com.frederikberg.mailverdict.kit.avatars.AvatarPhotoSource
import com.frederikberg.mailverdict.kit.avatars.AvatarStyle
import com.frederikberg.mailverdict.kit.contacts.ContactNames
import com.frederikberg.mailverdict.ui.Avatar

/** A pill's tone: red for today, blue for soon, grey for plain information. */
enum class PillTone { Today, Soon, Plain }

/**
 * A small rounded label with the birthday cake in front, as rows and the person's page mark a birthday. Without
 * [withWord] the cake stands alone in its colour, the word said to TalkBack only.
 */
@Composable
fun BirthdayPill(
    text: String,
    tone: PillTone,
    modifier: Modifier = Modifier,
    withIcon: Boolean = true,
    withWord: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    // Red and blue as words on a pale wash of themselves, so today reads red in light and in dark alike.
    val (container, content) =
        when (tone) {
            PillTone.Today -> colors.error.copy(alpha = WASH) to colors.error
            PillTone.Soon -> colors.primary.copy(alpha = WASH) to colors.primary
            PillTone.Plain -> colors.surfaceContainerHighest to colors.onSurfaceVariant
        }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = container, contentColor = content, modifier = modifier) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (withIcon || !withWord) {
                Icon(
                    painterResource(R.drawable.ic_contact_birthday),
                    contentDescription = if (withWord) null else text,
                    Modifier.size(if (withWord) 14.dp else 20.dp),
                )
            }
            if (withWord) Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

private const val WASH = 0.15f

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

/**
 * A contact's avatar: its photo, else the initials of its name without a title ("PW" for "Dr. Petra Weber") or of
 * its company. A contact with neither, named on screen by an address or a number, shows a person instead of
 * letters taken from that.
 */
@Composable
fun ContactAvatar(
    contact: ContactResponse,
    size: Dp,
) {
    val name =
        if (ContactNames.hasName(contact)) {
            ContactNames.withoutTitles(contact.summary)
        } else {
            contact.organization.orEmpty()
        }
    if (name.isNotBlank() || contact.photoSource != null) {
        Avatar(contact.avatarIdentity, name, contact.photoSource, size = size)
        return
    }
    val color = Color(0xFF000000.toInt() or AvatarStyle.color(contact.avatarIdentity))
    Box(
        Modifier.size(size).clip(CircleShape).background(color.copy(alpha = AVATAR_WASH)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Default.Person,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(size * FIGURE_SHARE),
        )
    }
}

private const val AVATAR_WASH = 0.2f
private const val FIGURE_SHARE = 0.6f

/** At the largest text sizes, things laid side by side go one under the other so their words still fit. */
@Composable
fun largeText(): Boolean = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE

private const val LARGE_TEXT_SCALE = 1.5f

/** The address an avatar's colour is picked by, so a person has the same colour here as beside their mail. */
val ContactResponse.avatarIdentity: String
    get() = emails.firstOrNull()?.email ?: ContactNames.shown(this)
