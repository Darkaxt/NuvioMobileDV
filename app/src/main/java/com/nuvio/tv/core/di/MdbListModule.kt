package com.nuvio.tv.core.di

import android.content.Context
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.network.NoDelaySocketFactory
import com.nuvio.tv.core.profile.ProfileScopedCredentialStore
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.data.mdblist.AndroidMdbListAuthPersistence
import com.nuvio.tv.data.mdblist.AndroidMdbListSyncStorage
import com.nuvio.tv.data.mdblist.FileMdbListScoresStorage
import com.nuvio.tv.data.mdblist.MdbListSyncRepository
import com.nuvio.tv.data.mdblist.MdbListApiClient
import com.nuvio.tv.data.mdblist.MdbListAuthRepository
import com.nuvio.tv.data.mdblist.MdbListAuthStore
import com.nuvio.tv.data.mdblist.MdbListConfiguration
import com.nuvio.tv.data.mdblist.MdbListHttpClient
import com.nuvio.tv.data.mdblist.MdbListKeyHttp
import com.nuvio.tv.data.mdblist.MdbListQuota
import com.nuvio.tv.data.mdblist.MdbListQuotaEngine
import com.nuvio.tv.data.mdblist.MdbListRatingsClient
import com.nuvio.tv.data.mdblist.MdbListScoresRepository
import com.nuvio.tv.data.mdblist.MdbListScoresStorage
import com.nuvio.tv.data.mdblist.MdbListServerNetwork
import com.nuvio.tv.data.mdblist.MdbListServerSource
import com.nuvio.tv.data.mdblist.OkHttpMdbListEngine
import com.nuvio.tv.data.mdblist.ServerTitleNumbers
import com.nuvio.tv.data.mdblist.postJson
import com.nuvio.tv.data.mdblist.withoutRedirects
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
internal object MdbListModule {
    @Provides
    @Singleton
    fun library(
        api: MdbListApiClient,
        sync: MdbListSyncRepository,
        auth: MdbListAuthStore,
        profiles: ProfileManager
    ) = com.nuvio.tv.data.mdblist.MdbListLibraryService(
        api, sync, auth, profiles.activeProfileId, CoroutineScope(SupervisorJob() + Dispatchers.IO)
    )

    @Provides
    @Singleton
    fun configuration(): MdbListConfiguration = MdbListConfiguration(
        clientId = BuildConfig.MDBLIST_CLIENT_ID,
        appVersion = BuildConfig.VERSION_NAME
    )

    @Provides
    @Singleton
    fun http(configuration: MdbListConfiguration, quota: MdbListQuota): MdbListHttpClient = MdbListHttpClient(
        MdbListQuotaEngine(OkHttpMdbListEngine(httpClient, configuration), quota)
    )

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .socketFactory(NoDelaySocketFactory)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .build()
            .withoutRedirects()
    }

    @Provides
    @Singleton
    fun scoresStorage(@ApplicationContext context: Context): MdbListScoresStorage = FileMdbListScoresStorage(context)

    @Provides
    @Singleton
    fun quota(storage: MdbListScoresStorage): MdbListQuota = MdbListQuota(storage)

    @Provides
    @Singleton
    fun ratings(api: MdbListApiClient, store: MdbListAuthStore, quota: MdbListQuota): MdbListRatingsClient =
        MdbListRatingsClient(api, store, MdbListKeyHttp(quota) { url, body -> httpClient.postJson(url, body) }::post)

    @Provides
    @Singleton
    fun serverTitles(storage: MdbListScoresStorage): ServerTitleNumbers =
        ServerTitleNumbers(storage, CoroutineScope(SupervisorJob() + Dispatchers.IO))

    @Provides
    @Singleton
    fun scores(
        client: MdbListRatingsClient,
        store: MdbListAuthStore,
        quota: MdbListQuota,
        settings: MDBListSettingsDataStore,
        profiles: ProfileManager,
        storage: MdbListScoresStorage,
        serverTitles: ServerTitleNumbers
    ): MdbListScoresRepository = MdbListScoresRepository(
        client, store, quota, settings, profiles, storage,
        MdbListServerSource(MdbListServerNetwork(httpClient)), serverTitles,
        CoroutineScope(SupervisorJob() + Dispatchers.Default)
    )

    /** Lazy, as the profiles, which the scores need, have this set themselves. */
    @Provides
    @IntoSet
    fun scoresOfAccounts(scores: Lazy<MdbListScoresRepository>): ProfileScopedCredentialStore =
        object : ProfileScopedCredentialStore {
            /** Scores are kept by account; other profiles can use the same one. */
            override fun removeProfile(profileId: Int) = Unit
            override fun clearAllProfiles() = scores.get().wipe()
        }

    @Provides
    @Singleton
    fun authStore(persistence: AndroidMdbListAuthPersistence, profileDataStore: ProfileDataStore): MdbListAuthStore {
        val store = MdbListAuthStore(persistence)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            profileDataStore.activeProfileId.collect(store::selectProfile)
        }
        return store
    }

    @Provides
    @IntoSet
    fun credentialStore(store: MdbListAuthStore): ProfileScopedCredentialStore = store

    @Provides
    @Singleton
    fun auth(http: MdbListHttpClient, configuration: MdbListConfiguration, store: MdbListAuthStore) =
        MdbListAuthRepository(http, configuration, store)

    @Provides
    @Singleton
    fun api(http: MdbListHttpClient, auth: MdbListAuthRepository, store: MdbListAuthStore) =
        MdbListApiClient(http, auth, store)

    @Provides
    @Singleton
    fun syncRepository(
        storage: AndroidMdbListSyncStorage,
        auth: MdbListAuthStore,
        api: MdbListApiClient,
        profiles: ProfileManager
    ) = MdbListSyncRepository(
        storage, auth, api, profiles.activeProfileId,
        CoroutineScope(SupervisorJob() + Dispatchers.IO)
    )
}
