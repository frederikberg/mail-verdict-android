package com.frederikberg.mailverdict.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult

/**
 * Taps the middle of [part] inside this text node: a link inside a text is no node of its own, so a test
 * reaches it where it is drawn, as a finger would.
 */
fun SemanticsNodeInteraction.clickOnText(part: String): SemanticsNodeInteraction {
    val node = fetchSemanticsNode()
    val layouts = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
    val layout = layouts.first()
    val start =
        layout.layoutInput.text.text
            .indexOf(part)
    check(start >= 0) { "\"$part\" is not in \"${layout.layoutInput.text.text}\"" }
    val box = layout.getBoundingBox(start + part.length / 2)
    return performTouchInput { click(Offset(box.center.x, box.center.y)) }
}
