package org.alfa.mobile

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

/** Exercise the real drawer and studio with a private desk, no provider and no imported files. */
class TradingScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun cursor(value: Int) {
        val expected = "$value / 480"
        ui.waitUntil(10_000) {
            ui.onAllNodes(hasTestTag("studio-cursor") and hasText(expected)).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithTag("studio-cursor").performScrollTo().assertIsDisplayed().assertTextEquals(expected)
    }

    @Test fun offlineStudioOpensFromMenuAndReplaysOneCandleAtATime() {
        val root = File(ui.activity.cacheDir, "studio-${UUID.randomUUID()}")
        check(root.mkdirs())
        try {
            lateinit var desk: Desk
            ui.activityRule.scenario.onActivity { activity ->
                desk = Desk(root, activity.getSharedPreferences(root.name, Context.MODE_PRIVATE),
                    FakeVault(), connected = false, brainOf = { error("Studio must work without a model") })
                desk.choose(Choices(Lang.EN))
                activity.setContent { AlfaTheme(false, desk.lang) { Alfa(desk) } }
            }
            ui.waitUntil(10_000) { ui.waitForIdle(); desk.loaded }
            ui.onNodeWithContentDescription("Alfa's menu").performClick()
            ui.onNodeWithText("Trading Studio").performClick()
            ui.onNodeWithText("Simulated only", substring = true).assertExists()
            for ((tab, title) in listOf("BACKTEST" to "Backtest", "RESEARCH" to "Research", "PAPER" to "Paper")) {
                ui.onNodeWithTag("studio-$tab").assertTextContains(title).performClick().assertIsSelected()
            }
            cursor(32)
            ui.onNodeWithTag("studio-advance").performScrollTo().assertIsEnabled().performClick()
            cursor(33)
            ui.onNodeWithTag("studio-reset").performScrollTo().assertIsEnabled().performClick()
            cursor(32)
            ui.onNodeWithContentDescription("Full screen chart").performScrollTo().assertIsDisplayed()
        } finally {
            ui.activityRule.scenario.onActivity { activity -> activity.setContent {} }
            ui.waitForIdle()
            ui.activity.deleteSharedPreferences(root.name)
            root.deleteRecursively()
        }
    }
}
