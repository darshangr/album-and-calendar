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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.math.roundToInt

data class WeatherSnapshot(
    val temperatureLabel: String,
    val conditionLabel: String,
    val locationName: String,
    val fetchedAtMillis: Long = System.currentTimeMillis(),
)

sealed interface WeatherResult {
    data class Success(val snapshot: WeatherSnapshot) : WeatherResult
    data class Failure(val reason: String) : WeatherResult
}

private class WeatherFetchException(message: String, cause: Throwable? = null) : IOException(message, cause)

object WeatherService {
    private const val TAG = "WeatherService"
    private const val DEVICE_LOCATION_TIMEOUT_MS = 6_000L
    private const val GEOCODER_TIMEOUT_MS = 4_000L

    // callTimeout bounds the whole request (DNS + connect + TLS + body); connect/read alone do not cover DNS.
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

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

    suspend fun fetchWeather(context: Context, cityQuery: String): WeatherResult = withContext(Dispatchers.IO) {
        val query = cityQuery.trim()
        try {
            val resolved = if (query.isNotEmpty()) {
                geocodeCity(query) ?: return@withContext WeatherResult.Failure(
                    "City \"$query\" not found — try e.g. \"Houston\" or \"Houston, TX\"",
                )
            } else {
                resolveAutoLocation(context) ?: return@withContext WeatherResult.Failure(
                    "Couldn't detect location — enter a city in Settings",
                )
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
            val current = httpGetJson(url).optJSONObject("current")
                ?: return@withContext WeatherResult.Failure("Weather service returned no current conditions")
            val temp = current.optDouble("temperature_2m", Double.NaN)
            if (temp.isNaN()) {
                return@withContext WeatherResult.Failure("Weather service returned no temperature")
            }

            WeatherResult.Success(
                WeatherSnapshot(
                    temperatureLabel = "${temp.roundToInt()}$unitSuffix",
                    conditionLabel = wmoCodeToLabel(current.optInt("weather_code", 0)),
                    locationName = resolvedName,
                ),
            )
        } catch (e: WeatherFetchException) {
            Log.w(TAG, "Weather fetch failed: ${e.message}", e.cause)
            WeatherResult.Failure(e.message ?: "Weather unavailable")
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.w(TAG, "Weather fetch failed", e)
            WeatherResult.Failure("Weather unavailable (${e.javaClass.simpleName})")
        }
    }

    private suspend fun resolveAutoLocation(context: Context): Triple<Double, Double, String>? {
        withTimeoutOrNull(DEVICE_LOCATION_TIMEOUT_MS) { locateFromDevice(context) }?.let { return it }
        runCatching { locateByIp() }
            .onFailure { Log.w(TAG, "IP geolocation failed: ${it.message}") }
            .getOrNull()
            ?.let { return it }
        return locateByTimezone()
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

        var bestLocation: Location? = null
        for (provider in providers) {
            val loc = runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull() ?: continue
            if (bestLocation == null || loc.time > bestLocation.time) {
                bestLocation = loc
            }
        }

        if (bestLocation == null) {
            val activeProvider = providers.firstOrNull { provider ->
                runCatching { locationManager.isProviderEnabled(provider) }.getOrDefault(false)
            }
            if (activeProvider != null) {
                bestLocation = withTimeoutOrNull(4_000L) {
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
    private suspend fun reverseGeocodeCity(context: Context, lat: Double, lon: Double): String {
        // Geocoder.getFromLocation blocks and ignores interruption, so it runs on a detached thread.
        val fromGeocoder = blockingWithTimeout(GEOCODER_TIMEOUT_MS) {
            if (!Geocoder.isPresent()) return@blockingWithTimeout null
            val first = Geocoder(context, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull()
            first?.locality ?: first?.subAdminArea ?: first?.adminArea
        }
        if (!fromGeocoder.isNullOrBlank()) return fromGeocoder

        return runCatching {
            val url = String.format(
                Locale.US,
                "https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=%.4f&longitude=%.4f&localityLanguage=en",
                lat,
                lon,
            )
            val json = httpGetJson(url)
            json.optString("city").takeIf { it.isNotBlank() }
                ?: json.optString("locality").takeIf { it.isNotBlank() }
                ?: json.optString("principalSubdivision")
        }.getOrDefault("")
    }

    private fun geocodeCity(query: String): Triple<Double, Double, String>? {
        // Open-Meteo matches on the place name only, so "Houston, TX" must be searched as "Houston".
        val namePart = query.substringBefore(',').trim().ifEmpty { query }
        val encoded = URLEncoder.encode(namePart, "UTF-8")
        // SECURITY-REVIEW: External HTTPS call to Open-Meteo geocoding with URL-encoded city query
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=10&language=en&format=json"
        val results = httpGetJson(url).optJSONArray("results") ?: return null
        if (results.length() == 0) return null

        val qualifier = query.substringAfter(',', "").trim().lowercase(Locale.US)
        val candidates = (0 until results.length()).mapNotNull { results.optJSONObject(it) }
        val best = candidates.firstOrNull { candidate ->
            qualifier.isNotEmpty() && listOf("admin1", "country", "country_code").any { key ->
                val value = candidate.optString(key).lowercase(Locale.US)
                value.isNotEmpty() && (value == qualifier || value.startsWith(qualifier) || US_STATE_CODES[qualifier] == value)
            }
        } ?: candidates.first()

        val lat = best.optDouble("latitude", Double.NaN)
        val lon = best.optDouble("longitude", Double.NaN)
        if (lat.isNaN() || lon.isNaN()) return null
        return Triple(lat, lon, best.optString("name", namePart))
    }

    private fun locateByIp(): Triple<Double, Double, String>? {
        runCatching {
            val json = httpGetJson("https://api.bigdatacloud.net/data/reverse-geocode-client?localityLanguage=en")
            val lat = json.optDouble("latitude", Double.NaN)
            val lon = json.optDouble("longitude", Double.NaN)
            val city = json.optString("city").ifBlank { json.optString("locality") }
            if (!lat.isNaN() && !lon.isNaN()) return Triple(lat, lon, city)
        }

        runCatching {
            val json = httpGetJson("https://get.geojs.io/v1/ip/geo.json")
            val lat = json.optString("latitude").toDoubleOrNull()
            val lon = json.optString("longitude").toDoubleOrNull()
            if (lat != null && lon != null) return Triple(lat, lon, json.optString("city", ""))
        }

        val json = httpGetJson("https://ipwho.is/")
        if (json.optBoolean("success", true)) {
            val lat = json.optDouble("latitude", Double.NaN)
            val lon = json.optDouble("longitude", Double.NaN)
            if (!lat.isNaN() && !lon.isNaN()) return Triple(lat, lon, json.optString("city", ""))
        }
        return null
    }

    private fun locateByTimezone(): Triple<Double, Double, String>? {
        val tzCity = ZoneId.systemDefault().id.substringAfterLast('/', "").replace('_', ' ').trim()
        if (tzCity.isEmpty() || tzCity.equals("UTC", ignoreCase = true) || tzCity.equals("GMT", ignoreCase = true)) {
            return null
        }
        return geocodeCity(tzCity)
    }

    private fun httpGetJson(url: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "FamilyHub-Display/1.0")
            .header("Accept", "application/json")
            .get()
            .build()
        val host = request.url.host
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw WeatherFetchException("$host returned HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                return runCatching { JSONObject(body) }.getOrElse {
                    throw WeatherFetchException("$host returned an unexpected response", it)
                }
            }
        } catch (e: WeatherFetchException) {
            throw e
        } catch (e: UnknownHostException) {
            throw WeatherFetchException("Can't reach $host — check Wi-Fi/DNS or ad-blocker", e)
        } catch (e: SSLException) {
            throw WeatherFetchException("Secure connection to $host failed — check date/time", e)
        } catch (e: InterruptedIOException) {
            throw WeatherFetchException("Timed out reaching $host", e)
        } catch (e: IOException) {
            throw WeatherFetchException("Network error reaching $host (${e.javaClass.simpleName})", e)
        }
    }

    private suspend fun <T> blockingWithTimeout(timeoutMs: Long, block: () -> T?): T? {
        val result = CompletableDeferred<T?>()
        Thread {
            result.complete(runCatching(block).getOrNull())
        }.apply {
            isDaemon = true
            name = "weather-geocoder"
        }.start()
        return withTimeoutOrNull(timeoutMs) { result.await() }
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

    private val US_STATE_CODES = mapOf(
        "al" to "alabama", "ak" to "alaska", "az" to "arizona", "ar" to "arkansas", "ca" to "california",
        "co" to "colorado", "ct" to "connecticut", "de" to "delaware", "fl" to "florida", "ga" to "georgia",
        "hi" to "hawaii", "id" to "idaho", "il" to "illinois", "in" to "indiana", "ia" to "iowa",
        "ks" to "kansas", "ky" to "kentucky", "la" to "louisiana", "me" to "maine", "md" to "maryland",
        "ma" to "massachusetts", "mi" to "michigan", "mn" to "minnesota", "ms" to "mississippi",
        "mo" to "missouri", "mt" to "montana", "ne" to "nebraska", "nv" to "nevada", "nh" to "new hampshire",
        "nj" to "new jersey", "nm" to "new mexico", "ny" to "new york", "nc" to "north carolina",
        "nd" to "north dakota", "oh" to "ohio", "ok" to "oklahoma", "or" to "oregon", "pa" to "pennsylvania",
        "ri" to "rhode island", "sc" to "south carolina", "sd" to "south dakota", "tn" to "tennessee",
        "tx" to "texas", "ut" to "utah", "vt" to "vermont", "va" to "virginia", "wa" to "washington",
        "wv" to "west virginia", "wi" to "wisconsin", "wy" to "wyoming",
    )
}
