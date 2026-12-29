package com.nuvio.app.features.mdblist

import com.nuvio.app.core.poster.CustomPosterUrlStorage
import com.nuvio.app.features.debrid.DebridSettingsStorage
import com.nuvio.app.features.downloads.DownloadsStorage
import com.nuvio.app.features.profiles.ProfileStorage
import com.nuvio.app.features.rpdb.RpdbSettingsStorage
import com.nuvio.app.features.servers.ServerStorage
import com.nuvio.app.features.settings.ThemeSettingsStorage
import com.nuvio.app.features.tmdb.TmdbSettingsStorage
import org.robolectric.RuntimeEnvironment

/** What the start of the app opens for the scores and the settings around them. */
internal fun initializeScoresStorages() {
    val context = RuntimeEnvironment.getApplication()
    PlatformMdbListAuthPersistence.initialize(context)
    PlatformMdbListSyncStorage.initialize(context)
    PlatformMdbListScoresStorage.initialize(context)
    MdbListSettingsStorage.initialize(context)
    MdbListServerStorage.initialize(context)
    RpdbSettingsStorage.initialize(context)
    CustomPosterUrlStorage.initialize(context)
    TmdbSettingsStorage.initialize(context)
    DebridSettingsStorage.initialize(context)
    ServerStorage.initialize(context)
    ProfileStorage.initialize(context)
    DownloadsStorage.initialize(context)
    ThemeSettingsStorage.initialize(context)
}
