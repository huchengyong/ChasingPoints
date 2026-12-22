package cn.dianzaozao.zhuifen.features.rank

import cn.dianzaozao.zhuifen.core.domain.GameTypeCatalog
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.profile.ProfileApi
import cn.dianzaozao.zhuifen.features.profile.RankInfo
import cn.dianzaozao.zhuifen.features.profile.RankInfoMap
import java.time.Instant
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

data class RankExplainUiState(
    val currentGameType: Int,
    val loadedGameType: Int,
    val rankInfo: RankInfo? = null,
    val rankList: List<RankItem> = emptyList(),
    val rulesMeta: RankRulesMeta = RankRulesMeta.LEGACY,
    val isFetching: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val hasLoadError: Boolean = false,
    /** 已有内容时刷新失败的轻提示。 */
    val notice: String? = null,
) {
    val isInitialLoading: Boolean
        get() = isFetching && !hasLoadedOnce

    val isRefreshing: Boolean
        get() = isFetching && hasLoadedOnce

    val isInitialError: Boolean
        get() = !hasLoadedOnce && hasLoadError && !isFetching

    val heroModel: RankHeroModel?
        get() = RankExplainRules.heroModel(rankInfo = rankInfo, rankList = rankList)

    val growthPath: List<RankGrowthStep>
        get() = RankExplainRules.growthPath(
            rankList = rankList,
            currentLevel = rankInfo?.level ?: 0,
            rankScore = rankInfo?.rankScore ?: 0,
        )

    val currentGameTypeLabel: String
        get() = GameTypeCatalog.label(loadedGameType)
}

/**
 * 段位说明页的读取状态，1:1 复刻 iOS `RankExplainModel.swift`。
 *
 * - 只采纳最新一次请求；切换球种、退出或切号后，在途结果一律丢弃。
 * - 已有内容时切换球种保留旧内容并标记刷新中，新数据到了再替换。
 */
class RankExplainModel(
    private val session: SessionStore,
    gameType: Int,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val loadRankInfos: (suspend () -> RankInfoMap)? = null,
    private val loadConfigs: (suspend () -> RankConfigs)? = null,
) {
    private val stateLock = Any()
    private val initialGameType = if (GameTypeCatalog.isSupported(gameType)) gameType else DEFAULT_GAME_TYPE

    private val _state = MutableStateFlow(
        RankExplainUiState(
            currentGameType = initialGameType,
            loadedGameType = initialGameType,
        ),
    )
    val state: StateFlow<RankExplainUiState> = _state.asStateFlow()

    private var owner: SessionIdentity? = session.currentIdentity
    private var requestToken: Int = 0

    val rankRules: RankRules
        get() {
            val meta = _state.value.rulesMeta
            return RankExplainRules.rules(
                rulesVersion = meta.rulesVersion,
                rulesEffectiveAt = meta.rulesEffectiveAt,
                now = Instant.ofEpochMilli(nowMs()),
            )
        }

    /** 身份变化时清空内容；在途请求因令牌失效而被丢弃。 */
    fun syncIdentity() {
        synchronized(stateLock) {
            syncIdentityLocked()
        }
    }

    suspend fun loadIfNeeded() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            val current = _state.value
            session.currentIdentity != null &&
                !current.isFetching &&
                !current.hasLoadedOnce &&
                !current.hasLoadError
        }
        if (!shouldFetch) return
        fetch()
    }

    /** 首次加载失败后重新加载。 */
    suspend fun retry() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            if (session.currentIdentity == null || _state.value.isFetching) {
                false
            } else {
                _state.value = _state.value.copy(hasLoadError = false)
                true
            }
        }
        if (!shouldFetch) return
        fetch()
    }

    /** 切换球种：保留旧内容，Tab 显示 pending 态，成功后整体替换。 */
    suspend fun selectGameType(gameType: Int) {
        val shouldFetch = synchronized(stateLock) {
            if (gameType == _state.value.currentGameType) return
            _state.value = _state.value.copy(currentGameType = gameType)
            session.currentIdentity != null
        }
        if (!shouldFetch) return
        fetch()
    }

    suspend fun reloadForIdentityChange() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            session.currentIdentity != null
        }
        if (!shouldFetch) return
        fetch()
    }

    fun clearNotice() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(notice = null)
        }
    }

    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        _state.value = RankExplainUiState(
            currentGameType = _state.value.currentGameType,
            loadedGameType = _state.value.loadedGameType,
        )
    }

    private suspend fun fetch() {
        val (requestOwner, token, requestedGameType) = synchronized(stateLock) {
            val identity = session.currentIdentity ?: return
            requestToken += 1
            val nextToken = requestToken
            val targetGameType = _state.value.currentGameType
            _state.value = _state.value.copy(
                isFetching = true,
                hasLoadError = false,
            )
            Triple(identity, nextToken, targetGameType)
        }

        val profileApi = ProfileApi(session)
        val explainApi = RankExplainApi(session)

        try {
            val (map, configs) = coroutineScope {
                val rankInfosDeferred = async { loadRankInfos?.invoke() ?: profileApi.rankInfos() }
                val configsDeferred = async { loadConfigs?.invoke() ?: explainApi.configs() }
                rankInfosDeferred.await() to configsDeferred.await()
            }

            val nextRankInfo = map[requestedGameType]
                ?: throw ApiError(message = "段位数据加载失败", kind = ApiError.Kind.INVALID_RESPONSE)

            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != requestOwner) return
                _state.value = _state.value.copy(
                    rankInfo = nextRankInfo,
                    rankList = configs.rankList,
                    rulesMeta = configs.rules,
                    loadedGameType = requestedGameType,
                    hasLoadedOnce = true,
                    hasLoadError = false,
                    isFetching = false,
                    notice = null,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(stateLock) {
                    if (token == requestToken && session.currentIdentity == requestOwner) {
                        _state.value = _state.value.copy(isFetching = false)
                    }
                }
                throw error
            }
            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != requestOwner) return
                val current = _state.value
                if (error is ApiError && error.kind == ApiError.Kind.CANCELED) {
                    _state.value = current.copy(isFetching = false)
                    return
                }
                if (current.hasLoadedOnce) {
                    // 已有成功内容：保留旧内容，回到已加载的球种并轻提示。
                    val message = error.message.orEmpty()
                    _state.value = current.copy(
                        currentGameType = current.loadedGameType,
                        isFetching = false,
                        notice = message.ifEmpty { "获取数据失败" },
                    )
                } else {
                    _state.value = current.copy(
                        isFetching = false,
                        hasLoadError = true,
                    )
                }
            }
        }
    }

    companion object {
        private const val DEFAULT_GAME_TYPE = 3

        /** 供快照与预览直接注入已加载好的段位状态，不触发真实网络请求。 */
        fun preloaded(
            session: SessionStore,
            gameType: Int,
            rankInfo: RankInfo,
            rankList: List<RankItem>,
            rulesMeta: RankRulesMeta = RankRulesMeta.LEGACY,
            nowMs: () -> Long = System::currentTimeMillis,
        ): RankExplainModel {
            val normalizedType = if (GameTypeCatalog.isSupported(gameType)) gameType else DEFAULT_GAME_TYPE
            val model = RankExplainModel(
                session = session,
                gameType = normalizedType,
                nowMs = nowMs,
                loadRankInfos = { mapOf(normalizedType to rankInfo) },
                loadConfigs = { RankConfigs(rankList = rankList, rules = rulesMeta) },
            )
            model._state.value = RankExplainUiState(
                currentGameType = normalizedType,
                loadedGameType = normalizedType,
                rankInfo = rankInfo,
                rankList = rankList,
                rulesMeta = rulesMeta,
                isFetching = false,
                hasLoadedOnce = true,
                hasLoadError = false,
                notice = null,
            )
            return model
        }
    }
}
