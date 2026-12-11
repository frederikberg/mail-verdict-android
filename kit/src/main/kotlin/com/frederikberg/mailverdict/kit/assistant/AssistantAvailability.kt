package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.AssistantState

/** Whether a new chat can be started: the assistant answers and this month's allowance is not used up. */
val AssistantState?.canChat: Boolean
    get() = this != null && available && !allowance.exhausted

/**
 * Whether an account is added or fixed in a chat. The assistant has to answer and the server has to be able
 * to keep the password; otherwise (or while the state is not read yet) the app's own account form is the way.
 * The month's allowance does not matter: setup runs are free until their first sign-in test passes, and the
 * server bounds them per day.
 */
val AssistantState?.setsUpAccounts: Boolean
    get() = this != null && available && setupUnavailable == null
