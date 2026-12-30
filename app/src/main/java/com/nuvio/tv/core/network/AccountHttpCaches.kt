package com.nuvio.tv.core.network

import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/** The disk caches of the HTTP clients hold addresses, and those of addons can hold keys: a sign-out empties them. */
internal object AccountHttpCaches {
    private val generation = AtomicInteger()

    /** A network interceptor: the answer to a request from before the sign-out is not stored after it. */
    val interceptor = Interceptor { chain ->
        val asked = generation.get()
        val response = chain.proceed(chain.request())
        if (asked == generation.get()) response
        else response.newBuilder().header("Cache-Control", "no-store").build()
    }

    private val opened = java.util.concurrent.ConcurrentHashMap<java.io.File, okhttp3.Cache>()

    fun open(cacheDir: java.io.File, name: String, maxSize: Long): okhttp3.Cache =
        opened.getOrPut(java.io.File(cacheDir, name)) { okhttp3.Cache(java.io.File(cacheDir, name), maxSize) }

    fun guard(client: OkHttpClient.Builder): OkHttpClient.Builder = client.addNetworkInterceptor(interceptor)

    fun clear() {
        generation.incrementAndGet()
        opened.values.forEach { it.evictAll() }
    }

    /** Reads and deletes files: not on the main thread. */
    fun clear(vararg clients: OkHttpClient) {
        generation.incrementAndGet()
        clients.mapNotNull { it.cache }.forEach { it.evictAll() }
    }
}
