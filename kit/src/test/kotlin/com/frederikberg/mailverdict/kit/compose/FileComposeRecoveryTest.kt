package com.frederikberg.mailverdict.kit.compose

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileComposeRecoveryTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** What the system ends without warning comes back whole: formatting, and the images the body shows. */
    @Test
    fun aSnapshotReadsBackWithItsFormattingAndImages() {
        val recovery = FileComposeRecovery(folder.root)
        val image = ComposeInlineImage("../not-a-path", "pasted-image-1.png", "image/png", byteArrayOf(1, 2))
        val document =
            ComposeDocument(
                listOf(
                    ComposeBlock(
                        ComposeBlockKind.ListItem(ComposeListKind.Checklist, checked = true),
                        listOf(ComposeRun.text("done", setOf(ComposeMark.Bold))),
                    ),
                    ComposeBlock(
                        runs = listOf(ComposeRun(ComposeInline.Image(ComposeImageRef(image.contentId, "320")))),
                    ),
                ),
            )
        recovery.write(
            "new",
            RecoveryContent(
                to = listOf("a@b.test"),
                subject = "S",
                document = document,
                inlineImages = listOf(image),
            ),
        )

        val read = recovery.read("new")!!
        assertEquals(document.normalized(), read.document)
        val back = read.inlineImages.single()
        assertEquals(image.contentId, back.contentId)
        assertArrayEquals(image.data, back.data)
        assertEquals("a content id never names a file", 1, folder.root.listFiles()!!.size)
    }
}
