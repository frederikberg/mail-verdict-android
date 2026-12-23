package com.frederikberg.mailverdict.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.Chip
import com.frederikberg.mailverdict.contract.ChipKind
import com.frederikberg.mailverdict.kit.assistant.AssistantMarkdown
import com.frederikberg.mailverdict.kit.assistant.ChipTarget
import com.frederikberg.mailverdict.kit.contacts.ConnectionPage

/** What tapping a chip or a link does: the chat screen decides which targets this app can open. */
class ChipActions(
    private val canOpen: (ChipTarget) -> Boolean,
    private val onOpen: (ChipTarget) -> Unit,
    /** The calendar and contacts page a chip opens instead of its own target; null for every chip while those areas are off. */
    private val page: (Chip) -> ConnectionPage? = { null },
) {
    fun target(chip: Chip): ChipTarget =
        page(chip)?.let(ChipTarget::Page) ?: ChipTarget.of(chip).takeIf(canOpen) ?: ChipTarget.None

    fun open(target: ChipTarget) {
        if (target != ChipTarget.None) onOpen(target)
    }

    /** A link in the assistant's text, shown before it is opened like a link chip. */
    fun openLink(url: String) = open(ChipTarget.Link(url))

    companion object {
        val None = ChipActions({ false }, {})
    }
}

/** Amber marks what waits for the person or deserves a second look: a waiting chat, a caution, a new recipient. */
val AssistantAmber = Color(0xFFF9A825)

object AssistantChipTags {
    fun chip(
        kind: String,
        id: String,
    ) = "assistant-chip:$kind:$id"
}

/** The glyph a chip carries before its label, so a mail and an event read apart at a glance. */
fun chipGlyph(kind: ChipKind): String =
    when (kind) {
        ChipKind.Mail -> "✉️"
        ChipKind.Thread -> "💬"
        ChipKind.Event -> "📅"
        ChipKind.Contact -> "👤"
        ChipKind.Order -> "🎫"
        ChipKind.Rule -> "⚙️"
        ChipKind.Folder -> "📁"
        ChipKind.Account -> "📬"
        ChipKind.Calendar -> "🗓️"
        ChipKind.Addressbook -> "📇"
        ChipKind.Secret -> "🔑"
        ChipKind.Link -> "🔗"
        else -> "•"
    }

/** A chip's glyph and the server's label; a chip whose thing is gone says so, as the strike-through alone does not. */
private fun chipText(
    chip: Chip,
    gone: String,
): String = "${chipGlyph(chip.kind)} ${chip.label}" + if (chip.missing) " · $gone" else ""

/**
 * One chip: its glyph and the server's label. A missing thing is greyed and struck through, and nothing
 * that cannot open looks pressable.
 */
@Composable
fun ChipView(
    chip: Chip,
    actions: ChipActions,
) {
    val target = remember(chip) { actions.target(chip) }
    val opens = target != ChipTarget.None
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (opens) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        modifier =
            Modifier
                .testTag(AssistantChipTags.chip(chip.kind.raw, chip.id))
                .then(if (opens) Modifier.clickable { actions.open(target) } else Modifier),
    ) {
        Text(
            chipText(chip, stringResource(R.string.assistant_chip_gone)),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDecoration = if (chip.missing) TextDecoration.LineThrough else null,
            color =
                if (chip.missing) {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                } else if (opens) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

/** Chips in rows that wrap, with "and N more" when they are the first of a larger count. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipRow(
    chips: List<Chip>,
    actions: ChipActions,
    modifier: Modifier = Modifier,
    totalCount: Int = chips.size,
    more: @Composable (Int) -> Unit = {},
) {
    if (chips.isEmpty() && totalCount <= 0) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier,
    ) {
        chips.forEach { ChipView(it, actions) }
        if (totalCount > chips.size) more(totalCount - chips.size)
    }
}

/**
 * The assistant's words: its restricted Markdown drawn as text with spans, its chips in place, and any
 * chip the text does not place listed under it. Nothing is loaded and no HTML is read.
 */
@Composable
fun AssistantMarkdownText(
    text: String,
    chips: List<Chip>,
    actions: ChipActions,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(text) { AssistantMarkdown.parse(text) }
    val placed = remember(blocks) { AssistantMarkdown.referencedChips(blocks) }
    val colours =
        MarkdownColours(
            link = MaterialTheme.colorScheme.primary,
            chipBackground = MaterialTheme.colorScheme.secondaryContainer,
            codeBackground = MaterialTheme.colorScheme.surfaceVariant,
            gone = stringResource(R.string.assistant_chip_gone),
        )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is AssistantMarkdown.Block.Paragraph ->
                    Text(
                        annotated(block.inlines, chips, actions, colours),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                is AssistantMarkdown.Block.BulletList ->
                    block.items.forEach { item ->
                        Text(
                            buildAnnotatedString {
                                append("•  ")
                                append(annotated(item, chips, actions, colours))
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                is AssistantMarkdown.Block.NumberedList ->
                    block.items.forEachIndexed { index, item ->
                        Text(
                            buildAnnotatedString {
                                append("${block.start + index}.  ")
                                append(annotated(item, chips, actions, colours))
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
            }
        }
        val unplaced = chips.filterIndexed { index, _ -> index !in placed }
        if (unplaced.isNotEmpty()) ChipRow(unplaced, actions)
    }
}

/** What [annotated] draws with: the colours of links, chips and code, and the words for a chip that is gone. */
private class MarkdownColours(
    val link: Color,
    val chipBackground: Color,
    val codeBackground: Color,
    val gone: String,
)

private fun annotated(
    inlines: List<AssistantMarkdown.Inline>,
    chips: List<Chip>,
    actions: ChipActions,
    colours: MarkdownColours,
): AnnotatedString =
    buildAnnotatedString {
        for (inline in inlines) {
            when (inline) {
                is AssistantMarkdown.Inline.ChipRef -> {
                    val chip = chips.getOrNull(inline.index) ?: continue
                    val target = actions.target(chip)
                    val label = " ${chipText(chip, colours.gone)} "
                    val style =
                        SpanStyle(
                            background = colours.chipBackground,
                            textDecoration = if (chip.missing) TextDecoration.LineThrough else null,
                        )
                    if (target == ChipTarget.None) {
                        withStyle(style) { append(label) }
                    } else {
                        withLink(
                            LinkAnnotation.Clickable(
                                "chip:${inline.index}",
                                TextLinkStyles(style),
                            ) { actions.open(target) },
                        ) { append(label) }
                    }
                }
                is AssistantMarkdown.Inline.Text -> {
                    val style =
                        SpanStyle(
                            fontWeight = if (inline.strong) FontWeight.SemiBold else null,
                            fontStyle = if (inline.emphasis) FontStyle.Italic else null,
                            fontFamily = if (inline.code) FontFamily.Monospace else null,
                            background = if (inline.code) colours.codeBackground else Color.Unspecified,
                        )
                    val link = inline.link
                    if (link == null) {
                        withStyle(style) { append(inline.text) }
                    } else {
                        withLink(
                            LinkAnnotation.Clickable(
                                "link:$link",
                                TextLinkStyles(
                                    style.merge(
                                        SpanStyle(color = colours.link, textDecoration = TextDecoration.Underline),
                                    ),
                                ),
                            ) { actions.openLink(link) },
                        ) { append(inline.text) }
                    }
                }
            }
        }
    }
