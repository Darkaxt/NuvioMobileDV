package com.nuvio.app.features.player

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.nuvio.app.features.streams.StreamBadge

/** What shares the top of the player with its buttons: the media labels, the party's pill and the parental guide. */
internal val PlayerToolbarHeight = 48.dp
internal val PartyAvatarSize = 28.dp
private val ToolbarButtonsWidth = PlayerToolbarHeight * 4
private val PillMessageWidth = 240.dp
private val PillTop = 8.dp

/** [top] is measured from the top of the buttons; [labelsTop] is the first free line below the pill. */
internal data class PartyPillPlace(val top: Dp, val maxWidth: Dp, val centred: Boolean, val labelsTop: Dp)

/**
 * The pill never covers a button: it stays in the middle where the buttons leave room for a message on both sides,
 * otherwise it goes to their left, or below them on an upright phone.
 */
internal fun partyPillPlace(width: Dp, height: Dp, sidePadding: Dp, pillHeight: Dp): PartyPillPlace {
    val full = width - sidePadding * 2
    val besideButtons = (full - ToolbarButtonsWidth).coerceAtLeast(0.dp)
    val between = besideButtons - ToolbarButtonsWidth
    val ownRow = besideButtons < PillMessageWidth && height >= 480.dp
    val top = if (ownRow) PlayerToolbarHeight else 0.dp
    return PartyPillPlace(
        top = top,
        maxWidth = when {
            ownRow -> full
            between >= PillMessageWidth -> between
            else -> besideButtons
        },
        centred = ownRow || between >= PillMessageWidth,
        labelsTop = top + maxOf(PlayerToolbarHeight, PillTop + pillHeight + 4.dp),
    )
}

@Composable
private fun partyPillPlace(width: Dp, height: Dp, sidePadding: Dp): PartyPillPlace =
    partyPillPlace(width, height, sidePadding, partyPillHeight())

@Composable
private fun partyPillHeight(): Dp {
    val message = with(LocalDensity.current) { MaterialTheme.typography.labelLarge.lineHeight.toDp() }
    return maxOf(PartyAvatarSize, message) + 12.dp
}

@Composable
private fun toolbarTop(metrics: PlayerLayoutMetrics): Dp =
    WindowInsets.safeContent.asPaddingValues().calculateTopPadding() + metrics.verticalPadding / 4

/**
 * Puts the party's pill in its place; the modifier takes the whole player, the pill inside it only its own size.
 * Where it would reach the centre controls it is left out: the toolbar has a party button too.
 */
@Composable
internal fun partyPillModifier(
    metrics: PlayerLayoutMetrics,
    horizontalSafePadding: Dp,
    hasToolbar: Boolean,
    centerTop: Dp,
): Modifier {
    val pillHeight = partyPillHeight()
    val toolbarTop = toolbarTop(metrics)
    val sidePadding = horizontalSafePadding + metrics.horizontalPadding
    return Modifier.layout { measurable, constraints ->
        val width = constraints.maxWidth
        val place = partyPillPlace(width.toDp(), constraints.maxHeight.toDp(), sidePadding, pillHeight).takeIf { hasToolbar }
        val maxWidth = place?.maxWidth?.roundToPx() ?: width
        val pill = measurable.measure(Constraints(maxWidth = maxWidth, maxHeight = constraints.maxHeight))
        layout(width, constraints.maxHeight) {
            val x = if (place?.centred == false) sidePadding.roundToPx() else (width - pill.width) / 2
            val y = (toolbarTop + PillTop + (place?.top ?: 0.dp)).roundToPx()
            if (place == null || (y + pill.height).toDp() <= centerTop) pill.place(x, y)
        }
    }
}

/** The labels in the player's toolbar: beside the buttons, in a party below them and its pill, never on the [centerTop] controls. */
@Composable
internal fun PlayerToolbarBadges(
    badges: List<StreamBadge>,
    metrics: PlayerLayoutMetrics,
    partyActive: Boolean,
    playerWidth: Dp,
    playerHeight: Dp,
    horizontalSafePadding: Dp,
    centerTop: Dp,
) {
    val room = centerTop - toolbarTop(metrics) - 8.dp
    if (partyActive) {
        val labelsTop = partyPillPlace(playerWidth, playerHeight, horizontalSafePadding + metrics.horizontalPadding).labelsTop
        PlayerBadges(
            badges = badges,
            modifier = Modifier
                .padding(top = labelsTop - PlayerToolbarHeight)
                .heightIn(max = (room - labelsTop).coerceAtLeast(0.dp)),
        )
    } else {
        // Beside the buttons one row is centred on them, so it ends lower than its own height.
        val height = if (room < PlayerToolbarHeight) room * 2 - PlayerToolbarHeight else room
        PlayerBadges(badges = badges, modifier = Modifier.absolutePadding(right = 8.dp).heightIn(max = height.coerceAtLeast(0.dp)))
    }
}

/** How far down the parental guide starts: in a party below the pill, which can be on the left as well. */
@Composable
internal fun parentalGuideTop(
    metrics: PlayerLayoutMetrics,
    partyActive: Boolean,
    playerWidth: Dp,
    playerHeight: Dp,
    horizontalSafePadding: Dp,
): Dp {
    if (!partyActive) return metrics.verticalPadding
    val place = partyPillPlace(playerWidth, playerHeight, horizontalSafePadding + metrics.horizontalPadding)
    return maxOf(metrics.verticalPadding, toolbarTop(metrics) + place.labelsTop)
}
