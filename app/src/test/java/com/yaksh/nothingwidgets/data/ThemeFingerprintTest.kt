package com.yaksh.nothingwidgets.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ThemeFingerprintTest {

    private val base = WidgetTheme(
        card = 0xFF111111.toInt(),
        textPrimary = 0xFFFFFFFF.toInt(),
        textSecondary = 0x99FFFFFF.toInt(),
        textDisabled = 0x66FFFFFF.toInt(),
        accent = 0xFFFFFFFF.toInt(),
        urgent = 0xFFD71921.toInt(),
        track = 0xFF2A2A2A.toInt(),
        isLightCard = false
    )

    private fun fp(theme: WidgetTheme) = ThemeFingerprint.of(theme)

    @Test
    fun equalThemesHaveEqualFingerprints() {
        assertEquals(fp(base), fp(base.copy()))
    }

    @Test
    fun isPinnedToAFixedValue() {
        // Persisted across process restarts, so the value itself must never drift. If this
        // fails after an intentional change to the mix, bump ThemeFingerprint.FORMAT too.
        assertEquals(0x4267DFEDA047F65CL, fp(base))
    }

    @Test
    fun cardAlphaAloneChangesIt() {
        assertNotEquals(fp(base), fp(base.copy(card = 0x80111111.toInt())))
    }

    @Test
    fun eachColourFieldChangesIt() {
        val variants = listOf(
            base.copy(card = 0xFFF5F5F5.toInt()),
            base.copy(textPrimary = 0xFF000000.toInt()),
            base.copy(textSecondary = 0xFF666666.toInt()),
            base.copy(textDisabled = 0xFF999999.toInt()),
            base.copy(accent = 0xFF35C759.toInt()),
            base.copy(urgent = 0xFFFF0000.toInt()),
            base.copy(track = 0xFFD6D6D6.toInt()),
        )
        variants.forEach { assertNotEquals(it.toString(), fp(base), fp(it)) }
    }

    @Test
    fun lightCardFlagAloneChangesIt() {
        assertNotEquals(fp(base), fp(base.copy(isLightCard = true)))
    }

    @Test
    fun fieldsAreNotInterchangeable() {
        // Swapping two values between fields must read as a change, not cancel out.
        val swapped = base.copy(card = base.track, track = base.card)
        assertNotEquals(fp(base), fp(swapped))
    }

    @Test
    fun allVariantsAreDistinct() {
        val themes = listOf(
            base,
            base.copy(card = 0x00111111),
            base.copy(accent = 0xFFD71921.toInt()),
            base.copy(isLightCard = true),
            base.copy(textSecondary = 0xFF9A9A9A.toInt()),
        )
        assertEquals(themes.size, themes.map(::fp).toSet().size)
    }
}
