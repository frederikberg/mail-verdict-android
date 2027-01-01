package com.frederikberg.mailverdict

import android.content.Context
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.auth.InMemoryTokenStore
import com.frederikberg.mailverdict.kit.auth.OidcTokens
import com.frederikberg.mailverdict.kit.auth.SealedFileTokenStore
import com.frederikberg.mailverdict.kit.cache.FileOfflineCache
import com.frederikberg.mailverdict.kit.dav.CalendarContactsSwitch
import com.frederikberg.mailverdict.kit.fixtures.FixtureClock
import com.frederikberg.mailverdict.kit.fixtures.FixtureInterceptor
import com.frederikberg.mailverdict.kit.fixtures.Fixtures
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.push.NativePushController
import com.frederikberg.mailverdict.kit.push.PushBackend
import com.frederikberg.mailverdict.kit.push.PushBackendChoice
import com.frederikberg.mailverdict.kit.push.PushControl
import com.frederikberg.mailverdict.kit.push.PushController
import com.frederikberg.mailverdict.kit.push.PushRegistrar
import com.frederikberg.mailverdict.kit.push.PushRelayClient
import com.frederikberg.mailverdict.kit.push.PushSession
import com.frederikberg.mailverdict.kit.push.SealedFileNativePushRecordStore
import com.frederikberg.mailverdict.kit.push.markReadFromNotification
import com.frederikberg.mailverdict.kit.push.withdrawOnAlertChanges
import com.frederikberg.mailverdict.kit.push.withdrawStaleNotifications
import com.frederikberg.mailverdict.kit.session.ConnectionStores
import com.frederikberg.mailverdict.kit.session.InMemoryServerAddressStore
import com.frederikberg.mailverdict.kit.session.SessionController
import com.frederikberg.mailverdict.kit.session.SessionState
import com.frederikberg.mailverdict.kit.shell.Shell
import com.frederikberg.mailverdict.kit.unlock.DeviceKey
import com.frederikberg.mailverdict.kit.unlock.DeviceKeyRing
import com.frederikberg.mailverdict.kit.unlock.DeviceKeyStore
import com.frederikberg.mailverdict.kit.unlock.DeviceKeyStoreException
import com.frederikberg.mailverdict.kit.unlock.InMemoryDeviceKeyStore
import com.frederikberg.mailverdict.kit.unlock.KeyUnlocker
import com.frederikberg.mailverdict.kit.unlock.SealedFileDeviceKeyStore
import com.frederikberg.mailverdict.kit.unlock.ServerOrigin
import com.frederikberg.mailverdict.kit.unlock.UnlockOutcome
import com.frederikberg.mailverdict.kit.unlock.UnlockWake
import com.frederikberg.mailverdict.launch.DeepLinks
import com.frederikberg.mailverdict.maillist.AndroidMailListPreferences
import com.frederikberg.mailverdict.platform.AlwaysOnline
import com.frederikberg.mailverdict.platform.AndroidConnectivity
import com.frederikberg.mailverdict.platform.AndroidKeystoreKey
import com.frederikberg.mailverdict.platform.AppPreferences
import com.frederikberg.mailverdict.platform.DeviceNames
import com.frederikberg.mailverdict.push.CalendarNotifications
import com.frederikberg.mailverdict.push.FcmAvailability
import com.frederikberg.mailverdict.push.FirebaseFcmPlatform
import com.frederikberg.mailverdict.push.NoPushPlatform
import com.frederikberg.mailverdict.push.PushNotifier
import com.frederikberg.mailverdict.push.PushRecordPreferences
import com.frederikberg.mailverdict.push.UnifiedPushLegacyCleanup
import com.frederikberg.mailverdict.push.UnifiedPushPlatform
import com.frederikberg.mailverdict.security.PresenceCheck
import com.frederikberg.mailverdict.shell.AndroidShellMemoryStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import timber.log.Timber
import java.io.File
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference

/**
 * Constructor wiring for everything the screens share. Nothing is injected by a framework: a
 * dependency is a property here, built in [create], and passed down by hand.
 */
class AppGraph private constructor(
    /** True when requests are answered from canned data instead of a server. */
    val fixtureMode: Boolean,
    val json: Json,
    val httpClient: OkHttpClient,
    /** Outlives every screen: the live stream, token renewal and the browser leg of sign-in run here. */
    val appScope: CoroutineScope,
    val preferences: AppPreferences,
    val session: SessionController,
    /** Stores kept for as long as one sign-in lasts. */
    val connectionStores: ConnectionStores,
    val mailPreferences: AndroidMailListPreferences,
    /** Everything mail kept on the device lives under here and is removed on sign-out. */
    val mailCacheRoot: File,
    /** Actions not yet delivered, one file per server; removed on sign-out. */
    val actionsRoot: File,
    /** Unsent messages, one directory per server and in it one per person; they stay on sign-out, for that person's next sign-in. */
    val composeRoot: File,
    /** The address book kept on the phone, one directory per server; outside the cache, removed on sign-out. */
    val contactsRoot: File,
    /** The calendar kept on the phone and its queue of events made offline, one directory per server; outside the cache, removed on sign-out. */
    val calendarRoot: File,
    /** The canned server of a fixture run, which also records what was sent to it; null otherwise. */
    val fixtures: FixtureInterceptor?,
    /**
     * The moment the calendar takes as now: a fixture run's [FixtureClock], which its events are placed around;
     * the device's otherwise.
     */
    val calendarClock: () -> Instant,
    /** Whichever way notifications reach this phone, as the screens and the alert list see it. */
    val push: PushControl,
    val pushBackend: PushBackend,
    /** The helper-app path; null when this phone uses Google's push service. */
    val unifiedPush: PushController?,
    /** Google's push service through the relay; null when this phone uses a helper app. */
    val nativePush: NativePushController?,
    /** A destination a notification tap asked for, until a screen has shown it. */
    val deepLinks: DeepLinks,
    private val ownNotifier: PushNotifier,
    /**
     * Whether the calendar and contacts destinations are mounted: the build's switch, or a fixture run, which
     * only a debuggable build honours. Whether the areas are offered and shown is [shell]'s to say.
     */
    val calendarContactsSwitchOn: Boolean,
    /** The bar between Mail, Calendar and Contacts: when it shows and where a tap lands. */
    val shell: Shell,
    /** Asks for the fingerprint, the face or the screen lock over the activity on screen. */
    val presence: PresenceCheck,
    /** This phone's ways in, which a push needs without any sign-in. */
    private val deviceKeys: DeviceKeyStore,
    private val unlocker: KeyUnlocker,
) {
    /** Reminders and invitations as notifications; only in a build whose calendar switch is on. */
    var calendarNotifications: CalendarNotifications? = null
        private set

    /** Whose mailbox this phone holds a way into on [serverUrl]; null where it cannot say. */
    fun mailboxOwner(serverUrl: String): String? =
        try {
            deviceKeys.ring(ServerOrigin.of(serverUrl)).current?.userId
        } catch (_: DeviceKeyStoreException) {
            null
        }

    /** Withdraws the notifications of alerts the server says were read or dismissed elsewhere. */
    suspend fun readSync(notifier: PushNotifier) {
        val connection = (session.state.value as? SessionState.SignedIn)?.connection ?: return
        try {
            withdrawStaleNotifications(connection.api, notifier)
        } catch (e: ApiError) {
            Timber.w("read-sync lookup failed: %s", e.userMessage)
        }
    }

    /**
     * The Mark as read action of a notification: the mail is read and the notification goes. False when
     * the mail is still unread (signed out, offline, refused).
     */
    suspend fun markNotificationRead(
        notifier: PushNotifier,
        messageId: String,
        notificationTag: String,
    ): Boolean {
        val connection = (session.state.value as? SessionState.SignedIn)?.connection ?: return false
        val done = markReadFromNotification(connection.api, messageId)
        if (done) notifier.cancel(notificationTag)
        return done
    }

    /**
     * The server lost its keys in a restart and asks for them. [wake] says how far its asking has come and what may be
     * shown; null for a silent push, which does not say why it came: unlocking a server that needs nothing changes nothing.
     */
    suspend fun unlockOnPush(
        notifier: PushNotifier,
        wake: UnlockWake?,
    ) {
        val outcome = withTimeoutOrNull(WAKE_TIMEOUT_MS) { UnlockWake.unlockAll(deviceKeys, unlocker) }
        Timber.i("wake push, step=%s, outcome=%s", wake, outcome)
        val notice = wake?.notice(outcome)
        when {
            notice != null -> notifier.showUnlockNotice(notice)
            outcome is UnlockOutcome.Unlocked -> notifier.cancel(UnlockWake.TAG)
        }
    }

    /** Coming to the front: mail read elsewhere while the app was away leaves no banner behind. */
    fun readSyncOnForeground() {
        // It asked for the app to be opened.
        ownNotifier.cancel(UnlockWake.TAG)
        appScope.launch { readSync(ownNotifier) }
        calendarNotifications?.foreground()
    }

    /**
     * While signed in, the stream's alert changes and resyncs withdraw stale banners, so mail read on
     * the web or inside the app takes its notification with it. A phone on the helper-app path gets
     * this too, but only while the app is open: the server withdraws through Google's service alone.
     */
    private fun withdrawWhileSignedIn() {
        appScope.launch {
            session.state.collectLatest { state ->
                val connection = (state as? SessionState.SignedIn)?.connection ?: return@collectLatest
                withdrawOnAlertChanges(
                    connection.liveEventHub.events,
                    onFailure = { Timber.w("read-sync lookup failed: %s", it.userMessage) },
                ) { withdrawStaleNotifications(connection.api, ownNotifier) }
            }
        }
    }

    companion object {
        /** Google's service gives about twenty seconds; the notification has to be posted within them. */
        private const val WAKE_TIMEOUT_MS = 14_000L

        /** The fixture session's server; nothing listens there, the interceptor answers first. */
        private const val FIXTURE_SERVER = "https://fixture.invalid"

        private val FIXTURE_TOKENS = OidcTokens(accessToken = "fixture", issuer = FIXTURE_SERVER, clientId = "fixture")

        /**
         * [calendarContactsSwitch] is the build's switch as this run sees it; a test sets it to draw the app either way.
         * [freshRun] is false for an activity brought back after its process ended, whose fixture run goes on.
         */
        fun create(
            context: Context,
            fixtureMode: Boolean,
            calendarContactsSwitch: Boolean = CalendarContactsSwitch.ON || fixtureMode,
            freshRun: Boolean = true,
            fixtureClock: FixtureClock? = if (fixtureMode) FixtureClock() else null,
        ): AppGraph {
            val fixtures = fixtureClock?.let { FixtureInterceptor(Fixtures.routes(it)) }
            val client =
                OkHttpClient
                    .Builder()
                    .apply { fixtures?.let(::addInterceptor) }
                    .build()
            val preferences = AppPreferences(context, fixtureMode)
            val deviceName = DeviceNames.of(context)
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            // The push control needs the session and the session's sign-out needs the push control.
            val pushControl = AtomicReference<PushControl?>(null)
            val deviceCleanup: () -> suspend (ApiClient) -> Unit = {
                pushControl.get()?.ownSubscriptionRemoval() ?: { _ -> }
            }
            val presence = PresenceCheck()
            val deviceKeys = if (fixtureMode) fixtureKeys() else deviceKeyStore(context)
            val mailCacheRoot = File(context.cacheDir, "mail")
            val actionsRoot = File(context.filesDir, "actions")
            val composeRoot = File(context.filesDir, "compose")
            val contactsRoot = File(context.filesDir, "contacts")
            val calendarRoot = File(context.filesDir, "calendar")
            val forgetMailbox: suspend () -> Unit = {
                if (!fixtureMode) {
                    FileOfflineCache(mailCacheRoot).clear()
                    actionsRoot.deleteRecursively()
                    contactsRoot.deleteRecursively()
                    calendarRoot.deleteRecursively()
                }
            }
            val session =
                if (fixtureMode) {
                    SessionController(
                        scope,
                        client,
                        InMemoryTokenStore(AuthMode.Oidc(FIXTURE_TOKENS)),
                        InMemoryServerAddressStore(FIXTURE_SERVER),
                        AlwaysOnline,
                        deviceName,
                        deviceCleanup,
                        deviceKeys,
                        confirm = { true },
                        waysInCard = preferences,
                        liveUpdates = false,
                        revokesAtProvider = false,
                    )
                } else {
                    SessionController(
                        scope,
                        client,
                        SealedFileTokenStore(File(context.filesDir, "auth.bin"), AndroidKeystoreKey::get),
                        preferences,
                        AndroidConnectivity(context),
                        deviceName,
                        deviceCleanup,
                        deviceKeys,
                        presence,
                        waysInCard = preferences,
                        onOtherMailbox = forgetMailbox,
                        onUnlocked = { PushNotifier(context.applicationContext).cancel(UnlockWake.TAG) },
                    )
                }
            session.restore()
            val shell = Shell(AndroidShellMemoryStore(context, fixtureMode, freshRun), calendarContactsSwitch)
            val connectionStores =
                ConnectionStores(scope, session.state) { end ->
                    shell.signedOut()
                    // A sign-in that ran out is not a wish to leave: what waits for a connection or is half written stays
                    // for the next sign-in, and goes then if that opens another mailbox.
                    if (end.rejection == null) {
                        forgetMailbox()
                    } else if (!fixtureMode) {
                        FileOfflineCache(mailCacheRoot).clear()
                    }
                }
            val wiring = createPush(context, fixtureMode, client, session, scope)
            val calendarNotifications = AtomicReference<CalendarNotifications?>(null)
            pushControl.set(wiring.control)
            Timber.i("app graph created, fixtureMode=%s", fixtureMode)
            return AppGraph(
                fixtureMode,
                ContractJson,
                client,
                scope,
                preferences,
                session,
                connectionStores,
                AndroidMailListPreferences(context, fixtureMode),
                mailCacheRoot,
                actionsRoot,
                composeRoot,
                contactsRoot,
                calendarRoot,
                fixtures,
                fixtureClock?.let { it::now } ?: Instant::now,
                wiring.control,
                wiring.backend,
                wiring.unifiedPush,
                wiring.native,
                DeepLinks(),
                PushNotifier(context.applicationContext, calendarNotifications::get),
                calendarContactsSwitch,
                shell,
                presence,
                deviceKeys,
                KeyUnlocker(client, deviceName),
            ).also { graph ->
                if (!fixtureMode) graph.withdrawWhileSignedIn()
                if (calendarContactsSwitch) {
                    graph.calendarNotifications =
                        CalendarNotifications(context.applicationContext, graph).also {
                            calendarNotifications.set(it)
                            it.start()
                        }
                }
            }
        }

        /**
         * Sealed under a key of its own that never leaves this phone, and in no backup: `res/xml/data_extraction_rules.xml`
         * keeps the app's files out of cloud backups and of the copy to a new phone, which has to be let in like any other.
         */
        private fun deviceKeyStore(context: Context) =
            SealedFileDeviceKeyStore(File(context.filesDir, "device-keys.bin")) {
                AndroidKeystoreKey.get(AndroidKeystoreKey.DEVICE_KEYS)
            }

        /** A fixture run is let in already: it starts in the mailbox. */
        private fun fixtureKeys(): DeviceKeyStore {
            val key = DeviceKey.generate("fixture", FIXTURE_SERVER, DeviceKey.Stage.Ready).copy(session = "fixture")
            return InMemoryDeviceKeyStore(mapOf(ServerOrigin.of(FIXTURE_SERVER) to DeviceKeyRing(key)))
        }

        /** The notification path chosen for this start, with the objects of the one that was. */
        private class PushWiring(
            val backend: PushBackend,
            val unifiedPush: PushController?,
            val native: NativePushController?,
        ) {
            val control: PushControl = native ?: unifiedPush!!
        }

        private fun createPush(
            context: Context,
            fixtureMode: Boolean,
            client: OkHttpClient,
            session: SessionController,
            scope: CoroutineScope,
        ): PushWiring {
            val backend =
                if (fixtureMode) {
                    PushBackend.UnifiedPush
                } else {
                    PushBackendChoice.decide(FcmAvailability.configured(context), FcmAvailability.playServices(context))
                }
            val currentSession = {
                (session.state.value as? SessionState.SignedIn)?.connection?.let { PushSession(it.api, it.serverUrl) }
            }
            val label = "Android · ${DeviceNames.of(context)}"
            val helperRecords = PushRegistrar(PushRecordPreferences(context, fixtureMode))
            val wiring =
                when (backend) {
                    PushBackend.Fcm ->
                        PushWiring(
                            backend,
                            null,
                            NativePushController(
                                relay = PushRelayClient(client),
                                fcm = FirebaseFcmPlatform(),
                                records =
                                    SealedFileNativePushRecordStore(
                                        File(context.filesDir, "push-native.bin"),
                                        AndroidKeystoreKey::get,
                                    ),
                                legacy = UnifiedPushLegacyCleanup(context, helperRecords),
                                session = currentSession,
                                deviceLabel = label,
                            ),
                        )
                    PushBackend.UnifiedPush ->
                        PushWiring(
                            backend,
                            PushController(
                                registrar = helperRecords,
                                platform = if (fixtureMode) NoPushPlatform else UnifiedPushPlatform(context),
                                session = currentSession,
                                deviceLabel = label,
                            ),
                            null,
                        )
                }
            if (!fixtureMode) {
                scope.launch {
                    var wasSignedIn = false
                    session.state.collect { state ->
                        when (state) {
                            is SessionState.SignedIn -> {
                                wasSignedIn = true
                                wiring.control.refresh()
                            }
                            is SessionState.SignedOut -> {
                                if (wasSignedIn) wiring.control.onSignedOut()
                                wasSignedIn = false
                            }
                            // Signed in all the while: its registration stays as it is.
                            is SessionState.SettingUp -> Unit
                        }
                    }
                }
            }
            return wiring
        }
    }
}
