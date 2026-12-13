package com.stillwood.focus.weather

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume

enum class Sky(val label: String, val emoji: String) {
    CLEAR("Clear", "☀️"), CLOUDY("Cloudy", "☁️"), FOG("Foggy", "🌫️"),
    RAIN("Rain", "🌧️"), SNOW("Snow", "❄️"), STORM("Storm", "⛈️"),
}

data class WeatherNow(val sky: Sky, val isDay: Boolean, val tempC: Double, val fetchedAt: Long) {
    val label get() = (if (!isDay && sky == Sky.CLEAR) "🌙 Clear night" else "${sky.emoji} ${sky.label}") + " · ${Math.round(tempC)}°"
}

/** Why there is no weather to show. */
enum class WeatherIssue { NO_PERMISSION, LOCATION_OFF, NO_FIX, NETWORK }

/**
 * Current conditions at the device's coarse location, from Open-Meteo (free, no account or key).
 * Coordinates are rounded to ~1 km before they leave the phone. Cached for 15 minutes (Open-Meteo updates "current" every 15).
 */
object Weather {
    private val _now = MutableStateFlow<WeatherNow?>(null)
    val now: StateFlow<WeatherNow?> = _now
    private val _issue = MutableStateFlow<WeatherIssue?>(null)
    val issue: StateFlow<WeatherIssue?> = _issue

    fun hasPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    suspend fun refresh(ctx: Context, force: Boolean = false) {
        val cached = _now.value
        if (!force && cached != null && System.currentTimeMillis() - cached.fetchedAt < 15 * 60_000L) return
        if (!hasPermission(ctx)) { _issue.value = WeatherIssue.NO_PERMISSION; _now.value = null; return }
        val lm = ctx.getSystemService(LocationManager::class.java)
        if (!LocationManagerCompat.isLocationEnabled(lm)) { _issue.value = WeatherIssue.LOCATION_OFF; _now.value = null; return }
        // A saved fix older than an hour may be from somewhere else: ask for a fresh one first.
        val saved = lastKnown(lm)
        val fresh = saved != null && System.currentTimeMillis() - saved.time < 60 * 60_000L
        val loc = (if (fresh) saved else currentFix(ctx, lm)) ?: saved
        if (loc == null) { _issue.value = WeatherIssue.NO_FIX; return }
        val w = withContext(Dispatchers.IO) { runCatching { fetch(loc.latitude, loc.longitude) }.getOrNull() }
        if (w == null) { _issue.value = WeatherIssue.NETWORK; return }
        _issue.value = null
        _now.value = w
    }

    @Suppress("MissingPermission") // checked in refresh()
    private fun lastKnown(lm: LocationManager): Location? =
        listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
            .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }

    @Suppress("MissingPermission")
    private suspend fun currentFix(ctx: Context, lm: LocationManager): Location? = withTimeoutOrNull(10_000L) {
        val provider = if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) LocationManager.NETWORK_PROVIDER
        else LocationManager.PASSIVE_PROVIDER
        suspendCancellableCoroutine<Location?> { cont ->
            try {
                LocationManagerCompat.getCurrentLocation(
                    lm, provider, null as androidx.core.os.CancellationSignal?, ContextCompat.getMainExecutor(ctx),
                    androidx.core.util.Consumer<Location?> { loc -> if (cont.isActive) cont.resume(loc) },
                )
            } catch (e: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private fun fetch(lat: Double, lon: Double): WeatherNow {
        val url = URL(
            String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f&current=temperature_2m,weather_code,is_day",
                lat, lon,
            )
        )
        val conn = (url.openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000 }
        try {
            val body = conn.inputStream.bufferedReader().readText()
            val cur = JSONObject(body).getJSONObject("current")
            return WeatherNow(skyFor(cur.getInt("weather_code")), cur.getInt("is_day") == 1, cur.getDouble("temperature_2m"), System.currentTimeMillis())
        } finally {
            conn.disconnect()
        }
    }

    /** WMO weather codes → our simplified skies. */
    private fun skyFor(code: Int) = when (code) {
        0, 1 -> Sky.CLEAR
        2, 3 -> Sky.CLOUDY
        45, 48 -> Sky.FOG
        in 51..67, in 80..82 -> Sky.RAIN
        in 71..77, 85, 86 -> Sky.SNOW
        in 95..99 -> Sky.STORM
        else -> Sky.CLOUDY
    }
}
