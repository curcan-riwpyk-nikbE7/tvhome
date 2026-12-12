package dev.tvhome

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Weather through Open-Meteo: no API key, only the city name and its coordinates
 * leave the device.
 *
 * The snow correction below is adapted from the weather addon of
 * Gathin23/cleanyourtv (MIT, © 2026 Gathin) — see THIRD-PARTY-NOTICES.md.
 */
object WeatherClient {

    private const val TIMEOUT_MS = 8000

    data class Place(val name: String, val latitude: Double, val longitude: Double)

    data class Report(val place: Place, val tempC: Double, val code: Int, val isDay: Boolean)

    /** Blocking: call from a background thread. Returns null when nothing resolved. */
    fun fetch(cityName: String): Report? {
        val place = geocode(cityName) ?: return null
        val url = "https://api.open-meteo.com/v1/forecast?" +
            String.format(Locale.ROOT, "latitude=%.4f&longitude=%.4f", place.latitude, place.longitude) +
            "&models=icon_seamless" +
            "&current=temperature_2m,relative_humidity_2m,weather_code,is_day" +
            "&timezone=auto"
        val current = get(url).optJSONObject("current") ?: return null
        val temp = current.optDouble("temperature_2m", Double.NaN)
        if (temp.isNaN()) return null
        val humidity = current.optDouble("relative_humidity_2m", 100.0)
        val code = snowIfCold(current.optInt("weather_code", 0), temp, humidity)
        return Report(place, temp, code, current.optInt("is_day", 1) == 1)
    }

    private fun geocode(name: String): Place? {
        val query = URLEncoder.encode(name.trim(), "UTF-8")
        val reply = runCatching {
            get("https://geocoding-api.open-meteo.com/v1/search?count=1&format=json&name=$query&language=ru")
        }.getOrNull() ?: return null
        val results = reply.optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val first = results.optJSONObject(0) ?: return null
        return Place(
            name = first.optString("name").ifBlank { name },
            latitude = first.optDouble("latitude", 0.0),
            longitude = first.optDouble("longitude", 0.0),
        )
    }

    /**
     * Models type precipitation by air temperature, so around freezing they call
     * rain what falls as snow. The wet bulb temperature (Stull, 2011) decides better.
     */
    fun snowIfCold(code: Int, tempC: Double, humidity: Double): Int {
        if (wetBulb(tempC, humidity) > 1.0) return code
        return when (code) {
            51, 53, 61, 80 -> 71
            55, 63, 81 -> 73
            65, 82 -> 75
            else -> code
        }
    }

    fun wetBulb(t: Double, rh: Double): Double {
        val term = t * Math.atan(0.151977 * Math.sqrt(rh + 8.313659))
        return term + Math.atan(t + rh) - Math.atan(rh - 1.676331) +
            0.00391838 * Math.pow(rh, 1.5) * Math.atan(0.023101 * rh) - 4.686035
    }

    private fun get(url: String): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        try {
            connection.inputStream.use { input ->
                return JSONObject(input.readBytes().toString(Charsets.UTF_8))
            }
        } finally {
            connection.disconnect()
        }
    }

    /** Whole degrees with a degree sign, e.g. "-5°". */
    fun format(celsius: Double): String = String.format(Locale.ROOT, "%.0f°", celsius)
}
