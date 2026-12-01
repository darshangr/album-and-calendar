package com.familyhub.display.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class WeatherSnapshot(
    val temperatureLabel: String,
    val conditionLabel: String,
    val locationName: String,
    val fetchedAtMillis: Long = System.currentTimeMillis(),
)

object WeatherService {
    private const val CACHE_TTL_MS = 30 * 60 * 1000L

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedKey: String? = null

    @Volatile
    private var cachedSnapshot: WeatherSnapshot? = null

    suspend fun getWeather(cityQuery: String): WeatherSnapshot? = withContext(Dispatchers.IO) {
        val normalizedQuery = cityQuery.trim()
        val now = System.currentTimeMillis()
        val existing = cachedSnapshot
        if (existing != null && cachedKey == normalizedQuery && (now - existing.fetchedAtMillis) < CACHE_TTL_MS) {
            return@withContext existing
        }

        runCatching {
            val (lat, lon, resolvedName) = if (normalizedQuery.isNotEmpty()) {
                geocodeCity(normalizedQuery) ?: return@runCatching null
            } else {
                locateByIp() ?: return@runCatching null
            }

            val useFahrenheit = Locale.getDefault().country.uppercase() in setOf("US", "LR", "MM")
            val unitParam = if (useFahrenheit) "fahrenheit" else "celsius"
            val unitSuffix = if (useFahrenheit) "°F" else "°C"

            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code" +
                "&temperature_unit=$unitParam"

            val json = httpGetJson(url) ?: return@runCatching null
            val current = json.optJSONObject("current") ?: return@runCatching null
            val temp = current.optDouble("temperature_2m", Double.NaN)
            if (temp.isNaN()) return@runCatching null
            val code = current.optInt("weather_code", 0)

            WeatherSnapshot(
                temperatureLabel = "${temp.roundToInt()}$unitSuffix",
                conditionLabel = wmoCodeToLabel(code),
                locationName = resolvedName,
            ).also {
                cachedKey = normalizedQuery
                cachedSnapshot = it
            }
        }.getOrNull()
    }

    private fun geocodeCity(query: String): Triple<Double, Double, String>? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        // SECURITY-REVIEW: External HTTPS call to Open-Meteo geocoding with URL-encoded city query
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=en&format=json"
        val json = httpGetJson(url) ?: return null
        val results = json.optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val first = results.optJSONObject(0) ?: return null
        val lat = first.optDouble("latitude", Double.NaN)
        val lon = first.optDouble("longitude", Double.NaN)
        if (lat.isNaN() || lon.isNaN()) return null
        val name = first.optString("name", query)
        return Triple(lat, lon, name)
    }

    private fun locateByIp(): Triple<Double, Double, String>? {
        val json = httpGetJson("https://ipwho.is/") ?: return null
        if (!json.optBoolean("success", true)) return null
        val lat = json.optDouble("latitude", Double.NaN)
        val lon = json.optDouble("longitude", Double.NaN)
        if (lat.isNaN() || lon.isNaN()) return null
        val city = json.optString("city", "")
        return Triple(lat, lon, city)
    }

    private fun httpGetJson(url: String): JSONObject? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "FamilyHub-Display/1.0")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            return JSONObject(body)
        }
    }

    private fun wmoCodeToLabel(code: Int): String = when (code) {
        0 -> "Clear"
        1, 2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        51, 53, 55, 56, 57 -> "Drizzle"
        61, 63, 65, 66, 67, 80, 81, 82 -> "Rain"
        71, 73, 75, 77, 85, 86 -> "Snow"
        95, 96, 99 -> "Thunderstorm"
        else -> "Fair"
    }
}
