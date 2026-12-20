package cn.dianzaozao.zhuifen.features.profile

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import java.time.Instant
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 会员成长卡：1:1 迁移 iOS `MemberGrowth.swift` 与小程序 `member-center.js`。 */
data class MemberGrowthCard(
    val statusText: String,
    val level: Int,
    val levelLabel: String,
    val growthPoints: Int,
    val growthPointsText: String,
    val todayGrowthCount: Int,
    val dailyCap: Int,
    val todayProgressText: String,
    val frozen: Boolean,
    val description: String,
    val nextLevelText: String,
    /** 已是最高成长等级时为 null。 */
    val nextLevel: Int?,
    val progressPercent: Int,
) {
    private data class GrowthLevelSpec(
        val level: Int,
        val threshold: Int,
    )

    companion object {
        private const val DEFAULT_DAILY_CAP = 8
        private val LEVELS = listOf(
            GrowthLevelSpec(1, 0),
            GrowthLevelSpec(2, 10),
            GrowthLevelSpec(3, 40),
            GrowthLevelSpec(4, 120),
            GrowthLevelSpec(5, 300),
        )

        /** `status` 为 null 等同 JS 传入 `{}`。 */
        fun resolve(status: MemberStatus?, now: Instant = Instant.now()): MemberGrowthCard {
            val expiresAtText = status?.memberExpiresAt.orEmpty().trim()
            val expiresAt = AppFormat.parseDateTime(expiresAtText)
            val isActive = status?.isActive == true && (expiresAt != null && expiresAt.isAfter(now))

            val growthPoints = safeInteger(status?.growthPoints)
            val dailyCap = resolveDailyCap(status?.growthDailyCap)
            val todayGrowthCount = min(dailyCap, safeInteger(status?.todayGrowthCount))
            val currentLevel = resolveCurrentLevel(
                growthPoints = growthPoints,
                explicitLevel = status?.growthLevel,
            )
            val nextLevel = resolveNextLevel(currentLevel = currentLevel, status = status)
            val explicitRemaining = safeInteger(status?.remainingGrowthPoints)
            val remainingPoints = if (explicitRemaining > 0) {
                explicitRemaining
            } else {
                nextLevel?.let { max(0, it.threshold - growthPoints) } ?: 0
            }
            val frozen = !isActive && expiresAtText.isNotEmpty()
            val hasGrowthProfile = frozen || growthPoints > 0 || todayGrowthCount > 0

            var statusText = "待开启"
            var description = ""
            var nextLevelText = "开通VIP后，完成真实对局可累计成长"

            if (isActive) {
                statusText = "成长中"
                description = "当前已累计 $growthPoints 点成长值，今日已计入 $todayGrowthCount/$dailyCap 场真实对局。"
                nextLevelText = nextLevel?.let { "距 Lv${it.level} 还差 $remainingPoints 场" }
                    ?: "当前已达到最高成长等级"
            } else if (frozen && hasGrowthProfile) {
                statusText = "成长已冻结"
                description = "VIP已于 $expiresAtText 到期，当前成长已冻结，续开后恢复继续成长。"
                nextLevelText = nextLevel?.let { "续开后，再完成 $remainingPoints 场可升到 Lv${it.level}" }
                    ?: "续开后继续保留当前最高成长等级"
            }

            return MemberGrowthCard(
                statusText = statusText,
                level = currentLevel.level,
                levelLabel = "Lv${currentLevel.level}",
                growthPoints = growthPoints,
                growthPointsText = "成长值 $growthPoints",
                todayGrowthCount = todayGrowthCount,
                dailyCap = dailyCap,
                todayProgressText = "今日已计入 $todayGrowthCount/$dailyCap",
                frozen = frozen,
                description = description,
                nextLevelText = nextLevelText,
                nextLevel = nextLevel?.level,
                progressPercent = resolveProgressPercent(
                    growthPoints = growthPoints,
                    currentLevel = currentLevel,
                    nextLevel = nextLevel,
                ),
            )
        }

        private fun safeInteger(value: Int?): Int = max(0, value ?: 0)

        private fun resolveDailyCap(value: Int?): Int {
            val normalized = safeInteger(value)
            return max(1, if (normalized == 0) DEFAULT_DAILY_CAP else normalized)
        }

        private fun resolveCurrentLevel(
            growthPoints: Int,
            explicitLevel: Int?,
        ): GrowthLevelSpec {
            val normalizedLevel = safeInteger(explicitLevel)
            if (normalizedLevel > 0) {
                LEVELS.firstOrNull { it.level == normalizedLevel }?.let { return it }
                return GrowthLevelSpec(normalizedLevel, growthPoints)
            }

            var current = LEVELS.first()
            for (item in LEVELS) {
                if (growthPoints < item.threshold) break
                current = item
            }
            return current
        }

        private fun resolveNextLevel(
            currentLevel: GrowthLevelSpec,
            status: MemberStatus?,
        ): GrowthLevelSpec? {
            val explicitLevel = safeInteger(status?.nextGrowthLevel)
            if (explicitLevel > 0) {
                LEVELS.firstOrNull { it.level == explicitLevel }?.let { return it }
                return GrowthLevelSpec(explicitLevel, safeInteger(status?.nextGrowthLevelPoints))
            }
            return LEVELS.firstOrNull { it.level == currentLevel.level + 1 }
        }

        private fun resolveProgressPercent(
            growthPoints: Int,
            currentLevel: GrowthLevelSpec,
            nextLevel: GrowthLevelSpec?,
        ): Int {
            if (nextLevel == null) return 100
            val segmentPoints = nextLevel.threshold - currentLevel.threshold
            if (segmentPoints <= 0) return 100
            val completed = max(0, growthPoints - currentLevel.threshold)
            val percent = ((completed.toDouble() / segmentPoints.toDouble()) * 100.0).roundToInt()
            return min(100, percent)
        }
    }
}
