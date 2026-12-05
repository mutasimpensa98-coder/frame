package com.frameglass.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The "Glow" switch: where the halo of the accent is drawn at all. */
class GlowRulesTest {
    @Test
    fun theGlowIsOnOnlyWhereTheSwitchAndThePhoneAndTheThemeAllow() {
        assertEquals(1f, GlowRules.strength(enabled = true, light = false, degraded = false), 0f)
        // The owner turned it off.
        assertEquals(0f, GlowRules.strength(enabled = false, light = false, degraded = false), 0f)
        // Power saving, Remove Animations or heat (brief 7.9).
        assertEquals(0f, GlowRules.strength(enabled = true, light = false, degraded = true), 0f)
        // A light theme: a halo of a dark accent would be a smudge.
        assertEquals(0f, GlowRules.strength(enabled = true, light = true, degraded = false), 0f)
        assertEquals(0f, GlowRules.strength(enabled = false, light = true, degraded = true), 0f)
    }

    @Test
    fun theGlowIsSoftAndNeverAsStrongAsTheElementItSurrounds() {
        assertTrue(GlowRules.RimAlpha < 1f && GlowRules.HaloAlpha < 1f)
        assertTrue(GlowRules.RimAlpha > 0f && GlowRules.HaloAlpha > 0f)
    }
}
