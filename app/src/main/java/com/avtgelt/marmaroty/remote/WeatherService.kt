package com.avtgelt.marmaroty.remote

import retrofit2.http.GET
import retrofit2.http.Query

interface WeatherService {
    @GET("/")
    suspend fun getWeather(@Query("city") city: String, @Query("format") format: String): WeatherResponse
}

data class WeatherResponse(
    val current_condition: List<CurrentCondition>
)

data class CurrentCondition(
    val temp_C: String
)
