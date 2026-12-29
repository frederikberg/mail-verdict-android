package com.frederikberg.mailverdict.settings

import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.frederikberg.mailverdict.contract.MeResponse
import com.frederikberg.mailverdict.contract.UserRole
import com.frederikberg.mailverdict.kit.settings.AdminSettingsCategory
import com.frederikberg.mailverdict.platform.ThemeChoice
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class SettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val me = MeResponse("u1", "alex@example.com", "Alex Example", UserRole.User, false)

    private fun show(
        me: MeResponse? = this.me,
        assistant: Boolean = false,
    ) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                SettingsScreen(
                    theme = ThemeChoice.System,
                    darkensMail = true,
                    serverUrl = "https://mail.example.com",
                    me = me,
                    versionName = "0.1.0",
                    onTheme = { calls += "theme:$it" },
                    onDarkensMail = { calls += "darkens-mail:$it" },
                    onSignOut = { calls += "sign-out" },
                    onBack = { calls += "back" },
                    onOpenRules = { calls += "rules" },
                    onOpenMailSettings = { calls += "mail-settings" },
                    onOpenSecurity = { calls += "security" },
                    onOpenAccessKeys = { calls += "access-keys" },
                    onOpenUnifiedViews = { calls += "unified-views" },
                    onOpenAccountOrder = { calls += "account-order" },
                    onOpenAssistant = if (assistant) ({ calls += "assistant" }) else null,
                    onOpenAdmin = { calls += "admin:${it.id}" },
                )
            }
        }
    }

    @Test
    fun theConnectionSectionNamesTheServerThePersonAndTheirRole() {
        show()

        compose.onNodeWithText("https://mail.example.com").assertExists()
        compose.onNodeWithText("Alex Example").assertExists()
        compose.onNodeWithText("alex@example.com").assertExists()
        compose.onNodeWithText("User").assertExists()
        compose.onNodeWithText("0.1.0").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings.png")
    }

    @Test
    fun beforeTheServerHasSaidWhoTheyAreOnlyTheServerShows() {
        show(me = null)

        compose.onNodeWithText("Signed in as").assertDoesNotExist()
        compose.onNodeWithText("https://mail.example.com").assertExists()
    }

    @Test
    fun anAdminIsLabelledAsOne() {
        show(me.copy(role = UserRole.Admin))

        compose.onNodeWithText("Administrator").assertExists()
    }

    @Test
    fun anAdminSeesTheServerWideCategoriesAndOpensOne() {
        show(me.copy(role = UserRole.Admin))

        compose.onNodeWithTag(SettingsTags.admin(AdminSettingsCategory.Ai)).performScrollTo().performClick()

        compose.onNodeWithText("Administration").assertExists()
        assertEquals(listOf("admin:ai"), calls)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings-admin.png")
    }

    @Test
    fun aUserAndAPersonTheServerHasNotNamedYetSeeNoAdministration() {
        show()
        compose.onNodeWithText("Administration").assertDoesNotExist()
        for (category in AdminSettingsCategory.entries) {
            compose.onNodeWithTag(SettingsTags.admin(category)).assertDoesNotExist()
        }
    }

    @Test
    fun beforeTheServerSaysWhoTheyAreNoAdministrationShows() {
        show(me = null)
        compose.onNodeWithText("Administration").assertDoesNotExist()
    }

    @Test
    fun pickingAThemeApplies() {
        show()

        compose.onNodeWithText("Dark").performClick()

        assertEquals(listOf("theme:Dark"), calls)
    }

    @Test
    fun theMailColoursSwitchSitsWithTheThemeAndTurnsDarkeningOff() {
        show()

        compose.onNodeWithTag(SettingsTags.DARKENS_MAIL).assertIsOn().performClick()

        assertEquals(listOf("darkens-mail:false"), calls)
    }

    @Test
    fun signingOutAsksFirstAndOnlyThenSignsOut() {
        show()

        compose.onNodeWithTag(SettingsTags.SIGN_OUT).performScrollTo().performClick()
        assertEquals(emptyList<String>(), calls)
        compose.onNodeWithText("Sign out on this phone?").assertExists()
        compose.onNodeWithTag(SettingsTags.CONFIRM_SIGN_OUT).performClick()

        assertEquals(listOf("sign-out"), calls)
    }

    @Test
    fun cancellingTheConfirmationKeepsThePersonSignedIn() {
        show()

        compose.onNodeWithTag(SettingsTags.SIGN_OUT).performScrollTo().performClick()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(emptyList<String>(), calls)
        compose.onNodeWithText("Sign out on this phone?").assertDoesNotExist()
    }

    @Test
    fun theAssistantRowIsThereOnlyWhereTheServerOffersTheAssistant() {
        show()
        compose.onNodeWithTag(SettingsTags.ASSISTANT).assertDoesNotExist()
    }

    @Test
    fun theAssistantRowOpensTheAssistantSettings() {
        show(assistant = true)

        compose.onNodeWithTag(SettingsTags.ASSISTANT).performClick()

        assertEquals(listOf("assistant"), calls)
    }

    @Test
    fun theRowsOpenTheSettingsScreensInOrder() {
        show()

        compose.onNodeWithTag(SettingsTags.RULES).performClick()
        compose.onNodeWithTag(SettingsTags.MAIL_SETTINGS).performClick()
        compose.onNodeWithTag(SettingsTags.UNIFIED_VIEWS).performClick()
        compose.onNodeWithTag(SettingsTags.ACCOUNT_ORDER).performClick()
        compose.onNodeWithTag(SettingsTags.SECURITY).performClick()
        compose.onNodeWithTag(SettingsTags.ACCESS_KEYS).performScrollTo().performClick()

        assertEquals(
            listOf("rules", "mail-settings", "unified-views", "account-order", "security", "access-keys"),
            calls,
        )
    }
}
