package cn.dianzaozao.zhuifen.features.friends

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import java.time.Instant
import kotlin.math.max

/** 好友主页顶部战绩摘要，1:1 迁移自 `uniapp/utils/friend-homepage.js` 与 iOS `FriendHomepageRules.swift`。 */
data class FriendHomepageSummary(
    val hasMatches: Boolean,
    val heroTitle: String,
    val heroDesc: String,
    val totalMatchesText: String,
    val recordText: String,
    val recentMatchText: String,
    val emptyTitle: String,
    val emptyDesc: String,
    val battleSectionTitle: String,
    val hiddenTitle: String,
)

object FriendHomepageRules {
    const val BATTLE_SECTION_TITLE: String = "对方战绩"
    const val HIDDEN_TITLE: String = "对方已隐藏战绩"

    fun summary(
        totalMatches: Int,
        totalWins: Int,
        lastMatchAt: String,
        hidden: Boolean = false,
        now: Instant = Instant.now(),
    ): FriendHomepageSummary {
        if (hidden) {
            return FriendHomepageSummary(
                hasMatches = false,
                heroTitle = "",
                heroDesc = "",
                totalMatchesText = "",
                recordText = "",
                recentMatchText = "",
                emptyTitle = "",
                emptyDesc = "",
                battleSectionTitle = BATTLE_SECTION_TITLE,
                hiddenTitle = HIDDEN_TITLE,
            )
        }

        val matches = max(0, totalMatches)
        val wins = max(0, totalWins)
        val relativeTime = if (lastMatchAt.isEmpty()) "" else AppFormat.relativeTime(lastMatchAt, now = now)
        val recentMatchLabel = relativeTime.ifEmpty { "暂无记录" }
        val hasMatches = matches > 0

        return FriendHomepageSummary(
            hasMatches = hasMatches,
            heroTitle = "",
            heroDesc = "",
            totalMatchesText = "真实对局 $matches 场",
            recordText = "累计胜场 $wins 场",
            recentMatchText = "最近更新 $recentMatchLabel",
            emptyTitle = if (hasMatches) "" else "暂无战绩",
            emptyDesc = "",
            battleSectionTitle = BATTLE_SECTION_TITLE,
            hiddenTitle = HIDDEN_TITLE,
        )
    }
}
