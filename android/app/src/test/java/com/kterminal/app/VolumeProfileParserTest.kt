package com.kterminal.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeProfileParserTest {

    @Test
    fun parseOkProfileKeepsRatiosAndPoc() {
        val raw = """
            {"ok":true,"bin_count":2,"price_low":100.0,"price_high":200.0,
             "poc_price":195.0,"poc_index":1,"total_volume":110.0,
             "bins":[
               {"index":0,"price_low":100.0,"price_high":150.0,"price_mid":125.0,"volume":10.0,"ratio":0.1},
               {"index":1,"price_low":150.0,"price_high":200.0,"price_mid":175.0,"volume":100.0,"ratio":1.0}
             ]}
        """.trimIndent()
        val p = VolumeProfileParser.parse(raw)
        assertTrue(p.ok)
        assertEquals(2, p.count)
        assertEquals(1, p.pocIndex)
        assertEquals(195.0, p.pocPrice, 1e-9)
        assertEquals(0.1f, p.ratios[0], 1e-6f)
        assertEquals(1.0f, p.ratios[1], 1e-6f)
        assertEquals(100.0, p.lows[0], 1e-9)
        assertEquals(200.0, p.highs[1], 1e-9)
    }

    @Test
    fun parseAcceptsNormalizedVolumeAliasAndClamps() {
        val raw = """
            {"ok":true,"bins":[
              {"price_low":1.0,"price_high":2.0,"normalized_volume":1.4},
              {"price_low":2.0,"price_high":3.0,"normalized_volume":-0.2}
            ]}
        """.trimIndent()
        val p = VolumeProfileParser.parse(raw)
        assertTrue(p.ok)
        assertEquals(2, p.count)
        assertEquals(1.0f, p.ratios[0], 0f)
        assertEquals(0.0f, p.ratios[1], 0f)
        assertEquals(0, p.pocIndex)
    }

    @Test
    fun parseEmptyOrInvalidJsonReturnsEmptyWithoutThrowing() {
        assertFalse(VolumeProfileParser.parse(null).ok)
        assertFalse(VolumeProfileParser.parse("").ok)
        assertFalse(VolumeProfileParser.parse("{").ok)
        assertFalse(VolumeProfileParser.parse("""{"ok":false,"bins":[]}""").ok)
        assertFalse(VolumeProfileParser.parse("""{"ok":true,"bins":[]}""").ok)
        assertEquals(0, VolumeProfileParser.parse("not-json").count)
    }
}
