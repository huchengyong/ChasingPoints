package cn.dianzaozao.zhuifen.features.achievement

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Star
import androidx.compose.ui.graphics.vector.ImageVector
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 迁移自 `uniapp/utils/achievement-page.js` 与 iOS `AchievementPageRules.swift`，成就与称号的展示规则。 */
data class AchievementCategoryGroup(
    val key: String,
    val label: String,
)

data class AchievementGroup(
    val key: String,
    val label: String,
    val items: List<AchievementDef>,
)

sealed interface TitleSelectionAction {
    data object Close : TitleSelectionAction
    data class Equip(val titleId: Long) : TitleSelectionAction
    data class Unequip(val titleId: Long) : TitleSelectionAction
}

object AchievementPageRules {
    val categoryGroups: List<AchievementCategoryGroup> = listOf(
        AchievementCategoryGroup(key = "match", label = "对局"),
        AchievementCategoryGroup(key = "wins", label = "胜场"),
        AchievementCategoryGroup(key = "streak", label = "连胜"),
        AchievementCategoryGroup(key = "tournament", label = "赛事历程"),
    )

    private val categoryLabelMap: Map<String, String> = mapOf(
        "wins" to "胜场",
        "streak" to "连胜",
        "special" to "特殊",
        "match" to "对局",
        "tournament" to "赛事",
        "social" to "社交",
    )

    private val gameTypeLabelMap: Map<Int, String> = mapOf(
        0 to "通用",
        1 to "斯诺克",
        2 to "九球追分",
        3 to "中式八球",
        4 to "美式九球",
    )

    private val titleSourceMap: Map<String, String> = mapOf(
        "achievement" to "成就",
        "season" to "赛季",
        "tournament" to "赛事",
        "成就" to "成就",
        "赛季" to "赛季",
        "赛事" to "赛事",
    )

    private val titleSourceClassMap: Map<String, String> = mapOf(
        "achievement" to "achievement",
        "season" to "season",
        "tournament" to "tournament",
        "成就" to "achievement",
        "赛季" to "season",
        "赛事" to "tournament",
    )

    private val titleSourceDescriptionMap: Map<String, String> = mapOf(
        "achievement" to "生涯成就",
        "season" to "赛季荣誉",
        "tournament" to "赛事荣誉",
        "成就" to "生涯成就",
        "赛季" to "赛季荣誉",
        "赛事" to "赛事荣誉",
    )

    fun categoryLabel(category: String?): String {
        val text = category.orEmpty()
        val mapped = categoryLabelMap[text]
        if (!mapped.isNullOrEmpty()) return mapped
        return text.ifEmpty { "其他" }
    }

    /** 分类图标：成就没有图片或图片加载失败时也用它；胜场和未知分类用奖杯。 */
    fun categoryIcon(category: String?): ImageVector = when (category) {
        "streak" -> Icons.Rounded.LocalFireDepartment
        "special" -> Icons.Rounded.Star
        "match" -> Icons.AutoMirrored.Rounded.FormatListBulleted
        "tournament" -> Icons.Rounded.Flag
        "social" -> Icons.Rounded.Group
        else -> Icons.Rounded.EmojiEvents
    }

    fun gameTypeLabel(gameType: Int): String =
        gameTypeLabelMap[gameType] ?: "通用"

    /** 按后端分类分组：已知分类按固定顺序在前，未知分类保持首次出现顺序排在后面。 */
    fun groupAchievementsByCategory(list: List<AchievementDef>): List<AchievementGroup> {
        val order = ArrayList<String>()
        val bucket = LinkedHashMap<String, MutableList<AchievementDef>>()
        for (item in list) {
            val key = item.category.ifEmpty { "other" }
            val existing = bucket[key]
            if (existing == null) {
                order.add(key)
                bucket[key] = mutableListOf(item)
            } else {
                existing.add(item)
            }
        }

        val groups = ArrayList<AchievementGroup>()
        for (group in categoryGroups) {
            val items = bucket[group.key] ?: continue
            groups.add(AchievementGroup(key = group.key, label = group.label, items = items))
        }
        val knownKeys = categoryGroups.mapTo(HashSet()) { it.key }
        for (key in order) {
            if (key !in knownKeys) {
                groups.add(
                    AchievementGroup(
                        key = key,
                        label = categoryLabel(key),
                        items = bucket[key].orEmpty(),
                    ),
                )
            }
        }
        return groups
    }

    /** 通用里程碑：`game_type == 0`，且不展示特殊分类。 */
    fun groupUniversalAchievements(list: List<AchievementDef>): List<AchievementGroup> =
        groupAchievementsByCategory(list.filter { it.gameType == 0 })
            .filter { it.key != "special" }

    fun filterSpecialtyAchievements(
        list: List<AchievementDef>,
        gameType: Int,
        unlockedOnly: Boolean = false,
    ): List<AchievementDef> {
        val selected = if (gameType in 1..4) gameType else 3
        return list.filter { item ->
            item.gameType == selected && (!unlockedOnly || item.unlocked)
        }
    }

    fun titleSourceLabel(source: String?): String {
        val text = source.orEmpty()
        val mapped = titleSourceMap[text]
        if (!mapped.isNullOrEmpty()) return mapped
        return text.ifEmpty { "其他" }
    }

    fun titleSourceClass(source: String?): String =
        titleSourceClassMap[source.orEmpty()] ?: "default"

    fun titleSourceDescription(title: TitleInfo): String {
        val source = title.sourceType ?: title.source
        val label = titleSourceDescriptionMap[source] ?: titleSourceLabel(source)
        val sourceName = title.sourceRefName?.trim().orEmpty()
        return if (sourceName.isEmpty()) label else "$label · $sourceName"
    }

    /** 已佩戴称号排到首位，其余保持接口顺序。 */
    fun sortTitleOptions(list: List<TitleInfo>): List<TitleInfo> {
        val index = list.indexOfFirst { it.equipped }
        if (index <= 0) return list
        val result = ArrayList<TitleInfo>(list.size)
        result.add(list[index])
        for (i in list.indices) {
            if (i != index) result.add(list[i])
        }
        return result
    }

    /** 荣誉项图标：赛季荣誉用日历，生涯成就和赛事荣誉用奖杯。 */
    fun honorIcon(sourceType: String): ImageVector =
        if (sourceType == "season") Icons.Rounded.CalendarMonth else Icons.Rounded.EmojiEvents

    /** 赛季挑战没有 CDN 图标时的兜底图标。 */
    fun challengeIcon(key: String): ImageVector = when {
        key.contains("wins") -> categoryIcon("wins")
        key.contains("tournament") -> categoryIcon("tournament")
        else -> categoryIcon("match")
    }

    /** 成就详情的进度：阈值缺失时按 1 计算，与小程序 `detail.vue` 一致。 */
    fun detailProgressPercent(progress: Int, threshold: Int, unlocked: Boolean): Int {
        if (unlocked) return 100
        val safeThreshold = if (threshold > 0) threshold else 1
        val percent = ((max(0, progress).toDouble() / safeThreshold.toDouble()) * 100.0).roundToInt()
        return min(100, percent)
    }

    fun resolveTitleSelection(currentTitleId: Long, selectedTitleId: Long): TitleSelectionAction {
        val current = max(0L, currentTitleId)
        val selected = max(0L, selectedTitleId)

        if (current == selected) return TitleSelectionAction.Close
        if (selected > 0L) return TitleSelectionAction.Equip(titleId = selected)
        return if (current > 0L) TitleSelectionAction.Unequip(titleId = current) else TitleSelectionAction.Close
    }
}
