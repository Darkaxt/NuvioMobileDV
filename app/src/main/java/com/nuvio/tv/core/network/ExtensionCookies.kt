package com.nuvio.tv.core.network

import java.util.concurrent.ConcurrentHashMap
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * The cookies of the HTTP requests of CloudStream extensions. The player shares them, as the cookies obtained while
 * looking for streams (such as session tokens) can be needed for playback. They go with the account.
 */
internal object ExtensionCookies : CookieJar {
    private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val hostCookies = store[url.host] ?: return emptyList()
        synchronized(hostCookies) {
            return hostCookies.filter { cookie ->
                cookie.expiresAt > System.currentTimeMillis()
            }
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val hostCookies = store.getOrPut(url.host) { mutableListOf() }
        synchronized(hostCookies) {
            cookies.forEach { newCookie ->
                hostCookies.removeAll { it.name == newCookie.name }
                hostCookies.add(newCookie)
            }
        }
    }

    fun clear() = store.clear()
}
