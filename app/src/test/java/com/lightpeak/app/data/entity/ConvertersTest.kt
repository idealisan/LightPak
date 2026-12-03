package com.lightpeak.app.data.entity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TypeConverter 契约：List<String> 以 JSON 数组形式落入单列，往返必须无损。
 * 纯 JVM 测试，不依赖 Android / Room。
 */
class ConvertersTest {
    private val converters = Converters()

    @Test
    fun addressesJsonRoundTrip() {
        val addresses = listOf("1.1.1.1", "8.8.8.8", "https://dns.google/dns-query")
        val encoded = converters.stringListToString(addresses)

        assertTrue(encoded.startsWith("["))
        assertEquals(addresses, converters.stringToStringList(encoded))
    }

    @Test
    fun emptyListRoundTripsThroughJson() {
        val encoded = converters.stringListToString(emptyList())

        assertEquals("[]", encoded)
        assertEquals(emptyList<String>(), converters.stringToStringList(encoded))
    }

    @Test
    fun escapedCharactersRoundTrip() {
        val values = listOf("https://x/y?a=b&c=d", "中文", "quote\"and\\slash")

        assertEquals(values, converters.stringToStringList(converters.stringListToString(values)))
    }

    @Test
    fun malformedJsonFallsBackToEmptyList() {
        assertEquals(emptyList<String>(), converters.stringToStringList("not-json"))
        assertEquals(emptyList<String>(), converters.stringToStringList(""))
    }
}
