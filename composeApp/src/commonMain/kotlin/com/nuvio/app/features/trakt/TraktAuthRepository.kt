package com.nuvio.app.features.trakt

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.httpGetTextWithHeaders
import com.nuvio.app.features.addons.httpPostJsonWithHeaders
import com.nuvio.app.features.addons.httpRequestRaw
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.tracking.TrackingAuthProvider
import com.nuvio.app.features.tracking.TrackingCapability
import com.nuvio.app.features.tracking.TrackingProviderDescriptor
import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.features.tracking.TrackingProviderRegistry
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.StringResource
import kotlinx.coroutines.runBlocking

/**
 * One sign-in of one profile. As a coroutine context element it keeps every request of a job on this
 * sign-in: [TraktAuthRepository.authorizedHeaders] gives none once another one took its place.
 */
internal class TraktLogin(val profileId: Int, val id: String, val account: String?) : AbstractCoroutineContextElement(TraktLogin) {
    companion object Key : CoroutineContext.Key<TraktLogin>
}

object TraktAuthRepository : TrackingAuthProvider {
    private const val BASE_URL = "https://api.trakt.tv"
    private const val AUTHORIZE_URL = "https://trakt.tv/oauth/authorize"
    private const val API_VERSION = "2"

    private val log = Logger.withTag("TraktAuth")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val refreshMutex = Mutex()
    /** Guards the active profile and its sign-in, so a late answer cannot land on another profile's. */
    private val stateLock = SynchronizedObject()
    internal var activeProfileId: () -> Int = { ProfileRepository.activeProfileId }
    internal var loadPayload: (Int) -> String? = { TraktAuthStorage.loadPayload(it) }
    internal var savePayload: (Int, String) -> Unit = { profileId, payload -> TraktAuthStorage.savePayload(profileId, payload) }
    internal var getText: suspend (String, Map<String, String>) -> String = { url, headers -> httpGetTextWithHeaders(url, headers) }
    internal var postJson: suspend (String, String) -> String = { url, body -> httpPostJsonWithHeaders(url, body, emptyMap()) }
    internal var credentialsConfigured: () -> Boolean = {
        TraktConfig.CLIENT_ID.isNotBlank() && TraktConfig.CLIENT_SECRET.isNotBlank()
    }
    internal var localizedString: (StringResource) -> String = { resource -> runBlocking { getString(resource) } }

    private val _uiState = MutableStateFlow(TraktAuthUiState())
    val uiState: StateFlow<TraktAuthUiState> = _uiState.asStateFlow()

    private val _isAuthenticated = MutableStateFlow(false)
    override val isAuthenticated: StateFlow<Boolean> = _isAuthenticated.asStateFlow()

    override val descriptor = TrackingProviderDescriptor(
        id = TrackingProviderId.TRAKT,
        displayName = "Trakt",
        capabilities = setOf(
            TrackingCapability.AUTHENTICATION,
            TrackingCapability.LIBRARY_READ,
            TrackingCapability.LIBRARY_WRITE,
            TrackingCapability.WATCHED_READ,
            TrackingCapability.WATCHED_WRITE,
            TrackingCapability.PROGRESS_READ,
            TrackingCapability.PROGRESS_WRITE,
            TrackingCapability.SCROBBLE,
            TrackingCapability.COMMENTS,
            TrackingCapability.RECOMMENDATIONS,
            TrackingCapability.RATINGS,
        ),
    )

    init {
        TrackingProviderRegistry.register(this)
    }

    private var hasLoaded = false
    private var currentProfileId: Int = 1
    private var profileGeneration: Long = 0L
    private var authState = TraktAuthState()

    override fun ensureLoaded() {
        ensureLoaded(activeProfileId())
    }

    override fun onProfileChanged() {
        onProfileChanged(activeProfileId())
    }

    fun ensureLoaded(profileId: Int) {
        if (hasLoaded && currentProfileId == profileId) return
        loadFromDisk(profileId)
    }

    fun onProfileChanged(profileId: Int) {
        loadFromDisk(profileId)
    }

    override fun clearLocalState() = synchronized(stateLock) {
        hasLoaded = false
        currentProfileId = 1
        profileGeneration += 1L
        authState = TraktAuthState()
        publish(isLoading = false)
    }

    override fun removeStoredProfile(profileId: Int) {
        synchronized(stateLock) { TraktAuthStorage.removeProfile(profileId) }
    }

    fun snapshot(profileId: Int = ProfileRepository.activeProfileId): TraktAuthUiState {
        ensureLoaded(profileId)
        return _uiState.value
    }

    internal fun currentLogin(): TraktLogin? = synchronized(stateLock) {
        val state = authState.takeIf { it.isAuthenticated } ?: return@synchronized null
        val account = state.userSlug?.takeIf(String::isNotBlank) ?: state.username?.takeIf(String::isNotBlank)
        state.loginId?.let { TraktLogin(currentProfileId, it, account) }
    }

    fun hasRequiredCredentials(): Boolean = credentialsConfigured()

    fun onConnectRequested(profileId: Int = ProfileRepository.activeProfileId): String? {
        ensureLoaded(profileId)
        if (!hasRequiredCredentials()) {
            publish(errorMessage = localizedString(Res.string.trakt_missing_credentials))
            return null
        }

        val oauthState = generateOauthState()
        updateState(profileId) {
            it.copy(
                pendingAuthorizationState = oauthState,
                pendingAuthorizationStartedAtMillis = TraktPlatformClock.nowEpochMs(),
            )
        }
        publishFor(
            profileId,
            statusMessage = localizedString(Res.string.trakt_complete_sign_in_browser),
            errorMessage = null,
        )

        return buildAuthorizationUrl(oauthState)
    }

    fun pendingAuthorizationUrl(profileId: Int = ProfileRepository.activeProfileId): String? {
        ensureLoaded(profileId)
        val oauthState = authState.pendingAuthorizationState ?: return null
        return buildAuthorizationUrl(oauthState)
    }

    fun onCancelAuthorization(profileId: Int = ProfileRepository.activeProfileId) {
        ensureLoaded(profileId)
        updateState(profileId) { it.withoutPendingAuthorization() }
        publishFor(profileId, isLoading = false, statusMessage = null, errorMessage = null)
    }

    fun onCancelDeviceFlow(profileId: Int = ProfileRepository.activeProfileId) {
        onCancelAuthorization(profileId)
    }

    fun onAuthLaunchFailed(reason: String) {
        publish(errorMessage = reason)
    }

    fun onAuthCallbackReceived(callbackUrl: String) {
        val profileId = ProfileRepository.activeProfileId
        ensureLoaded(profileId)
        if (!callbackUrl.startsWith("${TraktConfig.REDIRECT_URI}?", ignoreCase = true) &&
            !callbackUrl.equals(TraktConfig.REDIRECT_URI, ignoreCase = true)
        ) {
            return
        }

        val pending = synchronized(stateLock) {
            if (currentProfileId != profileId) return
            authState.pendingAuthorizationState
        }
        scope.launch {
            completeAuthorizationFromCallback(callbackUrl, profileId, pending)
        }
    }

    override fun handleAuthCallback(url: String): Boolean {
        if (!isTraktAuthCallback(url)) return false
        onAuthCallbackReceived(url)
        return true
    }

    private fun isTraktAuthCallback(url: String): Boolean =
        url == TraktConfig.REDIRECT_URI || url.startsWith("${TraktConfig.REDIRECT_URI}?")

    suspend fun authorizedHeaders(profileId: Int = currentProfileId): Map<String, String>? {
        currentCoroutineContext()[TraktLogin]?.let { return authorizedHeaders(it.profileId, it.id) }
        ensureLoaded(profileId)
        val login = currentLogin()?.takeIf { it.profileId == profileId } ?: return null
        return authorizedHeaders(profileId, login.id)
    }

    /** Null once [loginId] is no longer the active sign-in of [profileId], also after a wait here. */
    private suspend fun authorizedHeaders(profileId: Int, loginId: String): Map<String, String>? {
        if (!refreshTokenIfNeeded(profileId, loginId)) return null
        return activeState(profileId, loginId)?.accessToken?.let(::headersFor)
    }

    private fun headersFor(accessToken: String): Map<String, String>? =
        accessToken.trim().takeIf(String::isNotEmpty)?.let { token ->
            mapOf(
                "trakt-api-version" to API_VERSION,
                "trakt-api-key" to TraktConfig.CLIENT_ID,
                "Authorization" to "Bearer $token",
            )
        }

    suspend fun refreshUserSettings(profileId: Int = currentProfileId): String? {
        ensureLoaded(profileId)
        val login = currentLogin()?.takeIf { it.profileId == profileId } ?: return null
        val headers = authorizedHeaders(profileId, login.id) ?: return null
        return refreshUserSettings(profileId, login.id, headers)
    }

    private suspend fun refreshUserSettings(profileId: Int, loginId: String, headers: Map<String, String>): String? {
        val response = runCatching {
            getText("$BASE_URL/users/settings", headers)
        }.onFailure { error ->
            if (error is CancellationException) throw error
            log.w { "Failed to fetch Trakt user settings: ${error.message}" }
        }.getOrNull() ?: return null

        val parsed = runCatching {
            json.decodeFromString<TraktUserSettingsResponse>(response)
        }.getOrNull() ?: return null

        val updated = updateState(profileId, belongs = { it.loginId == loginId }) {
            it.copy(
                username = parsed.user?.username,
                userSlug = parsed.user?.ids?.slug,
            )
        }
        if (updated == StateUpdate.NONE) return null
        publishFor(profileId)
        return parsed.user?.username
    }

    fun onDisconnectRequested(profileId: Int = currentProfileId) {
        ensureLoaded(profileId)
        scope.launch {
            disconnect(profileId)
        }
    }

    /** [pending] is the sign-in attempt the callback answers; one cancelled or replaced meanwhile changes nothing. */
    private suspend fun completeAuthorizationFromCallback(callbackUrl: String, profileId: Int, pending: String?) {
        publishFor(profileId, isLoading = true, errorMessage = null)

        val parsedUrl = runCatching { Url(callbackUrl) }
            .onFailure {
                log.w { "Invalid Trakt callback URL: ${it.message}" }
            }
            .getOrNull()

        if (parsedUrl == null) {
            failAuthorization(profileId, pending, localizedString(Res.string.trakt_invalid_callback))
            return
        }

        val errorCode = parsedUrl.parameters["error"]
        if (!errorCode.isNullOrBlank()) {
            val errorDescription = parsedUrl.parameters["error_description"]
                ?: localizedString(Res.string.trakt_authorization_denied)
            failAuthorization(profileId, pending, errorDescription)
            return
        }

        val code = parsedUrl.parameters["code"].orEmpty().trim()
        if (code.isBlank()) {
            failAuthorization(profileId, pending, localizedString(Res.string.trakt_missing_auth_code))
            return
        }

        val callbackState = parsedUrl.parameters["state"].orEmpty().trim()
        if (!pending.isNullOrBlank() && callbackState != pending) {
            failAuthorization(profileId, pending, localizedString(Res.string.trakt_invalid_callback_state))
            return
        }

        exchangeAuthorizationCode(code, profileId, pending)
    }

    private fun failAuthorization(profileId: Int, pending: String?, message: String) {
        val updated = updateState(profileId, belongs = { it.pendingAuthorizationState == pending }) {
            it.withoutPendingAuthorization()
        }
        if (updated == StateUpdate.NONE) {
            publishFor(profileId, isLoading = false)
        } else {
            publishFor(profileId, isLoading = false, errorMessage = message)
        }
    }

    internal suspend fun exchangeAuthorizationCode(code: String, profileId: Int, pending: String?) {
        val body = json.encodeToString(
            TraktAuthorizationCodeRequest(
                code = code,
                clientId = TraktConfig.CLIENT_ID,
                clientSecret = TraktConfig.CLIENT_SECRET,
                redirectUri = TraktConfig.REDIRECT_URI,
            ),
        )

        val response = runCatching {
            postJson("$BASE_URL/oauth/token", body)
        }.onFailure { error ->
            if (error is CancellationException) throw error
            log.w { "Failed to exchange Trakt auth code: ${error.message}" }
        }.getOrNull()

        if (response == null) {
            failAuthorization(profileId, pending, localizedString(Res.string.trakt_sign_in_complete_failed))
            return
        }

        val parsed = runCatching {
            json.decodeFromString<TraktTokenResponse>(response)
        }.getOrNull()

        if (parsed == null) {
            failAuthorization(profileId, pending, localizedString(Res.string.trakt_invalid_token_response))
            return
        }

        val loginId = generateOauthState()
        val updated = updateState(profileId, belongs = { it.pendingAuthorizationState == pending }) {
            TraktAuthState(
                accessToken = parsed.accessToken,
                refreshToken = parsed.refreshToken,
                tokenType = parsed.tokenType,
                createdAt = parsed.createdAt,
                expiresIn = parsed.expiresIn,
                loginId = loginId,
            )
        }
        if (updated == StateUpdate.NONE) {
            publishFor(profileId, isLoading = false)
            return
        }
        TraktSyncRepository.clearProfile(profileId)
        TraktLibraryRepository.clearProfile(profileId)
        headersFor(parsed.accessToken)?.let { refreshUserSettings(profileId, loginId, it) }
        publishFor(
            profileId,
            isLoading = false,
            statusMessage = localizedString(Res.string.trakt_connected_status),
            errorMessage = null,
            belongs = { it.loginId == loginId },
        )
    }

    /** Signs [profileId] out here first: the answer to the revocation may come after a profile switch. */
    internal suspend fun disconnect(profileId: Int) {
        var token: String? = null
        val updated = updateState(profileId) {
            token = it.accessToken?.takeIf(String::isNotBlank)
            TraktAuthState()
        }
        if (updated == StateUpdate.NONE) return
        TraktSyncRepository.clearProfile(profileId)
        TraktLibraryRepository.clearProfile(profileId)
        publishFor(profileId, isLoading = true, errorMessage = null)

        val revoked = token
        if (revoked != null && hasRequiredCredentials()) {
            val body = json.encodeToString(
                TraktRevokeRequest(
                    token = revoked,
                    clientId = TraktConfig.CLIENT_ID,
                    clientSecret = TraktConfig.CLIENT_SECRET,
                ),
            )
            runCatching {
                postJson("$BASE_URL/oauth/revoke", body)
            }.onFailure { error ->
                if (error is CancellationException) throw error
                log.w { "Failed to revoke Trakt token: ${error.message}" }
            }
        }

        publishFor(
            profileId,
            isLoading = false,
            statusMessage = localizedString(Res.string.trakt_disconnected_status),
            errorMessage = null,
            belongs = { !it.isAuthenticated },
        )
    }

    /** Whether [loginId] of [profileId] is active and holds a token that has not expired. */
    private suspend fun refreshTokenIfNeeded(profileId: Int, loginId: String): Boolean = refreshMutex.withLock {
        if (!hasRequiredCredentials()) return@withLock false
        val state = activeState(profileId, loginId) ?: return@withLock false
        val refreshToken = state.refreshToken?.takeIf { it.isNotBlank() }
            ?: return@withLock false

        if (!isTokenExpiredOrExpiring(state)) {
            return@withLock true
        }

        val body = json.encodeToString(
            TraktRefreshTokenRequest(
                refreshToken = refreshToken,
                clientId = TraktConfig.CLIENT_ID,
                clientSecret = TraktConfig.CLIENT_SECRET,
                redirectUri = TraktConfig.REDIRECT_URI,
            ),
        )

        val response = runCatching {
            httpRequestRaw(
                method = "POST",
                url = "$BASE_URL/oauth/token",
                body = body,
                headers = mapOf(
                    "Accept" to "application/json",
                    "Content-Type" to "application/json",
                ),
            )
        }.onFailure { error ->
            if (error is CancellationException) throw error
            log.w { "Trakt token refresh transport failure: ${error.message}" }
        }.getOrNull() ?: return@withLock false

        // Trakt replaced the token for good: it is kept even when the profile was switched meanwhile.
        val sameToken = { current: TraktAuthState -> current.loginId == loginId && current.refreshToken == refreshToken }

        when (traktTokenRefreshResponseAction(response.status)) {
            TraktTokenRefreshResponseAction.INVALIDATE -> {
                log.w { "Trakt rejected the refresh token with HTTP 400; clearing local credentials" }
                if (updateState(profileId, belongs = sameToken) { TraktAuthState() } != StateUpdate.NONE) {
                    publishFor(
                        profileId,
                        isLoading = false,
                        statusMessage = null,
                        errorMessage = localizedString(Res.string.trakt_authorization_expired_reconnect),
                        belongs = { !it.isAuthenticated },
                    )
                }
                return@withLock false
            }

            TraktTokenRefreshResponseAction.TRANSIENT_FAILURE -> {
                log.w { "Trakt token refresh failed with HTTP ${response.status}" }
                return@withLock false
            }

            TraktTokenRefreshResponseAction.ACCEPT -> Unit
        }

        val parsed = runCatching {
            json.decodeFromString<TraktTokenResponse>(response.body)
        }.getOrNull() ?: return@withLock false

        val updated = updateState(profileId, belongs = sameToken) {
            it.copy(
                accessToken = parsed.accessToken,
                refreshToken = parsed.refreshToken,
                tokenType = parsed.tokenType,
                createdAt = parsed.createdAt,
                expiresIn = parsed.expiresIn,
            )
        }
        publishFor(profileId)
        updated == StateUpdate.ACTIVE
    }

    private enum class StateUpdate { ACTIVE, STORED, NONE }

    /**
     * Changes the sign-in state of [profileId] and stores it: the active one, or after a profile switch
     * only the stored one. Nothing changes when the state found there no longer [belongs] to the caller,
     * or the profile has none stored any more.
     */
    private inline fun updateState(
        profileId: Int,
        belongs: (TraktAuthState) -> Boolean = { true },
        change: (TraktAuthState) -> TraktAuthState,
    ): StateUpdate = synchronized(stateLock) {
        val isActive = hasLoaded && currentProfileId == profileId
        val current = if (isActive) authState else storedState(profileId)
        if (current == null || !belongs(current)) return@synchronized StateUpdate.NONE
        val changed = change(current)
        savePayload(profileId, json.encodeToString(changed))
        if (isActive) authState = changed
        if (isActive) StateUpdate.ACTIVE else StateUpdate.STORED
    }

    private fun activeState(profileId: Int, loginId: String): TraktAuthState? = synchronized(stateLock) {
        authState.takeIf { currentProfileId == profileId && it.isAuthenticated && it.loginId == loginId }
    }

    private fun storedState(profileId: Int): TraktAuthState? =
        loadPayload(profileId)?.trim()?.takeIf(String::isNotEmpty)?.let { payload ->
            runCatching { json.decodeFromString<TraktAuthState>(payload) }
                .onFailure { log.w { "Failed to parse Trakt auth payload: ${it.message}" } }
                .getOrNull()
        }

    /** Shows a result only while its profile is active, and its message only while the state still [belongs] to it. */
    private fun publishFor(
        profileId: Int,
        isLoading: Boolean = _uiState.value.isLoading,
        statusMessage: String? = _uiState.value.statusMessage,
        errorMessage: String? = _uiState.value.errorMessage,
        belongs: (TraktAuthState) -> Boolean = { true },
    ) = synchronized(stateLock) {
        when {
            currentProfileId != profileId -> Unit
            belongs(authState) -> publish(isLoading, statusMessage, errorMessage)
            else -> publish(isLoading = isLoading)
        }
    }

    private fun loadFromDisk(profileId: Int) = synchronized(stateLock) {
        currentProfileId = profileId
        profileGeneration += 1L
        hasLoaded = true
        val stored = storedState(profileId) ?: TraktAuthState()
        authState = stored
        if (stored.isAuthenticated && stored.loginId == null) {
            // Signed in before sign-ins were told apart.
            updateState(profileId) { it.copy(loginId = generateOauthState()) }
        }
        publish(isLoading = false, statusMessage = null, errorMessage = null)
    }

    private fun TraktAuthState.withoutPendingAuthorization() = copy(
        pendingAuthorizationState = null,
        pendingAuthorizationStartedAtMillis = null,
    )

    private fun publish(
        isLoading: Boolean = _uiState.value.isLoading,
        statusMessage: String? = _uiState.value.statusMessage,
        errorMessage: String? = _uiState.value.errorMessage,
    ) {
        val tokenExpiresAtMillis = authState.createdAt
            ?.let { createdAtSeconds ->
                authState.expiresIn?.let { expiresInSeconds ->
                    (createdAtSeconds + expiresInSeconds) * 1_000L
                }
            }

        val mode = when {
            authState.isAuthenticated -> TraktConnectionMode.CONNECTED
            !authState.pendingAuthorizationState.isNullOrBlank() -> TraktConnectionMode.AWAITING_APPROVAL
            else -> TraktConnectionMode.DISCONNECTED
        }

        _isAuthenticated.value = authState.isAuthenticated
        _uiState.value = TraktAuthUiState(
            mode = mode,
            credentialsConfigured = hasRequiredCredentials(),
            isLoading = isLoading,
            username = authState.username,
            tokenExpiresAtMillis = tokenExpiresAtMillis,
            pendingAuthorizationStartedAtMillis = authState.pendingAuthorizationStartedAtMillis,
            statusMessage = statusMessage,
            errorMessage = errorMessage,
        )
    }

    private fun buildAuthorizationUrl(state: String): String {
        val responseType = "code"
        val encodedClientId = TraktConfig.CLIENT_ID.encodeURLParameter()
        val encodedRedirectUri = TraktConfig.REDIRECT_URI.encodeURLParameter()
        val encodedState = state.encodeURLParameter()
        return "$AUTHORIZE_URL?response_type=$responseType&client_id=$encodedClientId&redirect_uri=$encodedRedirectUri&state=$encodedState"
    }

    private fun generateOauthState(): String {
        val nowPart = TraktPlatformClock.nowEpochMs().toString(16)
        val randomPart = Random.nextLong().toULong().toString(16)
        return "$nowPart$randomPart"
    }

    private fun isTokenExpiredOrExpiring(state: TraktAuthState): Boolean {
        val createdAt = state.createdAt ?: return true
        val expiresIn = state.expiresIn ?: return true
        val expiresAtSeconds = createdAt + expiresIn
        val nowSeconds = TraktPlatformClock.nowEpochMs() / 1_000L
        return nowSeconds >= (expiresAtSeconds - 60)
    }
}

internal enum class TraktTokenRefreshResponseAction {
    ACCEPT,
    INVALIDATE,
    TRANSIENT_FAILURE,
}

internal fun traktTokenRefreshResponseAction(status: Int): TraktTokenRefreshResponseAction = when {
    status == 400 -> TraktTokenRefreshResponseAction.INVALIDATE
    status in 200..299 -> TraktTokenRefreshResponseAction.ACCEPT
    else -> TraktTokenRefreshResponseAction.TRANSIENT_FAILURE
}

@Serializable
private data class TraktAuthorizationCodeRequest(
    @SerialName("code") val code: String,
    @SerialName("client_id") val clientId: String,
    @SerialName("client_secret") val clientSecret: String,
    @SerialName("redirect_uri") val redirectUri: String,
    @SerialName("grant_type") val grantType: String = "authorization_code",
)

@Serializable
private data class TraktRefreshTokenRequest(
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("client_id") val clientId: String,
    @SerialName("client_secret") val clientSecret: String,
    @SerialName("redirect_uri") val redirectUri: String,
    @SerialName("grant_type") val grantType: String = "refresh_token",
)

@Serializable
private data class TraktRevokeRequest(
    @SerialName("token") val token: String,
    @SerialName("client_id") val clientId: String,
    @SerialName("client_secret") val clientSecret: String,
)

@Serializable
private data class TraktTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("token_type") val tokenType: String,
    @SerialName("expires_in") val expiresIn: Int,
    @SerialName("created_at") val createdAt: Long,
)

@Serializable
private data class TraktUserSettingsResponse(
    val user: TraktUserDto? = null,
)

@Serializable
private data class TraktUserDto(
    val username: String? = null,
    val ids: TraktUserIdsDto? = null,
)

@Serializable
private data class TraktUserIdsDto(
    val slug: String? = null,
)
