package cn.dianzaozao.zhuifen.features.friends

import cn.dianzaozao.zhuifen.core.domain.FriendHomepageTarget
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import cn.dianzaozao.zhuifen.core.state.ResourceLoader
import cn.dianzaozao.zhuifen.features.opponents.OpponentCard
import cn.dianzaozao.zhuifen.features.opponents.OpponentRecordRules
import java.time.Instant

/**
 * 好友主页状态：一次读取目标好友的战绩列表，概览与战斗卡都从同一份数据推导。
 *
 * 1:1 复刻 iOS `FriendHomepageModel.swift`。
 */
class FriendHomepageModel(
    private val session: SessionStore,
    val target: FriendHomepageTarget,
    private val api: FriendApi = FriendApi(session),
    internal val now: () -> Instant = Instant::now,
) {
    internal data class PreloadedSnapshot(
        val data: FriendHomepageData?,
        val failure: LoadFailure?,
        val refreshError: String?,
    )

    val loader: ResourceLoader<FriendHomepageData> = ResourceLoader(
        session = session,
        nowMs = { now().toEpochMilli() },
        load = { api.homepage(userId = target.userId) },
    )

    @Volatile
    internal var preloadedSnapshot: PreloadedSnapshot? = null
        private set

    val data: FriendHomepageData?
        get() = preloadedSnapshot?.data ?: loader.value

    val subjectName: String
        get() = target.name.ifEmpty { "TA" }

    val hidden: Boolean
        get() = data?.hidden == true

    val summary: FriendHomepageSummary
        get() = FriendHomepageRules.summary(
            totalMatches = if (hidden) 0 else (data?.totalMatches ?: 0),
            totalWins = if (hidden) 0 else (data?.totalWins ?: 0),
            lastMatchAt = if (hidden) "" else data?.lastMatchAt.orEmpty(),
            hidden = hidden,
            now = now(),
        )

    val cards: List<OpponentCard>
        get() = OpponentRecordRules.cards(
            opponents = data?.opponents.orEmpty(),
            subjectName = subjectName,
            currentUserId = session.user.value?.id ?: 0L,
            showWinRateLabel = true,
            now = now(),
        )

    suspend fun onAppear() {
        if (preloadedSnapshot != null) return
        loader.loadIfNeeded()
    }

    suspend fun identityChanged() {
        preloadedSnapshot = null
        loader.syncIdentity()
        loader.loadIfNeeded()
    }

    suspend fun retry() {
        preloadedSnapshot = null
        loader.retry()
    }

    suspend fun refresh() {
        preloadedSnapshot = null
        loader.refresh()
    }

    /** 将当前主页用户加入黑名单；成功返回 null，失败返回可展示的错误信息。 */
    suspend fun addToBlacklist(): String? {
        if (target.userId <= 0L) return null
        val identity = session.currentIdentity ?: return null
        return try {
            val response = api.addToBlacklist(friendUserId = target.userId)
            if (session.currentIdentity != identity) return null
            if (response.success) {
                null
            } else {
                response.message?.trim().orEmpty().ifEmpty { "拉黑失败，请重试" }
            }
        } catch (error: Throwable) {
            if (session.currentIdentity != identity) return null
            error.message?.trim().orEmpty().ifEmpty { "拉黑失败，请重试" }
        }
    }

    companion object {
        /** 供快照测试与预览直接注入稳定状态，跳过网络请求。 */
        fun preloaded(
            session: SessionStore,
            target: FriendHomepageTarget,
            data: FriendHomepageData? = FriendHomepageData(),
            failure: LoadFailure? = null,
            refreshError: String? = null,
            now: () -> Instant = Instant::now,
        ): FriendHomepageModel = FriendHomepageModel(
            session = session,
            target = target,
            now = now,
        ).apply {
            preloadedSnapshot = PreloadedSnapshot(
                data = data,
                failure = failure,
                refreshError = refreshError,
            )
        }
    }
}
