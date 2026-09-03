package com.yaksh.nothingwidgets.util

import android.content.Context
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

data class WeatherReading(
    val temperatureC: Double,
    val highC: Double,
    val lowC: Double,
    val wmoCode: Int,
    val isFahrenheit: Boolean
)

/**
 * Fetches current conditions from Open-Meteo.
 *
 * Open-Meteo needs no API key and no account, which is what makes a keyless weather widget
 * possible at all. The request is hand-rolled over [HttpURLConnection] and parsed with
 * [JSONObject], both of which are in the platform — pulling in Retrofit or OkHttp for one
 * GET would cost more than the entire rest of this app.
 *
 * **Blocks. Background threads only.**
 */
object WeatherFetcher {

    private const val ENDPOINT = "https://api.open-meteo.com/v1/forecast"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 10_000

    /**
     * Countries that use Fahrenheit day to day. Open-Meteo can convert server-side, which
     * avoids rounding twice.
     */
    private val FAHRENHEIT_COUNTRIES = setOf("US", "LR", "MM", "BS", "BZ", "KY", "PW", "FM", "MH")

    fun usesFahrenheit(): Boolean =
        Locale.getDefault().country.uppercase(Locale.ROOT) in FAHRENHEIT_COUNTRIES

    /** Returns null on any network or parse failure; the caller keeps showing its cache. */
    fun fetch(context: Context, at: Coordinates): WeatherReading? {
        val fahrenheit = usesFahrenheit()
        val url = buildString {
            append(ENDPOINT)
            append("?latitude=").append(String.format(Locale.US, "%.4f", at.latitude))
            append("&longitude=").append(String.format(Locale.US, "%.4f", at.longitude))
            append("&current=temperature_2m,weather_code")
            append("&daily=temperature_2m_max,temperature_2m_min")
            append("&timezone=auto&forecast_days=1")
            if (fahrenheit) append("&temperature_unit=fahrenheit")
        }

        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpsURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }

            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null

            val body = connection.inputStream.bufferedReader().use { it.readText() }
            parse(body, fahrenheit)
        } catch (_: IOException) {
            null
        } catch (_: Exception) {
            // JSONException, malformed URL, TLS failures — all mean "no reading this time".
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun parse(body: String, fahrenheit: Boolean): WeatherReading? {
        val root = JSONObject(body)
        val current = root.optJSONObject("current") ?: return null
        val daily = root.optJSONObject("daily") ?: return null

        val temperature = current.optDouble("temperature_2m", Double.NaN)
        if (temperature.isNaN()) return null

        val highs = daily.optJSONArray("temperature_2m_max")
        val lows = daily.optJSONArray("temperature_2m_min")
        val high = highs?.optDouble(0, Double.NaN) ?: Double.NaN
        val low = lows?.optDouble(0, Double.NaN) ?: Double.NaN

        return WeatherReading(
            temperatureC = temperature,
            // Fall back to the current reading rather than showing a blank range.
            highC = if (high.isNaN()) temperature else high,
            lowC = if (low.isNaN()) temperature else low,
            wmoCode = current.optInt("weather_code", -1),
            isFahrenheit = fahrenheit
        )
    }
}
