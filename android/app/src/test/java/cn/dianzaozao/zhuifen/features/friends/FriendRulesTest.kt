package cn.dianzaozao.zhuifen.features.friends

import cn.dianzaozao.zhuifen.app.AppRoute
import cn.dianzaozao.zhuifen.core.domain.AppFormat
import cn.dianzaozao.zhuifen.core.domain.FriendHomepageTarget
import cn.dianzaozao.zhuifen.features.help.FeedbackCategory
import cn.dianzaozao.zhuifen.features.help.FeedbackTarget
import cn.dianzaozao.zhuifen.core.domain.OpponentRecordTarget
import cn.dianzaozao.zhuifen.core.network.ApiClient
import java.time.Instant
import kotlinx.serialization.builtins.ListSerializer
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 好友规则测试，1:1 对齐 iOS `FriendRulesTests.swift` 与小程序 `friend-entry.test.mjs`。 */
class FriendRulesTest {
    private val now: Instant = AppFormat.parseDateTime("2026-10-11 12:00:00")!!

    @Test
    fun friendUserIdPrefersBackendUserId() {
        assertEquals(18L, FriendRules.friendUserId(userId = 18L, id = 3L))
        assertEquals(3L, FriendRules.friendUserId(userId = 0L, id = 3L))
        assertEquals(0L, FriendRules.friendUserId(userId = 0L, id = 0L))
    }

    @Test
    fun friendListDecodesCanonicalUserId() {
        val raw = JSONArray(
            listOf(
                FriendFixtures.friendObj(id = 3L, userId = 28L, nickname = "球友 A"),
                FriendFixtures.friendObj(id = 4L, userId = 0L, nickname = "球友 B"),
            ),
        ).toString()
        val items = ApiClient.defaultJson().decodeFromString(ListSerializer(FriendInfo.serializer()), raw)

        assertEquals(28L, items[0].friendUserId)
        assertEquals("user_id 缺失时退回关系记录 id", 4L, items[1].friendUserId)
    }

    @Test
    fun homepageRouteCarriesIdentityNeededByLiteHomepage() {
        val friend = FriendInfo(
            id = 3L,
            userId = 66L,
            nickname = "球友 D",
            avatar = "",
            rankLevel = 4,
            rankName = "星耀",
            vipLevel = 3,
            createdAt = "2026-10-01 12:00:00",
        )

        assertEquals(
            AppRoute.FriendHomepage(
                target = FriendHomepageTarget(
                    userId = 66L,
                    name = "球友 D",
                    avatar = "",
                    rankName = "星耀",
                    vipLevel = 3,
                    rankLevel = 4,
                ),
            ),
            FriendRules.homepageRoute(friend),
        )
    }

    @Test
    fun opponentRecordRouteCarriesTargetContext() {
        val friend = FriendInfo(
            id = 3L,
            userId = 52L,
            nickname = "球友 B",
            avatar = "",
            rankLevel = 0,
            rankName = "",
            vipLevel = 0,
            createdAt = "2026-10-01 12:00:00",
        )

        assertEquals(
            AppRoute.OpponentRecord(
                target = OpponentRecordTarget(userId = 52L, name = "球友 B", avatar = ""),
            ),
            FriendRules.opponentRecordRoute(friend),
        )
    }

    @Test
    fun searchStatusMapsFriendAndPending() {
        assertEquals(FriendSearchStatus.FRIEND, FriendRules.searchStatus(isFriend = true, hasPendingRequest = true))
        assertEquals(FriendSearchStatus.PENDING, FriendRules.searchStatus(isFriend = false, hasPendingRequest = true))
        assertEquals(FriendSearchStatus.ADDABLE, FriendRules.searchStatus(isFriend = false, hasPendingRequest = false))
    }

    @Test
    fun applicantUserIdPrefersFromUserId() {
        assertEquals(52L, FriendRules.applicantUserId(fromUserId = 52L, userId = 18L))
        assertEquals(18L, FriendRules.applicantUserId(fromUserId = 0L, userId = 18L))
    }

    @Test
    fun confirmCopyFallsBackToBallFriend() {
        assertEquals("球友", FriendRules.displayName(""))
        assertEquals(
            "确定删除好友「球友 B」吗？删除后将解除好友关系，需重新申请才能添加。",
            FriendRules.deleteConfirmMessage("球友 B"),
        )
        assertEquals(
            "确定将「球友 B」加入黑名单吗？加入后会自动删除好友，并阻止彼此再次搜索和添加。可在 设置 - 黑名单 中移出。",
            FriendRules.blacklistConfirmMessage("球友 B"),
        )
        assertEquals(
            "确定拒绝并拉黑「球友」吗？拉黑后对方将无法再搜索或添加你。可在 设置 - 黑名单 中移出。",
            FriendRules.rejectAndBlacklistConfirmMessage(""),
        )
        assertEquals(
            "确定将「球友 B」移出黑名单吗？移出后对方可以重新搜索并添加你。",
            FriendRules.unblacklistConfirmMessage("球友 B"),
        )
    }

    @Test
    fun requestMessageAndStatusCopy() {
        assertNull(FriendRules.requestMessage(""))
        assertNull(FriendRules.requestMessage("   "))
        assertEquals("一起打球", FriendRules.requestMessage("一起打球"))
        assertEquals("已接受", FriendRules.requestStatusText(1))
        assertEquals("已拒绝", FriendRules.requestStatusText(2))
    }

    @Test
    fun requestAndBlockedTime() {
        assertEquals("3天前", FriendRules.requestTime("2026-10-08 12:00:00", now = now))
        assertEquals("3天前拉黑", FriendRules.blockedTime("2026-10-08 12:00:00", now = now))
        assertEquals("", FriendRules.requestTime("", now = now))
        assertEquals("不是时间", FriendRules.blockedTime("不是时间", now = now))
    }

    @Test
    fun removeBlacklistKeepsOtherItems() {
        val items = listOf(
            FriendBlacklistItem(userId = 66L, nickname = "A", avatar = "", createdAt = ""),
            FriendBlacklistItem(userId = 67L, nickname = "B", avatar = "", createdAt = ""),
        )

        assertEquals(listOf(67L), FriendRules.removeBlacklist(items, userId = 66L).map { it.userId })
    }

    @Test
    fun pendingBadgeCapsAt99Plus() {
        assertNull(FriendRules.pendingBadgeText(0))
        assertNull(FriendRules.pendingBadgeText(-3))
        assertEquals("5", FriendRules.pendingBadgeText(5))
        assertEquals("99", FriendRules.pendingBadgeText(99))
        assertEquals("99+", FriendRules.pendingBadgeText(100))
    }

    @Test
    fun reportFeedbackPrefillIncludesUserNameAndId() {
        val target = FriendHomepageTarget(
            userId = 66L,
            name = "球友 D",
            avatar = "",
            rankName = "",
            vipLevel = 0,
            rankLevel = 0,
        )
        assertEquals(
            "【用户举报】用户：球友 D\n举报原因：",
            FriendRules.reportFeedbackPrefill(target),
        )
        assertEquals(
            AppRoute.Feedback(
                prefill = "【用户举报】用户：球友 D\n举报原因：",
                category = FeedbackCategory.REPORT,
                target = FeedbackTarget.user(66L),
            ),
            FriendRules.reportFeedbackRoute(target),
        )
    }
}
