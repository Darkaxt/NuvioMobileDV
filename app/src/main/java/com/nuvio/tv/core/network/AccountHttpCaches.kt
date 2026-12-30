package com.nuvio.tv.core.network

import com.nuvio.tv.data.local.AccountStores
import java.io.File
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Cache
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * The disk caches of the HTTP clients hold addresses, and those of addons can hold keys: a sign-out empties them, and
 * the cookies of the extensions. A call made before it stores nothing after it, however long it had to wait its turn.
 */
internal object AccountHttpCaches {
    private val generation = AtomicInteger()
    private val madeIn: MutableMap<Call, Int> = Collections.synchronizedMap(WeakHashMap())
    private val opened = mutableMapOf<File, Cache>()

    /** Opens one of [AccountStores.httpCaches]. */
    @Synchronized
    fun open(cacheDir: File, name: String, maxSize: Long): Cache {
        require(name in AccountStores.httpCaches)
        val directory = File(cacheDir, name)
        return opened.getOrPut(directory) { Cache(directory, maxSize) }
    }

    /** For a client with one of these caches or [ExtensionCookies], before its other interceptors. */
    fun guard(client: OkHttpClient.Builder): OkHttpClient.Builder = client
        .eventListenerFactory { call ->
            madeIn[call] = generation.get()
            EventListener.NONE
        }
        .addInterceptor(afterStoring)
        .addNetworkInterceptor(beforeStoring)

    private fun generationOf(chain: Interceptor.Chain): Int = madeIn[chain.call()] ?: generation.get()

    private val beforeStoring = Interceptor { chain ->
        val made = generationOf(chain)
        val response = chain.proceed(chain.request())
        if (made == generation.get()) response
        else response.newBuilder().header("Cache-Control", "no-store").removeHeader("Set-Cookie").build()
    }

    /** The sign-out can also fall between the look above and the storing, which is over or has begun by now. */
    private val afterStoring = Interceptor { chain ->
        val made = generationOf(chain)
        chain.proceed(chain.request()).also { if (made != generation.get()) evict() }
    }

    /** Reads and deletes files: not on the main thread. Also deletes the caches that nobody has opened yet. */
    fun clear(cacheDir: File) {
        generation.incrementAndGet()
        synchronized(this) {
            AccountStores.httpCaches.map { File(cacheDir, it) }.filter { it !in opened }.forEach { it.deleteRecursively() }
        }
        // What was asked meanwhile was still asked for the old account.
        try {
            evict()
        } finally {
            generation.incrementAndGet()
        }
    }

    @Synchronized
    private fun evict() {
        ExtensionCookies.clear()
        // One that fails does not keep the others.
        opened.values.mapNotNull { runCatching { it.evictAll() }.exceptionOrNull() }.firstOrNull()?.let { throw it }
    }
}
