package com.lankyjames.underscore.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import kotlin.math.roundToInt

/** A place chosen in Settings (from Open-Meteo's geocoding search). */
@Serializable
data class WeatherPlace(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val admin1: String? = null,
    val country: String? = null,
    @SerialName("country_code") val countryCode: String? = null,
) {
    /** "Springfield, Missouri, United States". */
    val label: String get() = listOfNotNull(name, admin1, country).distinct().joinToString(", ")
}

data class WeatherNow(
    val temperature: Int,
    val high: Int?,
    val low: Int?,
    val unit: String,
    val description: String,
    val isDay: Boolean,
    val place: WeatherPlace,
)

/**
 * Open-Meteo (no API key; free tier is for non-commercial use, CC BY 4.0, so screens showing
 * the data credit "Weather data by Open-Meteo.com"). Parameters checked against the docs and
 * a live response on 2026-11-27. The location only ever comes from the user's own search.
 */
class OpenMeteo(private val http: OkHttpClient) {

    suspend fun search(query: String): List<WeatherPlace> = withContext(Dispatchers.IO) {
        if (query.trim().length < 2) return@withContext emptyList()
        val url = "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("name", query.trim())
            .addQueryParameter("count", "8")
            .addQueryParameter("language", "en")
            .addQueryParameter("format", "json")
            .build()
        // No match: the response simply has no "results" key.
        get<GeocodingResponse>(url.toString()).results
    }

    suspend fun current(place: WeatherPlace, fahrenheit: Boolean): WeatherNow = withContext(Dispatchers.IO) {
        val url = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", place.latitude.toString())
            .addQueryParameter("longitude", place.longitude.toString())
            .addQueryParameter("current", "temperature_2m,weather_code,is_day")
            .addQueryParameter("daily", "temperature_2m_max,temperature_2m_min")
            .addQueryParameter("forecast_days", "1")
            .addQueryParameter("timezone", "auto")
            .apply { if (fahrenheit) addQueryParameter("temperature_unit", "fahrenheit") }
            .build()
        val body = get<ForecastResponse>(url.toString())
        val now = body.current ?: throw IOException("Open-Meteo returned no current conditions")
        WeatherNow(
            temperature = now.temperature.roundToInt(),
            high = body.daily?.max?.firstOrNull()?.roundToInt(),
            low = body.daily?.min?.firstOrNull()?.roundToInt(),
            unit = if (fahrenheit) "°F" else "°C",
            description = describe(now.weatherCode),
            isDay = now.isDay == 1,
            place = place,
        )
    }

    private inline fun <reified T> get(url: String): T {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        http.newCall(request).execute().use { resp ->
            val text = resp.body.string()
            if (!resp.isSuccessful) throw IOException("Open-Meteo HTTP ${resp.code}")
            return json.decodeFromString<T>(text)
        }
    }

    @Serializable
    private data class GeocodingResponse(val results: List<WeatherPlace> = emptyList())

    @Serializable
    private data class ForecastResponse(val current: Current? = null, val daily: Daily? = null)

    @Serializable
    private data class Current(
        @SerialName("temperature_2m") val temperature: Double,
        @SerialName("weather_code") val weatherCode: Int,
        @SerialName("is_day") val isDay: Int = 1,
    )

    @Serializable
    private data class Daily(
        @SerialName("temperature_2m_max") val max: List<Double> = emptyList(),
        @SerialName("temperature_2m_min") val min: List<Double> = emptyList(),
    )

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** WMO weather codes as Open-Meteo documents them, shortened for a TV header. */
        fun describe(code: Int): String = when (code) {
            0 -> "Clear"
            1 -> "Mainly clear"
            2 -> "Partly cloudy"
            3 -> "Overcast"
            45, 48 -> "Fog"
            51, 53, 55 -> "Drizzle"
            56, 57 -> "Freezing drizzle"
            61 -> "Light rain"
            63 -> "Rain"
            65 -> "Heavy rain"
            66, 67 -> "Freezing rain"
            71 -> "Light snow"
            73 -> "Snow"
            75 -> "Heavy snow"
            77 -> "Snow grains"
            80, 81 -> "Showers"
            82 -> "Heavy showers"
            85, 86 -> "Snow showers"
            95, 97 -> "Thunderstorm"
            96, 99 -> "Thunderstorm, hail"
            else -> "—"
        }
    }
}
