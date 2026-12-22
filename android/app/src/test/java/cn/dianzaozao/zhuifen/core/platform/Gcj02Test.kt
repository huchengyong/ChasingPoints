package cn.dianzaozao.zhuifen.core.platform

import cn.dianzaozao.zhuifen.core.domain.Coordinate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** GCJ-02 坐标转换与反算单测，1:1 对齐 iOS `LocationProviderTests.swift`。 */
class Gcj02Test {
    @Test
    fun transformConvertsKnownMainlandCoordinates() {
        assertTransform(
            Coordinate(latitude = 31.1774276, longitude = 121.5272106),
            expected = Coordinate(latitude = 31.17530398364597, longitude = 121.531541859215),
        )
        assertTransform(
            Coordinate(latitude = 22.543847, longitude = 113.912316),
            expected = Coordinate(latitude = 22.540796131694766, longitude = 113.9171764808363),
        )
        assertTransform(
            Coordinate(latitude = 39.908823, longitude = 116.397470),
            expected = Coordinate(latitude = 39.91022649807321, longitude = 116.4037135824225),
        )
    }

    @Test
    fun transformLeavesOutOfChinaCoordinatesUntouched() {
        val tokyo = Coordinate(latitude = 35.6762, longitude = 139.6503)
        val newYork = Coordinate(latitude = 40.7128, longitude = -74.0060)
        val origin = Coordinate(latitude = 0.0, longitude = 0.0)

        assertTrue(Gcj02.isOutOfChina(tokyo))
        assertTrue(Gcj02.isOutOfChina(newYork))
        assertTrue(Gcj02.isOutOfChina(origin))
        assertFalse(Gcj02.isOutOfChina(Coordinate(latitude = 22.54, longitude = 113.91)))

        assertEquals(tokyo, Gcj02.transform(tokyo))
        assertEquals(newYork, Gcj02.transform(newYork))
        assertEquals(origin, Gcj02.transform(origin))
    }

    @Test
    fun inverseRecoversMainlandCoordinates() {
        assertInverse(
            Coordinate(latitude = 31.17530398364597, longitude = 121.531541859215),
            expected = Coordinate(latitude = 31.1774276, longitude = 121.5272106),
        )
        assertInverse(
            Coordinate(latitude = 22.540796131694766, longitude = 113.9171764808363),
            expected = Coordinate(latitude = 22.543847, longitude = 113.912316),
        )
        assertInverse(
            Coordinate(latitude = 39.91022649807321, longitude = 116.4037135824225),
            expected = Coordinate(latitude = 39.908823, longitude = 116.397470),
        )
    }

    @Test
    fun inverseLeavesOutOfChinaCoordinatesUntouched() {
        val tokyo = Coordinate(latitude = 35.6762, longitude = 139.6503)
        val newYork = Coordinate(latitude = 40.7128, longitude = -74.0060)
        val origin = Coordinate(latitude = 0.0, longitude = 0.0)

        assertEquals(tokyo, Gcj02.inverse(tokyo))
        assertEquals(newYork, Gcj02.inverse(newYork))
        assertEquals(origin, Gcj02.inverse(origin))
    }

    private fun assertTransform(
        source: Coordinate,
        expected: Coordinate,
        accuracy: Double = 1e-6,
    ) {
        val result = Gcj02.transform(source)
        assertEquals(expected.latitude, result.latitude, accuracy)
        assertEquals(expected.longitude, result.longitude, accuracy)
    }

    private fun assertInverse(
        source: Coordinate,
        expected: Coordinate,
        accuracy: Double = 1e-6,
    ) {
        val result = Gcj02.inverse(source)
        assertEquals(expected.latitude, result.latitude, accuracy)
        assertEquals(expected.longitude, result.longitude, accuracy)
    }
}
