package com.example.videoalarm.ui.theme

import org.junit.Test
import org.junit.Assert.*
import kotlin.math.pow

class AppearanceTest {
    private fun ratio(a: Int, b: Int): Double {
        fun channel(n: Int): Double {
            val v = (n and 255) / 255.0
            return if (v <= .04045) v/12.92 else ((v + .055)/1.055).pow(2.4)
        }
        fun lum(c: Int) = .2126 * channel(c shr 16) + .7152 * channel(c shr 8) + .0722 * channel(c)
        return (maxOf(lum(a), lum(b)) + .05) / (minOf(lum(a), lum(b)) + .05)
    }

    @Test fun allSettingsRoundTripWithoutCollisions() {
        assertEquals(6, Palette.entries.size)
        for (p in Palette.entries) for (m in LightMode.entries) {
            assertEquals(Look(p,m), Look.from(p.key,m.key))
        }
    }

    @Test fun newOrUnknownPreferencesGetSoftDefaults() {
        assertEquals(Look(), Look.from(null, null))
        assertEquals(Look(), Look.from("removed", "removed"))
        assertEquals(Look(Palette.MINT), Look.from("mint", "removed"))
    }

    @Test fun modesOverrideSystemOnlyWhenExplicit() {
        for (system in listOf(true, false)) {
            assertEquals(system, Look().dark(system))
            assertTrue(Look(mode = LightMode.DARK).dark(system))
            assertFalse(Look(mode = LightMode.LIGHT).dark(system))
        }
    }

    @Test fun lightAndDarkTextContrastForAllColors() {
        for (p in Palette.entries) for (dark in listOf(false,true)) {
            val t = Tones(p, dark)
            with(t) {
                for ((fg,bg) in listOf(text to panel, text to hero, text to tint, onPrimary to primary,
                    muted to background, muted to panel, primary to panel, primary to background,
                    primary to soft, text to background)) {
                    val score = ratio(fg, bg)
                    assertTrue("$p dark=$dark, fg=$fg bg=$bg contrast=$score", score >= 4.5)
                }
            }
        }
    }
}
