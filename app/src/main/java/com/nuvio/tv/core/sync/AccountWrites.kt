package com.nuvio.tv.core.sync

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A pull came back after the account it was asked for had signed out. */
internal class AccountSignedOutException : IllegalStateException("The account of this pull has signed out")

/**
 * Lets an answer of the account server be saved only for the account it was asked for. After a sign-out the
 * profile number alone says nothing, as the next account starts with profile 1 too.
 *
 * A pull runs with a [Ticket] in its context, and what saves for it does so within [write]: ProfileDataStoreFactory
 * for every store it opens, the callers for the few others. A write without a ticket, as of a setting changed on this
 * device, counts for the account of now. The clean-up of a sign-out runs in [cleanUp], which ends all tickets and waits
 * for the writes that have begun, never for a pull: a pull that finds its session ended runs the clean-up itself.
 * While one runs, nothing but the clean-up itself can write, with or without a ticket.
 */
internal object AccountWrites {
    /** Without an [account] it is the one of the clean-up. */
    class Ticket internal constructor(internal val account: Long?) : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<Ticket>
    }

    private data class State(val account: Long = 0, val writing: Int = 0, val cleanUps: Int = 0) {
        fun admits(ticket: Long?) = cleanUps == 0 && (ticket == null || ticket == account)
    }

    private val state = MutableStateFlow(State())

    fun ticket(): Ticket = Ticket(state.value.account)

    /** The ticket the caller runs with, or a new one. */
    suspend fun currentTicket(): Ticket = currentCoroutineContext()[Ticket] ?: ticket()

    /**
     * Starts [block] in [scope] for the account of now, or of the ticket in [context]. When a save finds that account
     * gone, [block] just ends.
     */
    fun launch(
        scope: CoroutineScope,
        context: CoroutineContext = EmptyCoroutineContext,
        block: suspend CoroutineScope.() -> Unit
    ): Job = scope.launch(ticket() + context) {
        try {
            block()
        } catch (_: AccountSignedOutException) {
        }
    }

    /**
     * [scope] for everything that is started for the account of now, however late, with what it starts in turn. When a
     * save finds that account gone, the job just ends.
     */
    fun scopeOfAccount(scope: CoroutineScope): CoroutineScope {
        val previous = scope.coroutineContext[CoroutineExceptionHandler]
        return CoroutineScope(
            scope.coroutineContext + ticket() + CoroutineExceptionHandler { context, error ->
                if (error is AccountSignedOutException) return@CoroutineExceptionHandler
                if (previous != null) return@CoroutineExceptionHandler previous.handleException(context, error)
                val thread = Thread.currentThread()
                thread.uncaughtExceptionHandler?.uncaughtException(thread, error)
            }
        )
    }

    /** Runs [block], or throws [AccountSignedOutException] if the account it would write for has gone. */
    suspend fun <T> write(block: suspend () -> T): T {
        val ticket = currentCoroutineContext()[Ticket]
        if (ticket != null && ticket.account == null) return block()
        if (!begin(ticket?.account)) throw AccountSignedOutException()
        try {
            return block()
        } finally {
            state.update { it.copy(writing = it.writing - 1) }
        }
    }

    /** For what is kept in memory or saved without waiting: gives null, without [block], if the account has gone. */
    fun <T : Any> writeNow(ticket: Ticket, block: () -> T?): T? {
        val account = ticket.account ?: return block()
        if (!begin(account)) return null
        try {
            return block()
        } finally {
            state.update { it.copy(writing = it.writing - 1) }
        }
    }

    private fun begin(account: Long?): Boolean {
        while (true) {
            val now = state.value
            if (!now.admits(account)) return false
            if (state.compareAndSet(now, now.copy(writing = now.writing + 1))) return true
        }
    }

    /**
     * [NonCancellable]: the sign-out cancels the pulls, and one of them may be what runs this. It must not count as
     * that pull either, as its ticket has ended.
     */
    suspend fun cleanUp(wipe: suspend () -> Unit) = withContext(NonCancellable + Ticket(null)) {
        state.update { it.copy(account = it.account + 1, cleanUps = it.cleanUps + 1) }
        try {
            state.first { it.writing == 0 }
            wipe()
        } finally {
            // Also those taken meanwhile: without a network the session can outlast the sign-out for a moment.
            state.update { it.copy(account = it.account + 1, cleanUps = it.cleanUps - 1) }
        }
    }
}
