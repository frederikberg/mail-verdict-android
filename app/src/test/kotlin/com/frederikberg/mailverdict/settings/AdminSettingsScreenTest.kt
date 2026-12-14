package com.frederikberg.mailverdict.settings

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.frederikberg.mailverdict.contract.MeResponse
import com.frederikberg.mailverdict.contract.UserRole
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import com.frederikberg.mailverdict.kit.settings.AdminSettingsCategory
import com.frederikberg.mailverdict.kit.settings.AdminSettingsForm
import com.frederikberg.mailverdict.kit.settings.AdminSettingsState
import com.frederikberg.mailverdict.kit.settings.AdminSettingsStore
import com.frederikberg.mailverdict.kit.settings.ProviderKeyStatus
import com.frederikberg.mailverdict.kit.settings.SettingsProvider
import com.frederikberg.mailverdict.ui.theme.MailVerdictTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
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
class AdminSettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val finished = mutableListOf<Boolean>()

    private val ai =
        """{"id":"x","category":"ai","provider":"openai","model":"gpt-6-luna","reasoning_effort":"none",
        |"max_tokens":1024,"base_url":null,"call_timeout_seconds":60.0,"extra":{"a":1},"enabled":true}
        """.trimMargin()

    private fun state(
        values: String = ai,
        category: AdminSettingsCategory = AdminSettingsCategory.Ai,
        providers: Map<SettingsProvider, ProviderKeyStatus> =
            mapOf(
                SettingsProvider.OpenAi to ProviderKeyStatus(true, "ab12"),
                SettingsProvider.Anthropic to ProviderKeyStatus(false, null),
            ),
    ) = AdminSettingsState(
        fields = AdminSettingsForm.fields(category, Json.parseToJsonElement(values).jsonObject),
        providers = providers,
        hasLoaded = true,
    )

    private fun show(
        state: AdminSettingsState = state(),
        category: AdminSettingsCategory = AdminSettingsCategory.Ai,
    ) {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                AdminSettingsScreen(
                    category,
                    state,
                    SnackbarHostState(),
                    AdminSettingsCallbacks(
                        onBack = {},
                        onRetry = { calls += "retry" },
                        onUpdate = { key, value -> calls += "$key=${value.toJson()}" },
                        onProvider = { key, provider -> calls += "$key->$provider" },
                        onProviderKey = { provider, secret, done ->
                            calls += "key:${provider.id}:$secret"
                            done(true).also { finished += true }
                        },
                    ),
                )
            }
        }
    }

    @Test
    fun theFormShowsTheKeysTheFieldsAndWhatTheProviderReads() {
        show()

        compose.onNodeWithText("configured (…ab12)").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/admin-settings-ai.png")
        compose.onNodeWithText("Model call timeout (seconds)").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Reads every incoming mail to judge spam.").performScrollTo().assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/admin-settings-ai-end.png")
    }

    @Test
    fun aSwitchWritesAtOnce() {
        show()

        compose.onNodeWithTag(AdminSettingsTags.field("enabled")).performScrollTo().performClick()

        assertEquals(listOf("enabled=false"), calls)
    }

    @Test
    fun theProviderIsChosenFromTheServersFourAndOnlyAChangeIsWritten() {
        show()

        compose.onNodeWithTag(AdminSettingsTags.field("provider")).performClick()
        compose.onNodeWithTag(AdminSettingsTags.option("provider", "openai")).performClick()
        compose.onNodeWithTag(AdminSettingsTags.field("provider")).performClick()
        for (provider in listOf("anthropic", "custom", "fake")) {
            compose.onNodeWithTag(AdminSettingsTags.option("provider", provider)).assertExists()
        }
        compose.onNodeWithTag(AdminSettingsTags.option("provider", "custom")).performClick()

        assertEquals(listOf("provider->custom"), calls)
    }

    @Test
    fun aNumberIsWrittenWhenTheFieldLosesFocusAndAWordInANumberFieldIsNot() {
        show()

        val tokens = compose.onNodeWithTag(AdminSettingsTags.field("max_tokens")).performScrollTo()
        tokens.performClick()
        tokens.performTextClearance()
        tokens.performTextInput("2000")
        assertEquals(emptyList<String>(), calls)
        compose.onNodeWithTag(AdminSettingsTags.field("base_url")).performScrollTo().performClick()
        assertEquals(listOf("max_tokens=2000"), calls)

        tokens.performClick()
        tokens.performTextClearance()
        tokens.performTextInput("many")
        compose.onNodeWithTag(AdminSettingsTags.field("base_url")).performClick()
        assertEquals(listOf("max_tokens=2000"), calls)
        compose.onNodeWithTag(AdminSettingsTags.field("max_tokens")).assertTextContains("1024")
    }

    @Test
    fun aSettingThatHoldsNothingTakesTextAndNothingTypedWritesNothing() {
        show()

        val address = compose.onNodeWithTag(AdminSettingsTags.field("base_url")).performScrollTo()
        address.performClick()
        compose.onNodeWithTag(AdminSettingsTags.field("model")).performClick()
        assertEquals(emptyList<String>(), calls)

        address.performClick()
        address.performTextInput("https://host/v1")
        compose.onNodeWithTag(AdminSettingsTags.field("model")).performClick()

        assertEquals(listOf("base_url=\"https://host/v1\""), calls)
    }

    @Test
    fun jsonIsEditedInPlaceAndSavedOnlyWhileItParses() {
        show()

        compose.onNodeWithTag(AdminSettingsTags.field("extra")).performScrollTo().performClick()
        val editor = compose.onNodeWithTag(AdminSettingsTags.jsonEditor("extra"))
        editor.performTextClearance()
        editor.performTextInput("{broken")
        compose.onNodeWithTag(AdminSettingsTags.jsonSave("extra")).assertIsNotEnabled()
        compose.onNodeWithText("This is not valid JSON.").assertExists()
        editor.performTextClearance()
        editor.performTextInput("""{"a":2}""")
        compose.onNodeWithTag(AdminSettingsTags.jsonSave("extra")).assertIsEnabled().performClick()

        assertEquals(listOf("""extra={"a":2}"""), calls)
    }

    @Test
    fun aKeyIsSavedWhenTypedAndCanBeClearedOnlyWhereOneIsSet() {
        show()

        compose.onNodeWithTag(AdminSettingsTags.providerKeySave(SettingsProvider.Anthropic)).assertIsNotEnabled()
        compose.onNodeWithTag(AdminSettingsTags.providerKeyClear(SettingsProvider.Anthropic)).assertDoesNotExist()
        compose.onNodeWithTag(AdminSettingsTags.providerKey(SettingsProvider.Anthropic)).performTextInput("secret-1")
        compose.onNodeWithTag(AdminSettingsTags.providerKeySave(SettingsProvider.Anthropic)).performClick()
        compose.onNodeWithTag(AdminSettingsTags.providerKeyClear(SettingsProvider.OpenAi)).performClick()

        assertEquals(listOf("key:anthropic:secret-1", "key:openai:"), calls)
    }

    @Test
    fun aCategoryWithoutKeysShowsNoKeySection() {
        show(
            state(values = """{"max_retries":3}""", category = AdminSettingsCategory.Retry, providers = emptyMap()),
            AdminSettingsCategory.Retry,
        )

        compose.onNodeWithText("API keys").assertDoesNotExist()
        compose.onNodeWithText("Max retries").assertIsDisplayed()
    }

    @Test
    fun aPersonWhoIsNotAnAdministratorIsToldSoInsteadOfGettingTheForm() {
        val api = ApiClient(RequestFactory("https://fixture.invalid", "Test phone") { AuthMode.None }, OkHttpClient())
        val store = AdminSettingsStore(api, AdminSettingsCategory.Ai)
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                AdminSettingsRoute(
                    category = AdminSettingsCategory.Ai,
                    store = store,
                    me = MeResponse("u1", "alex@example.com", "Alex Example", UserRole.User, false),
                    onBack = {},
                )
            }
        }

        compose.onNodeWithText("Only administrators can change these settings.").assertIsDisplayed()
        assertEquals(false, store.state.value.hasLoaded)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/admin-settings-user.png")
    }

    @Test
    fun aCategoryThisVersionDoesNotKnowIsSaidToBeAVersionMismatch() {
        compose.setContent {
            MailVerdictTheme(dynamicColor = false) {
                AdminSettingsRoute(category = null, store = null, me = null, onBack = {})
            }
        }

        compose.onNodeWithTag(AdminSettingsTags.MESSAGE).assertIsDisplayed()
        compose.onNodeWithText("This app and the server may be running different versions.").assertIsDisplayed()
    }
}
