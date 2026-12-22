package cn.dianzaozao.zhuifen.features.gear

import cn.dianzaozao.zhuifen.core.domain.GearDefaultInfo
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GearFriendFailure(
    val title: String,
    val description: String,
    val retryable: Boolean,
)

data class GearFriendState(
    val loading: Boolean = true,
    val failure: GearFriendFailure? = null,
    val items: List<GearItemInfo> = emptyList(),
    val defaults: List<GearDefaultInfo> = emptyList(),
) {
    val groups: GearGroups get() = GearDisplayRules.groups(items)

    /** 一个主力都没设置时不展示这块，避免一排「未设置」。 */
    val mainRows: List<GearMainRow>
        get() {
            val rows = GearDisplayRules.defaultsView(defaults, items)
            return if (rows.any { it.cue != null || it.breakCue != null }) rows else emptyList()
        }

    fun mainLabels(item: GearItemInfo): List<String> =
        GearDisplayRules.mainGameLabels(defaults, itemId = item.id)
}

/**
 * 好友装备（只读）：好友关系随时可能变化，每次进入都回源，不进缓存。
 * 1:1 复刻 iOS `GearFriendModel.swift`。
 */
class GearFriendModel(
    private val session: SessionStore,
    val userId: Long,
    ownerName: String,
    private val api: GearApi = GearApi(session),
    initialState: GearFriendState = GearFriendState(),
    private val skipAutoLoad: Boolean = false,
) {
    private val lock = Any()
    val ownerName: String = ownerName.trim().ifEmpty { "TA" }

    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<GearFriendState> = _state.asStateFlow()

    private var requestSeq: Int = 0

    val loading: Boolean get() = _state.value.loading
    val failure: GearFriendFailure? get() = _state.value.failure
    val items: List<GearItemInfo> get() = _state.value.items
    val defaults: List<GearDefaultInfo> get() = _state.value.defaults
    val groups: GearGroups get() = _state.value.groups
    val mainRows: List<GearMainRow> get() = _state.value.mainRows

    /** 默认的「TA」是英文占位，和「的装备」之间留空格；中文昵称直接连着写。 */
    val ownerTitle: String
        get() = if (ownerName == "TA") "TA 的装备" else "${ownerName}的装备"

    fun mainLabels(item: GearItemInfo): List<String> = _state.value.mainLabels(item)

    suspend fun onAppear() {
        if (skipAutoLoad) return
        load()
    }

    suspend fun load() {
        val identity = session.currentIdentity ?: return
        if (userId <= 0L) {
            synchronized(lock) {
                _state.value = _state.value.copy(
                    loading = false,
                    failure = GearFriendFailure(
                        title = "用户不存在",
                        description = "请返回后重新进入",
                        retryable = false,
                    ),
                )
            }
            return
        }

        val seq = synchronized(lock) {
            requestSeq += 1
            _state.value = _state.value.copy(loading = true, failure = null)
            requestSeq
        }

        try {
            val response = api.userGear(userId = userId)
            synchronized(lock) {
                if (seq != requestSeq || session.currentIdentity != identity) return
                _state.value = GearFriendState(
                    loading = false,
                    failure = null,
                    items = response.items,
                    defaults = response.defaults,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            synchronized(lock) {
                if (seq != requestSeq || session.currentIdentity != identity) return
                val friendFailure = if (error is ApiError && error.reason == "not_friend") {
                    GearFriendFailure(
                        title = "仅好友可以查看",
                        description = "加为好友后，就能看到 TA 的装备",
                        retryable = false,
                    )
                } else {
                    val feedback = LoadFailure(error).feedback(resource = "装备")
                    GearFriendFailure(
                        title = feedback.title,
                        description = feedback.description,
                        retryable = feedback.retryable,
                    )
                }
                _state.value = _state.value.copy(loading = false, failure = friendFailure)
            }
        }
    }

    companion object {
        /** 供单元测试与亮/暗快照预填状态；不会触发真实网络请求。 */
        fun prefilled(
            session: SessionStore,
            userId: Long,
            ownerName: String,
            items: List<GearItemInfo>,
            defaults: List<GearDefaultInfo> = emptyList(),
            failure: GearFriendFailure? = null,
        ): GearFriendModel = GearFriendModel(
            session = session,
            userId = userId,
            ownerName = ownerName,
            initialState = GearFriendState(
                loading = false,
                failure = failure,
                items = items,
                defaults = defaults,
            ),
            skipAutoLoad = true,
        )
    }
}
