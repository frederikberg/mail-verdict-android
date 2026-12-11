package com.frederikberg.mailverdict.kit.orders

/**
 * Remembers the brightness a window had while a code is shown at full brightness, so leaving restores
 * exactly that, once. Showing again without leaving must not record the raised value as the one to go
 * back to, and leaving twice must not restore twice.
 */
class BrightnessHold {
    private var saved: Float? = null

    val isEngaged: Boolean get() = saved != null

    /** The brightness to set, or null when already raised. */
    fun engage(current: Float): Float? {
        if (saved != null) return null
        saved = current
        return FULL
    }

    /** The brightness to put back, or null when nothing is held. */
    fun release(): Float? = saved.also { saved = null }

    companion object {
        const val FULL = 1f
    }
}
