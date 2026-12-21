package cn.dianzaozao.zhuifen.features.gear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GearFormRulesTest {

    private fun form(
        category: String = "cue",
        brandId: Long = 0L,
        brandName: String = "品牌",
        modelName: String = "型号",
        cueStyle: String = "pool",
        roles: List<String> = emptyList(),
    ): GearUnlistedForm = GearUnlistedForm(
        category = category,
        brandId = brandId,
        brandName = brandName,
        modelName = modelName,
        cueStyle = cueStyle,
        roles = roles,
    )

    @Test
    fun typedBrandBuildsPayloadAndTrimsNames() {
        val result = GearFormRules.buildUnlistedPayload(
            form(brandName = "  自家小厂 ", modelName = " 手工杆 1 ", cueStyle = "snooker"),
        )
        assertEquals(
            GearFormResult.Success(
                GearUnlistedPayload(
                    category = "cue",
                    modelName = "手工杆 1",
                    brandId = null,
                    brandName = "自家小厂",
                    cueStyle = "snooker",
                ),
            ),
            result,
        )
    }

    @Test
    fun catalogBrandWinsOverTypedName() {
        val result = GearFormRules.buildUnlistedPayload(
            form(brandId = 12L, brandName = "残留的自填内容", modelName = "Pro 1"),
        )
        assertTrue(result is GearFormResult.Success)
        val payload = (result as GearFormResult.Success).payload
        assertEquals(12L, payload.brandId)
        assertNull(payload.brandName)
    }

    @Test
    fun breakJumpNeedsAtLeastOneRoleInStableOrder() {
        assertEquals(
            GearFormResult.Failure("请选择冲杆或跳杆"),
            GearFormRules.buildUnlistedPayload(form(category = "break_jump", brandId = 3L, modelName = "X", roles = emptyList())),
        )

        val both = GearFormRules.buildUnlistedPayload(
            form(category = "break_jump", brandId = 3L, modelName = "X", roles = listOf("jump", "break")),
        )
        assertTrue(both is GearFormResult.Success)
        val payload = (both as GearFormResult.Success).payload
        assertEquals(listOf("break", "jump"), payload.roles)
        assertNull(payload.cueStyle)
    }

    @Test
    fun everyRequiredFieldHasItsOwnMessage() {
        assertEquals(GearFormResult.Failure("请填写型号名称"), GearFormRules.buildUnlistedPayload(form(modelName = "   ")))
        assertEquals(GearFormResult.Failure("请选择品牌或填写品牌名称"), GearFormRules.buildUnlistedPayload(form(brandName = " ")))
        assertEquals(GearFormResult.Failure("请选择杆型"), GearFormRules.buildUnlistedPayload(form(cueStyle = "")))
        assertEquals(GearFormResult.Failure("请选择杆型"), GearFormRules.buildUnlistedPayload(form(cueStyle = "carom")))
        assertEquals(GearFormResult.Failure("装备类别无效"), GearFormRules.buildUnlistedPayload(form(category = "tip")))
    }

    @Test
    fun lengthLimitsCountUnicodeCodePointsIncludingEmoji() {
        val model = "型".repeat(GearFormRules.MODEL_NAME_MAX)
        assertTrue(GearFormRules.buildUnlistedPayload(form(modelName = model)) is GearFormResult.Success)
        assertEquals(
            GearFormResult.Failure("型号名称不能超过 64 个字"),
            GearFormRules.buildUnlistedPayload(form(modelName = "${model}型")),
        )

        val brand = "牌".repeat(GearFormRules.BRAND_NAME_MAX)
        assertTrue(GearFormRules.buildUnlistedPayload(form(brandName = brand)) is GearFormResult.Success)
        assertEquals(
            GearFormResult.Failure("品牌名称不能超过 32 个字"),
            GearFormRules.buildUnlistedPayload(form(brandName = "${brand}牌")),
        )

        val emojiModel = "🎱".repeat(GearFormRules.MODEL_NAME_MAX)
        assertTrue(GearFormRules.buildUnlistedPayload(form(modelName = emojiModel)) is GearFormResult.Success)
        assertEquals(
            GearFormResult.Failure("型号名称不能超过 64 个字"),
            GearFormRules.buildUnlistedPayload(form(modelName = "${emojiModel}🎱")),
        )
    }

    @Test
    fun toggleRoleKeepsBreakBeforeJump() {
        assertEquals(listOf("jump"), GearFormRules.toggleRole(emptyList(), "jump"))
        assertEquals(listOf("break", "jump"), GearFormRules.toggleRole(listOf("jump"), "break"))
        assertEquals(listOf("jump"), GearFormRules.toggleRole(listOf("break", "jump"), "break"))
    }
}
