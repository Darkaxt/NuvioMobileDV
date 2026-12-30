package com.nuvio.tv.ui.screens.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.core.server.ScoresServerConfigServer
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.local.MdbListServerForm
import com.nuvio.tv.data.mdblist.MdbListScoresRepository
import com.nuvio.tv.data.mdblist.MdbListServer
import com.nuvio.tv.data.mdblist.MdbListServerCheck
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class ScoresServerStatus(val text: Int) {
    KEY_MISSING(R.string.scores_server_key_missing),
    CHECKING(R.string.scores_server_checking),
    CONNECTED(R.string.scores_server_connected),
    WRONG_KEY(R.string.scores_server_wrong_key),
    NOT_REACHABLE(R.string.scores_server_not_reachable),
    NO_MDBLIST_KEY(R.string.scores_server_no_mdblist_key)
}

data class ScoresServerUiState(
    val address: String = "",
    /** The key itself is never shown again. */
    val hasKey: Boolean = false,
    val status: ScoresServerStatus? = null
)

/** Address and key of the profile's scores server, with a check of the saved pair. */
@HiltViewModel
class MdbListServerSettingsViewModel @Inject internal constructor(
    private val store: MDBListSettingsDataStore,
    private val scores: MdbListScoresRepository,
    @param:ApplicationContext private val context: Context
) : ViewModel() {
    /** A check belongs to its profile and pair; [result] is null while it runs. */
    private class Check(val profileId: Int, val server: MdbListServer, val result: MdbListServerCheck?)

    private val form = store.serverForm.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val lastCheck = MutableStateFlow<Check?>(null)
    private var checking: Job? = null

    /** Checks and the page for the phone exist only while the settings pane is on the screen. */
    private var isPaneShown = false

    init {
        viewModelScope.launch {
            form.collect { now ->
                val check = lastCheck.value ?: return@collect
                if (check.profileId != now?.profileId || check.server != now.server()) endCheck()
            }
        }
    }

    fun onPaneShown() {
        isPaneShown = true
    }

    fun onPaneHidden() {
        isPaneShown = false
        endCheck()
        stopPhonePage()
    }

    val uiState: StateFlow<ScoresServerUiState> = combine(form, scores.server.refused, lastCheck) { form, refused, check ->
        val server = form?.server()
        val own = check?.takeIf { it.server == server && it.profileId == form?.profileId }
        ScoresServerUiState(
            address = form?.address.orEmpty(),
            hasKey = !form?.key.isNullOrEmpty(),
            status = when {
                own != null -> own.result.status()
                server != null && server in refused -> ScoresServerStatus.WRONG_KEY
                server == null && !form?.address.isNullOrEmpty() -> ScoresServerStatus.KEY_MISSING
                else -> null
            }
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ScoresServerUiState())

    /**
     * Saves the pair and checks it; false for an address that cannot be used, and then nothing changes. An empty
     * [key] keeps the stored one, but only for the same address: a key never goes to another server.
     */
    internal fun save(address: String, key: String): Boolean {
        val now = form.value ?: return false
        val normalized = MdbListServer.normalizeAddress(address)
        if (address.isNotBlank() && normalized == null) return false
        val ownKey = key.trim().ifEmpty { if (normalized == now.address) now.key else "" }
        viewModelScope.launch {
            endCheck()
            store.setServer(address, ownKey, now.profileId)
            MdbListServer.of(normalized.orEmpty(), ownKey)?.let {
                // Known faults of this pair do not count any more: the user looked after it.
                scores.server.release(it)
                check(now.profileId, it)
            }
        }
        return true
    }

    fun check() {
        val now = form.value ?: return
        check(now.profileId, now.server() ?: return)
    }

    /** A check that is over may not learn anything about its server any more, so it does not run on. */
    private fun endCheck() {
        checking?.cancel()
        checking = null
        lastCheck.value = null
    }

    private fun check(profileId: Int, server: MdbListServer) {
        if (!isPaneShown) return
        checking?.cancel()
        lastCheck.value = Check(profileId, server, null)
        checking = viewModelScope.launch {
            lastCheck.value = Check(profileId, server, scores.server.check(server))
        }
    }

    private fun MdbListServerForm.server() = MdbListServer.of(address, key)

    private fun MdbListServerCheck?.status() = when (this) {
        null -> ScoresServerStatus.CHECKING
        MdbListServerCheck.CONNECTED -> ScoresServerStatus.CONNECTED
        MdbListServerCheck.WRONG_KEY -> ScoresServerStatus.WRONG_KEY
        MdbListServerCheck.NOT_REACHABLE -> ScoresServerStatus.NOT_REACHABLE
        MdbListServerCheck.NO_MDBLIST_KEY -> ScoresServerStatus.NO_MDBLIST_KEY
    }

    // The page for the phone, open as long as its QR code is shown.

    private var phonePage: ScoresServerConfigServer? = null
    private var phoneStart: Job? = null
    private val _phoneState = MutableStateFlow(CustomPosterQrState())
    val phoneState: StateFlow<CustomPosterQrState> = _phoneState.asStateFlow()

    fun startPhonePage() {
        phoneStart?.cancel()
        phoneStart = viewModelScope.launch {
            val ip = DeviceIpAddress.get(context)
            if (ip == null) {
                _phoneState.value = CustomPosterQrState(serverError = context.getString(R.string.error_network_required))
                return@launch
            }
            phonePage?.stop()
            phonePage = ScoresServerConfigServer.startOnAvailablePort(
                context = context,
                current = { uiState.value.let { it.address to it.hasKey } },
                onSave = ::save
            )
            val port = phonePage?.listeningPort
            if (port == null) {
                _phoneState.value = CustomPosterQrState(serverError = context.getString(R.string.error_server_ports_unavailable))
                return@launch
            }
            val url = "http://$ip:$port"
            val code = withContext(Dispatchers.Default) { QrCodeGenerator.generate(url, 512) }
            _phoneState.value = CustomPosterQrState(isActive = true, qrCodeBitmap = code, serverUrl = url)
        }
    }

    fun stopPhonePage() {
        phoneStart?.cancel()
        phoneStart = null
        phonePage?.stop()
        phonePage = null
        _phoneState.update { CustomPosterQrState() }
    }

    override fun onCleared() {
        phonePage?.stop()
    }
}
