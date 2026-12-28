package com.nuvio.app.features.player

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.features.party.PartyMember
import com.nuvio.app.features.streams.StreamBadge
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h1000dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlayerBadgesTest {
    @get:Rule val compose = createComposeRule()

    private val names = listOf("1080P", "12-BIT COLOR", "WEB-DL", "AVC H.264", "AAC STEREO", "2.0", "ENGLISH")

    /** The labels used to be cut off where the row was full; beside the buttons of an upright phone it fills early. */
    @Test fun everyLabelShowsLeftOfTheButtons() {
        toolbar(partyActive = false)
        names.forEach { name ->
            compose.onNodeWithText(name).assertIsDisplayed()
            assertTrue(bounds(name).right <= (360 - 4 * 48).dp, name)
        }
    }

    /** The party's pill is in the middle of the button row. */
    @Test fun labelsGoBelowTheButtonsInAParty() {
        toolbar(partyActive = true)
        names.forEach { name ->
            compose.onNodeWithText(name).assertIsDisplayed()
            assertTrue(bounds(name).top >= 48.dp, name)
        }
    }

    @Test fun rowsWithoutRoomAreLeftOutWhole() {
        toolbar(partyActive = false, Modifier.heightIn(max = 60.dp))
        val shown = names.filter { compose.onNodeWithText(it).isDisplayed() }
        assertTrue(shown.isNotEmpty() && shown.size < names.size, shown.toString())
        shown.forEach { assertTrue(bounds(it).bottom <= 60.dp, it) }
    }

    @Test fun labelsStayAtTheLeftInRightToLeftLanguages() {
        toolbar(partyActive = false, direction = LayoutDirection.Rtl)
        assertTrue(bounds(names.first()).left < 8.dp)
        names.forEach { assertTrue(bounds(it).right <= (360 - 4 * 48).dp, it) }
    }

    @Test fun labelsStayAtTheLeftInRightToLeftLanguagesInAParty() {
        toolbar(partyActive = true, direction = LayoutDirection.Rtl)
        assertTrue(bounds(names.first()).left < 8.dp)
    }

    @Test fun noLabelReachesTheCentreControlsOfAShortWindow() {
        for ((height, party) in listOf(260 to false, 330 to false, 330 to true, 400 to true)) shortWindow(height, party)
    }

    @Test fun labelsShowWhereAWindowHasRoom() {
        window(width = 800, height = 420, partyActive = false)
        assertTrue(names.any { compose.onNodeWithText(it).isDisplayed() })
    }

    @Test fun aPartysPillLeavesTheEngineButtonFree() {
        var switched = 0
        window(width = 360, height = 720, partyActive = true) { switched++ }
        compose.onNodeWithContentDescription("Switch player engine").performClick()
        assertEquals(1, switched)
        val pill = bounds("Waiting for everyone")
        names.filter { compose.onNodeWithText(it).isDisplayed() }.also { assertTrue(it.isNotEmpty()) }
            .forEach { assertTrue(bounds(it).top >= pill.bottom, it) }
    }

    @Test fun aPartysPillLeavesSeekingBackFreeInATinyWindow() {
        var seeks = 0
        window(width = 360, height = 246, partyActive = true, onSeekBack = { seeks++ })
        compose.onNodeWithContentDescription("Seek backward 10 seconds").performClick()
        assertEquals(1, seeks)
        assertFalse(compose.onNodeWithText("Waiting for everyone").isDisplayed())
    }

    @Test fun thePillsPlaceNeverReachesTheButtons() {
        for (width in 280..1600 step 8) for (height in listOf(240, 360, 480, 800)) {
            val place = partyPillPlace(width.dp, height.dp, sidePadding = 20.dp, pillHeight = 40.dp)
            if (place.top >= PlayerToolbarHeight) continue
            val right = if (place.centred) (width.dp + place.maxWidth) / 2 else 20.dp + place.maxWidth
            assertTrue(right <= (width - 20 - 4 * 48).dp, "$width x $height")
        }
    }

    private fun bounds(name: String) = compose.onNodeWithText(name).getBoundsInRoot()

    private val windowSize = mutableStateOf(Triple(720, 260, false))

    /** Every size in one test: a rule sets its content once. */
    private fun shortWindow(height: Int, party: Boolean) {
        if (!started) window(width = 720, height = height, partyActive = party)
        windowSize.value = Triple(720, height, party)
        compose.waitForIdle()
        val centre = compose.onNodeWithContentDescription("Seek backward 10 seconds").getBoundsInRoot().top
        names.filter { compose.onNodeWithText(it).isDisplayed() }
            .forEach { assertTrue(bounds(it).bottom <= centre, "$it at $height, party $party") }
    }

    private var started = false

    /** The player's own controls with the party's pill over them, as the player draws them. */
    private fun window(width: Int, height: Int, partyActive: Boolean, onSeekBack: () -> Unit = {}, onSwitchEngine: () -> Unit = {}) {
        started = true
        windowSize.value = Triple(width, height, partyActive)
        compose.setContent {
            val (w, h, party) = windowSize.value
            val metrics = PlayerLayoutMetrics.fromWidth(w.dp)
            var centerTop by remember { mutableStateOf(0.dp) }
            NuvioTheme {
                Box(Modifier.size(w.dp, h.dp)) {
                    PlayerControlsShell(
                        title = "Title", streamTitle = "Stream", providerName = "Provider", showTechnicalDetails = true,
                        seasonNumber = 1, episodeNumber = 2, episodeTitle = "Episode", playbackSnapshot = PlayerPlaybackSnapshot(isLoading = false),
                        displayedPositionMs = 0L, metrics = metrics, resizeMode = PlayerResizeMode.Fit, isLocked = false,
                        releaseInfo = "2026", badges = labels, onLockToggle = {}, onBack = {}, onPartyClick = {}, partyActive = party,
                        onTogglePlayback = {}, onSeekBack = onSeekBack, onCenterTop = { centerTop = it }, onSeekForward = {}, onResizeModeClick = {}, onSpeedClick = {},
                        onSubtitleClick = {}, onAudioClick = {}, onSwitchEngineClick = onSwitchEngine, onScrubChange = {}, onScrubFinished = {},
                        horizontalSafePadding = 0.dp,
                    )
                    if (party) {
                        PartyStatusPill(
                            visible = true, members = listOf(PartyMember("a", "Ana"), PartyMember("b", "Ben")), unread = 0,
                            message = "Waiting for everyone", onClick = {},
                            modifier = partyPillModifier(metrics, horizontalSafePadding = 0.dp, hasToolbar = true, centerTop = centerTop),
                        )
                    }
                }
            }
        }
    }

    private val labels = names.map { StreamBadge(name = it, tagStyle = "filled", tagColor = "#334155") }

    private fun toolbar(
        partyActive: Boolean,
        modifier: Modifier = Modifier,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) = compose.setContent {
        NuvioTheme {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Box(Modifier.width(360.dp)) {
                    PlayerToolbar(
                        isLocked = false, onLockToggle = {}, onBack = {}, onPartyClick = {}, partyActive = partyActive,
                        onSwitchEngineClick = {},
                    ) { PlayerBadges(labels, modifier) }
                }
            }
        }
    }
}
