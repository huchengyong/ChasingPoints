package cn.dianzaozao.zhuifen.core.network

import java.net.URLDecoder
import org.junit.Assert.assertEquals
import org.junit.Test

class ApiQueryTest {
    @Test
    fun nilValuesAreSkippedAndEmptyQueryHasNoQuestionMark() {
        assertEquals("/api/x", ApiQuery.path("/api/x", mapOf("page" to null)))
        assertEquals("/api/x", ApiQuery.path("/api/x", emptyMap()))
    }

    @Test
    fun pairsAreSortedByKeyAndJoined() {
        assertEquals(
            "/api/match/list?page=1&page_size=20",
            ApiQuery.path("/api/match/list", mapOf("page" to 1, "page_size" to 20)),
        )
        assertEquals(
            "/api/x?a=1&b=2",
            ApiQuery.path("/api/x", mapOf("b" to "2", "a" to "1")),
        )
        assertEquals(
            "/api/x?b=2&c=3",
            ApiQuery.path("/api/x", mapOf("b" to "2", "a" to null, "c" to "3")),
        )
    }

    @Test
    fun reservedCharactersIncludingPlusSpaceAndUnicodeArePercentEncoded() {
        val value = "a b&c=d+e#f?中"
        val path = ApiQuery.path("/api/x", mapOf("q" to value))

        assertEquals("/api/x?q=a%20b%26c%3Dd%2Be%23f%3F%E4%B8%AD", path)

        val encodedValue = path.substringAfter("q=")
        assertEquals(value, URLDecoder.decode(encodedValue, "UTF-8"))
    }

    @Test
    fun unreservedCharactersAreNotEncoded() {
        val value = "AZaz09-._~"
        assertEquals("/api/x?k=$value", ApiQuery.path("/api/x", mapOf("k" to value)))
    }
}
