package com.nuvio.tv.data.remote.api

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/** Only the check of a key; scores are asked for through MdbListScoresRepository. */
interface MDBListApi {
    @GET("user")
    suspend fun getUser(
        @Query("apikey") apiKey: String
    ): Response<Unit>
}
