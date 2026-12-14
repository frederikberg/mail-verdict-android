package com.frederikberg.mailverdict.share

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.FixtureMode
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.contract.PushChannel
import com.frederikberg.mailverdict.kit.fixtures.FixtureInterceptor
import com.frederikberg.mailverdict.kit.fixtures.Fixtures
import com.frederikberg.mailverdict.kit.session.SessionState
import com.frederikberg.mailverdict.kit.share.ShareDestination
import com.frederikberg.mailverdict.kit.share.ShareStore
import com.frederikberg.mailverdict.push.PushNotifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Serves files another app shares, with the name and size a real provider reports. */
class SharingAppProvider : ContentProvider() {
    override fun onCreate() = true

    private fun fileOf(uri: Uri) = File(context!!.cacheDir, "sharing-app/${uri.lastPathSegment}")

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
            val name = uri.lastPathSegment!!
            addRow(arrayOf<Any>(name, if (name.startsWith("big")) 30_000_000L else fileOf(uri).length()))
        }

    override fun getType(uri: Uri) = if (uri.lastPathSegment!!.endsWith(".pdf")) "application/pdf" else "text/plain"

    override fun openFile(
        uri: Uri,
        mode: String,
    ): ParcelFileDescriptor = ParcelFileDescriptor.open(fileOf(uri), ParcelFileDescriptor.MODE_READ_ONLY)

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ) = null

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0
}

/** A share from another app, through the share screen, to the requests the canned server receives. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ShareFlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<MailVerdictApp>()

    @Before
    fun sharingApp() {
        Robolectric.setupContentProvider(SharingAppProvider::class.java, AUTHORITY)
        File(app.cacheDir, "sharing-app").apply { mkdirs() }.let { dir ->
            File(dir, "a.pdf").writeText("%PDF-1.4 a")
            File(dir, "b.txt").writeText("bee")
            File(dir, "big.pdf").writeText("small on disk, large by its provider's word")
        }
    }

    private fun shared(name: String): Uri = Uri.parse("content://$AUTHORITY/$name")

    private fun launch(intent: Intent): ActivityScenario<ShareActivity> =
        ActivityScenario.launch(intent.setClass(app, ShareActivity::class.java).putExtra(FixtureMode.EXTRA, true))

    private fun waitForTag(tag: String) =
        compose.waitUntil(
            timeoutMillis = 10_000,
        ) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    private fun requestsTo(key: String): List<FixtureInterceptor.Recorded> =
        app
            .graphFor(fixtureMode = true)
            .fixtures!!
            .recorded
            .filter { it.key == key }

    @Test
    fun aSharedLinkGoesToOrdersAsATextFile() {
        val intent =
            Intent(
                Intent.ACTION_SEND,
            ).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "https://example.com/ticket/42")
        launch(intent).use {
            waitForTag(ShareTags.ORDERS)
            compose.onNodeWithTag(ShareTags.ORDERS).performClick()

            compose.waitUntil(timeoutMillis = 10_000) { requestsTo("POST /api/orders/files").isNotEmpty() }
            val body = requestsTo("POST /api/orders/files").single().body.decodeToString()
            assertTrue(body, body.contains("filename=\"link.txt\""))
            assertTrue(body, body.contains("https://example.com/ticket/42"))
        }
    }

    @Test
    fun sharedFilesBecomeOneDraftInTheChosenAccount() {
        val intent =
            Intent(Intent.ACTION_SEND_MULTIPLE)
                .setType("*/*")
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(shared("a.pdf"), shared("b.txt")))
        launch(intent).use {
            val work = ShareTags.account(Fixtures.WORK_ACCOUNT)
            waitForTag(work)
            compose.onNodeWithTag(work).performClick()

            compose.waitUntil(timeoutMillis = 10_000) { requestsTo("POST /api/outbox").isNotEmpty() }
            val body = requestsTo("POST /api/outbox").single().body.decodeToString()
            assertTrue(body, body.contains("\"kind\":\"draft\""))
            assertTrue(body, body.contains("\"account_id\":\"${Fixtures.WORK_ACCOUNT}\""))
            assertTrue(body, body.contains("\"subject\":\"a.pdf and 1 more\""))
            assertTrue(body, body.contains("filename=\"a.pdf\"") && body.contains("%PDF-1.4 a"))
            assertTrue(body, body.contains("filename=\"b.txt\"") && body.contains("bee"))
        }
    }

    @Test
    fun aFailureAfterLeavingTheScreenIsNotifiedAndItsTapReopensTheShare() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val intent =
            Intent(Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(shared("a.pdf"), shared("b.txt")))
        launch(intent).use { scenario ->
            waitForTag(ShareTags.ORDERS)
            val copies = File(app.cacheDir, "shared").listFiles()!!.single()
            // The copy of b.txt goes missing, so it cannot be sent.
            File(copies, "1/b.txt").delete()
            scenario.moveToState(Lifecycle.State.CREATED)

            val graph = app.graphFor(fixtureMode = true)
            val connection = (graph.session.state.value as SessionState.SignedIn).connection
            graph.connectionStores
                .find<ShareStore>(connection, "share:${copies.name}")!!
                .send(ShareDestination.Orders)

            val manager = shadowOf(app.getSystemService(NotificationManager::class.java))
            compose.waitUntil(timeoutMillis = 10_000) { manager.allNotifications.isNotEmpty() }
            val notification = manager.allNotifications.single()
            assertEquals(PushNotifier.channelId(PushChannel.System), notification.channelId)
            val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
            assertEquals("Did not arrive: b.txt", text)
            assertEquals(1, requestsTo("POST /api/orders/files").size)

            val tap = shadowOf(notification.contentIntent).savedIntent
            ActivityScenario.launch<ShareActivity>(tap).use {
                waitForTag(ShareTags.RETRY)
            }
        }
    }

    @Test
    fun thisAppsOwnFilesAndFilesTooLargeAreLeftOutAndSaidSo() {
        // A file this app's own provider would serve, were it asked.
        File(app.cacheDir, "mail/attachments").apply { mkdirs() }.resolve("secret.pdf").writeText("private")
        val own = Uri.parse("content://${app.packageName}.files/mail_attachments/secret.pdf")
        val intent =
            Intent(Intent.ACTION_SEND_MULTIPLE)
                .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(own, shared("big.pdf"), shared("a.pdf")))

        val files = SharedItemReader(app, File(app.cacheDir, "shared/test")).read(intent)

        assertEquals(listOf("a.pdf"), files.items.map { it.name })
        val refusal = files.refusal.orEmpty()
        assertTrue(refusal, refusal.contains("big.pdf is larger than the server takes"))
        assertTrue(refusal, refusal.contains("could not be read"))
    }

    private companion object {
        const val AUTHORITY = "org.example.sharing"
    }
}
