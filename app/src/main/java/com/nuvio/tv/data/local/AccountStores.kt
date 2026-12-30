package com.nuvio.tv.data.local

/**
 * What a sign-out does with every store that is not a per-profile one of [ProfileDataStoreFactory] (it empties all
 * of those). AccountStoresTest reads the sources and fails for a store that is missing here.
 */
internal object AccountStores {
    /** SharedPreferences without an owner that could clear them. */
    val clearedByName = setOf(
        // The settings of extensions, sign-ins among them.
        "cs3_plugin_preferences"
    )

    /** Preferences, DataStores and files that their owner clears, with what it has in memory. */
    val clearedByOwner = mapOf(
        "addon_manifest_cache" to "AddonRepositoryImpl.forgetAccount",
        "cloud_library_playback_progress" to "CloudLibraryPlaybackProgressStore.clear",
        "cloud_library_playback_sessions" to "CloudLibraryPlaybackSessionStore.clear",
        "external_playback_pending" to "ExternalPlaybackTracker.forgetAccount",
        "cw_enrichment" to "AccountLocalDataResetService",
        "plugin_code" to "AccountLocalDataResetService",
        "datastore" to "ProfileDataStoreFactory.clearProfileScopedData",
        "mdblist_auth" to "MdbListAuthStore, a ProfileScopedCredentialStore",
        "media_servers" to "ServerRepository, a ProfileScopedCredentialStore",
        "nuvio_simkl_auth" to "AndroidSimklAuthStorage, a ProfileScopedCredentialStore",
        "member_access" to "MemberAccessRepository, as soon as the state is signed out",
        "member_access_snapshot" to "MemberAccessRepository, as soon as the state is signed out",
        "profile_lock_state" to "ProfileLockStateDataStore.clearAll",
        "profile_settings" to "ProfileDataStore.clearAll"
    )

    /** What belongs to the device and not to the account, with the reason. */
    val staysOnTheDevice = mapOf(
        "app_locale" to "the language of the app on this device",
        "app_onboarding" to "whether this device has shown the introduction",
        "auth_session_notice_store" to "why the last session ended, shown after the sign-out",
        "debug_settings" to "switches for finding faults on this device",
        "device_local_player_prefs" to "what this device can play, for all profiles",
        "image_performance" to "how much this device can draw",
        "nuvio_sync_client_identity" to "a random name of this installation, not of an account",
        "nuvio_tv_autosync" to "one set for the device, not one per profile",
        "sentry_settings" to "the consent to crash reports is the device's",
        "server_configuration" to "the server to sign in to, chosen before there is an account",
        "startup_splash" to "whether the app starts with its animation",
        "torrent_settings" to "the engine's limits on this device, for all profiles",
        "tv_channel_prefs" to "the number of the app's channel on this device; its programs are removed",
        "update_settings" to "the updates of the app",
        // Public data, the same for every account.
        "anime-list" to "a public list of anime numbers",
        "mdblist_cache" to "public ratings by title",
        "member_catalogs" to "the public catalogues of avatars and backgrounds",
        "cs_extensions" to "public extension code; which ones an account uses is cleared",
        // Files.
        "auth_diagnostics_queue.jsonl" to "reports of failed sign-ins that still have to be sent",
        "nuvio-engine/state" to "belongs to the engine's payload cache on this device",
        "updates" to "downloaded updates of the app"
    )

    /** The folders in the cache with answers of servers, which AccountHttpCaches empties. */
    val httpCaches = setOf("http_cache", "http_cache_v2", "addon_http_cache")

    /** The other folders in the cache, with the reason why a sign-out leaves them. */
    val cachesOfTheDevice = mapOf(
        "badge_cache" to "pictures of badges",
        "image_cache" to "posters and other pictures",
        "member_profile_avatars" to "the public catalogue of avatars",
        "member_profile_backgrounds" to "the public catalogue of backgrounds",
        "nuvio-engine" to "the engine's payload cache, limited in its settings",
        "nuvio_vod_cache" to "parts of the running film, emptied at each start",
        "subtitles" to "subtitle files for the player, replaced with each film"
    )
}
