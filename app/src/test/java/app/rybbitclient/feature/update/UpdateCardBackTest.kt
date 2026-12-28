package app.rybbitclient.feature.update

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.rybbitclient.core.update.AppUpdate
import app.rybbitclient.core.update.GitHubAsset
import app.rybbitclient.core.update.UpdateState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UpdateCardBackTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `back closes the card, not the screen behind it`() {
        var state by mutableStateOf<UpdateState?>(null)
        var dismissed = 0
        var screenBacks = 0
        composeRule.setContent {
            UpdateCardHost(state = state, onDownload = {}, onInstall = {}, onDismiss = { dismissed++ }) {
                BackHandler { screenBacks++ }
            }
        }
        val asset = GitHubAsset(name = "a.apk", url = "https://example.com/a.apk")
        state = UpdateState.Available(AppUpdate(version = "9.9.9", notes = "", apk = asset))
        composeRule.waitForIdle()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        assertEquals(1, dismissed)
        assertEquals(0, screenBacks)
    }
}
