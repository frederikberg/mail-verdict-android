package com.frederikberg.mailverdict.compose

import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.core.view.ContentInfoCompat
import androidx.core.view.ViewCompat
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat

/**
 * The body's text field: a stock [EditText], because only a platform text field holds spans and
 * inline images while it is edited. Paste and keyboard-inserted images reach its receive-content
 * listener on every supported version, as the platform does it from Android 12 on.
 */
class ComposeBodyText(
    context: Context,
) : EditText(context) {
    var onSelection: () -> Unit = {}

    override fun onSelectionChanged(
        selStart: Int,
        selEnd: Int,
    ) {
        super.onSelectionChanged(selStart, selEnd)
        // Called from the superclass constructor, before this class's fields exist.
        @Suppress("SENSELESS_COMPARISON")
        if (onSelection != null) onSelection()
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val connection = super.onCreateInputConnection(outAttrs) ?: return null
        val types = ViewCompat.getOnReceiveContentMimeTypes(this) ?: return connection
        EditorInfoCompat.setContentMimeTypes(outAttrs, types)
        return InputConnectionCompat.createWrapper(this, connection, outAttrs)
    }

    override fun onTextContextMenuItem(id: Int): Boolean {
        val paste = id == android.R.id.paste || id == android.R.id.pasteAsPlainText
        if (!paste || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return super.onTextContextMenuItem(id)
        val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip ?: return true
        val flags = if (id == android.R.id.pasteAsPlainText) ContentInfoCompat.FLAG_CONVERT_TO_PLAIN_TEXT else 0
        ViewCompat.performReceiveContent(
            this,
            ContentInfoCompat.Builder(clip, ContentInfoCompat.SOURCE_CLIPBOARD).setFlags(flags).build(),
        )
        return true
    }
}
