package org.alfa.mobile

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class ChatScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun awaitText(text: String) {
        ui.waitUntil(20_000) { ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun menu(item: String) {
        ui.onNodeWithContentDescription("بەشەکانی ئەلفا").performClick()
        awaitText(item)
        ui.onNodeWithText(item).performClick()
    }

    @Before fun startFresh() {
        ui.activity.getSharedPreferences("choices", Context.MODE_PRIVATE).edit().clear().commit()
        ui.activityRule.scenario.recreate()
    }

    @Test fun everyReplyIsLabelledAndSurvivesRecreation() {
        ui.onNodeWithContentDescription("ناردن").assertIsNotEnabled()
        ui.onNode(hasSetTextAction()).performTextInput("سڵاو")
        ui.onNodeWithContentDescription("ناردن").performClick()
        awaitText("هێشتا هیچ مۆدێلێک نەبەستراوە")
        awaitText("تەواو")
        ui.onNodeWithText("نموونە").assertExists()
        ui.activityRule.scenario.recreate()
        awaitText("هێشتا هیچ مۆدێلێک نەبەستراوە")
        ui.onNodeWithText("سڵاو").assertExists()
        menu("چاتی نوێ")
        awaitText("ئەمڕۆ چی دروست بکەین؟")
        ui.onNodeWithText("سڵاو").assertDoesNotExist()
    }

    @Test fun planWaitsThenRunsAsAgent() {
        ui.onNodeWithText("مۆد").performClick()
        awaitText("پاشان چاوەڕێت دەکات")
        ui.onNodeWithText("پاشان چاوەڕێت دەکات", substring = true).performClick()
        ui.onNodeWithText("هەڵەی کۆکردنەوە").performClick()
        awaitText("پلانەکە جێبەجێ بکە")
        ui.onNodeWithText("پلانەکە جێبەجێ بکە").performScrollTo().performClick()
        awaitText("return a + b")
        ui.onNodeWithText("پلانەکە جێبەجێ بکە").assertDoesNotExist()
        assertEquals("PLAN", ui.activity.getSharedPreferences("choices", Context.MODE_PRIVATE).getString("mode", null))
    }

    @Test fun stopAnswers() {
        ui.onNodeWithText("ئەمڕۆ چی بکەم؟").performScrollTo().performClick()
        ui.onNodeWithContentDescription("وەستاندن").performClick()
        awaitText("وەستێنرا")
        ui.onNodeWithContentDescription("ناردن").assertExists()
    }

    @Test fun settingsKeepTheLookAndReturnToTheChat() {
        menu("سێتینگ")
        awaitText("نموونەی دیزاینە")
        ui.onNodeWithText("زیاتر").performScrollTo().performClick()
        ui.onNodeWithText("تاریک").performClick()
        assertEquals("DARK", ui.activity.getSharedPreferences("choices", Context.MODE_PRIVATE).getString("look", null))
        ui.onNodeWithContentDescription("گەڕانەوە بۆ چات").performClick()
        awaitText("ئەمڕۆ چی دروست بکەین؟")
    }
}
