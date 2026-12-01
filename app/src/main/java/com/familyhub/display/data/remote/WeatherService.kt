package com.familyhub.display.data.remote

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.roundToInt

data class WeatherSnapshot(
    val temperatureLabel: String,
    val conditionLabel: String,
    val locationName: String,
    val fetchedAtMillis: Long = System.currentTimeMillis(),
)

object WeatherService {
    private const val TAG = "WeatherService"
    private const val CACHE_TTL_MS = 30 * 60 * 1000L

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedKey: String? = null

    @Volatile
    private var cachedSnapshot: WeatherSnapshot? = null

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    suspend fun getWeather(context: Context, cityQuery: String): WeatherSnapshot? = withContext(Dispatchers.IO) {
        val normalizedQuery = cityQuery.trim()
        val hasPerm = hasLocationPermission(context)
        val cacheKey = "$normalizedQuery|perm=$hasPerm"
        val now = System.currentTimeMillis()
        val existing = cachedSnapshot
        if (existing != null && cachedKey == cacheKey && (now - existing.fetchedAtMillis) < CACHE_TTL_MS) {
            return@withContext existing
        }

        runCatching {
            val resolved: Triple<Double, Double, String> = if (normalizedQuery.isNotEmpty()) {
                geocodeCity(normalizedQuery) ?: return@runCatching null
            } else {
                locateFromDevice(context)
                    ?: locateByIp()
                    ?: locateByTimezone()
                    ?: return@runCatching null
            }
            val (lat, lon, resolvedName) = resolved

            val useFahrenheit = Locale.getDefault().country.uppercase() in setOf("US", "LR", "MM")
            val unitParam = if (useFahrenheit) "fahrenheit" else "celsius"
            val unitSuffix = if (useFahrenheit) "°F" else "°C"

            val url = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code&temperature_unit=%s",
                lat,
                lon,
                unitParam,
            )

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
                cachedKey = cacheKey
                cachedSnapshot = it
            }
        }.onFailure { e ->
            Log.w(TAG, "Failed to fetch weather", e)
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private suspend fun locateFromDevice(context: Context): Triple<Double, Double, String>? {
        if (!hasLocationPermission(context)) return null
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null

        val providers = listOf(
            LocationManager.FUSED_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )

        // 1. Check cached last-known locations across all providers first
        var bestLocation: Location? = null
        for (provider in providers) {
            val loc = runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (bestLocation == null || loc.time > bestLocation.time) {
                bestLocation = loc
            }
        }

        // 2. If no last-known location is available, request a fresh fix with a 5s timeout
        if (bestLocation == null) {
            val activeProvider = providers.firstOrNull { provider ->
                runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
            }
            if (activeProvider != null) {
                bestLocation = withTimeoutOrNull(5_000L) {
                    requestCurrentLocation(context, locationManager, activeProvider)
                }
            }
        }

        val loc = bestLocation ?: return null
        val city = reverseGeocodeCity(context, loc.latitude, loc.longitude)
        return Triple(loc.latitude, loc.longitude, city)
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestCurrentLocation(
        context: Context,
        locationManager: LocationManager,
        provider: String,
    ): Location? = suspendCancellableCoroutine { cont ->
        val signal = CancellationSignal()
        cont.invokeOnCancellation { signal.cancel() }
        runCatching {
            LocationManagerCompat.getCurrentLocation(
                locationManager,
                provider,
                signal,
                ContextCompat.getMainExecutor(context),
            ) { location ->
                if (cont.isActive) cont.resume(location)
            }
        }.onFailure {
            if (cont.isActive) cont.resume(null)
        }
    }

    @Suppress("DEPRECATION")
    private fun reverseGeocodeCity(context: Context, lat: Double, lon: Double): String {
        val fromGeocoder = runCatching {
            if (Geocoder.isPresent()) {
                val addresses = Geocoder(context, Locale.getDefault()).getFromLocation(lat, lon, 1)
                val first = addresses?.firstOrNull()
                first?.locality ?: first?.subAdminArea ?: first?.adminArea
            } else {
                null
            }
        }.getOrNull()

        if (!fromGeocoder.isNullOrBlank()) return fromGeocoder

        return runCatching {
            val url = String.format(
                Locale.US,
                "https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=%.4f&longitude=%.4f&localityLanguage=en",
                lat,
                lon,
            )
            val json = httpGetJson(url)
            json?.optString("city")?.takeIf { it.isNotBlank() }
                ?: json?.optString("locality")?.takeIf { it.isNotBlank() }
                ?: json?.optString("principalSubdivision").orEmpty()
        }.getOrDefault("")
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
        // Provider 1: BigDataCloud client geolocation
        runCatching {
            val json = httpGetJson("https://api.bigdatacloud.net/data/reverse-geocode-client?localityLanguage=en")
            if (json != null) {
                val lat = json.optDouble("latitude", Double.NaN)
                val lon = json.optDouble("longitude", Double.NaN)
                val city = json.optString("city").ifBlank { json.optString("locality") }
                if (!lat.isNaN() && !lon.isNaN()) return Triple(lat, lon, city)
            }
        }

        // Provider 2: GeoJS
        runCatching {
            val json = httpGetJson("https://get.geojs.io/v1/ip/geo.json")
            if (json != null) {
                val lat = json.optString("latitude").toDoubleOrNull()
                val lon = json.optString("longitude").toDoubleOrNull()
                val city = json.optString("city", "")
                if (lat != null && lon != null) return Triple(lat, lon, city)
            }
        }

        // Provider 3: ipwho.is
        runCatching {
            val json = httpGetJson("https://ipwho.is/")
            if (json != null && json.optBoolean("success", true)) {
                val lat = json.optDouble("latitude", Double.NaN)
                val lon = json.optDouble("longitude", Double.NaN)
                val city = json.optString("city", "")
                if (!lat.isNaN() && !lon.isNaN()) return Triple(lat, lon, city)
            }
        }

        return null
    }

    private fun locateByTimezone(): Triple<Double, Double, String>? {
        val tzId = ZoneId.systemDefault().id
        val tzCity = tzId.substringAfterLast('/', "").replace('_', ' ').trim()
        if (tzCity.isEmpty() || tzCity.equals("UTC", ignoreCase = true) || tzCity.equals("GMT", ignoreCase = true)) {
            return null
        }
        return geocodeCity(tzCity)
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
