package com.frederikberg.mailverdict.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.calendar.CappedFontScale
import com.frederikberg.mailverdict.calendar.rememberCalendarColors
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.kit.shell.ShellBadge

object ShellTags {
    const val BAR = "shell-bar"
    const val BADGE = "shell-badge"
    const val MAIL_DOT = "shell-mail-dot"
    const val COMPOSE = "shell-compose"
    const val SETUP_ROW = "setup"

    fun tab(area: RootArea) = "shell-tab-${area.name.lowercase()}"
}

/**
 * The bar at the bottom: Mail, Calendar and Contacts. The Mail tab carries an amber dot while something waits behind
 * the bell on Mailboxes ([mailDot]); the Calendar tab carries today's day number and, in amber, the number of
 * invitation items that wait for the person.
 */
@Composable
fun ShellBar(
    selected: RootArea,
    dayOfMonth: Int,
    invitations: Int?,
    mailDot: Boolean,
    onTap: (RootArea) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationBar(modifier.testTag(ShellTags.BAR)) {
        RootArea.entries.forEach { area ->
            NavigationBarItem(
                selected = area == selected,
                onClick = { onTap(area) },
                icon = { AreaIcon(area, area == selected, dayOfMonth, invitations, mailDot) },
                // The bar is chrome of a fixed height: its words stop growing where the calendar's header does.
                label = { AreaLabel(area) },
                modifier = Modifier.testTag(ShellTags.tab(area)).tabDescription(area, mailDot, invitations),
            )
        }
    }
}

/**
 * The same three areas as a rail at the start, for a short window (a phone on its side), where a bar under the
 * screen would take the height the calendar's views need.
 */
@Composable
fun ShellRail(
    selected: RootArea,
    dayOfMonth: Int,
    invitations: Int?,
    mailDot: Boolean,
    onTap: (RootArea) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationRail(modifier.testTag(ShellTags.BAR)) {
        Spacer(Modifier.weight(1f))
        RootArea.entries.forEach { area ->
            NavigationRailItem(
                selected = area == selected,
                onClick = { onTap(area) },
                icon = { AreaIcon(area, area == selected, dayOfMonth, invitations, mailDot) },
                label = { AreaLabel(area) },
                modifier = Modifier.testTag(ShellTags.tab(area)).tabDescription(area, mailDot, invitations),
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

/**
 * A tab with its mark is read as one, on the item, since the bar item clears its icon's own words: "Mail, new
 * notifications", "Calendar, 2 invitations wait".
 */
@Composable
private fun Modifier.tabDescription(
    area: RootArea,
    mailDot: Boolean,
    invitations: Int?,
): Modifier {
    val description =
        when {
            area == RootArea.Mail && mailDot -> stringResource(R.string.shell_mail_waiting)
            area == RootArea.Calendar && ShellBadge.text(invitations) != null && invitations != null ->
                pluralStringResource(R.plurals.shell_calendar_waiting, invitations, invitations)
            else -> return this
        }
    return semantics { contentDescription = description }
}

@Composable
private fun AreaLabel(area: RootArea) {
    val label =
        stringResource(
            when (area) {
                RootArea.Mail -> R.string.shell_mail
                RootArea.Calendar -> R.string.calendar_title
                RootArea.Contacts -> R.string.contacts_title
            },
        )
    CappedFontScale { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun AreaIcon(
    area: RootArea,
    isSelected: Boolean,
    dayOfMonth: Int,
    invitations: Int?,
    mailDot: Boolean,
) {
    when (area) {
        RootArea.Mail -> MailTabIcon(isSelected, mailDot)
        RootArea.Calendar -> CalendarTabIcon(dayOfMonth, invitations)
        RootArea.Contacts -> Icon(painterResource(R.drawable.ic_contact_people), contentDescription = null)
    }
}

/** The envelope, and Material's dot without a number in the Calendar badge's amber while something waits. */
@Composable
private fun MailTabIcon(
    isSelected: Boolean,
    dot: Boolean,
) {
    val waits = rememberCalendarColors().waits
    BadgedBox(
        badge = { if (dot) Badge(containerColor = waits, modifier = Modifier.testTag(ShellTags.MAIL_DOT)) },
    ) {
        Icon(if (isSelected) Icons.Filled.Email else Icons.Outlined.Email, contentDescription = null)
    }
}

/** A calendar sheet with today's day number on it, and the waiting invitations as an amber badge. */
@Composable
private fun CalendarTabIcon(
    dayOfMonth: Int,
    invitations: Int?,
) {
    val badge = ShellBadge.text(invitations)
    val waits = rememberCalendarColors().waits
    BadgedBox(
        badge = {
            if (badge != null) {
                Badge(
                    containerColor = waits,
                    contentColor = MaterialTheme.colorScheme.surface,
                    // Off the sheet's corner a little further than Material places it, clear of the day number.
                    modifier = Modifier.offset(x = 3.dp, y = (-3).dp).testTag(ShellTags.BADGE),
                ) {
                    // At the badge's own size whatever the text size, so it never covers the day number.
                    val size = with(LocalDensity.current) { 11.dp.toSp() }
                    Text(badge, fontSize = size, lineHeight = size)
                }
            }
        },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_shell_calendar), contentDescription = null)
            Text(
                dayOfMonth.toString(),
                color = LocalContentColor.current,
                // Drawn at the icon's own size, whatever the text size: the number lives inside the sheet.
                fontSize = with(LocalDensity.current) { 9.dp.toSp() },
                lineHeight = with(LocalDensity.current) { 9.dp.toSp() },
                fontWeight = FontWeight.Bold,
                // The number sits in the sheet below its binding, not on the icon's centre.
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}
