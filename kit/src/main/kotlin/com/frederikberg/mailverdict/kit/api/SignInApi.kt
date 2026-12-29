package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.SignInResponse
import com.frederikberg.mailverdict.kit.net.ApiClient

/** Signs this phone out on the server, its push subscriptions included; a sign-in alone may ask it, without a device session. */
suspend fun ApiClient.revokeCurrentSignIn() = sendNoContent("/me/sign-ins/current/revoke", "POST")

/** Revokes one of the caller's sign-ins; the current one included, whose next request is then refused. */
suspend fun ApiClient.revokeOwnSignIn(signInId: String): SignInResponse =
    send(SignInResponse.serializer(), "/me/sign-ins/$signInId/revoke", method = "POST")
