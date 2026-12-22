package cn.dianzaozao.zhuifen.features.gear

data class GearOption(
    val value: String,
    val label: String,
)

/** 登记未收录型号的请求体，只包含用户实际填写的字段。 */
data class GearUnlistedPayload(
    val category: String,
    val modelName: String,
    val brandId: Long? = null,
    val brandName: String? = null,
    val cueStyle: String? = null,
    val roles: List<String>? = null,
)

data class GearUnlistedForm(
    val category: String = GearCategory.CUE.rawValue,
    val brandId: Long = 0L,
    val brandName: String = "",
    val modelName: String = "",
    val cueStyle: String = "",
    val roles: List<String> = emptyList(),
)

/** 校验结果直接用文案表示失败原因，页面上原样展示。 */
sealed interface GearFormResult {
    data class Success(val payload: GearUnlistedPayload) : GearFormResult
    data class Failure(val message: String) : GearFormResult
}

/**
 * 登记未收录型号的表单校验与请求体构造（纯函数），对应小程序 `utils/gear-form.js` 与 iOS `GearFormRules.swift`。
 * 长度按 Unicode code point 计数，与后端按 rune 计数一致。
 */
object GearFormRules {
    const val BRAND_NAME_MAX = 32
    const val MODEL_NAME_MAX = 64

    val cueStyleOptions: List<GearOption> = listOf(
        GearOption(value = "snooker", label = "斯诺克 / 中式杆"),
        GearOption(value = "pool", label = "美式杆"),
    )

    val roleOptions: List<GearOption> = listOf(
        GearOption(value = "break", label = "冲杆"),
        GearOption(value = "jump", label = "跳杆"),
    )

    private fun charCount(text: String): Int = text.codePointCount(0, text.length)

    fun toggleRole(roles: List<String>, role: String): List<String> {
        val next = if (roles.contains(role)) roles.filter { it != role } else roles + role
        // 固定顺序，和后端存储一致
        return roleOptions.map { it.value }.filter { next.contains(it) }
    }

    /** brandId > 0 表示选了目录品牌；否则必须填写自填品牌名。 */
    fun buildUnlistedPayload(form: GearUnlistedForm): GearFormResult {
        if (form.category != GearCategory.CUE.rawValue && form.category != GearCategory.BREAK_JUMP.rawValue) {
            return GearFormResult.Failure("装备类别无效")
        }

        val modelName = form.modelName.trim()
        if (modelName.isEmpty()) {
            return GearFormResult.Failure("请填写型号名称")
        }
        if (charCount(modelName) > MODEL_NAME_MAX) {
            return GearFormResult.Failure("型号名称不能超过 $MODEL_NAME_MAX 个字")
        }

        val brandId = if (form.brandId > 0L) form.brandId else 0L
        val brandName = if (brandId > 0L) "" else form.brandName.trim()
        if (brandId == 0L) {
            if (brandName.isEmpty()) {
                return GearFormResult.Failure("请选择品牌或填写品牌名称")
            }
            if (charCount(brandName) > BRAND_NAME_MAX) {
                return GearFormResult.Failure("品牌名称不能超过 $BRAND_NAME_MAX 个字")
            }
        }

        val base = GearUnlistedPayload(
            category = form.category,
            modelName = modelName,
            brandId = if (brandId > 0L) brandId else null,
            brandName = if (brandId > 0L) null else brandName,
        )

        return if (form.category == GearCategory.CUE.rawValue) {
            if (cueStyleOptions.none { it.value == form.cueStyle }) {
                GearFormResult.Failure("请选择杆型")
            } else {
                GearFormResult.Success(base.copy(cueStyle = form.cueStyle))
            }
        } else {
            val roles = roleOptions.map { it.value }.filter { form.roles.contains(it) }
            if (roles.isEmpty()) {
                GearFormResult.Failure("请选择冲杆或跳杆")
            } else {
                GearFormResult.Success(base.copy(roles = roles))
            }
        }
    }
}
