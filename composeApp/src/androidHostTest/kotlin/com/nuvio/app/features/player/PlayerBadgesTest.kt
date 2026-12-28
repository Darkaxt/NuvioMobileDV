package com.nuvio.app.features.player

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.features.streams.StreamBadge
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerBadgesTest {
    @get:Rule val compose = createComposeRule()

    /** The labels used to be cut off where the row was full; beside the buttons of an upright phone it fills early. */
    @Test fun everyLabelShowsLeftOfTheButtons() {
        val names = listOf("1080P", "12-BIT COLOR", "WEB-DL", "AVC H.264", "AAC STEREO", "2.0", "ENGLISH")
        compose.setContent {
            NuvioTheme {
                Box(Modifier.width(360.dp)) {
                    PlayerToolbar(isLocked = false, onLockToggle = {}, onBack = {}, onPartyClick = {}, onSwitchEngineClick = {}) {
                        PlayerBadges(names.map { StreamBadge(name = it, tagStyle = "filled", tagColor = "#334155") })
                    }
                }
            }
        }
        names.forEach { name ->
            val label = compose.onNodeWithText(name)
            label.assertIsDisplayed()
            assertTrue(label.getBoundsInRoot().right <= (360 - 4 * 48).dp, name)
        }
    }
}
