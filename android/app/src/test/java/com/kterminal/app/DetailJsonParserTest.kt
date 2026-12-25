package com.kterminal.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailJsonParserTest {

    @Test
    fun parsesQuoteCandlesMetricsAndNewsOffTheUiThreadModel() {
        val raw = """
            {
              "ok": true,
              "quote": {
                "symbol": "TSLA",
                "name_ko": "테슬라",
                "price": 250.0,
                "change": 5.0,
                "change_pct": 2.04,
                "currency": "USD",
                "session": "REG"
              },
              "prev_close": 245.0,
              "open": 246.0,
              "day_high": 252.0,
              "day_low": 244.0,
              "volume": 52400000,
              "candles": [
                {"ts": 1, "open": 246.0, "high": 248.0, "low": 244.0, "close": 247.0, "volume": 10},
                {"ts": 2, "open": 247.0, "high": 252.0, "low": 246.0, "close": 250.0, "volume": 12}
              ],
              "metrics": [
                {"code": "PER", "label_ko": "PER", "value": "70.1", "guide_ko": "가이드"}
              ],
              "news": [
                {"title": "Headline", "pub_date": "2026-12-24", "summary": "s", "link": "https://example.com", "source": "ex", "pub_ts": 1798000000}
              ]
            }
        """.trimIndent()

        val parsed = DetailJsonParser.parse(raw)
        assertTrue(parsed.ok)
        assertFalse(parsed.parseError)
        assertEquals("테슬라", parsed.nameKo)
        assertEquals("TSLA", parsed.symbol)
        assertEquals("USD", parsed.currency)
        assertEquals(250.0, parsed.price!!, 1e-9)
        assertEquals(245.0, parsed.prevClose!!, 1e-9)
        assertEquals(246.0, parsed.payloadOpen!!, 1e-9)
        assertEquals(2, parsed.opens!!.size)
        assertEquals(250.0, parsed.closes!![1], 1e-9)
        assertEquals(1, parsed.metrics.size)
        assertEquals("PER", parsed.metrics[0].code)
        assertEquals(1, parsed.news.size)
        assertEquals("Headline", parsed.news[0].title)
        assertNotNull(parsed.candlesJson)
    }

    @Test
    fun invalidJsonReturnsParseErrorWithoutThrowing() {
        val parsed = DetailJsonParser.parse("{")
        assertTrue(parsed.parseError)
        assertFalse(parsed.ok)
    }
}
