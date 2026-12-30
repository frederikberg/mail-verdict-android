package com.frederikberg.mailverdict.kit.session

import com.frederikberg.mailverdict.kit.ai.AiProvidersStore
import com.frederikberg.mailverdict.kit.live.CatchingUpWatch
import com.frederikberg.mailverdict.kit.live.LiveEventHub
import com.frederikberg.mailverdict.kit.live.NetworkStatus
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.stores.MeStore
import com.frederikberg.mailverdict.kit.unlock.DeviceAccess
import com.frederikberg.mailverdict.kit.unlock.DeviceProver
import com.frederikberg.mailverdict.kit.unlock.DeviceSetupStore
import com.frederikberg.mailverdict.kit.unlock.WaysInStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** The credential was refused, the user was disabled or the device was revoked; [detail] is what the server said, if anything. */
data class Rejection(
    val detail: String?,
) {
    /** The server signed this device out from its list of devices, as opposed to refusing a credential. */
    val deviceRevoked: Boolean get() =
        detail == ApiError.DEVICE_REVOKED_DETAIL ||
            detail == ApiError.DEVICE_UNRECOGNISED_DETAIL

    /** The server turned this person's account off, which signing in again does not change. */
    val accountDisabled: Boolean get() = detail == ApiError.DISABLED_DETAIL
}

/** Whether the app has a credential to work with. */
sealed interface SessionState {
    /** [rejection] is set when a stored credential was refused, so the screen can say so instead of reading as a first launch. */
    data class SignedOut(
        val rejection: Rejection? = null,
    ) : SessionState

    /**
     * Signed in, but this phone has no way into the mailbox yet, or lost it. What is kept on the phone stays: saved
     * mail and waiting actions are the person's again as soon as it is let in.
     */
    data class SettingUp(
        val setup: DeviceSetupStore,
        val serverUrl: String,
    ) : SessionState

    data class SignedIn(
        val connection: Connection,
    ) : SessionState
}

/** Where a sign-in attempt stands, for the sign-in screen. */
sealed interface SignInStatus {
    data object Idle : SignInStatus

    /** Asking the server which provider to use. */
    data object Working : SignInStatus

    /** The browser is open on the provider's page; nothing comes back until the person finishes there. */
    data object WaitingForBrowser : SignInStatus

    /** The browser returned; the code is being traded for a token. */
    data object Exchanging : SignInStatus

    /** [message] is in words for the person. */
    data class Failed(
        val message: String,
    ) : SignInStatus
}

/**
 * Everything that exists only while signed in: one API client, one live stream, shared by every
 * screen. A new sign-in builds a new connection and the old one is closed first, so no second stream
 * is left reading nothing.
 */
class Connection(
    val serverUrl: String,
    val api: ApiClient,
    val liveEventHub: LiveEventHub,
    val me: MeStore,
    networkStatus: NetworkStatus,
    /** This phone's device session, and the unlocking behind every request. */
    val access: DeviceAccess,
    /** Shows this phone's secret again, after the person confirmed, for the steps that could let somebody in. */
    val prover: DeviceProver,
    val waysIn: WaysInStore,
    /** Where the person's mail may go for AI features. */
    val aiProviders: AiProvidersStore,
    /** The line about mail still arriving after a restart of the server. */
    val catchingUp: CatchingUpWatch,
    scope: CoroutineScope,
) {
    /** Whether the server can be reached, as every screen shows it. */
    val reachability: StateFlow<Reachability> =
        combine(
            networkStatus.pathAvailable,
            liveEventHub.visibleConnectionState,
            catchingUp.shown,
        ) { path, stream, behind ->
            Reachability.of(path, stream, behind)
        }.stateIn(scope, SharingStarted.Eagerly, Reachability.Online)
}
