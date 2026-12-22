package com.yaksh.nothingwidgets.data

/**
 * A stable 64-bit digest of a resolved [WidgetTheme], so "has the palette changed?" is one
 * `Long` comparison.
 *
 * Widget colours are baked into ints — and, for clock faces, the steps trail and the battery
 * cell, into bitmap pixels — at render time. Nothing repaints them when dark mode flips or
 * the wallpaper changes, so a dynamic theme goes stale. Hashing the *resolved* theme catches
 * every cause at once (style, accent, opacity, night mode, wallpaper) because they all end up
 * in the same ints; a fixed dark or light palette resolves identically across a night toggle,
 * so it rightly never reads as changed.
 *
 * The digest is persisted across process restarts, so it is an explicit mix rather than
 * `hashCode()`, whose stability nothing promises. Pure Kotlin: no Android calls, so it runs
 * under plain JVM unit tests.
 */
object ThemeFingerprint {

    /**
     * Bump when [WidgetTheme] gains or loses a field: every stored digest then mismatches
     * once, which costs a single repaint and is exactly what a changed palette shape needs.
     */
    private const val FORMAT = 1

    // 64-bit FNV offset basis and prime.
    private const val OFFSET = -3750763034362895579L // 0xcbf29ce484222325
    private const val PRIME = 1099511628211L          // 0x100000001b3

    fun of(theme: WidgetTheme): Long {
        var h = OFFSET
        h = mix(h, FORMAT)
        h = mix(h, theme.card)
        h = mix(h, theme.textPrimary)
        h = mix(h, theme.textSecondary)
        h = mix(h, theme.textDisabled)
        h = mix(h, theme.accent)
        h = mix(h, theme.urgent)
        h = mix(h, theme.track)
        h = mix(h, if (theme.isLightCard) 1 else 0)
        return h
    }

    /**
     * One whole field per step. XOR by a fixed state is injective in the value, and
     * multiplying by an odd prime is a bijection mod 2^64, so changing any single field —
     * with the rest held — is guaranteed to change the result, not merely likely to.
     */
    private fun mix(h: Long, value: Int): Long =
        (h xor (value.toLong() and 0xFFFFFFFFL)) * PRIME
}
