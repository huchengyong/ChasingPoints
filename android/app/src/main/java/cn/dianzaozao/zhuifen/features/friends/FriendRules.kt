package cn.dianzaozao.zhuifen.features.friends

import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.FriendHomepageTarget
import cn.dianzaozao.zhuifen.core.domain.OpponentRecordTarget
import cn.dianzaozao.zhuifen.features.help.FeedbackCategory
import cn.dianzaozao.zhuifen.features.help.FeedbackTarget
import java.time.Instant
import kotlin.math.max

/** 1:1 迁移自 `uniapp/utils/friend-entry.js` 与 iOS `FriendRules.swift` 的好友规则。 */
object FriendRules {
    fun displayName(nickname: String): String =
        nickname.ifEmpty { "球友" }

    /** 与 JS `resolveFriendUserId` 一致：优先 user_id，缺失或非法时退回关系记录 id。 */
    fun friendUserId(userId: Long, id: Long = 0L): Long {
        if (userId > 0L) return userId
        return if (id > 0L) id else 0L
    }

    fun applicantUserId(fromUserId: Long, userId: Long = 0L): Long =
        friendUserId(userId = fromUserId, id = userId)

    fun searchStatus(isFriend: Boolean, hasPendingRequest: Boolean): FriendSearchStatus {
        if (isFriend) return FriendSearchStatus.FRIEND
        return if (hasPendingRequest) FriendSearchStatus.PENDING else FriendSearchStatus.ADDABLE
    }

    /** 好友列表角标：超过 99 显示 99+，为 0 时不显示。 */
    fun pendingBadgeText(count: Int): String? {
        if (count <= 0) return null
        return if (count > 99) "99+" else count.toString()
    }

    fun deleteConfirmMessage(nickname: String): String =
        "确定删除好友「${displayName(nickname)}」吗？删除后将解除好友关系，需重新申请才能添加。"

    fun blacklistConfirmMessage(nickname: String): String =
        "确定将「${displayName(nickname)}」加入黑名单吗？加入后会自动删除好友，并阻止彼此再次搜索和添加。可在 设置 - 黑名单 中移出。"

    fun rejectAndBlacklistConfirmMessage(nickname: String): String =
        "确定拒绝并拉黑「${displayName(nickname)}」吗？拉黑后对方将无法再搜索或添加你。可在 设置 - 黑名单 中移出。"

    fun unblacklistConfirmMessage(nickname: String): String =
        "确定将「${displayName(nickname)}」移出黑名单吗？移出后对方可以重新搜索并添加你。"

    fun requestMessage(message: String): String? {
        val trimmed = message.trim()
        return trimmed.ifEmpty { null }
    }

    fun requestStatusText(status: Int): String =
        if (status == 1) "已接受" else "已拒绝"

    /** 申请时间：无法解析时与 JS 一样回退成原始字符串。 */
    fun requestTime(createdAt: String, now: Instant = Instant.now()): String {
        if (createdAt.isEmpty()) return ""
        if (AppFormat.parseDateTime(createdAt) == null) return createdAt
        return AppFormat.relativeTime(createdAt, now = now)
    }

    /** 拉黑时间：`relativeTime` + 「拉黑」。 */
    fun blockedTime(createdAt: String, now: Instant = Instant.now()): String {
        if (createdAt.isEmpty()) return ""
        if (AppFormat.parseDateTime(createdAt) == null) return createdAt
        return "${AppFormat.relativeTime(createdAt, now = now)}拉黑"
    }

    fun removeBlacklist(items: List<FriendBlacklistItem>, userId: Long): List<FriendBlacklistItem> =
        items.filter { it.friendUserId != userId }

    fun homepageTarget(friend: FriendInfo): FriendHomepageTarget = FriendHomepageTarget(
        userId = friend.friendUserId,
        name = friend.nickname,
        avatar = friend.avatar,
        rankName = friend.rankName,
        vipLevel = max(0, friend.vipLevel),
        rankLevel = max(0, friend.rankLevel),
    )

    fun homepageRoute(friend: FriendInfo): AppRoute =
        AppRoute.FriendHomepage(target = homepageTarget(friend))

    fun opponentRecordTarget(friend: FriendInfo): OpponentRecordTarget = OpponentRecordTarget(
        userId = friend.friendUserId,
        name = displayName(friend.nickname),
        avatar = friend.avatar,
    )

    fun opponentRecordRoute(friend: FriendInfo): AppRoute =
        AppRoute.OpponentRecord(target = opponentRecordTarget(friend))

    fun reportFeedbackPrefill(target: FriendHomepageTarget): String =
        "【用户举报】用户：${displayName(target.name)}\n举报原因："

    fun reportFeedbackRoute(target: FriendHomepageTarget): AppRoute = AppRoute.Feedback(
        prefill = reportFeedbackPrefill(target),
        category = FeedbackCategory.REPORT,
        target = FeedbackTarget.user(target.userId),
    )
}
