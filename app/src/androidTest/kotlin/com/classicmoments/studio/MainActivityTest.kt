package com.classicmoments.studio

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test

class MainActivityTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val title = "Device test ${System.nanoTime()}"

    @Test fun mothersDayAppearsInSavedAlbum() {
        openCreation()
        compose.onNodeWithText("Wedding").performClick()
        compose.onNodeWithText("Mother's Day").performScrollTo().performClick()
        saveAndCheckOccasion("Mother's Day")
    }

    @Test fun customOccasionRequiresNameAndPersists() {
        openCreation()
        compose.onNodeWithText("Wedding").performClick()
        compose.onNodeWithText("Custom occasion").performScrollTo().performClick()
        compose.onNodeWithText("Create").assertIsNotEnabled()
        compose.onNodeWithText("Occasion name").performTextInput("Grandparents' Day")
        saveAndCheckOccasion("Grandparents' Day")
    }

    private fun openCreation() {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText("Create album") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Create album").performClick()
        compose.onNodeWithText("Album name").performTextInput(title)
    }

    private fun saveAndCheckOccasion(label: String) {
        compose.onNodeWithText("Create").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("album-content").performScrollToNode(hasText(title))
        compose.onNodeWithText(label).assertIsDisplayed()
        val repository = RoomAlbumRepository(InstrumentationRegistry.getInstrumentation().targetContext)
        org.junit.Assert.assertEquals(label, runBlocking { repository.load() }.single { it.title == title }.eventLabel)
        compose.onNodeWithText(title).performClick()
        compose.onNodeWithText(label).assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText(label).assertIsDisplayed()
    }

    @After fun removeFixture() = runBlocking {
        val repository = RoomAlbumRepository(InstrumentationRegistry.getInstrumentation().targetContext)
        repository.save(repository.load().filterNot { it.title == title })
    }

    @Test fun createsOpensAndRestoresAlbumAfterActivityRecreation() {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText("Create album") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Create album").performClick()
        compose.onNodeWithText("Album name").performTextInput(title)
        compose.onNodeWithText("Create", useUnmergedTree = true).performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
        }
        val repository = RoomAlbumRepository(InstrumentationRegistry.getInstrumentation().targetContext)
        assertTrue(runBlocking { repository.load() }.any { it.title == title })
        compose.onNodeWithTag("album-content").performScrollToNode(hasText(title))
        compose.onNodeWithText(title).performClick()
        compose.onNodeWithTag("album-content").performScrollToNode(hasText("This album is ready for memories."))
        compose.onNodeWithText("This album is ready for memories.").assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("album-content").performScrollToNode(hasText(title))
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithTag("album-content").performScrollToNode(hasText("Back to albums"))
        compose.onNodeWithText("Back to albums").performClick()
        compose.onNodeWithTag("album-content").performScrollToNode(hasText(title))
        compose.onNodeWithText(title).assertIsDisplayed()
    }
}
