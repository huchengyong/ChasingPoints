package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.features.help.FeedbackCategory
import cn.dianzaozao.zhuifen.features.help.FeedbackTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 球馆详情规则与距离格式单测，1:1 对齐 iOS `VenueDetailRulesTests.swift`。 */
class VenueDetailRulesTest {
    private fun makeVenue(
        id: Long = 7L,
        name: String = "星轨台球",
        address: String = "科苑路 8 号",
        city: String = "深圳市",
        district: String = "南山区",
        latitude: Double = 22.54,
        longitude: Double = 113.91,
        businessHours: String = "10:00-02:00",
        tableCount: Int = 18,
        priceRange: String = "38-68 元/小时",
    ): VenueInfo = VenueInfo(
        id = id,
        name = name,
        address = address,
        city = city,
        district = district,
        latitude = latitude,
        longitude = longitude,
        phone = "",
        images = emptyList(),
        businessHours = businessHours,
        tableCount = tableCount,
        priceRange = priceRange,
        description = "",
        distance = null,
        checkinCount = 0,
        status = 1,
    )

    @Test
    fun regionAndFullAddressAvoidRedundancy() {
        assertEquals("深圳市 · 南山区", VenueDetailRules.regionText(makeVenue()))
        assertEquals("上海市", VenueDetailRules.regionText(makeVenue(city = "上海市", district = "上海市")))
        assertEquals("深圳市南山区科苑路 8 号", VenueDetailRules.fullAddress(makeVenue()))
        assertEquals(
            "深圳市南山区科苑路 8 号",
            VenueDetailRules.fullAddress(makeVenue(address = "深圳市南山区科苑路 8 号")),
        )
    }

    @Test
    fun highlightsOmitEmptyFields() {
        val empty = makeVenue(businessHours = "", tableCount = 0, priceRange = "")
        assertTrue(VenueDetailRules.highlights(empty).isEmpty())

        val rich = makeVenue()
        assertEquals(
            listOf("18 台球桌", "38-68 元/小时", "10:00-02:00"),
            VenueDetailRules.highlights(rich).map { it.label },
        )
    }

    @Test
    fun coordinateValidationShareAndFeedbackPrefill() {
        assertTrue(VenueDetailRules.hasValidCoordinate(makeVenue()))
        assertFalse(VenueDetailRules.hasValidCoordinate(makeVenue(latitude = 0.0, longitude = 113.91)))

        val venue = makeVenue()
        assertEquals("【球馆信息纠错】球馆：星轨台球\n需更正的内容：", VenueDetailRules.feedbackPrefill(venue))
        assertFalse(VenueDetailRules.feedbackPrefill(venue).contains("ID:"))
        assertEquals(
            AppRoute.Feedback(
                prefill = "【球馆信息纠错】球馆：星轨台球\n需更正的内容：",
                category = FeedbackCategory.FEEDBACK,
                target = FeedbackTarget.venue(7L),
            ),
            VenueDetailRules.feedbackRoute(venue),
        )
        val share = VenueDetailRules.shareText(venue)
        assertTrue(share.contains("星轨台球（深圳市 · 南山区）"))
        assertTrue(share.contains("地址：深圳市南山区科苑路 8 号"))
    }

    @Test
    fun distanceFormattingAndVisibilityRules() {
        assertEquals("420m", VenueDistance.format(420.4))
        assertEquals("1.2km", VenueDistance.format(1240.0))
        assertFalse(VenueDistance.isVisible(null))
        assertFalse(VenueDistance.isVisible(0.0))
        assertFalse(VenueDistance.isVisible(-10.0))
        assertTrue(VenueDistance.isVisible(860.0))
    }
}
