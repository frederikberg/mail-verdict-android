package com.frederikberg.mailverdict.push

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.contacts.ContactsLook
import com.frederikberg.mailverdict.kit.push.CalendarNotificationChoice
import com.frederikberg.mailverdict.kit.push.CalendarNotificationSection
import com.frederikberg.mailverdict.kit.push.CalendarNotificationSettings
import com.frederikberg.mailverdict.kit.push.NotificationPermission
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The first-open question and this phone's two switches, drawn from their states: all well, notifications
 * denied, no push, no exact alarms; in light, dark and at the largest text. Each is handed exactly the
 * callbacks its route wires.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class CalendarNotificationScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val done = mutableListOf<String>()

    private fun picture(name: String) = compose.onRoot().captureRoboImage("build/outputs/roborazzi/notify-$name.png")

    /** Dark and large text, switched under one composition: a rule takes one `setContent` per test. */
    private var look by mutableStateOf(false to false)

    private fun show(content: @Composable () -> Unit) =
        compose.setContent { ContactsLook(dark = look.first, large = look.second, content = content) }

    private fun everyLook(name: String) {
        for ((suffix, next) in listOf(
            "" to (false to false),
            "-dark" to (true to false),
            "-large" to (false to true),
        )) {
            look = next
            compose.waitForIdle()
            picture("$name$suffix")
        }
        look = false to false
        compose.waitForIdle()
    }

    private fun state(
        permission: NotificationPermission = NotificationPermission.Allowed,
        reminders: Boolean = true,
        invitations: Boolean = true,
        pushWorks: Boolean = true,
        exactAlarms: Boolean = true,
        notice: String? = null,
    ) = CalendarNotificationSettings.State(
        CalendarNotificationChoice(answered = true, reminders = reminders, invitations = invitations),
        permission,
        pushWorks,
        exactAlarms,
        notice,
    )

    private val callbacks =
        CalendarNotificationCallbacks(
            onReminders = { done += "reminders:$it" },
            onInvitations = { done += "invitations:$it" },
            onWarningAction = { done += "warning:$it" },
        )

    /** The question as the sheet draws it over the calendar: its words above, both answers pinned under them. */
    @Composable
    private fun QuestionSheet() {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                ReminderQuestionContent(onAnswer = { done += "answer:$it" }, modifier = Modifier.padding(top = 24.dp))
            }
        }
    }

    @Test
    fun theQuestionAsksOnceWithBothAnswersOnScreenAtEveryTextSize() {
        show { QuestionSheet() }
        everyLook("c8-5")
        look = false to true
        compose.waitForIdle()
        compose.onNodeWithTag(CalendarNotificationTags.QUESTION_YES).assertIsDisplayed()
        compose.onNodeWithTag(CalendarNotificationTags.QUESTION_NO).assertIsDisplayed().performClick()
        compose.onNodeWithTag(CalendarNotificationTags.QUESTION_YES).performClick()
        assertEquals(listOf("answer:false", "answer:true"), done)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    fun theQuestionFitsANarrowPhoneAtLargeText() {
        look = false to true
        show { QuestionSheet() }
        compose.waitForIdle()
        picture("c8-5-360-large")
        compose.onNodeWithTag(CalendarNotificationTags.QUESTION_YES).assertIsDisplayed()
        compose.onNodeWithTag(CalendarNotificationTags.QUESTION_NO).assertIsDisplayed()
    }

    @Test
    fun theSwitchesSayWhatTheyDo() {
        show { CalendarNotificationsScreen(state(), callbacks, onBack = {}) }
        everyLook("c8-4")
        compose.onNodeWithTag(CalendarNotificationTags.WARNING).assertDoesNotExist()
        compose.onNodeWithTag(CalendarNotificationTags.REMINDERS).assertIsOn().performClick()
        compose.onNodeWithTag(CalendarNotificationTags.INVITATIONS).assertIsOn().performClick()
        assertEquals(listOf("reminders:false", "invitations:false"), done)
    }

    @Test
    fun withNotificationsDeniedTheCardSaysSoAndTurnOnOpensTheSystemsSettings() {
        show { CalendarNotificationsScreen(state(permission = NotificationPermission.Denied), callbacks, onBack = {}) }
        everyLook("c8-6")
        compose.onAllNodesWithText("On, but nothing can show").assertCountEquals(2)
        compose.onNodeWithTag(CalendarNotificationTags.WARNING_ACTION).performClick()
        assertEquals(listOf("warning:${CalendarNotificationSection.Warning.Action.SystemSettings}"), done)
    }

    @Test
    fun withoutPushOnlyTheRemindersThisPhoneKnowsShow() {
        show { CalendarNotificationsScreen(state(pushWorks = false), callbacks, onBack = {}) }
        compose.waitForIdle()
        picture("c8-6-no-push")
        compose.onNodeWithTag(CalendarNotificationTags.WARNING_ACTION).performClick()
        assertEquals(listOf("warning:${CalendarNotificationSection.Warning.Action.PushSettings}"), done)
    }

    @Test
    fun withoutExactAlarmsTheRemindersLineSaysTheyMayBeLate() {
        show {
            CalendarNotificationsScreen(
                state(exactAlarms = false, invitations = false, notice = CalendarNotificationSettings.NOT_TOLD),
                callbacks,
                onBack = {},
            )
        }
        compose.waitForIdle()
        picture("c8-4-inexact")
        compose.onNodeWithText(CalendarNotificationSection.INEXACT_LINE).assertIsDisplayed()
        compose.onNodeWithTag(CalendarNotificationTags.INVITATIONS).assertIsOff()
        compose.onNodeWithTag(CalendarNotificationTags.NOTICE).assertIsDisplayed()
    }
}
