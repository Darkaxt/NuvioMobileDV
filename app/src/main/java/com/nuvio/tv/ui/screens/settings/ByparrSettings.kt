package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.network.Byparr
import com.nuvio.tv.core.network.normalizeByparrAddress
import kotlinx.coroutines.launch

@Composable
internal fun ByparrSettings() {
    var saved by remember { mutableStateOf(Byparr.address.orEmpty()) }
    var result by remember { mutableStateOf<Boolean?>(null) }
    var testing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    SettingsGroupCard(title = stringResource(R.string.byparr_title)) {
        SettingsActionRow(
            title = stringResource(R.string.byparr_address),
            subtitle = stringResource(R.string.byparr_description),
            value = saved.ifBlank { null },
            enabled = !testing,
            onClick = {
                val field = android.widget.EditText(context).apply {
                    setSingleLine(true)
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
                    setText(saved)
                    selectAll()
                }
                val dialog = android.app.AlertDialog.Builder(context)
                    .setTitle(R.string.byparr_address)
                    .setView(field)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok, null)
                    .create()
                dialog.setOnShowListener {
                    dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val draft = field.text.toString()
                        if (draft.isNotBlank() && normalizeByparrAddress(draft) == null) {
                            field.error = context.getString(R.string.byparr_invalid)
                        } else if (Byparr.setAddress(draft)) {
                            saved = Byparr.address.orEmpty(); result = null; dialog.dismiss()
                        }
                    }
                }
                dialog.show()
            },
        )
        SettingsActionRow(
            title = stringResource(R.string.byparr_test),
            subtitle = when {
                testing -> stringResource(R.string.byparr_testing)
                result == true -> stringResource(R.string.byparr_ready)
                result == false -> stringResource(R.string.byparr_unavailable)
                else -> null
            },
            enabled = saved.isNotEmpty() && !testing,
            onClick = {
                testing = true; result = null
                scope.launch {
                    try { result = Byparr.client.checkReady() } finally { testing = false }
                }
            },
        )
        SettingsActionRow(
            title = stringResource(R.string.byparr_remove),
            subtitle = null,
            enabled = saved.isNotEmpty() && !testing,
            onClick = { Byparr.setAddress(""); saved = ""; result = null },
        )
    }
}
