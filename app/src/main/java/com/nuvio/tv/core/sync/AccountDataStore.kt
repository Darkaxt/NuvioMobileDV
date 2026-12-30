package com.nuvio.tv.core.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first

/**
 * Lets nothing be saved in [delegate] while a sign-out empties it. Only what was started for an account with a ticket
 * hears about it, by [AccountSignedOutException]. Any other change, like a setting changed at that moment, is dropped:
 * its caller expects no such failure, and the store would be emptied anyway.
 */
internal class AccountDataStore(private val delegate: DataStore<Preferences>) : DataStore<Preferences> by delegate {
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = try {
        AccountWrites.write { delegate.updateData(transform) }
    } catch (signedOut: AccountSignedOutException) {
        if (currentCoroutineContext()[AccountWrites.Ticket] != null) throw signedOut
        delegate.data.first()
    }
}
