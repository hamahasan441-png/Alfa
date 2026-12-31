package org.alfa.mobile

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class NotebookTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun awaitText(text: String) {
        ui.waitUntil(10_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(text: String) {
        ui.onNodeWithText(text).performScrollTo().performClick()
    }

    @Test fun saveRecreateCancelDeleteAndReopen() {
        val prefs = ui.activity.getSharedPreferences("private_draft", Context.MODE_PRIVATE)
        assumeTrue("Requires a clean test profile", !prefs.contains("text"))
        val note = "تەنها README.md بخوێنەوە"
        awaitText("هیچ ڕەشنووسێک هەڵنەگیراوە.")
        ui.onNode(hasSetTextAction()).performTextInput(note)
        ui.activityRule.scenario.recreate()
        awaitText(note)
        tap("هەڵگرتنی ڕەشنووس")
        awaitText("لەسەر ئەم ئامێرە هەڵگیرا.")
        ui.activityRule.scenario.close()
        // A fresh Activity has no saved instance state to hide a failed save.
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use { fresh ->
            awaitText(note)
            tap("سڕینەوەی ڕەشنووس")
            ui.onNodeWithText("پاشگەزبوونەوە").performClick()
            ui.onNodeWithText(note).assertExists()
            tap("سڕینەوەی ڕەشنووس")
            ui.onNodeWithText("بسڕەوە").performClick()
            awaitText("هیچ ڕەشنووسێک هەڵنەگیراوە.")
            fresh.recreate()
            awaitText("هیچ ڕەشنووسێک هەڵنەگیراوە.")
            ui.onNodeWithText(note).assertDoesNotExist()
        }
    }
}
