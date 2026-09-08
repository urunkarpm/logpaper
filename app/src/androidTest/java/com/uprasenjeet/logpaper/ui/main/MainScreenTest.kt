package com.uprasenjeet.logpaper.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** UI tests for [com.uprasenjeet.logpaper.ui.main.MainScreen]. */
class MainScreenTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Before
  fun setup() {
    composeTestRule.setContent { MainScreen() }
  }

  @Test
  fun appTitle_exists() {
    composeTestRule.onNodeWithText("LOGPAPER").assertExists()
  }

  @Test
  fun headerDescription_exists() {
    composeTestRule.onNodeWithText("LIVE WALLPAPER CONTROL").assertExists()
  }
}

