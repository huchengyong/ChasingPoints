package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.network.ApiClient
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueRewardStatus
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 球馆提交纯规则单测，1:1 对齐 iOS `VenueSubmitRulesTests.swift`。 */
class VenueSubmitRulesTest {
    @Test
    fun buildVenueSubmitPayloadOnlyKeepsBasicVenueFields() {
        val form = VenueSubmitForm(
            name = "  星轨台球  ",
            city = " 深圳 ",
            district = " 南山区 ",
            address = " 科苑路 8 号 ",
        )

        val payload = VenueSubmitRules.payload(form)

        assertEquals(
            VenueSubmitPayload(
                name = "星轨台球",
                city = "深圳",
                district = "南山区",
                address = "科苑路 8 号",
                latitude = null,
                longitude = null,
                onSite = null,
            ),
            payload,
        )

        val encoded = ApiClient.defaultJson().encodeToString(VenueSubmitPayload.serializer(), payload)
        val obj = JSONObject(encoded)
        assertEquals(setOf("name", "city", "district", "address"), obj.keys().asSequence().toSet())
    }

    @Test
    fun buildVenueSubmitPayloadMarksCoordinatesAsOnSite() {
        val form = VenueSubmitForm(
            name = "星轨台球",
            city = "上海市",
            district = "浦东新区",
            address = "世纪大道 100 号",
        )

        assertEquals(
            VenueSubmitPayload(
                name = "星轨台球",
                city = "上海市",
                district = "浦东新区",
                address = "世纪大道 100 号",
                latitude = 31.234583,
                longitude = 121.507572,
                onSite = true,
            ),
            VenueSubmitRules.payload(form, onSiteLocation = Coordinate(31.234583, 121.507572)),
        )
    }

    @Test
    fun buildVenueSubmitPayloadDropsInvalidOnSiteCoordinates() {
        val base = VenueSubmitPayload(
            name = "星轨台球",
            city = "上海市",
            district = "浦东新区",
            address = "世纪大道 100 号",
            latitude = null,
            longitude = null,
            onSite = null,
        )
        val form = VenueSubmitForm(
            name = "星轨台球",
            city = "上海市",
            district = "浦东新区",
            address = "世纪大道 100 号",
        )

        assertEquals(base, VenueSubmitRules.payload(form, onSiteLocation = Coordinate(0.0, 0.0)))
        assertEquals(base, VenueSubmitRules.payload(form, onSiteLocation = Coordinate(Double.NaN, 121.5)))
        assertEquals(base, VenueSubmitRules.payload(form, onSiteLocation = Coordinate(31.2, Double.POSITIVE_INFINITY)))
    }

    @Test
    fun resolveBarCopyGuidesMissingFieldsAndOmitsDuplicateRewardTip() {
        assertEquals(
            VenueSubmitBarCopy(title = "", tip = ""),
            VenueSubmitRules.resolveBarCopy(emptyList(), rewardStatus(enabled = true, rewardDays = 30, status = "not_started")),
        )
        assertEquals(
            VenueSubmitBarCopy(title = "未填：球馆名称、详细地址", tip = ""),
            VenueSubmitRules.resolveBarCopy(listOf("球馆名称", "详细地址"), rewardStatus(enabled = true, rewardDays = 30)),
        )
    }

    @Test
    fun resolveIntroAlwaysExplainsOnSiteRequirementAndMentionsVIPOnlyWhenClaimable() {
        val claimable = VenueSubmitRules.resolveIntro(rewardStatus(enabled = true, rewardDays = 14, status = "not_started"))
        assertEquals("免费领取 14 天VIP", claimable.title)
        assertTrue(claimable.desc.startsWith("请在球馆里提交，你当时的位置会保存为球馆坐标，审核通过后会自动发放VIP"))

        val granted = VenueSubmitRules.resolveIntro(rewardStatus(enabled = true, rewardDays = 30, status = "reward_granted"))
        assertEquals("", granted.title)
        assertTrue(granted.desc.startsWith("请在球馆里提交，你当时的位置会保存为球馆坐标，审核通过后会展示给附近球友"))
        assertFalse(granted.desc.contains("VIP"))
    }

    @Test
    fun buildVenueRegionSelectionMapsPathIntoDisplayAndPayloadFields() {
        val selection = VenueSubmitRules.regionSelection(
            listOf(
                VenueAreaOption(areaId = 19L, parentId = 0L, name = "广东省"),
                VenueAreaOption(areaId = 321L, parentId = 19L, name = "深圳市"),
                VenueAreaOption(areaId = 2723L, parentId = 321L, name = "南山区"),
            ),
        )

        assertEquals(
            VenueRegionSelection(
                areaIds = listOf(19L, 321L, 2723L),
                regionText = "广东省 深圳市 南山区",
                city = "深圳市",
                district = "南山区",
            ),
            selection,
        )
    }

    @Test
    fun normalizeRegionNameStripsAdministrativeSuffixesOnce() {
        assertEquals("广东", VenueSubmitRules.normalizeRegionName(" 广东省 "))
        assertEquals("广西", VenueSubmitRules.normalizeRegionName("广西壮族自治区"))
        assertEquals("香港", VenueSubmitRules.normalizeRegionName("香港特别行政区"))
        assertEquals("延边朝鲜族", VenueSubmitRules.normalizeRegionName("延边朝鲜族自治州"))
        assertEquals("市", VenueSubmitRules.normalizeRegionName("市"))
    }

    @Test
    fun findRegionOptionIndexMatchesExactThenNormalized() {
        val options = listOf(
            VenueAreaOption(areaId = 0L, parentId = 0L, name = "暂无数据"),
            VenueAreaOption(areaId = 1L, parentId = 0L, name = "北京"),
            VenueAreaOption(areaId = 19L, parentId = 0L, name = "广东省"),
        )

        assertNull(VenueSubmitRules.findRegionOptionIndex(options, "暂无数据"))
        assertEquals(1, VenueSubmitRules.findRegionOptionIndex(options, "北京"))
        assertEquals(1, VenueSubmitRules.findRegionOptionIndex(options, "北京市"))
        assertEquals(2, VenueSubmitRules.findRegionOptionIndex(options, "广东"))
    }

    @Test
    fun resolveRegionIndexesByNamesHandlesMunicipalityProvinceAndNoDistrict() = runBlocking {
        val areaTree = mapOf(
            0L to listOf(
                VenueAreaOption(1L, 0L, "北京"),
                VenueAreaOption(19L, 0L, "广东省"),
            ),
            1L to listOf(VenueAreaOption(36L, 1L, "北京市")),
            36L to listOf(
                VenueAreaOption(37L, 36L, "东城区"),
                VenueAreaOption(38L, 36L, "朝阳区"),
            ),
            19L to listOf(
                VenueAreaOption(231L, 19L, "深圳市"),
                VenueAreaOption(246L, 19L, "东莞市"),
            ),
            231L to listOf(
                VenueAreaOption(2100L, 231L, "罗湖区"),
                VenueAreaOption(2101L, 231L, "南山区"),
            ),
            246L to listOf(VenueAreaOption.placeholder("暂无下级地区")),
        )
        val loadOptions: suspend (Long) -> List<VenueAreaOption> = { areaTree[it].orEmpty() }

        assertEquals(
            listOf(0, 0, 0),
            VenueSubmitRules.resolveRegionIndexesByNames("北京市", "", "东城区", loadOptions),
        )
        assertEquals(
            listOf(1, 1, 0),
            VenueSubmitRules.resolveRegionIndexesByNames("广东省", "东莞市", "南城街道", loadOptions),
        )
    }

    private fun rewardStatus(
        enabled: Boolean,
        rewardDays: Int,
        status: String = "not_started",
    ): FavoriteVenueRewardStatus = FavoriteVenueRewardStatus(
        success = true,
        enabled = enabled,
        popupEnabled = true,
        rewardDays = rewardDays,
        newUserWindowDays = 7,
        status = status,
        memberExpiresAt = null,
        submittedVenueId = null,
        submittedVenueName = null,
        rejectReason = null,
    )
}
