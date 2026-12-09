package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AtlasUiRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `dashboard renders and navigates across tabs and unavailable market detail with back navigation`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()

        // Navigate to Markets tab and filter Stocks (unavailable feed)
        composeRule.onNodeWithTag("nav_markets").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("markets_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("filter_stocks").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("symbol_card_AAPL").assertIsDisplayed()
        composeRule.onNodeWithTag("symbol_card_AAPL").performClick()
        composeRule.waitForIdle()

        // Verify Symbol Detail renders unavailable notice and back button returns to Markets
        composeRule.onNodeWithTag("symbol_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithText("داده در دسترس نیست").assertIsDisplayed()
        composeRule.onNodeWithTag("symbol_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("markets_screen").assertIsDisplayed()

        // Navigate to Backtest, Simulation, and System tabs
        composeRule.onNodeWithTag("nav_backtest").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("backtest_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_simulation").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("simulation_history_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_system").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("system_hub_screen").assertIsDisplayed()
    }

    @Test
    fun `activity recreation preserves app stability`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()
    }
}
