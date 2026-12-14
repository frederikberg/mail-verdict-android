package com.frederikberg.mailverdict.kit.push

import java.util.concurrent.atomic.AtomicReference

/**
 * The assistant chat the person is looking at this moment. A push for a chat that is already open adds
 * nothing to what the screen shows, so it is left out. Process-wide because a push may arrive in a service
 * that has no screen to ask.
 */
object OnScreenChat {
    private val showing = AtomicReference<String?>(null)

    fun show(chatId: String) = showing.set(chatId)

    /** Only clears [chatId]: another chat may have taken the screen already. */
    fun hide(chatId: String) {
        showing.compareAndSet(chatId, null)
    }

    fun isShowing(chatId: String): Boolean = showing.get() == chatId
}
