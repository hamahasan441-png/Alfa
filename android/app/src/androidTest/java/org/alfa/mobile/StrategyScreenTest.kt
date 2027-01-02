package org.alfa.mobile

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Finding, testing and following a strategy with pretend money, on an exchange that is played. */
class StrategyScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val fake = FakeExchange()
    private lateinit var desk: Desk
    private lateinit var root: File

    private fun open(connected: Boolean = true) {
        root = File(ui.activity.cacheDir, "strategy-${UUID.randomUUID()}").also { check(it.mkdirs()) }
        ui.activityRule.scenario.onActivity { a ->
            desk = Desk(root, a.getSharedPreferences(root.name, Context.MODE_PRIVATE), FakeVault(), connected = connected, brainOf = { error("No model is needed") }, dealer = fake.exchange(File(root, "candles")))
            desk.choose(Choices(Lang.EN))
            a.setContent { AlfaTheme(false, desk.lang) { Alfa(desk) } }
        }
        ui.waitUntil(10_000) { ui.waitForIdle(); desk.loaded }
        ui.onNodeWithContentDescription("Alfa's menu").performClick()
        ui.onNodeWithText("Trading Studio").performClick()
        ui.onNodeWithTag("studio-STRATEGY").performClick().assertIsSelected()
        until("the book and the beginnings") { seen("Breakout") }
    }
    @After fun close() {
        ui.activityRule.scenario.onActivity { it.setContent {} }
        ui.waitForIdle()
        ui.activity.deleteSharedPreferences(root.name)
        root.deleteRecursively()
    }
    private fun seen(text: String) = ui.onAllNodesWithText(text, true).fetchSemanticsNodes().isNotEmpty()
    private fun until(step: String, what: () -> Boolean) = try { ui.waitUntil(60_000) { ui.waitForIdle(); what() } } catch (e: ComposeTimeoutException) { throw AssertionError("Waited in vain for: $step", e) }

    @Test fun rulesAreWrittenTestedAndFollowedWithPretendMoney() {
        open()
        ui.onNodeWithTag("strategy-write").performScrollTo().performClick()
        ui.onNodeWithTag("rule-save").assertIsNotEnabled()
        ui.onNodeWithTag("rule-name").performTextInput("Follow")
        ui.onNodeWithTag("rule-0").performTextInput("close crosses above sma(")
        until("the reason why the rule cannot be read") { seen("at the end") || seen("sma(20)") }
        ui.onNodeWithTag("rule-save").assertIsNotEnabled()
        ui.onNodeWithTag("rule-0").performTextReplacement("close crosses above sma(20)")
        ui.onNodeWithTag("rule-1").performTextReplacement("close crosses below sma(20)")
        ui.onNodeWithTag("rule-save").performScrollTo().assertIsEnabled().performClick()
        // Nothing is fetched before the person asks for the test.
        ui.waitForIdle(); assertTrue(fake.asked.isEmpty())
        ui.onNodeWithTag("strategy-test").performScrollTo().performClick()
        until("the verdict") { ui.onAllNodesWithTag("strategy-verdict").fetchSemanticsNodes().isNotEmpty() }
        for (m in listOf("BTCUSDT", "ETHUSDT", "SOLUSDT")) assertTrue(fake.asked.any { "symbol=$m&" in it })
        val trial = desk.floor.trials().single()
        assertEquals("Follow", trial.recipe.name); assertEquals(3, trial.walks.size)
        assertTrue(trial.walks.all { it.candles == 10_000 })
        ui.onNodeWithTag("strategy-paper").performScrollTo().performClick()
        ui.onNode(hasText("BTCUSDT · 4h", true) and hasClickAction()).performClick()
        until("the account with pretend money") { ui.onAllNodesWithTag("paper-account").fetchSemanticsNodes().isNotEmpty() && seen("Holds nothing") }
        ui.onNodeWithTag("studio-PAPER").assertIsSelected()
        // Two weeks later.
        fake.now += 14 * 86_400_000L
        until("the first look at the prices") { ui.onAllNodes(hasContentDescription("Refresh") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Refresh").performScrollTo().performClick()
        val p = desk.floor.papers().single()
        until("trades on the newer candles") { desk.floor.stand(p).let { s -> s.trades.isNotEmpty() && seen(org.alfa.mobile.trading.amount(s.equity)) } }
        ui.onNodeWithTag("paper-account").performScrollTo().performClick()
        ui.onNodeWithTag("paper-end").performScrollTo().performClick()
        ui.onAllNodesWithText("End").filter(hasClickAction()).onLast().performClick()
        until("the end") { seen("ended") }
        assertNotNull(desk.floor.papers().single().ended)
    }

    @Test fun withoutPricesItSaysSoAndKeepsNothing() {
        open()
        fake.off = true
        ui.onNodeWithText("Breakout").performScrollTo().performClick()
        ui.onNodeWithTag("strategy-test").performScrollTo().performClick()
        until("what went wrong") { seen("could not be fetched") }
        assertTrue(desk.floor.trials().isEmpty()); assertEquals(0, desk.floor.tries)
    }

    @Test fun theOfflineAppFetchesNothing() {
        open(connected = false)
        ui.onNodeWithText("Breakout").performScrollTo().performClick()
        assertFalse(seen("BTCUSDT"))
        // The sample of the Studio is too short, and that is said.
        ui.onNodeWithTag("strategy-test").performScrollTo().performClick()
        until("that there are too few candles") { seen("600") }
        assertTrue(fake.asked.isEmpty())
    }

    @Test fun anIdeaGoesToTheChat() {
        open()
        ui.onNodeWithTag("strategy-ask").performScrollTo().performClick()
        until("the chat") { seen("My conditions:") }
    }
}
