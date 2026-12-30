package com.nuvio.tv.data.mdblist

import java.net.URLEncoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

sealed interface MdbListRatingsCredential {
    data class ApiKey(val value: String) : MdbListRatingsCredential {
        override fun toString(): String = "ApiKey()"
    }

    data class Account(val scope: MdbListAuthScope) : MdbListRatingsCredential
}

class MdbListRatingsClient(
    private val accountApi: MdbListApiClient,
    private val authStore: MdbListAuthStore,
    /** Sends a question with a key of its own. */
    private val post: suspend (String, String) -> MdbListHttpResponse
) {
    fun credential(apiKey: String): MdbListRatingsCredential? {
        apiKey.trim().takeIf { it.isNotEmpty() }?.let { return MdbListRatingsCredential.ApiKey(it) }
        val state = authStore.state.value
        return if (state.isAuthenticated) MdbListRatingsCredential.Account(state.scope) else null
    }

    fun checkCredential(credential: MdbListRatingsCredential) {
        if (credential is MdbListRatingsCredential.Account) authStore.checkScope(credential.scope)
    }

    suspend fun postMediaBatch(
        mediaType: String,
        ids: List<String>,
        credential: MdbListRatingsCredential,
        idProvider: String = "imdb"
    ): MdbListHttpResponse {
        val body = buildJsonObject {
            put("ids", JsonArray(ids.map(::JsonPrimitive)))
            put("append_to_response", buildJsonArray { add("keyword") })
        }.toString()
        return when (credential) {
            is MdbListRatingsCredential.ApiKey -> post(
                "https://api.mdblist.com/$idProvider/$mediaType/?apikey=${URLEncoder.encode(credential.value, "UTF-8")}",
                body
            )
            is MdbListRatingsCredential.Account -> accountApi.post(
                "/$idProvider/$mediaType/",
                body = body,
                scope = credential.scope
            )
        }
    }
}
