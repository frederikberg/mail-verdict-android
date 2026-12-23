package com.frederikberg.mailverdict.launch

import android.content.Context
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.frederikberg.mailverdict.R

/**
 * The launcher shortcuts of the calendar and contacts areas. They are published at runtime beside the static
 * ones of `res/xml/shortcuts.xml`, because they exist only while the areas are part of the app; with the areas
 * off a shortcut published earlier is taken away again, and nothing else is touched.
 */
object AreaShortcuts {
    const val NEW_CONTACT = "new_contact"

    fun publish(
        context: Context,
        areasOn: Boolean,
    ) {
        if (areasOn) {
            val newContact =
                ShortcutInfoCompat
                    .Builder(context, NEW_CONTACT)
                    .setShortLabel(context.getString(R.string.launch_new_contact))
                    .setIcon(IconCompat.createWithResource(context, R.drawable.ic_launch_new_contact))
                    .setIntent(ExternalLaunch.intentFor(context, ExternalLaunch.ACTION_NEW_CONTACT))
                    .build()
            ShortcutManagerCompat.pushDynamicShortcut(context, newContact)
        } else if (ShortcutManagerCompat.getDynamicShortcuts(context).any { it.id == NEW_CONTACT }) {
            ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(NEW_CONTACT))
        }
    }
}
