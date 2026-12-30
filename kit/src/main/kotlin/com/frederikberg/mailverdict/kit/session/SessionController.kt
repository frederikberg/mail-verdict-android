package com.frederikberg.mailverdict.kit.session

import com.frederikberg.mailverdict.contract.ParkedMailbox
import com.frederikberg.mailverdict.kit.ai.AiProvidersStore
import com.frederikberg.mailverdict.kit.api.endDeviceSession
import com.frederikberg.mailverdict.kit.api.getAuthConfig
import com.frederikberg.mailverdict.kit.api.getUnlockState
import com.frederikberg.mailverdict.kit.api.listUnlockHistory
import com.frederikberg.mailverdict.kit.api.revokeCurrentSignIn
import com.frederikberg.mailverdict.kit.auth.AuthConfigStore
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.auth.OidcClient
import com.frederikberg.mailverdict.kit.auth.OidcError
import com.frederikberg.mailverdict.kit.auth.OidcTokenHolder
import com.frederikberg.mailverdict.kit.auth.OidcTokens
import com.frederikberg.mailverdict.kit.auth.SignInFlow
import com.frederikberg.mailverdict.kit.auth.TokenRefresher
import com.frederikberg.mailverdict.kit.auth.TokenStore
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.live.CatchingUpWatch
import com.frederikberg.mailverdict.kit.live.Connectivity
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveEventHub
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.live.NetworkStatus
import com.frederikberg.mailverdict.kit.live.OkHttpSseTransport
import com.frederikberg.mailverdict.kit.live.SseClient
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.stores.MeStore
import com.frederikberg.mailverdict.kit.unlock.DeviceAccess
import com.frederikberg.mailverdict.kit.unlock.DeviceAccessEvent
import com.frederikberg.mailverdict.kit.unlock.DeviceKey
import com.frederikberg.mailverdict.kit.unlock.DeviceKeyStore
import com.frederikberg.mailverdict.kit.unlock.DeviceKeyStoreException
import com.frederikberg.mailverdict.kit.unlock.DeviceProver
import com.frederikberg.mailverdict.kit.unlock.DeviceSetupStore
import com.frederikberg.mailverdict.kit.unlock.InMemoryWaysInCardMemory
import com.frederikberg.mailverdict.kit.unlock.KeyUnlocker
import com.frederikberg.mailverdict.kit.unlock.PresenceConfirmation
import com.frederikberg.mailverdict.kit.unlock.ServerOrigin
import com.frederikberg.mailverdict.kit.unlock.SetupStep
import com.frederikberg.mailverdict.kit.unlock.WaysInCardMemory
import com.frederikberg.mailverdict.kit.unlock.WaysInStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.net.URI
import java.time.Instant

/**
 * Owns the one question the whole app hangs off: is there a credential, and what is built on it.
 *
 * The credential lives in a [TokenStore] (sealed on the device); a restart reads it back and the
 * connection is rebuilt from it, so signing in once is enough until the person signs out or the
 * server refuses the credential for good. The browser leg of an OIDC sign-in belongs to the
 * platform: [beginOidcSignIn] hands back the address to open and [completeOidcSignIn] takes what the
 * browser returned.
 */
class SessionController(
    private val scope: CoroutineScope,
    private val httpClient: OkHttpClient,
    private val tokenStore: TokenStore,
    private val addressStore: ServerAddressStore,
    private val connectivity: Connectivity,
    /** What the server's list of signed-in devices calls this phone; sent with every request. */
    private val deviceName: String,
    /**
     * Asked at the start of a sign-out for what to undo on the server for this phone besides its sign-in
     * row (its push subscription); the answer runs while the credential still works.
     */
    private val deviceCleanup: () -> suspend (ApiClient) -> Unit,
    /** This phone's ways in, which outlive the sign-in. */
    private val deviceKeys: DeviceKeyStore,
    /** Asks the person to confirm before a step that could let somebody else in. */
    private val confirm: PresenceConfirmation,
    private val waysInCard: WaysInCardMemory = InMemoryWaysInCardMemory(),
    /** The mailbox behind the sign-in is another one than the phone last showed: nothing kept of that one may show in it. */
    private val onOtherMailbox: suspend () -> Unit = {},
    /** The server has the person's keys again. */
    private val onUnlocked: () -> Unit = {},
    /** False for fixture mode, which has no event stream to open. */
    private val liveUpdates: Boolean = true,
    /** False for fixture mode, which has no server or provider to tell about a sign-out. */
    private val revokesAtProvider: Boolean = true,
    private val oidc: OidcClient = OidcClient(httpClient),
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.SignedOut())
    val state: StateFlow<SessionState> = _state.asStateFlow()

    private val _signInStatus = MutableStateFlow<SignInStatus>(SignInStatus.Idle)
    val signInStatus: StateFlow<SignInStatus> = _signInStatus.asStateFlow()

    private val networkStatus = NetworkStatus(scope, connectivity)
    private val signInFlow = SignInFlow(oidc)
    private val authConfigs =
        AuthConfigStore { url ->
            ApiClient(RequestFactory(url, deviceName) { AuthMode.None }, httpClient).getAuthConfig()
        }

    /** A sign-in whose browser leg is open: held until the browser comes back, never persisted. */
    private class Attempt(
        val serverUrl: String,
        val flow: SignInFlow.Pending,
    )

    private val lock = Any()
    private var pending: Attempt? = null

    @Volatile
    private var current: Connection? = null

    /** What runs for [current] alone: following the stream for its keys and its waiting devices. */
    private var followers: Job? = null

    /** The set-up on screen and what it was entered with; null outside [SessionState.SettingUp]. */
    @Volatile
    private var settingUp: SettingUp? = null

    private class SettingUp(
        val setup: DeviceSetupStore,
        val api: ApiClient,
        val serverUrl: String,
        /** Whose mailbox the phone showed last, as the server names the person; null when it showed none. */
        val lastMailbox: String?,
    )

    /** The address typed last, to prefill the sign-in screen. */
    val savedServerUrl: String get() = addressStore.read().orEmpty()

    init {
        connectivity.observe { online -> if (online) current?.liveEventHub?.networkPathRestored() }
    }

    /** Brings the connection up from the stored credential, if there is one and it names a usable address. */
    fun restore() {
        val mode = tokenStore.read() ?: return
        val url = addressStore.read() ?: return
        if (mode == AuthMode.None) return
        runCatching { connect(url, mode) }
    }

    /**
     * Starts an OIDC sign-in and returns the address the browser opens, or null after setting
     * [signInStatus] to the reason it could not start.
     */
    suspend fun beginOidcSignIn(serverUrl: String): String? {
        val typed = serverUrl.trim()
        // "mail.example.org" is what a person calls their server.
        val url = if (typed.isEmpty() || "://" in typed) typed else "https://$typed"
        _signInStatus.value = SignInStatus.Working
        return try {
            val config = authConfigs.config(url)
            if (config.clientId.isNullOrEmpty()) throw OidcError.SignInUnavailable()
            val started = signInFlow.begin(config)
            addressStore.write(url)
            synchronized(lock) { pending = Attempt(url, started) }
            _signInStatus.value = SignInStatus.WaitingForBrowser
            started.authorizationUrl
        } catch (e: CancellationException) {
            throw e
        } catch (e: RequestFactory.ConfigurationError) {
            fail(e.message.orEmpty())
        } catch (e: OidcError) {
            fail(e.message.orEmpty())
        } catch (e: ApiError) {
            fail(e.userMessage)
        }
    }

    /** [callbackUrl] is the full redirect the browser ended on. */
    suspend fun completeOidcSignIn(callbackUrl: String) {
        val attempt = synchronized(lock) { pending.also { pending = null } }
        if (attempt == null) {
            fail("The sign-in did not complete. Start it again.")
            return
        }
        if (!RedirectUri.matches(attempt.flow.redirectUri, callbackUrl)) {
            fail("The sign-in answer did not belong to this app.")
            return
        }
        _signInStatus.value = SignInStatus.Exchanging
        try {
            val tokens = signInFlow.complete(attempt.flow, callbackUrl)
            val mode = AuthMode.Oidc(tokens)
            tokenStore.write(mode)
            connect(attempt.serverUrl, mode, afterSignIn = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: OidcError) {
            fail(e.message.orEmpty())
        } catch (e: RequestFactory.ConfigurationError) {
            fail(e.message.orEmpty())
        }
    }

    /** The device has no browser that can show the sign-in page. */
    fun reportBrowserUnavailable() {
        synchronized(lock) { pending = null }
        fail("No browser is available to sign in with. Install one and try again.")
    }

    /** The address is being corrected: what was wrong with the old one is over. */
    fun forgetSignInProblem() {
        if (_signInStatus.value is SignInStatus.Failed) _signInStatus.value = SignInStatus.Idle
    }

    /** The person left the browser without finishing. */
    fun cancelSignIn() {
        synchronized(lock) { pending = null }
        _signInStatus.value = SignInStatus.Idle
    }

    /**
     * Forgets the credential on this phone at once. The connection's own client keeps the credential in
     * memory a little longer for the clean-up, which is best effort and bounded and never delays the
     * sign-out: the phone's push subscription and its row in the server's list of sign-ins are removed,
     * then the provider is asked to end the sign-in so the stored refresh token is no longer good
     * anywhere. Unreachable servers leave the rows to be revoked by hand and the refresh token to expire.
     */
    fun signOut() {
        val tokens = (tokenStore.read() as? AuthMode.Oidc)?.tokens
        val setup = settingUp
        val serverUrl = current?.serverUrl ?: settingUp?.serverUrl
        val connection = current
        val cleanup = if (connection != null && revokesAtProvider) deviceCleanup() else null
        closeCurrent()
        tokenStore.clear()
        // The way in stays on the phone for the next sign-in; only the session ends.
        if (serverUrl != null) putKeysAway(serverUrl)
        if (setup != null) {
            scope.launch {
                withTimeoutOrNull(RELEASE_TIMEOUT_MS) {
                    setup.setup.abandon()
                    if (revokesAtProvider) bestEffort { setup.api.revokeCurrentSignIn() }
                }
                if (tokens != null && revokesAtProvider) revokeAtProvider(tokens)
            }
        } else if (connection != null && cleanup != null) {
            scope.launch {
                releaseDevice(connection.api, cleanup)
                if (tokens != null) revokeAtProvider(tokens)
            }
        } else if (tokens != null && revokesAtProvider) {
            scope.launch { revokeAtProvider(tokens) }
        }
        _signInStatus.value = SignInStatus.Idle
        _state.value = SessionState.SignedOut()
    }

    /** The app left the foreground: the stream closes instead of dying unobserved. */
    fun onBackground() {
        current?.liveEventHub?.pause()
    }

    /** The app is back: the stream reconnects at once and replays what it missed, and the role is read again. */
    fun onForeground() {
        settingUp?.setup?.let { setup ->
            if (setup.state.value.step is SetupStep.Failed) scope.launch { setup.start() }
        }
        val connection = current ?: return
        connection.liveEventHub.resume()
        scope.launch { connection.me.load() }
        // Nothing announces a server that would like the keys, or a device that asked meanwhile.
        scope.launch { connection.waysIn.load() }
        scope.launch { connection.aiProviders.load() }
    }

    private suspend fun releaseDevice(
        api: ApiClient,
        cleanup: suspend (ApiClient) -> Unit,
    ) {
        withTimeoutOrNull(RELEASE_TIMEOUT_MS) {
            bestEffort { cleanup(api) }
            bestEffort { api.endDeviceSession() }
            // Last, because the server refuses this sign-in from here on.
            bestEffort { api.revokeCurrentSignIn() }
        }
    }

    /** Nothing to retry against and nobody to tell when it fails: the person has already left. */
    private suspend fun <T> bestEffort(step: suspend () -> T): T? =
        try {
            step()
        } catch (_: ApiError) {
            null
        }

    private suspend fun revokeAtProvider(tokens: OidcTokens) {
        try {
            withTimeout(REVOKE_TIMEOUT_MS) { oidc.revoke(tokens, oidc.discover(tokens.issuer)) }
        } catch (e: CancellationException) {
            if (e !is TimeoutCancellationException) throw e
        } catch (e: OidcError) {
            // Nothing to retry against and nobody to tell: the person has already left.
        }
    }

    private fun fail(message: String): Nothing? {
        _signInStatus.value = SignInStatus.Failed(message)
        return null
    }

    /**
     * With [afterSignIn] the person may be another one than before, so whose way in this phone holds is asked before
     * anything else. A launch takes the one in use as it is: nothing is asked and nothing waits.
     */
    private fun connect(
        serverUrl: String,
        mode: AuthMode,
        afterSignIn: Boolean = false,
    ) {
        // Oidc sessions keep their token set in one holder the request factory reads at send time, so a
        // renewed access token reaches the next request; the refresher stores each renewal first.
        val holder = (mode as? AuthMode.Oidc)?.let { OidcTokenHolder(it.tokens) }
        lateinit var api: ApiClient
        val refresher =
            holder?.let {
                TokenRefresher(
                    scope = scope,
                    holder = it,
                    client = oidc,
                    // A renewal a request started before the session ended must not store a credential again
                    // after the sign-out cleared it; the check and the write hold the lock the ending takes.
                    persist = { tokens ->
                        synchronized(lock) { if (inUse(api)) tokenStore.write(AuthMode.Oidc(tokens)) }
                    },
                    reload = { (tokenStore.read() as? AuthMode.Oidc)?.tokens },
                )
            }
        val origin = ServerOrigin.of(serverUrl)
        val access =
            DeviceAccess(origin, deviceKeys, KeyUnlocker(httpClient, deviceName), scope) { event ->
                // Off the caller's thread: it is told while a request waits for the unlocking.
                scope.launch { accessChanged(api, event) }
            }
        val factory = RequestFactory(serverUrl, deviceName, { access.session }) { holder?.authMode ?: mode }

        val rejected = { detail: String? -> handleRejection(api, detail) }
        api =
            ApiClient(
                factory,
                httpClient,
                onAuthenticationFailure = { error -> rejected(error.userMessage) },
                credentialRefresher = refresher,
                deviceAccess = access,
            )
        if (afterSignIn || needsDeviceSetup(origin)) {
            beginDeviceSetup(serverUrl, api, access)
            return
        }
        val hub =
            LiveEventHub(scope) { callbacks ->
                SseClient(
                    scope = scope,
                    requests = factory,
                    transport = OkHttpSseTransport(httpClient),
                    callbacks = callbacks,
                    credentialRefresher = refresher,
                    onAuthenticationFailure = { rejected("Your sign-in has ended.") },
                    deviceAccess = access,
                )
            }
        val me = MeStore(api, scope)
        me.follow(hub.events)
        val prover = DeviceProver(api, deviceKeys, origin, confirm)
        val waysIn = WaysInStore(api, prover, access, origin, waysInCard)
        val aiProviders = AiProvidersStore(api)
        val catchingUp = CatchingUpWatch(scope) { unlocked -> lockedSince(api, unlocked) }
        val connection =
            Connection(
                serverUrl,
                api,
                hub,
                me,
                networkStatus,
                access,
                prover,
                waysIn,
                aiProviders,
                catchingUp,
                scope,
            )

        synchronized(lock) {
            closeCurrent()
            current = connection
            followers =
                scope.launch {
                    launch { hub.events.collect { connection.followKeys(it) } }
                    launch { waysIn.follow(hub.events) }
                    launch { aiProviders.follow(hub.events) }
                }
        }
        if (liveUpdates) hub.connect()
        scope.launch { me.load() }
        scope.launch { waysIn.load() }
        scope.launch { aiProviders.load() }
        _signInStatus.value = SignInStatus.Idle
        _state.value = SessionState.SignedIn(connection)
    }

    /**
     * Whether the way in this phone holds is anything but in use. A store that does not answer is no reason to set anybody
     * up: the requests find out by themselves.
     */
    private fun needsDeviceSetup(serverOrigin: String): Boolean =
        try {
            deviceKeys.ring(serverOrigin).current?.stage != DeviceKey.Stage.Ready
        } catch (_: DeviceKeyStoreException) {
            false
        }

    /**
     * Puts the set-up in front. [opening] is a mailbox set aside the person asked for; without it the phone finds out by
     * itself what is needed.
     */
    private fun beginDeviceSetup(
        serverUrl: String,
        api: ApiClient,
        access: DeviceAccess,
        opening: ParkedMailbox? = null,
    ) {
        lateinit var entry: SettingUp
        val store =
            DeviceSetupStore(api, deviceKeys, access, serverUrl, deviceName, scope) { newMailKey ->
                deviceSetupFinished(entry, newMailKey)
            }
        val lastMailbox =
            try {
                deviceKeys
                    .ring(
                        ServerOrigin.of(serverUrl),
                    ).current
                    ?.takeIf { it.stage == DeviceKey.Stage.Ready }
                    ?.userId
            } catch (_: DeviceKeyStoreException) {
                null
            }
        entry = SettingUp(store, api, serverUrl, lastMailbox)
        synchronized(lock) {
            closeCurrent()
            settingUp = entry
        }
        _signInStatus.value = SignInStatus.Idle
        _state.value = SessionState.SettingUp(store, serverUrl)
        scope.launch { if (opening != null) store.openEarlier(opening) else store.start() }
    }

    /** This phone is let in: the mailbox opens. */
    private suspend fun deviceSetupFinished(
        entry: SettingUp,
        newMailKey: Boolean,
    ) {
        val mailbox = deviceKeys.ring(ServerOrigin.of(entry.serverUrl)).current?.userId
        if (entry.lastMailbox != null && entry.lastMailbox != mailbox) onOtherMailbox()
        synchronized(lock) {
            if (settingUp !== entry) return
            settingUp = null
        }
        connect(entry.serverUrl, tokenStore.read() ?: return signOut())
        if (newMailKey) current?.waysIn?.wasJustSetUp()
    }

    /** Opens a mailbox set aside earlier with its Mail Key, asked for on the Security page. */
    fun openEarlierMailbox(parked: ParkedMailbox) {
        val connection = current ?: return
        beginDeviceSetup(connection.serverUrl, connection.api, connection.access, parked)
    }

    /** What the connection learnt about the server's keys. */
    private suspend fun accessChanged(
        api: ApiClient,
        event: DeviceAccessEvent,
    ) {
        val connection = current?.takeIf { it.api === api } ?: return
        connection.catchingUp.follow(event)
        when (event) {
            DeviceAccessEvent.Locked -> Unit
            DeviceAccessEvent.NotCounted ->
                if (isAnotherMailbox(
                        connection,
                    )
                ) {
                    beginDeviceSetup(connection.serverUrl, api, connection.access)
                }
            DeviceAccessEvent.Unlocked -> {
                connection.liveEventHub.readEverythingAgain()
                onUnlocked()
            }
            // Removed from another device. The sign-in is fine, so nobody is signed out.
            DeviceAccessEvent.Refused -> beginDeviceSetup(connection.serverUrl, api, connection.access)
        }
    }

    /** Started over on another device: the sign-in now belongs to a mailbox this phone's way in is not for. */
    private suspend fun isAnotherMailbox(connection: Connection): Boolean =
        try {
            val own = deviceKeys.ring(ServerOrigin.of(connection.serverUrl)).current?.userId
            connection.api.getUnlockState().userId != own && current === connection
        } catch (_: ApiError) {
            false
        } catch (_: DeviceKeyStoreException) {
            false
        }

    private fun Connection.followKeys(batch: List<LiveEvent>) {
        catchingUp.follow(batch)
        for (event in batch) {
            when (val change = event.invalidation) {
                is LiveInvalidation.KeysChanged ->
                    if (change.locked) {
                        scope.launch { access.unlock(noticedLocked = true) }
                    } else if (!access.serverIsUnlocked()) {
                        // Locked and unlocked by another device before this phone met it: what is shown may be from before.
                        liveEventHub.readEverythingAgain()
                    }
                LiveInvalidation.KeysWanted -> scope.launch { access.unlock() }
                else -> Unit
            }
        }
    }

    private suspend fun lockedSince(
        api: ApiClient,
        unlocked: Boolean,
    ): Instant? =
        try {
            val at =
                if (unlocked) {
                    api.listUnlockHistory().firstOrNull { it.cause == "cold_start" }?.lockedSince
                } else {
                    api.getUnlockState().lockedSince
                }
            MailFormat.parseInstant(at)
        } catch (_: ApiError) {
            null
        }

    private fun putKeysAway(serverUrl: String) {
        try {
            deviceKeys.update(ServerOrigin.of(serverUrl)) { it.putAway() }
        } catch (_: DeviceKeyStoreException) {
            // The next sign-in asks the server with whatever the store then holds.
        }
    }

    /** Whether a renewed credential still has somebody to be stored for. Asked under [lock]. */
    private fun inUse(api: ApiClient): Boolean = current?.api === api || settingUp?.api === api

    /**
     * The server refused the credential for good: back to the sign-in screen, saying so. Every
     * request in flight reports its own refusal, so this runs many times at once; it ends the session
     * once and the later callers return only after the signed-out state is visible.
     */
    private fun handleRejection(
        api: ApiClient,
        detail: String?,
    ): Unit =
        synchronized(lock) {
            if (!inUse(api)) return
            closeCurrent()
            tokenStore.clear()
            _state.value = SessionState.SignedOut(Rejection(detail))
        }

    private fun closeCurrent() =
        synchronized(lock) {
            current?.liveEventHub?.disconnect()
            current?.me?.clear()
            followers?.cancel()
            followers = null
            current = null
            settingUp = null
        }
}

private const val REVOKE_TIMEOUT_MS = 10_000L

private const val RELEASE_TIMEOUT_MS = 6_000L

/** Compares the redirect the browser ended on with the one the sign-in asked for: scheme, host and path, never the query. */
object RedirectUri {
    fun matches(
        expected: String,
        actual: String,
    ): Boolean {
        val want = runCatching { URI(expected) }.getOrNull() ?: return false
        val got = runCatching { URI(actual) }.getOrNull() ?: return false
        return want.scheme.equals(got.scheme, ignoreCase = true) &&
            want.rawAuthority.equals(got.rawAuthority, ignoreCase = true) &&
            want.rawPath.orEmpty() == got.rawPath.orEmpty()
    }
}
