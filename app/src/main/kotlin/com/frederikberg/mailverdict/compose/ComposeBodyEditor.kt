package com.frederikberg.mailverdict.compose

import android.content.ClipData
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.Spanned
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import android.widget.PopupMenu
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.ContentInfoCompat
import androidx.core.view.ViewCompat
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.compose.ComposeBlockKind
import com.frederikberg.mailverdict.kit.compose.ComposeCharStyle
import com.frederikberg.mailverdict.kit.compose.ComposeDocument
import com.frederikberg.mailverdict.kit.compose.ComposeEdit
import com.frederikberg.mailverdict.kit.compose.ComposeEditorText
import com.frederikberg.mailverdict.kit.compose.ComposeFormatItem
import com.frederikberg.mailverdict.kit.compose.ComposeFormatState
import com.frederikberg.mailverdict.kit.compose.ComposeFormatting
import com.frederikberg.mailverdict.kit.compose.ComposeHtmlParser
import com.frederikberg.mailverdict.kit.compose.ComposeImageRef
import com.frederikberg.mailverdict.kit.compose.ComposeListKind
import com.frederikberg.mailverdict.kit.compose.ComposeMark

/** How the body looks, taken from the theme by the screen. */
class ComposeBodyColors(
    val text: Int,
    val secondary: Int,
    val link: Int,
    val codeBackground: Int,
)

/**
 * The body editor: a [ComposeBodyText] whose every edit is replayed into a [ComposeEditorText],
 * which holds the formatting. The field shows that text and draws it with [ComposeBodySpan]s; the
 * format panel's commands are applied to it and drawn again. Each change is reported as a document
 * through [ComposeEditing.onDocument].
 */
class ComposeBodyEditor(
    private val editing: ComposeEditing,
) {
    var view: ComposeBodyText? = null
        private set

    /** What the format panel shows as active. */
    var formatState by mutableStateOf(ComposeFormatState())
        private set

    var focused by mutableStateOf(false)
        private set

    /** The caret, in the field's own pixels, whenever an edit or a move should keep it on screen. */
    var onCaret: (Rect) -> Unit = {}

    private var colors: ComposeBodyColors? = null
    private var text = ComposeEditorText()
    private var typing: ComposeCharStyle? = null
    private var applying = false
    private var inEdit = false
    private var replaced = ""
    private val images = HashMap<String, Drawable>()

    /** A finger that went down on a checkbox or an image: the rest of its gesture is the tap's, not the field's. */
    private var pendingTap: (() -> Unit)? = null

    fun create(
        context: Context,
        colors: ComposeBodyColors,
        hint: String,
    ): ComposeBodyText {
        this.colors = colors
        val field = ComposeBodyText(context)
        view = field
        field.background = null
        field.setPadding(0, 0, 0, 0)
        field.gravity = Gravity.TOP or Gravity.START
        field.inputType =
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, BODY_TEXT_SP)
        field.setTextColor(colors.text)
        field.setHintTextColor(colors.secondary)
        field.hint = hint
        field.minLines = BODY_MIN_LINES
        field.filters = arrayOf(InputFilter(::filter))
        field.addTextChangedListener(watcher)
        field.onSelection = ::selectionMoved
        field.setOnFocusChangeListener { _, has -> focused = has }
        field.setOnTouchListener { _, event -> touched(event) }
        ViewCompat.setOnReceiveContentListener(field, arrayOf("image/*")) { _, payload -> receive(payload) }
        field.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                images.clear()
                render()
            }
        }
        load(editing.document())
        return field
    }

    /** The document the field shows now. */
    fun document(): ComposeDocument = text.toDocument()

    /** Shows [document] in place of whatever the field held, the caret after its last word, where writing goes on. */
    fun load(document: ComposeDocument) {
        val field = view ?: return
        applying = true
        text = ComposeEditorText.from(document)
        typing = null
        images.clear()
        field.setText(text.text)
        field.setSelection(field.text.length)
        applying = false
        render()
        selectionMoved()
    }

    // Editing

    private val watcher =
        object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence,
                start: Int,
                count: Int,
                after: Int,
            ) {
                if (applying) return
                inEdit = true
                replaced = s.substring(start, start + count)
            }

            override fun onTextChanged(
                s: CharSequence,
                start: Int,
                before: Int,
                count: Int,
            ) {
                if (applying) return
                val inserted = s.substring(start, start + count)
                // A filter that refused an edit hands the old text back; nothing changed.
                if (inserted == replaced) return
                val style = typing ?: text.typingStyle(start, start + before)
                text = text.replace(start, start + before, inserted, style)
                if (count > 0) typing = null
            }

            override fun afterTextChanged(s: Editable) {
                if (applying) return
                inEdit = false
                if (text.text != s.toString()) {
                    // An edit this editor was not told about in full (autofill, a platform restore): keep the words.
                    text = ComposeEditorText.plain(s.toString())
                }
                render()
                report()
                updateFormatState()
            }
        }

    /** Return on an empty formatted line and Backspace at the start of one change the line's format instead of the text. */
    private fun filter(
        source: CharSequence,
        start: Int,
        end: Int,
        dest: Spanned,
        dstart: Int,
        dend: Int,
    ): CharSequence? {
        if (applying) return null
        if (end - start == 1 && source[start] == '\n' && dstart == dend) {
            val changed = ComposeFormatting.handleReturn(text, dstart) ?: return null
            text = changed
            typing = null
            view?.post { finish() }
            return ""
        }
        if (end == start && dend - dstart == 1 && dest[dstart] == '\n') {
            val changed = ComposeFormatting.handleBackspace(text, dstart) ?: return null
            text = changed
            view?.post { finish() }
            return "\n"
        }
        return null
    }

    private fun selectionMoved() {
        if (!inEdit && !applying) typing = null
        updateFormatState()
        revealCaret()
    }

    /** Skipped mid-edit, while the field's text is ahead of the editor's. */
    private fun updateFormatState() {
        val field = view ?: return
        if (field.text.length != text.text.length) return
        val start = field.selectionStart.coerceIn(0, text.text.length)
        val end = field.selectionEnd.coerceIn(start, text.text.length)
        formatState = ComposeFormatting.formatState(text, start, end, typing)
    }

    fun apply(item: ComposeFormatItem) {
        val field = view ?: return
        commit(item.apply(text, field.selectionStart, field.selectionEnd, typing))
    }

    /** The link the selection or caret is in, for the link dialog to start from. */
    fun currentLink(): String? {
        val field = view ?: return null
        val range = ComposeFormatting.linkRange(text, field.selectionStart) ?: return null
        return text.styles[range.first].link
    }

    fun setLink(url: String) {
        val field = view ?: return
        commit(
            ComposeFormatting.setLink(
                ComposeFormatting.normalizedUrl(url),
                text,
                field.selectionStart,
                field.selectionEnd,
            ),
        )
    }

    /** Applies a command's result: the field's text is touched only where the command changed it, so the rest keeps its place. */
    private fun commit(edit: ComposeEdit) {
        val field = view ?: return
        val old = text.text
        val new = edit.text.text
        if (new != old) {
            var prefix = 0
            while (prefix < minOf(old.length, new.length) && old[prefix] == new[prefix]) prefix++
            var suffix = 0
            while (suffix < minOf(old.length, new.length) - prefix &&
                old[old.length - 1 - suffix] == new[new.length - 1 - suffix]
            ) {
                suffix++
            }
            applying = true
            field.text.replace(prefix, old.length - suffix, new.substring(prefix, new.length - suffix))
            applying = false
        }
        text = edit.text
        field.setSelection(
            edit.selectionStart.coerceIn(0, text.text.length),
            edit.selectionEnd.coerceIn(0, text.text.length),
        )
        typing = edit.typing
        finish()
    }

    private fun finish() {
        render()
        report()
        updateFormatState()
    }

    private fun report() {
        editing.onDocument(text.toDocument())
        revealCaret()
    }

    private fun revealCaret() {
        val field = view ?: return
        val layout = field.layout ?: return
        if (!field.hasFocus()) return
        val offset = field.selectionEnd.coerceIn(0, field.text.length)
        val line = layout.getLineForOffset(offset)
        val x = layout.getPrimaryHorizontal(offset).toInt() + field.totalPaddingLeft
        onCaret(
            Rect(
                x,
                layout.getLineTop(line) + field.totalPaddingTop,
                x + 1,
                layout.getLineBottom(line) + field.totalPaddingTop,
            ),
        )
    }

    // Pasting

    /** Everything pasted, dropped or sent by the keyboard: HTML keeps its structure, an image goes into the body, the rest is plain text. */
    private fun receive(payload: ContentInfoCompat): ContentInfoCompat? {
        val field = view ?: return payload
        val clip = payload.clip
        val plainOnly = payload.flags and ContentInfoCompat.FLAG_CONVERT_TO_PLAIN_TEXT != 0
        var fragment = ComposeEditorText()
        for (index in 0 until clip.itemCount) {
            val item = clip.getItemAt(index)
            val piece =
                when {
                    !plainOnly && item.htmlText != null -> html(item.htmlText)
                    item.uri != null && isImage(field.context, clip, item) -> image(field.context, item.uri, index)
                    else -> null
                } ?: ComposeEditorText.plain(item.coerceToText(field.context)?.toString().orEmpty())
            fragment =
                if (index == 0) piece else fragment.insert(fragment.text.length, fragment.text.length, piece)
        }
        if (fragment.text.isEmpty()) return null
        val start = field.selectionStart.coerceAtLeast(0)
        val end = field.selectionEnd.coerceAtLeast(start)
        val pasted = text.insert(start, end, fragment)
        val caret = start + fragment.text.length
        commit(ComposeEdit(pasted, caret, caret, null))
        return null
    }

    private fun html(html: String): ComposeEditorText {
        val parsed = ComposeHtmlParser.parse(html)
        editing.registerInlineImages(parsed.images)
        return ComposeEditorText.from(parsed.document)
    }

    private fun isImage(
        context: Context,
        clip: ClipData,
        item: ClipData.Item,
    ): Boolean {
        val described = (0 until clip.description.mimeTypeCount).map { clip.description.getMimeType(it) }
        val type = context.contentResolver.getType(item.uri)
        return (listOfNotNull(type) + described).any { it.startsWith("image/") }
    }

    /** Read at once: a keyboard's grant to the file ends when the paste returns. */
    private fun image(
        context: Context,
        uri: Uri,
        index: Int,
    ): ComposeEditorText? {
        val resolver = context.contentResolver
        val data = runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() ?: return null
        val type = resolver.getType(uri)?.takeIf { it.startsWith("image/") } ?: "image/png"
        val extension = type.substringAfter('/').let { if (it == "jpeg") "jpg" else it }
        val ref = editing.addInlineImage(data, "pasted-image-${index + 1}.$extension", type)
        val style = text.typingStyle(view?.selectionStart ?: 0, view?.selectionEnd ?: 0).copy(link = null, image = ref)
        return ComposeEditorText(ComposeEditorText.OBJECT.toString(), listOf(style))
    }

    // Taps on a checkbox or an image

    private fun touched(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> pendingTap = tapTarget(event)
            MotionEvent.ACTION_UP ->
                pendingTap?.let { act ->
                    pendingTap = null
                    act()
                    return true
                }
            MotionEvent.ACTION_CANCEL -> pendingTap = null
        }
        return pendingTap != null
    }

    /** What a finger down at [event] would act on: an inline image, or the box in front of a checklist item. */
    private fun tapTarget(event: MotionEvent): (() -> Unit)? {
        val field = view ?: return null
        val layout = field.layout ?: return null
        val x = event.x.toInt() - field.totalPaddingLeft
        val y = event.y.toInt() - field.totalPaddingTop
        val line = layout.getLineForVertical(y)
        val offset = layout.getOffsetForHorizontal(line, x.toFloat())
        for (candidate in listOf(offset, offset - 1)) {
            val image = text.styles.getOrNull(candidate)?.image ?: continue
            val left = layout.getPrimaryHorizontal(candidate)
            val width = images[image.contentId]?.bounds?.width() ?: 0
            if (layout.getLineForOffset(candidate) == line && x >= left && x <= left + width) {
                return { imageMenu(candidate) }
            }
        }
        if (field.text.length != text.text.length) return null
        val paragraph = text.paragraphIndex(layout.getLineStart(line))
        val kind = text.paragraphs[paragraph].kind as? ComposeBlockKind.ListItem ?: return null
        val opens = layout.getLineStart(line) == text.paragraphRange(paragraph).first
        if (kind.kind != ComposeListKind.Checklist || !opens || x >= indent(kind.level)) return null
        return {
            commit(
                ComposeEdit(
                    ComposeFormatting.toggleChecked(text, paragraph),
                    field.selectionStart,
                    field.selectionEnd,
                    typing,
                ),
            )
        }
    }

    /** The web's corner-drag resize, as the sizes a touch can pick reliably. */
    private fun imageMenu(offset: Int) {
        val field = view ?: return
        val menu = PopupMenu(field.context, field)
        val sizes =
            listOf(
                R.string.compose_image_small to "160",
                R.string.compose_image_medium to "320",
                R.string.compose_image_large to "480",
                R.string.compose_image_full to "100%",
            )
        sizes.forEachIndexed { index, (label, _) -> menu.menu.add(0, index, index, label) }
        menu.menu.add(0, sizes.size, sizes.size, R.string.compose_image_remove)
        menu.setOnMenuItemClickListener { choice ->
            val width = sizes.getOrNull(choice.itemId)?.second
            if (width != null) {
                images.clear()
                commit(
                    ComposeEdit(
                        ComposeFormatting.setImageWidth(text, offset, width),
                        field.selectionStart,
                        field.selectionEnd,
                        typing,
                    ),
                )
            } else if (offset < field.text.length) {
                // Through the field's own editing path, like any deletion.
                field.text.delete(offset, offset + 1)
            }
            true
        }
        menu.show()
    }

    // Drawing

    private fun render() {
        val field = view ?: return
        val colors = colors ?: return
        val editable = field.text
        if (editable.toString() != text.text) return
        editable.getSpans(0, editable.length, ComposeBodySpan::class.java).forEach(editable::removeSpan)

        fun span(
            what: Any,
            start: Int,
            end: Int,
        ) {
            val flags = if (start == end) Spanned.SPAN_INCLUSIVE_INCLUSIVE else Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            editable.setSpan(what, start, end, flags)
        }

        var i = 0
        while (i < text.text.length) {
            val style = text.styles[i]
            var j = i + 1
            while (j < text.text.length && text.styles[j] == style) j++
            style.image?.let { image ->
                drawable(field, image)?.let { span(BodyImageSpan(it, image.contentId), i, i + 1) }
            }
            for (mark in style.marks) {
                when (mark) {
                    ComposeMark.Bold -> span(BodyStyleSpan(Typeface.BOLD), i, j)
                    ComposeMark.Italic -> span(BodyStyleSpan(Typeface.ITALIC), i, j)
                    ComposeMark.Underline -> span(BodyUnderlineSpan(), i, j)
                    ComposeMark.Strikethrough -> span(BodyStrikethroughSpan(), i, j)
                    ComposeMark.Code -> {
                        span(BodyMonospaceSpan(), i, j)
                        span(BodyBackgroundSpan(colors.codeBackground), i, j)
                    }
                }
            }
            if (style.link != null) {
                span(BodyColorSpan(colors.link), i, j)
                if (ComposeMark.Underline !in style.marks) span(BodyUnderlineSpan(), i, j)
            }
            i = j
        }

        val markers = text.listMarkers()
        var start = 0
        text.paragraphs.forEachIndexed { index, paragraph ->
            val newline = text.text.indexOf('\n', start)
            val end = if (newline < 0) text.text.length else newline + 1
            when (val kind = paragraph.kind) {
                is ComposeBlockKind.ListItem ->
                    span(
                        BodyBlockSpan(indent(kind.level), markers[index], false, colors.secondary, 0f, gap()),
                        start,
                        end,
                    )
                ComposeBlockKind.Quote -> {
                    span(
                        BodyBlockSpan(
                            dp(QUOTE_INDENT_DP),
                            null,
                            true,
                            colors.secondary,
                            dp(QUOTE_BAR_DP).toFloat(),
                            0f,
                        ),
                        start,
                        end,
                    )
                    span(BodyColorSpan(colors.secondary), start, end)
                }
                ComposeBlockKind.CodeBlock -> {
                    span(BodyMonospaceSpan(), start, end)
                    span(BodyBackgroundSpan(colors.codeBackground), start, end)
                }
                is ComposeBlockKind.Heading -> {
                    span(BodySizeSpan(HEADING_SIZES[(kind.level - 1).coerceIn(0, HEADING_SIZES.lastIndex)]), start, end)
                    span(BodyStyleSpan(Typeface.BOLD), start, end)
                }
                ComposeBlockKind.Paragraph -> Unit
            }
            start = end
        }
    }

    /** Sized by the width the image menu chose (CSS pixels, as density-independent pixels here, or a share of the line), never wider than the line. */
    private fun drawable(
        field: ComposeBodyText,
        image: ComposeImageRef,
    ): Drawable? {
        val key = image.contentId + "@" + image.width
        images[key]?.let { return it }
        val data = editing.inlineImage(image.contentId)?.data ?: return null
        val available =
            (field.width - field.totalPaddingLeft - field.totalPaddingRight).takeIf { it > 0 }
                ?: (field.resources.displayMetrics.widthPixels - dp(FALLBACK_MARGIN_DP))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= available) sample *= 2
        val bitmap =
            BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
        val wanted =
            when {
                image.width == null -> bounds.outWidth * field.resources.displayMetrics.density
                image.width!!.endsWith("%") -> available * (image.width!!.dropLast(1).toFloatOrNull() ?: 100f) / 100
                else -> dp(image.width!!.toIntOrNull() ?: 0).toFloat()
            }
        val width = wanted.coerceIn(1f, available.toFloat()).toInt()
        val height = (width.toLong() * bitmap.height / bitmap.width).toInt().coerceAtLeast(1)
        val drawable = BitmapDrawable(field.resources, bitmap).apply { setBounds(0, 0, width, height) }
        images[key] = drawable
        images[image.contentId] = drawable
        return drawable
    }

    private fun indent(level: Int) = dp(LIST_INDENT_DP) * (level + 1)

    private fun gap() = dp(MARKER_GAP_DP).toFloat()

    private fun dp(value: Int): Int = (value * (view?.resources?.displayMetrics?.density ?: 1f)).toInt()

    // Keyboard

    /** The format panel takes the keyboard's place; the field keeps its caret and selection meanwhile. */
    fun showKeyboard(show: Boolean) {
        val field = view ?: return
        val keyboard = field.context.getSystemService(InputMethodManager::class.java)
        field.showSoftInputOnFocus = show
        if (show) {
            field.requestFocus()
            keyboard?.showSoftInput(field, 0)
        } else {
            keyboard?.hideSoftInputFromWindow(field.windowToken, 0)
        }
    }

    fun dismiss() {
        val field = view ?: return
        field.context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(field.windowToken, 0)
        field.showSoftInputOnFocus = true
        field.clearFocus()
    }

    private companion object {
        const val BODY_TEXT_SP = 16f
        const val BODY_MIN_LINES = 8
        const val LIST_INDENT_DP = 26
        const val MARKER_GAP_DP = 8
        const val QUOTE_INDENT_DP = 14
        const val QUOTE_BAR_DP = 3
        const val FALLBACK_MARGIN_DP = 32
        val HEADING_SIZES = listOf(1.6f, 1.4f, 1.25f, 1.1f, 1f, 1f)
    }
}
