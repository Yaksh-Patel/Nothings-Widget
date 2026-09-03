package com.yaksh.nothingwidgets.util

import com.yaksh.nothingwidgets.R

/**
 * WMO weather interpretation codes, collapsed to the handful of states a widget can
 * usefully draw.
 *
 * Open-Meteo returns the full WMO table (0-99). Drawing 28 distinct icons at 26dp would be
 * illegible, so codes are grouped by what they mean to someone glancing at a home screen:
 * do I need a coat, an umbrella, or neither.
 */
enum class WeatherCondition(val iconRes: Int, val labelRes: Int) {
    CLEAR(R.drawable.ic_weather_clear, R.string.weather_clear),
    PARTLY_CLOUDY(R.drawable.ic_weather_partly_cloudy, R.string.weather_partly_cloudy),
    CLOUDY(R.drawable.ic_weather_cloudy, R.string.weather_cloudy),
    FOG(R.drawable.ic_weather_fog, R.string.weather_fog),
    DRIZZLE(R.drawable.ic_weather_rain, R.string.weather_drizzle),
    RAIN(R.drawable.ic_weather_rain, R.string.weather_rain),
    SNOW(R.drawable.ic_weather_snow, R.string.weather_snow),
    THUNDERSTORM(R.drawable.ic_weather_thunder, R.string.weather_thunderstorm),
    UNKNOWN(R.drawable.ic_weather_cloudy, R.string.weather_unknown);

    companion object {
        fun fromWmoCode(code: Int): WeatherCondition = when (code) {
            0 -> CLEAR
            1, 2 -> PARTLY_CLOUDY
            3 -> CLOUDY
            45, 48 -> FOG
            51, 53, 55, 56, 57 -> DRIZZLE
            61, 63, 65, 66, 67, 80, 81, 82 -> RAIN
            71, 73, 75, 77, 85, 86 -> SNOW
            95, 96, 99 -> THUNDERSTORM
            else -> UNKNOWN
        }
    }
}
