package io.github.x4cesu.papelsafe

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.platform.app.InstrumentationRegistry
import io.github.x4cesu.papelsafe.data.Paper
import io.github.x4cesu.papelsafe.data.Version
import io.github.x4cesu.papelsafe.kit.Page
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
abstract class ScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    protected val papers get() = rule.activity.container.papers

    /** Says what was on the screen instead, because a timeout alone explains nothing. */
    protected fun waitFor(text: String) = try {
        rule.waitUntilAtLeastOneExists(hasText(text, substring = true), 10_000)
    } catch (e: ComposeTimeoutException) {
        val shown = rule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes().map { node ->
            node.config.filter { it.key.name in setOf("Text", "EditableText") }.map { it.value }.toString() + node.boundsInRoot
        }
        throw AssertionError("\"$text\" is missing. Shown: $shown", e)
    }

    protected fun tap(text: String, last: Boolean = false) {
        val button = hasText(text) and hasClickAction()
        rule.waitUntilAtLeastOneExists(button, 10_000)
        val found = rule.onAllNodes(button)
        (if (last) found.onLast() else found.onFirst()).apply { runCatching { performScrollTo() } }.performClick()
    }

    protected fun start() {
        tap("Start")
        waitFor("Add your first paper")
    }

    protected fun addPaper(name: String, days: Long) = runBlocking {
        papers.save(Paper(name = name, owner = "Ana", versions = listOf(Version(expires = LocalDate.now().plusDays(days).toString()))))
    }
}

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36], qualifiers = "w411dp-h891dp")
class PhoneTest : ScreenTest() {
    @Test
    fun `a notification does not throw away what is being typed`() {
        start()
        tap("Add paper")
        rule.waitUntilAtLeastOneExists(hasSetTextAction() and hasText("Name"), 10_000)
        rule.onAllNodes(hasSetTextAction() and hasText("Name")).onFirst().performTextInput("Half typed")
        val link = shadowOf(MainActivity.pageIntent(rule.activity, Page("road"))).savedIntent
        rule.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, link) }
        waitFor("Save or leave this page first.")
        waitFor("Half typed")
    }

    @Test
    fun `a paper is added, found on the road and deleted`() {
        start()
        tap("Add paper")
        tap("Passport")
        tap("Save paper")
        waitFor("Choose the expiry date")
        tap("Never expires")
        tap("Save paper")
        waitFor("No expiry date")
        assertEquals("Passport", runBlocking { papers.read() }.single().name)
        tap("Passport")
        waitFor("Renew")
        tap("Delete paper")
        tap("Delete", last = true)
        waitFor("Add your first paper")
        assertTrue(runBlocking { papers.read() }.isEmpty())
    }

    @Test
    fun `leaving a changed form asks first`() {
        start()
        tap("Add paper")
        rule.waitUntilAtLeastOneExists(hasSetTextAction() and hasText("Name"), 10_000)
        rule.onAllNodes(hasSetTextAction() and hasText("Name")).onFirst().performTextInput("Visa")
        waitFor("Visa")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor("Leave without saving?")
        tap("Cancel")
        waitFor("Visa")
    }

    @Test
    fun `search finds by owner, and every tab opens`() {
        start()
        addPaper("Car insurance", 5)
        waitFor("5 days")
        tap("All papers")
        rule.waitUntilAtLeastOneExists(hasSetTextAction(), 10_000)
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("ana")
        waitFor("Car insurance")
        tap("Owners")
        waitFor("Papers by owner")
        tap("More")
        tap("Back up now")
        waitFor("New password")
    }
}

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h700dp")
class TabletTest : ScreenTest() {
    @Test
    fun `the chosen paper is shown beside the road`() {
        start()
        addPaper("Driver's license", 5)
        addPaper("Fridge warranty", 200)
        waitFor("5 days left")
        tap("Fridge warranty")
        waitFor("6 months left")
        waitFor("What expires next")
    }
}
