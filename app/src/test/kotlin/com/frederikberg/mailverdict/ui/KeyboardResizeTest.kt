package com.frederikberg.mailverdict.ui

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Two forms that ask for the keyboard to leave the window in place, the second opening while the first leaves. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class KeyboardResizeTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val adjust get() =
        compose.activity.window.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST

    @Test
    fun theModeBeforeComesBackOnlyWhenTheLastFormGoes() {
        compose.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)
        var first by mutableStateOf(true)
        var second by mutableStateOf(false)
        compose.setContent {
            if (first) KeyboardLeavesTheWindowInPlace()
            if (second) KeyboardLeavesTheWindowInPlace()
        }
        compose.waitForIdle()
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE, adjust)
        second = true
        compose.waitForIdle()
        first = false
        compose.waitForIdle()
        assertEquals("the second form still shows", WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE, adjust)
        second = false
        compose.waitForIdle()
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN, adjust)
    }
}
