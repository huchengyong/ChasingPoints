package cn.dianzaozao.zhuifen.features.match.rules

import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearMatchPayload
import cn.dianzaozao.zhuifen.core.domain.GearMatchResponse
import cn.dianzaozao.zhuifen.core.domain.GearMatchSide
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import cn.dianzaozao.zhuifen.features.gear.GearCategory
import cn.dianzaozao.zhuifen.features.gear.GearDisplayRules
import cn.dianzaozao.zhuifen.features.gear.GearItemStatus
import java.time.Instant
import java.time.ZoneId

/** 编辑草稿：只保存四个槽位当前选中的 id / 目录型号。 */
data class GearMatchDraft(
    val cueItemId: Long = 0L,
    val tipProduct: GearProductInfo? = null,
    val chalkProduct: GearProductInfo? = null,
    val breakItemId: Long = 0L,
)

/** 展示行：球杆 / 皮头 / 巧克 / 冲杆之一。 */
data class GearMatchRow(
    val key: String,
    val label: String,
    val title: String,
    val subtitle: String,
    val subject: Subject,
) {
    sealed interface Subject {
        data class Item(val item: GearItemInfo) : Subject
        data class Product(val product: GearProductInfo) : Subject
    }
}

data class GearMatchSideView(
    val recorded: Boolean,
    val rows: List<GearMatchRow>,
)

/** 逐条对应小程序 `utils/gear-match.js` 与 iOS `GearMatchRules.swift`。 */
object GearMatchRules {
    /** 服务端用这些原因拒绝：不是选手 / 对局未结束 / 对局不存在。卡片直接隐藏，不当作错误。 */
    val hiddenReasons: Set<String> = setOf("not_participant", "not_completed", "not_found")
    const val COMPLETED_STATUS: Int = 2

    fun shouldShowMatchGear(
        status: Int?,
        viewerRole: String = "",
        isPlayer1: Boolean = false,
        isSpectate: Boolean = false,
    ): Boolean {
        if (isSpectate) return false
        // 裁判不是参与者，is_player1 可能为 true，但用杆接口只对本场选手开放。
        if (viewerRole == "referee") return false
        if (status != COMPLETED_STATUS) return false
        return isPlayer1 || viewerRole == "player1" || viewerRole == "player2"
    }

    fun isHiddenResponse(response: GearMatchResponse?): Boolean {
        if (response == null) return false
        return !response.success && hiddenReasons.contains(response.reason.orEmpty())
    }

    fun describeSide(side: GearMatchSide?): GearMatchSideView {
        if (side == null || !side.recorded) {
            return GearMatchSideView(recorded = false, rows = emptyList())
        }
        val rows = buildList {
            side.cue?.let { cue ->
                add(
                    GearMatchRow(
                        key = "cue",
                        label = "球杆",
                        title = GearDisplayRules.itemTitle(cue),
                        subtitle = GearDisplayRules.itemSubtitle(cue),
                        subject = GearMatchRow.Subject.Item(cue),
                    ),
                )
            }
            side.tipProduct?.let { tip ->
                add(
                    GearMatchRow(
                        key = "tip",
                        label = "皮头",
                        title = GearDisplayRules.productTitle(tip),
                        subtitle = "",
                        subject = GearMatchRow.Subject.Product(tip),
                    ),
                )
            }
            side.chalkProduct?.let { chalk ->
                add(
                    GearMatchRow(
                        key = "chalk",
                        label = "巧克",
                        title = GearDisplayRules.productTitle(chalk),
                        subtitle = "",
                        subject = GearMatchRow.Subject.Product(chalk),
                    ),
                )
            }
            side.breakCue?.let { breakCue ->
                add(
                    GearMatchRow(
                        key = "break",
                        label = "冲杆",
                        title = GearDisplayRules.itemTitle(breakCue),
                        subtitle = GearDisplayRules.itemSubtitle(breakCue),
                        subject = GearMatchRow.Subject.Item(breakCue),
                    ),
                )
            }
        }
        return GearMatchSideView(recorded = true, rows = rows)
    }

    /** 「5月3日前可修改」；无法解析返回空串，由调用方决定是否展示。 */
    fun formatEditDeadline(
        text: String?,
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): String {
        val instant = AppFormat.parseDateTime(text, zoneId) ?: return ""
        val zdt = instant.atZone(zoneId)
        return "${zdt.monthValue.toString()}月${zdt.dayOfMonth.toString()}日前可修改"
    }

    /** 服务端给出 editable，同时按截止时间再核对一次，页面长时间停留后不会误导。 */
    fun canEdit(
        response: GearMatchResponse?,
        now: Instant = Instant.now(),
        zoneId: ZoneId = AppFormat.currentZoneId,
    ): Boolean {
        if (response == null || !response.success || response.editable != true) return false
        val deadline = AppFormat.parseDateTime(response.editDeadline, zoneId) ?: return true
        return now.isBefore(deadline)
    }

    fun draft(from: GearMatchSide?): GearMatchDraft = GearMatchDraft(
        cueItemId = from?.cue?.id ?: 0L,
        tipProduct = from?.tipProduct,
        chalkProduct = from?.chalkProduct,
        breakItemId = from?.breakCue?.id ?: 0L,
    )

    /** 换球杆时用这根杆当前的皮头与巧克预填；选「不记录」一并清空。 */
    fun applyCue(item: GearItemInfo?, to: GearMatchDraft): GearMatchDraft = GearMatchDraft(
        cueItemId = item?.id ?: 0L,
        tipProduct = item?.tipProduct,
        chalkProduct = item?.chalkProduct,
        breakItemId = to.breakItemId,
    )

    fun isDraftEmpty(draft: GearMatchDraft): Boolean =
        draft.cueItemId == 0L && draft.tipProduct == null && draft.chalkProduct == null && draft.breakItemId == 0L

    fun payload(
        matchId: Long,
        draft: GearMatchDraft,
        supportsBreak: Boolean = true,
    ): GearMatchPayload = GearMatchPayload(
        matchId = matchId,
        cueItemId = draft.cueItemId,
        tipProductId = draft.tipProduct?.id ?: 0L,
        chalkProductId = draft.chalkProduct?.id ?: 0L,
        breakItemId = if (supportsBreak) draft.breakItemId else 0L,
    )

    /** 补记历史对局：未删除的球杆都可选，已退役的也可以。 */
    fun cueOptions(items: List<GearItemInfo>): List<GearItemInfo> = items.filter {
        it.category == GearCategory.CUE.rawValue && it.status != GearItemStatus.DELETED.rawValue
    }

    fun breakOptions(items: List<GearItemInfo>): List<GearItemInfo> = items.filter {
        it.category == GearCategory.BREAK_JUMP.rawValue &&
            it.status != GearItemStatus.DELETED.rawValue &&
            it.roles.contains("break")
    }
}

data class GearMatchLoadResult(
    val stale: Boolean,
    val response: GearMatchResponse,
)

/** 带身份校验的读取器：只认最新一次读取；读取期间切号、退出或再次读取，旧响应一律丢弃。 */
class GearMatchLoader(
    private val request: suspend (Long) -> GearMatchResponse,
    private val readIdentity: () -> Identity,
) {
    data class Identity(
        val userId: Long?,
        val generation: Int?,
    )

    private val lock = Any()
    private var sequence: Int = 0

    suspend fun load(matchId: Long): GearMatchLoadResult {
        val identity = readIdentity()
        val current = synchronized(lock) {
            sequence += 1
            sequence
        }
        val response = request(matchId)
        val isStale = synchronized(lock) {
            current != sequence || identity != readIdentity()
        }
        return GearMatchLoadResult(stale = isStale, response = response)
    }

    /** 页面卸载或本场对局变化时调用：进行中的读取不再回写。 */
    fun cancel() {
        synchronized(lock) {
            sequence += 1
        }
    }
}
