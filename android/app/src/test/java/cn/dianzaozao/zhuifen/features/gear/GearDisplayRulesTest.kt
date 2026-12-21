package cn.dianzaozao.zhuifen.features.gear

import cn.dianzaozao.zhuifen.core.config.AppConfiguration
import cn.dianzaozao.zhuifen.core.domain.GearDefaultInfo
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GearDisplayRulesTest {

    private val cdn: String get() = AppConfiguration.cdnBaseUrl

    @Test
    fun defaultImageFollowsCategory() {
        assertEquals(GearDisplayRules.HOUSE_CUE_IMAGE, GearDisplayRules.defaultImagePath(category = "cue", house = true))
        assertEquals(GearDisplayRules.POOL_CUE_IMAGE, GearDisplayRules.defaultImagePath(category = "cue", cueStyle = "pool"))
        assertEquals(GearDisplayRules.SNOOKER_CUE_IMAGE, GearDisplayRules.defaultImagePath(category = "cue", cueStyle = "snooker"))
        assertEquals(GearDisplayRules.SNOOKER_CUE_IMAGE, GearDisplayRules.defaultImagePath(category = "cue"))
        assertEquals(GearDisplayRules.BREAK_CUE_IMAGE, GearDisplayRules.defaultImagePath(category = "break_jump", roles = listOf("break")))
        assertEquals(GearDisplayRules.BREAK_CUE_IMAGE, GearDisplayRules.defaultImagePath(category = "break_jump", roles = listOf("break", "jump")))
        assertEquals(GearDisplayRules.JUMP_CUE_IMAGE, GearDisplayRules.defaultImagePath(category = "break_jump", roles = listOf("jump")))
        assertEquals(GearDisplayRules.TIP_IMAGE, GearDisplayRules.defaultImagePath(category = "tip"))
        assertEquals(GearDisplayRules.CHALK_IMAGE, GearDisplayRules.defaultImagePath(category = "chalk", house = true))
        assertEquals(GearDisplayRules.SNOOKER_CUE_IMAGE, GearDisplayRules.defaultImagePath(category = "unknown"))
    }

    @Test
    fun catalogImagePathsOnlyAcceptGearDirectory() {
        assertTrue(GearDisplayRules.isGearImagePath("/static/images/gear/a-100.png"))
        assertTrue(GearDisplayRules.isGearImagePath("/static/images/gear/A_1.v2.webp"))
        val rejected = listOf(
            null,
            "",
            "https://evil.example/a.png",
            "/static/images/gear/../ranks/a.png",
            "/static/images/gear/sub/a.png",
            "/static/images/ranks/a.png",
            "/static/images/gear/a.gif",
            "/static/images/gear/.png",
            "/static/images/gear/a.png?x=1",
        )
        for (path in rejected) {
            assertFalse("${path ?: "null"} 不应被接受", GearDisplayRules.isGearImagePath(path))
        }
    }

    @Test
    fun resolveImageFallsBackToCategoryDefault() {
        val pool = GearDisplayRules.image(
            GearImageSource(category = "cue", cueStyle = "pool", imagePath = "/static/images/gear/a-100.png"),
        )
        assertEquals("$cdn/static/images/gear/a-100.png", pool.src)
        assertEquals("$cdn${GearDisplayRules.POOL_CUE_IMAGE}", pool.fallback)

        val noImage = GearDisplayRules.image(GearImageSource(category = "cue", cueStyle = "pool", imagePath = ""))
        assertEquals("$cdn${GearDisplayRules.POOL_CUE_IMAGE}", noImage.src)

        val hostile = GearDisplayRules.image(GearImageSource(category = "tip", imagePath = "https://evil.example/a.png"))
        assertEquals("$cdn${GearDisplayRules.TIP_IMAGE}", hostile.src)

        val product = GearDisplayRules.image(
            GearImageSource.fromProduct(
                GearProductInfo(id = 1L, category = "break_jump", roles = listOf("jump"), imagePath = "/static/images/gear/jump-1.webp"),
            ),
        )
        assertEquals("$cdn/static/images/gear/jump-1.webp", product.src)
        assertEquals("$cdn${GearDisplayRules.JUMP_CUE_IMAGE}", product.fallback)
    }

    @Test
    fun specsHideMissingValuesAndShowBothUnits() {
        val full = GearProductInfo(id = 1L, lengthMm = 1470, weightG = 540, tipDiameterMm = 12.9)
        assertEquals(
            listOf(
                GearSpec(key = "length", label = "长度", value = "1470 mm"),
                GearSpec(key = "weight", label = "重量", value = "540 g（19.0 oz）"),
                GearSpec(key = "tipDiameter", label = "皮头直径", value = "12.9 mm"),
            ),
            GearDisplayRules.specs(full),
        )
        assertEquals(emptyList<GearSpec>(), GearDisplayRules.specs(GearProductInfo(id = 2L, lengthMm = 0, weightG = 0, tipDiameterMm = 0.0)))
        assertEquals(listOf("weight"), GearDisplayRules.specs(GearProductInfo(id = 3L, weightG = 510)).map { it.key })
        assertEquals("13 mm", GearDisplayRules.specs(GearProductInfo(id = 4L, tipDiameterMm = 13.0)).first().value)
        assertEquals("11.75 mm", GearDisplayRules.specs(GearProductInfo(id = 5L, tipDiameterMm = 11.75)).first().value)
        assertEquals(emptyList<GearSpec>(), GearDisplayRules.specs(null))
        assertEquals(emptyList<GearSpec>(), GearDisplayRules.specs(GearProductInfo(id = 6L, weightG = -3)))
    }

    @Test
    fun titlesAndSubtitlesFormatBrandModelStyleRolesAndUnlisted() {
        assertEquals("Alpha A-100", GearDisplayRules.itemTitle(item(brandName = "Alpha", modelName = "A-100")))
        assertEquals("球房公杆", GearDisplayRules.itemTitle(item(house = true, brandName = "", modelName = "球房公杆")))
        assertEquals("其他品牌 未收录型号", GearDisplayRules.itemTitle(item(brandName = " 其他品牌 ", modelName = "未收录型号")))
        assertEquals("未命名装备", GearDisplayRules.itemTitle(item(brandName = "", modelName = "")))
        assertEquals("", GearDisplayRules.itemTitle(null))

        assertEquals("Alpha A-Tip", GearDisplayRules.productTitle(GearProductInfo(id = 1L, brandName = "Alpha", name = "A-Tip")))
        assertEquals("球房巧克", GearDisplayRules.productTitle(GearProductInfo(id = 2L, brandName = "", name = "球房巧克")))

        assertEquals("美式杆", GearDisplayRules.itemSubtitle(item(cueStyle = "pool")))
        assertEquals("斯诺克 / 中式杆 · 未收录", GearDisplayRules.itemSubtitle(item(unlisted = true, cueStyle = "snooker")))
        assertEquals("球房公用", GearDisplayRules.itemSubtitle(item(house = true)))
        assertEquals("冲杆 · 跳杆", GearDisplayRules.itemSubtitle(item(category = "break_jump", roles = listOf("break", "jump"))))
        assertEquals("跳杆", GearDisplayRules.roles(listOf("jump")))
        assertEquals("", GearDisplayRules.roles(emptyList()))
        assertEquals("", GearDisplayRules.cueStyle("carom"))

        val prod = GearProductInfo(id = 10L, category = "cue", cueStyle = "pool", lengthMm = 1470, weightG = 540, tipDiameterMm = 12.9)
        assertEquals("美式杆 · 1470 mm · 540 g · 12.9 mm", GearDisplayRules.productSubtitle(prod))
        assertEquals("冲杆 · 跳杆", GearDisplayRules.productSubtitle(GearProductInfo(id = 11L, category = "break_jump", roles = listOf("break", "jump"))))
        assertEquals("", GearDisplayRules.productSubtitle(null))
    }

    @Test
    fun groupsCandidatesDefaultsViewAndMainLabelsMatchRules() {
        val items = listOf(
            item(id = 1L, category = "cue"),
            item(id = 2L, category = "cue", status = GearItemStatus.RETIRED.rawValue),
            item(id = 3L, category = "break_jump", roles = listOf("break")),
            item(id = 4L, category = "break_jump", roles = listOf("jump")),
            item(id = 5L, category = "break_jump", status = GearItemStatus.RETIRED.rawValue, roles = listOf("break", "jump")),
            item(id = 6L, category = "cue", status = GearItemStatus.DELETED.rawValue),
            item(id = 7L, category = "break_jump", roles = listOf("jump", "break")),
        )
        val groups = GearDisplayRules.groups(items)
        assertEquals(listOf(1L), groups.cues.map { it.id })
        assertEquals(listOf(3L, 4L, 7L), groups.breakJump.map { it.id })
        assertEquals(listOf(2L, 5L), groups.retired.map { it.id })
        assertEquals(GearGroups(), GearDisplayRules.groups(emptyList()))

        assertEquals(listOf(1L), GearDisplayRules.mainCandidates(items, GearSlot.CUE).map { it.id })
        assertEquals(listOf(3L, 7L), GearDisplayRules.mainCandidates(items, GearSlot.BREAK).map { it.id })
        assertFalse(GearDisplayRules.canBeMainCue(items[1]))
        assertFalse(GearDisplayRules.canBeMainBreakCue(items[3]))
        assertFalse(GearDisplayRules.canBeMainBreakCue(null))

        val defaults = listOf(
            GearDefaultInfo(gameType = 3, slot = "cue", itemId = 1L),
            GearDefaultInfo(gameType = 3, slot = "break", itemId = 3L),
            GearDefaultInfo(gameType = 1, slot = "cue", itemId = 1L),
            GearDefaultInfo(gameType = 1, slot = "break", itemId = 3L),
            GearDefaultInfo(gameType = 4, slot = "cue", itemId = 999L),
        )
        val view = GearDisplayRules.defaultsView(defaults, items)
        assertEquals(listOf(3, 2, 1, 4), view.map { it.gameType })
        assertEquals("中式八球", view[0].label)
        assertEquals(1L, view[0].cue?.id)
        assertEquals(3L, view[0].breakCue?.id)
        assertFalse(view[2].supportsBreak)
        assertNull("斯诺克没有冲杆槽位", view[2].breakCue)
        assertNull(view[1].cue)
        assertNull("指向不存在装备的设置按未设置展示", view[3].cue)

        val labelDefaults = listOf(
            GearDefaultInfo(gameType = 4, slot = "cue", itemId = 1L),
            GearDefaultInfo(gameType = 3, slot = "cue", itemId = 1L),
            GearDefaultInfo(gameType = 2, slot = "break", itemId = 1L),
            GearDefaultInfo(gameType = 3, slot = "cue", itemId = 2L),
        )
        assertEquals(
            listOf("中式八球 主力", "九球追分 冲杆主力", "美式九球 主力"),
            GearDisplayRules.mainGameLabels(labelDefaults, itemId = 1L),
        )
        assertEquals(listOf("中式八球 主力"), GearDisplayRules.mainGameLabels(labelDefaults, itemId = 2L))
        assertEquals(emptyList<String>(), GearDisplayRules.mainGameLabels(labelDefaults, itemId = 99L))
    }

    private fun item(
        id: Long = 1L,
        category: String = "cue",
        status: Int = GearItemStatus.ACTIVE.rawValue,
        unlisted: Boolean = false,
        house: Boolean = false,
        brandName: String = "Alpha",
        modelName: String = "A-100",
        cueStyle: String? = "pool",
        roles: List<String> = emptyList(),
    ): GearItemInfo = GearItemInfo(
        id = id,
        category = category,
        status = status,
        unlisted = unlisted,
        house = house,
        brandName = brandName,
        modelName = modelName,
        cueStyle = cueStyle,
        roles = roles,
    )
}
