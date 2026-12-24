package com.frederikberg.mailverdict.nav

import androidx.compose.material3.Text
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.kit.shell.ShellPlace
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The bar decides from where the screen on show stands, and a back stack brought back after the process ended draws
 * its screen in the very first composition: the answer in that composition is the restored screen's, never "pushed"
 * or Mail, which drew a Calendar without its bar until the navigation named it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShellLocationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aRestoredBackStackIsKnownInTheFirstComposition() {
        val seen = mutableListOf<ShellLocation>()
        lateinit var nav: NavHostController
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            val navController = rememberNavController()
            nav = navController
            seen += rememberShellLocation(navController)
            NavHost(navController, startDestination = MailArea) {
                navigation<MailArea>(startDestination = Route.Mailboxes) {
                    composable<Route.Mailboxes> { Text("Mailboxes") }
                }
                navigation<CalendarArea>(startDestination = CalendarDestination()) {
                    composable<CalendarDestination> { Text("Calendar") }
                }
            }
        }
        compose.waitForIdle()
        assertEquals("a fresh start draws Mailboxes first", ShellLocation(RootArea.Mail, ShellPlace.Root), seen.first())

        compose.runOnIdle { nav.openArea(RootArea.Calendar) }
        compose.waitForIdle()
        assertEquals(ShellLocation(RootArea.Calendar, ShellPlace.Root), seen.last())

        seen.clear()
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.onNode(hasText("Calendar")).assertExists()
        assertEquals(
            "every composition after the restore, the first included: $seen",
            setOf(ShellLocation(RootArea.Calendar, ShellPlace.Root)),
            seen.toSet(),
        )
    }
}
