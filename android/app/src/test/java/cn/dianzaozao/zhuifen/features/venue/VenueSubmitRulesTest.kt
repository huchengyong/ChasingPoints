package cn.dianzaozao.zhuifen.features.venue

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
            ),
            payload,
        )

        val encoded = ApiClient.defaultJson().encodeToString(VenueSubmitPayload.serializer(), payload)
        val obj = JSONObject(encoded)
        assertEquals(setOf("name", "city", "district", "address"), obj.keys().asSequence().toSet())
    }

    @Test
    fun buildVenueSubmitPayloadAddsPickedCoordinatesWhenLocationIsValid() {
        val form = VenueSubmitForm(
            name = "星轨台球",
            city = "上海市",
            district = "浦东新区",
            address = "世纪大道 100 号",
            location = PickedLocation(
                latitude = 31.234583,
                longitude = 121.507572,
                name = "星轨台球",
                address = "上海市浦东新区世纪大道100号",
            ),
        )

        assertEquals(
            VenueSubmitPayload(
                name = "星轨台球",
                city = "上海市",
                district = "浦东新区",
                address = "世纪大道 100 号",
                latitude = 31.234583,
                longitude = 121.507572,
            ),
            VenueSubmitRules.payload(form),
        )
    }

    @Test
    fun buildVenueSubmitPayloadDropsInvalidPickedCoordinates() {
        val base = VenueSubmitPayload(
            name = "星轨台球",
            city = "上海市",
            district = "浦东新区",
            address = "世纪大道 100 号",
            latitude = null,
            longitude = null,
        )
        val baseForm = VenueSubmitForm(
            name = "星轨台球",
            city = "上海市",
            district = "浦东新区",
            address = "世纪大道 100 号",
        )

        assertEquals(base, VenueSubmitRules.payload(baseForm))
        assertEquals(base, VenueSubmitRules.payload(baseForm.copy(location = PickedLocation(0.0, 0.0, "", ""))))
        assertEquals(base, VenueSubmitRules.payload(baseForm.copy(location = PickedLocation(Double.NaN, 121.5, "", ""))))
        assertEquals(base, VenueSubmitRules.payload(baseForm.copy(location = PickedLocation(31.2, Double.POSITIVE_INFINITY, "", ""))))
    }

    @Test
    fun normalizePickedLocationOnlyKeepsFiniteNonZeroCoordinates() {
        assertEquals(
            PickedLocation(31.234583, 121.507572, "星轨台球", "世纪大道100号"),
            VenueSubmitRules.normalizePickedLocation(
                latitude = 31.234583,
                longitude = 121.507572,
                name = " 星轨台球 ",
                address = " 世纪大道100号 ",
            ),
        )
        assertNull(VenueSubmitRules.normalizePickedLocation(latitude = null, longitude = null))
        assertNull(VenueSubmitRules.normalizePickedLocation(latitude = 0.0, longitude = 121.5))
        assertNull(VenueSubmitRules.normalizePickedLocation(latitude = 31.2, longitude = 0.0))
        assertNull(VenueSubmitRules.normalizePickedLocation(latitude = Double.NaN, longitude = 121.5))
    }

    @Test
    fun stripRegionPrefixRemovesLeadingRegionNamesOnceEach() {
        assertEquals(
            "世纪大道100号",
            VenueSubmitRules.stripRegionPrefix("上海市浦东新区世纪大道100号", listOf("上海市", "上海市", "浦东新区")),
        )
        assertEquals(
            "科苑路8号",
            VenueSubmitRules.stripRegionPrefix("广东省深圳市南山区科苑路8号", listOf("广东省", "深圳市", "南山区")),
        )
        assertEquals(
            "科苑路8号",
            VenueSubmitRules.stripRegionPrefix("科苑路8号", listOf("广东省", "深圳市", "南山区")),
        )
    }

    @Test
    fun stripRegionPrefixPrefersLongerRegionNamesForMunicipalities() {
        val shanghai = listOf("上海", "上海市", "浦东新区")
        val beijing = listOf("北京", "北京市", "朝阳区")

        assertEquals("世纪大道100号", VenueSubmitRules.stripRegionPrefix("上海市浦东新区世纪大道100号", shanghai))
        assertEquals("建国路88号", VenueSubmitRules.stripRegionPrefix("北京市朝阳区建国路88号", beijing))
        assertEquals("世纪大道100号", VenueSubmitRules.stripRegionPrefix("浦东新区世纪大道100号", shanghai))
        assertEquals("上海市浦东新区世纪大道100号", VenueSubmitRules.stripRegionPrefix("上海市浦东新区世纪大道100号", emptyList()))
    }

    @Test
    fun resolveBarCopyGuidesMissingFieldsAndOmitsDuplicateRewardTip() {
        assertEquals(
            VenueSubmitBarCopy(title = "", tip = ""),
            VenueSubmitRules.resolveBarCopy(emptyList(), rewardStatus(enabled = true, rewardDays = 30, status = "not_started")),
        )
        assertEquals(
            VenueSubmitBarCopy(title = "", tip = ""),
            VenueSubmitRules.resolveBarCopy(emptyList(), null),
        )
        assertEquals(
            VenueSubmitBarCopy(title = "", tip = ""),
            VenueSubmitRules.resolveBarCopy(emptyList(), rewardStatus(enabled = true, rewardDays = 30, status = "reward_granted")),
        )
        assertEquals(
            VenueSubmitBarCopy(title = "未填：球馆名称、详细地址", tip = ""),
            VenueSubmitRules.resolveBarCopy(listOf("球馆名称", "详细地址"), rewardStatus(enabled = true, rewardDays = 30)),
        )
    }

    @Test
    fun resolveIntroUsesConfiguredRewardDurationOnlyWhenClaimable() {
        val claimable = VenueSubmitRules.resolveIntro(rewardStatus(enabled = true, rewardDays = 14, status = "not_started"))
        assertEquals("免费领取 14 天VIP", claimable.title)
        assertTrue(claimable.desc.contains("VIP"))

        assertEquals(
            "",
            VenueSubmitRules.resolveIntro(rewardStatus(enabled = false, rewardDays = 30, status = "not_started")).title,
        )
        assertFalse(
            VenueSubmitRules.resolveIntro(rewardStatus(enabled = true, rewardDays = 30, status = "reward_granted"))
                .desc.contains("VIP"),
        )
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
    fun buildVenueRegionSelectionKeepsCityWhenDistrictIsAbsent() {
        val selection = VenueSubmitRules.regionSelection(
            listOf(
                VenueAreaOption(areaId = 1L, parentId = 0L, name = "北京"),
                VenueAreaOption(areaId = 36L, parentId = 1L, name = "北京市"),
            ),
        )

        assertEquals(
            VenueRegionSelection(
                areaIds = listOf(1L, 36L),
                regionText = "北京 北京市",
                city = "北京市",
                district = "",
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
            listOf(1, 0, 1),
            VenueSubmitRules.resolveRegionIndexesByNames("广东省", "深圳市", "南山区", loadOptions),
        )
        assertNull(
            VenueSubmitRules.resolveRegionIndexesByNames("广东省", "深圳市", "不存在区", loadOptions),
        )
        assertEquals(
            listOf(1, 1, 0),
            VenueSubmitRules.resolveRegionIndexesByNames("广东省", "东莞市", "南城街道", loadOptions),
        )
        assertNull(
            VenueSubmitRules.resolveRegionIndexesByNames("不存在省", "某市", "某区", loadOptions),
        )
    }

    @Test
    fun resolveRegionFromAddressHandlesMunicipalityCountryPrefixSuffixVariantsAndCollisions() = runBlocking {
        val loadOptions = extendedAreaLoader()

        val shanghai = VenueSubmitRules.resolveRegionFromAddress(
            "上海市浦东新区张江镇祖冲之路2288弄展讯中心2幢102A",
            loadOptions,
        )
        assertEquals(listOf(1, 0, 0), shanghai?.indexes)
        assertEquals(listOf("上海", "上海市", "浦东新区"), shanghai?.matchedPrefixes)

        val shenzhen = VenueSubmitRules.resolveRegionFromAddress(
            "中国广东省深圳市南山区科苑路8号",
            loadOptions,
        )
        assertEquals(listOf(3, 0, 1), shenzhen?.indexes)
        assertEquals(listOf("广东省", "深圳市", "南山区"), shenzhen?.matchedPrefixes)

        val dongguan = VenueSubmitRules.resolveRegionFromAddress(
            "广东省东莞市南城街道鸿福路100号",
            loadOptions,
        )
        assertEquals(listOf(3, 1, 0), dongguan?.indexes)
        assertEquals(listOf("广东省", "东莞市"), dongguan?.matchedPrefixes)

        val chongming = VenueSubmitRules.resolveRegionFromAddress(
            "上海市崇明区城桥镇八一路1号",
            loadOptions,
        )
        assertEquals(listOf(1, 0, 1), chongming?.indexes)
        assertEquals(listOf("上海", "上海市", "崇明县", "崇明区"), chongming?.matchedPrefixes)

        val hotanCity = VenueSubmitRules.resolveRegionFromAddress(
            "新疆维吾尔自治区和田地区和田市迎宾路1号",
            loadOptions,
        )
        assertEquals(listOf(4, 0, 0), hotanCity?.indexes)

        val hotanCounty = VenueSubmitRules.resolveRegionFromAddress(
            "新疆维吾尔自治区和田地区和田县巴格其镇1号",
            loadOptions,
        )
        assertEquals(listOf(4, 0, 1), hotanCounty?.indexes)

        val road = VenueSubmitRules.resolveRegionFromAddress(
            "广东省深圳市南山路88号",
            loadOptions,
        )
        assertNull(road?.indexes)
        assertEquals(listOf(3, 0), road?.partialIndexes)
        assertEquals("南山路88号", road?.remainingAddress)
    }

    @Test
    fun resolveLocationRegionSkipsReverseGeocodeWhenAddressResolvesAndFallsBackSafely() = runBlocking {
        val loadOptions = extendedAreaLoader()
        var reverseCalls = 0

        val direct = VenueSubmitRules.resolveLocationRegion(
            address = "上海市浦东新区张江镇祖冲之路2288弄展讯中心2幢102A",
            latitude = 31.204,
            longitude = 121.602,
            loadOptions = loadOptions,
            reverseGeocode = {
                reverseCalls += 1
                null
            },
        )
        assertEquals(0, reverseCalls)
        assertEquals(
            ResolvedLocationRegion(indexes = listOf(1, 0, 0), matchedPrefixes = listOf("上海", "上海市", "浦东新区")),
            direct,
        )

        val fallback = VenueSubmitRules.resolveLocationRegion(
            address = "张江镇祖冲之路2288弄",
            latitude = 31.204,
            longitude = 121.602,
            loadOptions = loadOptions,
            reverseGeocode = { VenueReverseRegion(province = "上海市", city = "", district = "浦东新区") },
        )
        assertEquals(
            ResolvedLocationRegion(indexes = listOf(1, 0, 0), matchedPrefixes = listOf("上海市", "浦东新区")),
            fallback,
        )

        val failed = VenueSubmitRules.resolveLocationRegion(
            address = "浙江省杭州市下沙路100号",
            latitude = 30.3,
            longitude = 120.3,
            loadOptions = loadOptions,
            reverseGeocode = { null },
        )
        assertNull(failed)

        val otherDistrict = VenueSubmitRules.resolveLocationRegion(
            address = "浙江省杭州市钱塘区下沙街道学林街1号",
            latitude = 30.3,
            longitude = 120.3,
            loadOptions = loadOptions,
            reverseGeocode = { null },
        )
        assertEquals(
            ResolvedLocationRegion(indexes = listOf(2, 0, 1), matchedPrefixes = listOf("浙江省", "杭州市")),
            otherDistrict,
        )
    }

    @Test
    fun resolvePickedDetailAddressStripsRegionPrefixesAndFallsBack() {
        assertEquals(
            "张江镇祖冲之路2288弄展讯中心2幢102A",
            VenueSubmitRules.resolvePickedDetailAddress(
                PickedLocation(31.2, 121.6, "球引力自助台球馆", "上海市浦东新区张江镇祖冲之路2288弄展讯中心2幢102A"),
                regionNames = listOf("上海", "上海市", "浦东新区"),
            ),
        )
        assertEquals(
            "城桥镇八一路1号",
            VenueSubmitRules.resolvePickedDetailAddress(
                PickedLocation(31.6, 121.4, "某台球馆", "中国上海市崇明区城桥镇八一路1号"),
                regionNames = listOf("上海", "上海市", "崇明县"),
                extraPrefixes = listOf("崇明区"),
            ),
        )
        assertEquals(
            "某省某市某路88号",
            VenueSubmitRules.resolvePickedDetailAddress(
                PickedLocation(31.2, 121.6, "未知区球馆", "中国某省某市某路88号"),
                regionNames = emptyList(),
            ),
        )
        assertEquals(
            "仅行政区中心点",
            VenueSubmitRules.resolvePickedDetailAddress(
                PickedLocation(31.2, 121.6, "仅行政区中心点", "上海市浦东新区"),
                regionNames = listOf("上海", "上海市", "浦东新区"),
            ),
        )
    }

    @Test
    fun shouldAutoFillValuePreservesManualEdits() {
        assertTrue(VenueSubmitRules.shouldAutoFillValue(current = "", lastAutoFilled = ""))
        assertTrue(VenueSubmitRules.shouldAutoFillValue(current = "  ", lastAutoFilled = "旧球馆"))
        assertTrue(VenueSubmitRules.shouldAutoFillValue(current = "球引力自助台球馆", lastAutoFilled = "球引力自助台球馆"))
        assertFalse(VenueSubmitRules.shouldAutoFillValue(current = "球引力自助台球馆（张江店）", lastAutoFilled = "球引力自助台球馆"))
    }

    private fun extendedAreaLoader(): suspend (Long) -> List<VenueAreaOption> {
        val tree = mapOf(
            0L to listOf(
                VenueAreaOption(1L, 0L, "北京"),
                VenueAreaOption(9L, 0L, "上海"),
                VenueAreaOption(11L, 0L, "浙江省"),
                VenueAreaOption(19L, 0L, "广东省"),
                VenueAreaOption(31L, 0L, "新疆维吾尔自治区"),
            ),
            1L to listOf(VenueAreaOption(36L, 1L, "北京市")),
            36L to listOf(
                VenueAreaOption(37L, 36L, "东城区"),
                VenueAreaOption(38L, 36L, "朝阳区"),
            ),
            9L to listOf(VenueAreaOption(109L, 9L, "上海市")),
            109L to listOf(
                VenueAreaOption(121L, 109L, "浦东新区"),
                VenueAreaOption(129L, 109L, "崇明县"),
                VenueAreaOption(130L, 109L, "其它区"),
            ),
            11L to listOf(VenueAreaOption(131L, 11L, "杭州市")),
            131L to listOf(
                VenueAreaOption(1101L, 131L, "西湖区"),
                VenueAreaOption(1109L, 131L, "其它区"),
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
            31L to listOf(VenueAreaOption(370L, 31L, "和田地区")),
            370L to listOf(
                VenueAreaOption(3701L, 370L, "和田市"),
                VenueAreaOption(3702L, 370L, "和田县"),
            ),
        )
        return { tree[it].orEmpty() }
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
