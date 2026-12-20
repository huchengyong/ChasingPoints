package cn.dianzaozao.zhuifen.features.gear

import cn.dianzaozao.zhuifen.core.config.AppConfiguration
import cn.dianzaozao.zhuifen.core.domain.CdnAsset
import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.domain.GearDefaultInfo
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import java.util.Locale
import kotlin.math.round

/** 装备类别，取值与后端一致。 */
enum class GearCategory(val rawValue: String, val label: String) {
    CUE("cue", "球杆"),
    BREAK_JUMP("break_jump", "冲杆 / 跳杆"),
    TIP("tip", "皮头"),
    CHALK("chalk", "巧克");

    companion object {
        fun fromRawValue(value: String?): GearCategory? =
            entries.firstOrNull { it.rawValue == value }
    }
}

enum class GearSlot(val rawValue: String) {
    CUE("cue"),
    BREAK("break"),
}

enum class GearItemStatus(val rawValue: Int) {
    ACTIVE(1),
    RETIRED(2),
    DELETED(3),
}

/** 主力设置行：某个球种的主力球杆与主力冲杆。 */
data class GearMainRow(
    val gameType: Int,
    val label: String,
    val supportsBreak: Boolean,
    val cue: GearItemInfo?,
    val breakCue: GearItemInfo?,
)

/** 装备页分组：退役单独一组，其余按球杆、冲杆跳杆分组；已删除的不展示。 */
data class GearGroups(
    val cues: List<GearItemInfo> = emptyList(),
    val breakJump: List<GearItemInfo> = emptyList(),
    val retired: List<GearItemInfo> = emptyList(),
)

data class GearSpec(
    val key: String,
    val label: String,
    val value: String,
)

/** 图片主体：装备取所属目录型号的图，目录型号取自身。 */
data class GearImageSource(
    val category: String,
    val house: Boolean = false,
    val cueStyle: String? = null,
    val roles: List<String> = emptyList(),
    val imagePath: String? = null,
) {
    companion object {
        fun fromItem(item: GearItemInfo): GearImageSource = GearImageSource(
            category = item.category,
            house = item.house,
            cueStyle = item.cueStyle,
            roles = item.roles,
            imagePath = item.product?.imagePath,
        )

        fun fromProduct(product: GearProductInfo): GearImageSource = GearImageSource(
            category = product.category,
            house = product.house,
            cueStyle = product.cueStyle,
            roles = product.roles,
            imagePath = product.imagePath,
        )
    }
}

data class GearImageUrls(
    val src: String?,
    val fallback: String?,
)

/** 装备展示规则，对应小程序 `utils/gear-display.js` 与 iOS `GearDisplayRules.swift`。 */
object GearDisplayRules {
    const val MAX_ITEMS = 30
    const val UNLISTED_MODEL_NAME = "未收录型号"

    const val SNOOKER_CUE_IMAGE = "/static/images/gear/gear-cue-snooker-default.png"
    const val POOL_CUE_IMAGE = "/static/images/gear/gear-cue-pool-default.png"
    const val HOUSE_CUE_IMAGE = "/static/images/gear/gear-house-cue-default.png"
    const val BREAK_CUE_IMAGE = "/static/images/gear/gear-break-cue-default.png"
    const val JUMP_CUE_IMAGE = "/static/images/gear/gear-jump-cue-default.png"
    const val TIP_IMAGE = "/static/images/gear/gear-tip-default.png"
    const val CHALK_IMAGE = "/static/images/gear/gear-chalk-default.png"

    /** 后台只允许这个形态的目录图路径；不合规一律回退默认图，不信任服务端返回的任意地址。 */
    private val IMAGE_PATH_REGEX = Regex(
        "^/static/images/gear/[A-Za-z0-9][A-Za-z0-9._-]*\\.(?:png|webp)$",
    )

    fun isGearImagePath(path: String?): Boolean {
        if (path.isNullOrEmpty() || !CdnAsset.isCdnPath(path)) return false
        return IMAGE_PATH_REGEX.matches(path)
    }

    fun defaultImagePath(
        category: String,
        house: Boolean = false,
        cueStyle: String? = null,
        roles: List<String> = emptyList(),
    ): String = when (category) {
        GearCategory.TIP.rawValue -> TIP_IMAGE
        GearCategory.CHALK.rawValue -> CHALK_IMAGE
        GearCategory.BREAK_JUMP.rawValue ->
            if (roles.contains("break")) BREAK_CUE_IMAGE else JUMP_CUE_IMAGE
        else -> when {
            house -> HOUSE_CUE_IMAGE
            cueStyle == "pool" -> POOL_CUE_IMAGE
            else -> SNOOKER_CUE_IMAGE
        }
    }

    fun image(
        source: GearImageSource,
        cdnBaseUrl: String = AppConfiguration.cdnBaseUrl,
    ): GearImageUrls {
        val fallbackPath = defaultImagePath(
            category = source.category,
            house = source.house,
            cueStyle = source.cueStyle,
            roles = source.roles,
        )
        val path = if (isGearImagePath(source.imagePath)) source.imagePath!! else fallbackPath
        return GearImageUrls(
            src = CdnAsset.urlFor(path, cdnBaseUrl),
            fallback = CdnAsset.urlFor(fallbackPath, cdnBaseUrl),
        )
    }

    /** 官方规格：品牌没有提供的项目不展示（后端用 0 表示未提供），重量同时给出克与盎司。 */
    fun specs(product: GearProductInfo?): List<GearSpec> {
        if (product == null) return emptyList()
        return buildList {
            val length = product.lengthMm
            if (length != null && length > 0) {
                add(GearSpec(key = "length", label = "长度", value = "$length mm"))
            }
            val grams = product.weightG
            if (grams != null && grams > 0) {
                val ounces = String.format(Locale.US, "%.1f", grams.toDouble() / 28.3495)
                add(GearSpec(key = "weight", label = "重量", value = "$grams g（$ounces oz）"))
            }
            val diameter = product.tipDiameterMm
            if (diameter != null && diameter > 0.0) {
                add(GearSpec(key = "tipDiameter", label = "皮头直径", value = "${trimNumber(diameter)} mm"))
            }
        }
    }

    /** 最多两位小数并去掉尾零，与 JS `Number(v.toFixed(2))` 与 iOS `trimNumber` 一致。 */
    private fun trimNumber(value: Double): String {
        val rounded = round(value * 100.0) / 100.0
        var text = String.format(Locale.US, "%.2f", rounded)
        while (text.endsWith('0')) {
            text = text.dropLast(1)
        }
        if (text.endsWith('.')) {
            text = text.dropLast(1)
        }
        return text
    }

    fun roles(roles: List<String>): String = buildList {
        if (roles.contains("break")) add("冲杆")
        if (roles.contains("jump")) add("跳杆")
    }.joinToString(" · ")

    fun cueStyle(cueStyle: String?): String = when (cueStyle) {
        "pool" -> "美式杆"
        "snooker" -> "斯诺克 / 中式杆"
        else -> ""
    }

    /** 装备标题：品牌 + 型号；球房公用条目没有品牌，只显示型号名。 */
    fun itemTitle(item: GearItemInfo?): String {
        if (item == null) return ""
        val parts = listOf(item.brandName, item.modelName)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return if (parts.isEmpty()) "未命名装备" else parts.joinToString(" ")
    }

    /** 装备副标题：球杆显示杆型，冲跳装备显示身份；未收录型号加一个提示。 */
    fun itemSubtitle(item: GearItemInfo?): String {
        if (item == null) return ""
        val base = if (item.category == GearCategory.BREAK_JUMP.rawValue) {
            roles(item.roles)
        } else {
            if (item.house) "球房公用" else cueStyle(item.cueStyle)
        }
        return listOf(base, if (item.unlisted) "未收录" else "")
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
    }

    fun productTitle(product: GearProductInfo?): String {
        if (product == null) return ""
        return listOf(product.brandName, product.name)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }

    /** 目录卡片副标题：杆型或身份 + 长度与皮头直径（重量只取克数）。 */
    fun productSubtitle(product: GearProductInfo?): String {
        if (product == null) return ""
        return buildList {
            if (product.category == GearCategory.CUE.rawValue) {
                val style = cueStyle(product.cueStyle)
                if (style.isNotEmpty()) add(style)
            } else if (product.category == GearCategory.BREAK_JUMP.rawValue) {
                val rolesLabel = roles(product.roles)
                if (rolesLabel.isNotEmpty()) add(rolesLabel)
            }
            for (spec in specs(product)) {
                add(if (spec.key == "weight") spec.value.substringBefore("（") else spec.value)
            }
        }.joinToString(" · ")
    }

    fun groups(items: List<GearItemInfo>): GearGroups {
        val cues = mutableListOf<GearItemInfo>()
        val breakJump = mutableListOf<GearItemInfo>()
        val retired = mutableListOf<GearItemInfo>()
        for (item in items) {
            when {
                item.status == GearItemStatus.DELETED.rawValue -> continue
                item.status == GearItemStatus.RETIRED.rawValue -> retired.add(item)
                item.category == GearCategory.BREAK_JUMP.rawValue -> breakJump.add(item)
                else -> cues.add(item)
            }
        }
        return GearGroups(cues = cues, breakJump = breakJump, retired = retired)
    }

    fun isActive(item: GearItemInfo?): Boolean =
        item?.status == GearItemStatus.ACTIVE.rawValue

    fun canBeMainCue(item: GearItemInfo?): Boolean =
        isActive(item) && item?.category == GearCategory.CUE.rawValue

    fun canBeMainBreakCue(item: GearItemInfo?): Boolean =
        isActive(item) &&
            item?.category == GearCategory.BREAK_JUMP.rawValue &&
            item.roles.contains("break")

    /** 某个槽位可选的主力装备：只有在用的球杆能做主力球杆，只有在用且带冲杆身份的冲跳装备能做主力冲杆。 */
    fun mainCandidates(items: List<GearItemInfo>, slot: GearSlot): List<GearItemInfo> =
        items.filter { if (slot == GearSlot.BREAK) canBeMainBreakCue(it) else canBeMainCue(it) }

    /** 主力设置视图：按球种固定顺序列出，斯诺克没有冲杆槽位。 */
    fun defaultsView(defaults: List<GearDefaultInfo>, items: List<GearItemInfo>): List<GearMainRow> {
        val itemById = linkedMapOf<Long, GearItemInfo>()
        for (item in items) {
            itemById.putIfAbsent(item.id, item)
        }
        fun pick(gameType: Int, slot: GearSlot): GearItemInfo? {
            val entry = defaults.firstOrNull { it.gameType == gameType && it.slot == slot.rawValue }
                ?: return null
            return itemById[entry.itemId]
        }
        return GameTypeCatalog.ordered.map { option ->
            val supportsBreak = option.value != 1
            GearMainRow(
                gameType = option.value,
                label = option.label,
                supportsBreak = supportsBreak,
                cue = pick(option.value, GearSlot.CUE),
                breakCue = if (supportsBreak) pick(option.value, GearSlot.BREAK) else null,
            )
        }
    }

    /** 装备卡片上的主力标签：球杆写「中式八球 主力」，冲杆写「中式八球 冲杆主力」。 */
    fun mainGameLabels(defaults: List<GearDefaultInfo>, itemId: Long): List<String> =
        GameTypeCatalog.ordered.flatMap { option ->
            defaults
                .filter { it.itemId == itemId && it.gameType == option.value }
                .map { "${option.label} ${if (it.slot == GearSlot.BREAK.rawValue) "冲杆主力" else "主力"}" }
        }
}
