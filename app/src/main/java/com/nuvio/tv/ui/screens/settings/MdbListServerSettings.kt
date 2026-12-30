@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.data.mdblist.MdbListServer
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme

/** The rows for the user's own scores server, on the page of the MDBList settings. */
internal fun LazyListScope.scoresServerRows(
    state: ScoresServerUiState,
    enabled: Boolean,
    phoneError: String?,
    phoneFocus: FocusRequester,
    onEdit: () -> Unit,
    onPhone: () -> Unit,
    onCheck: () -> Unit
) {
    item(key = "scores_server_header") {
        SettingsSectionLabel(
            text = stringResource(R.string.scores_server_title),
            description = stringResource(R.string.scores_server_description)
        )
    }
    item(key = "scores_server_edit") {
        SettingsActionRow(
            title = stringResource(R.string.scores_server_edit),
            subtitle = null,
            value = state.address.removePrefix("https://").ifEmpty { stringResource(R.string.mdblist_not_set) },
            onClick = onEdit,
            enabled = enabled,
            modifier = Modifier.testTag("scores_server_edit")
        )
    }
    item(key = "scores_server_phone") {
        SettingsActionRow(
            title = stringResource(R.string.scores_server_phone),
            subtitle = phoneError,
            onClick = onPhone,
            enabled = enabled,
            modifier = Modifier.focusRequester(phoneFocus).testTag("scores_server_phone")
        )
    }
    if (state.address.isNotEmpty()) {
        item(key = "scores_server_check") {
            // It stays enabled while it checks: a disabled row would lose the focus.
            SettingsActionRow(
                title = stringResource(R.string.scores_server_check),
                subtitle = stringResource(state.status?.text ?: R.string.scores_server_check_description),
                onClick = {
                    when (state.status) {
                        ScoresServerStatus.CHECKING -> Unit
                        // There is nobody to ask yet; the row says that the key is missing.
                        ScoresServerStatus.KEY_MISSING -> onEdit()
                        else -> onCheck()
                    }
                },
                enabled = enabled,
                trailingIcon = Icons.Default.Refresh,
                modifier = Modifier
                    .testTag("scores_server_check")
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

/** Both fields together, as a key belongs to its address: a typed one goes when the address becomes another. */
@Composable
internal fun ScoresServerDialog(
    state: ScoresServerUiState,
    /** False for an address that cannot be used. */
    onSave: (address: String, key: String) -> Boolean,
    onDismiss: () -> Unit
) {
    var address by remember { mutableStateOf(state.address) }
    var key by remember { mutableStateOf("") }
    val normalized = MdbListServer.normalizeAddress(address)
    val startsAtKey = remember { normalized != null && !state.hasKey }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.requestFocusAfterFrames() }

    NuvioDialog(onDismiss = onDismiss, title = stringResource(R.string.scores_server_title), width = 700.dp) {
        ScoresServerField(
            label = stringResource(R.string.scores_server_address),
            value = address,
            onValueChange = {
                // Another spelling of the same address keeps the key.
                if (MdbListServer.normalizeAddress(it) != normalized) key = ""
                address = it
            },
            placeholder = "https://",
            modifier = Modifier.then(if (startsAtKey) Modifier else Modifier.focusRequester(firstFocus)).testTag("scores_server_address")
        )
        ScoresServerField(
            label = stringResource(R.string.scores_server_key),
            value = key,
            onValueChange = { key = it },
            placeholder = if (state.hasKey && normalized != null && normalized == MdbListServer.normalizeAddress(state.address)) {
                stringResource(R.string.scores_server_key_kept)
            } else {
                ""
            },
            enabled = normalized != null,
            isSecret = true,
            modifier = Modifier.then(if (startsAtKey) Modifier.focusRequester(firstFocus) else Modifier).testTag("scores_server_key")
        )
        if (address.isNotBlank() && normalized == null) {
            SettingsNote(
                text = stringResource(R.string.scores_server_address_invalid),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        SettingsDialogActionRow {
            SettingsDialogActionButton(text = stringResource(R.string.action_cancel), onClick = onDismiss)
            SettingsDialogActionButton(
                text = stringResource(R.string.action_clear),
                onClick = {
                    onSave("", "")
                    onDismiss()
                }
            )
            SettingsDialogActionButton(
                text = stringResource(R.string.action_save),
                onClick = { if (onSave(address, key)) onDismiss() },
                primary = true,
                enabled = normalized != null
            )
        }
    }
}

/**
 * As the field for the MDBList key: OK on the card opens the keyboard. Up and Down leave the field with every remote;
 * the field itself lets go only for keys of a device that says it has a D-pad.
 */
@Composable
private fun ScoresServerField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isSecret: Boolean = false
) {
    val input = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.alpha(if (enabled) 1f else 0.5f)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = NuvioTheme.colors.TextSecondary,
            modifier = Modifier.padding(bottom = NuvioTheme.spacing.xs)
        )
        Card(
            onClick = { if (enabled) input.requestFocus() },
            modifier = modifier
                .fillMaxWidth()
                .focusProperties { canFocus = enabled }
                .onFocusChanged { isFocused = it.hasFocus }
                .semantics {
                    contentDescription = label
                    if (!enabled) disabled()
                },
            colors = CardDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundElevated,
                focusedContainerColor = NuvioTheme.colors.BackgroundElevated
            ),
            border = CardDefaults.border(
                border = Border(BorderStroke(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border), shape = shape),
                focusedBorder = Border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = shape)
            ),
            shape = CardDefaults.shape(shape),
            scale = CardDefaults.scale(focusedScale = 1f)
        ) {
            Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = NuvioTheme.spacing.md)) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(input)
                        .onPreviewKeyEvent { event ->
                            event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN && when (event.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_UP -> focusManager.moveFocus(FocusDirection.Up)
                                KeyEvent.KEYCODE_DPAD_DOWN -> focusManager.moveFocus(FocusDirection.Down)
                                else -> false
                            }
                        }
                        .onKeyEvent { event ->
                            event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER &&
                                event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN
                        },
                    enabled = enabled,
                    singleLine = true,
                    visualTransformation = if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(keyboardType = if (isSecret) KeyboardType.Password else KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { keyboard?.hide() }),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = NuvioTheme.colors.TextPrimary,
                        textDirection = TextDirection.Content
                    ),
                    cursorBrush = SolidColor(if (isFocused) NuvioTheme.colors.Primary else Color.Transparent),
                    decorationBox = { field ->
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyMedium,
                                color = NuvioTheme.colors.TextTertiary
                            )
                        }
                        field()
                    }
                )
            }
        }
    }
}
