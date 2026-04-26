package com.yaksh.nothingwidgets.util

import kotlin.math.abs
import kotlin.math.roundToInt

object CompassMath {

    fun normalize(degrees: Float): Int {
        val normalized = ((degrees % 360f) + 360f) % 360f
        return normalized.roundToInt() % 360
    }

    fun shortCardinal(degrees: Int): String {
        return when (((degrees + 22) / 45) % 8) {
            0 -> "N"
            1 -> "NE"
            2 -> "E"
            3 -> "SE"
            4 -> "S"
            5 -> "SW"
            6 -> "W"
            else -> "NW"
        }
    }

    fun longCardinal(shortLabel: String): String {
        return when (shortLabel) {
            "N" -> "NORTH"
            "NE" -> "NORTH EAST"
            "E" -> "EAST"
            "SE" -> "SOUTH EAST"
            "S" -> "SOUTH"
            "SW" -> "SOUTH WEST"
            "W" -> "WEST"
            else -> "NORTH WEST"
        }
    }

    fun smooth(previous: Float, current: Float, alpha: Float): Float {
        val delta = (((current - previous) + 540f) % 360f) - 180f
        return ((previous + (delta * alpha)) + 360f) % 360f
    }

    fun delta(a: Float, b: Float): Float {
        return abs((((b - a) + 540f) % 360f) - 180f)
    }
}
