package cn.dianzaozao.zhuifen.features.gear

import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearMineResponse
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import cn.dianzaozao.zhuifen.core.domain.GearUpdateRequest
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GearPartItem(
    val category: GearCategory,
    val label: String,
    val product: GearProductInfo?,
) {
    val subject: GearImageSource
        get() = product?.let { GearImageSource.fromProduct(it) } ?: GearImageSource(category = category.rawValue)

    val text: String
        get() = product?.let { GearDisplayRules.productTitle(it) } ?: "未设置"
}

data class GearMainToggle(
    val gameType: Int,
    val label: String,
    val slot: GearSlot,
    val active: Boolean,
)

data class GearItemState(
    val itemId: Long,
    val data: GearMineResponse? = null,
    val isInitialLoading: Boolean = true,
    val failure: LoadFailure.Feedback? = null,
    val refreshFailure: LoadFailure.Feedback? = null,
    val isBusy: Boolean = false,
    val justAdded: Boolean = false,
) {
    val item: GearItemInfo? get() = data?.items?.firstOrNull { it.id == itemId }
    val title: String get() = GearDisplayRules.itemTitle(item)
    val subtitle: String get() = GearDisplayRules.itemSubtitle(item)
    val retired: Boolean get() = item?.status == GearItemStatus.RETIRED.rawValue
    val isCue: Boolean get() = item?.category == GearCategory.CUE.rawValue
    val specs: List<GearSpec> get() = GearDisplayRules.specs(item?.product)

    val parts: List<GearPartItem>
        get() {
            val current = item ?: return emptyList()
            return listOf(
                GearPartItem(category = GearCategory.TIP, label = "皮头", product = current.tipProduct),
                GearPartItem(category = GearCategory.CHALK, label = "巧克", product = current.chalkProduct),
            )
        }

    /** 能设为主力的球种：球杆有四个球种，冲杆没有斯诺克；退役装备不能设为主力。 */
    val mainRows: List<GearMainToggle>
        get() {
            val current = item ?: return emptyList()
            val slot = if (isCue) GearSlot.CUE else GearSlot.BREAK
            val accepts = if (isCue) {
                GearDisplayRules.canBeMainCue(current)
            } else {
                GearDisplayRules.canBeMainBreakCue(current)
            }
            if (!accepts) return emptyList()
            return GearDisplayRules.defaultsView(data?.defaults ?: emptyList(), data?.items ?: emptyList())
                .filter { isCue || it.supportsBreak }
                .map { row ->
                    GearMainToggle(
                        gameType = row.gameType,
                        label = row.label,
                        slot = slot,
                        active = (if (isCue) row.cue else row.breakCue)?.id == current.id,
                    )
                }
        }
}

/**
 * 装备详情：读取本人装备并处理皮头 / 巧克、主力、退役与删除。
 * 1:1 复刻 iOS `GearItemModel.swift`。
 */
class GearItemModel(
    private val session: SessionStore,
    private val store: GearStore,
    val itemId: Long,
    private val api: GearApi = GearApi(session),
    initialState: GearItemState = GearItemState(itemId = itemId),
    private val skipAutoLoad: Boolean = false,
) {
    private val lock = Any()
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<GearItemState> = _state.asStateFlow()

    private var owner: SessionIdentity? = if (initialState.data != null) session.currentIdentity else null

    val data: GearMineResponse? get() = _state.value.data
    val item: GearItemInfo? get() = _state.value.item
    val title: String get() = _state.value.title
    val subtitle: String get() = _state.value.subtitle
    val retired: Boolean get() = _state.value.retired
    val isCue: Boolean get() = _state.value.isCue
    val specs: List<GearSpec> get() = _state.value.specs
    val parts: List<GearPartItem> get() = _state.value.parts
    val mainRows: List<GearMainToggle> get() = _state.value.mainRows
    val justAdded: Boolean get() = _state.value.justAdded
    val isInitialLoading: Boolean get() = _state.value.isInitialLoading
    val failure: LoadFailure.Feedback? get() = _state.value.failure
    val refreshFailure: LoadFailure.Feedback? get() = _state.value.refreshFailure
    val isBusy: Boolean get() = _state.value.isBusy

    suspend fun onAppear() {
        if (skipAutoLoad) return
        val consumed = store.consumeJustAdded(itemId)
        synchronized(lock) {
            _state.value = _state.value.copy(justAdded = consumed)
        }
        load(force = false)
    }

    suspend fun retry() {
        load(force = true)
    }

    suspend fun load(force: Boolean = false) {
        val identity = session.currentIdentity
        val cachedBefore = synchronized(lock) {
            if (identity != owner) {
                owner = identity
                _state.value = GearItemState(
                    itemId = itemId,
                    isInitialLoading = identity != null,
                    justAdded = _state.value.justAdded,
                )
            }
            if (identity == null) return
            val cached = store.peek()
            val nextData = cached ?: _state.value.data
            _state.value = _state.value.copy(
                data = nextData,
                isInitialLoading = nextData == null,
            )
            nextData
        }

        try {
            val response = store.load(force = force) ?: run {
                synchronized(lock) {
                    _state.value = _state.value.copy(isInitialLoading = false)
                }
                return
            }
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                _state.value = _state.value.copy(
                    data = response,
                    failure = null,
                    refreshFailure = null,
                    isInitialLoading = false,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException) {
                synchronized(lock) {
                    _state.value = _state.value.copy(isInitialLoading = false)
                }
                throw error
            }
            synchronized(lock) {
                if (session.currentIdentity != identity) return
                val feedback = LoadFailure(error).feedback(resource = "装备")
                val hasData = _state.value.data != null || cachedBefore != null
                _state.value = if (!hasData) {
                    _state.value.copy(failure = feedback, isInitialLoading = false)
                } else {
                    _state.value.copy(refreshFailure = feedback, isInitialLoading = false)
                }
            }
        }
    }

    suspend fun setPart(category: GearCategory, product: GearProductInfo?): GearWriteOutcome {
        val identity = session.currentIdentity ?: return GearWriteOutcome.STALE
        if (!tryAcquireBusy()) return GearWriteOutcome.STALE

        val request = if (category == GearCategory.TIP) {
            GearUpdateRequest(itemId = itemId, updateTip = true, tipProductId = product?.id ?: 0L)
        } else {
            GearUpdateRequest(itemId = itemId, updateChalk = true, chalkProductId = product?.id ?: 0L)
        }
        return try {
            val updated = api.update(request)
            if (!store.isCurrent(identity)) return GearWriteOutcome.STALE
            if (updated != null) {
                store.applyUpdated(updated)
                synchronized(lock) { _state.value = _state.value.copy(data = store.peek()) }
            }
            GearWriteOutcome.success("已保存")
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (!store.isCurrent(identity)) return GearWriteOutcome.STALE
            GearWriteOutcome.failure(error.message.orEmpty().ifEmpty { "保存失败" })
        } finally {
            releaseBusy()
        }
    }

    suspend fun toggleMain(row: GearMainToggle): GearWriteOutcome {
        val identity = session.currentIdentity ?: return GearWriteOutcome.STALE
        if (!tryAcquireBusy()) return GearWriteOutcome.STALE

        val nextItemId = if (row.active) 0L else itemId
        return try {
            api.setDefault(gameType = row.gameType, slot = row.slot, itemId = nextItemId)
            if (!store.isCurrent(identity)) return GearWriteOutcome.STALE
            store.applyDefault(gameType = row.gameType, slot = row.slot, itemId = nextItemId)
            synchronized(lock) { _state.value = _state.value.copy(data = store.peek()) }
            GearWriteOutcome.success(if (row.active) "已取消主力" else "已设为${row.label}主力")
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (!store.isCurrent(identity)) return GearWriteOutcome.STALE
            GearWriteOutcome.failure(error.message.orEmpty().ifEmpty { "设置主力失败" })
        } finally {
            releaseBusy()
        }
    }

    /** 退役需要确认；恢复使用不需要。 */
    suspend fun toggleRetire(): GearWriteOutcome {
        val identity = session.currentIdentity ?: return GearWriteOutcome.STALE
        val nextStatus = synchronized(lock) {
            if (_state.value.isBusy) return GearWriteOutcome.STALE
            _state.value = _state.value.copy(isBusy = true)
            if (_state.value.retired) GearItemStatus.ACTIVE else GearItemStatus.RETIRED
        }
        return try {
            val updated = api.update(GearUpdateRequest(itemId = itemId, status = nextStatus.rawValue))
            if (!store.isCurrent(identity)) return GearWriteOutcome.STALE
            if (updated != null) {
                store.applyUpdated(updated)
                synchronized(lock) { _state.value = _state.value.copy(data = store.peek()) }
            }
            GearWriteOutcome.success(if (nextStatus == GearItemStatus.ACTIVE) "已恢复使用" else "已退役")
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (!store.isCurrent(identity)) return GearWriteOutcome.STALE
            GearWriteOutcome.failure(error.message.orEmpty().ifEmpty { "操作失败" })
        } finally {
            releaseBusy()
        }
    }

    suspend fun delete(): GearWriteOutcome {
        val identity = session.currentIdentity ?: return GearWriteOutcome.STALE
        if (!tryAcquireBusy()) return GearWriteOutcome.STALE

        return try {
            api.delete(itemId = itemId)
            if (!store.isCurrent(identity)) return GearWriteOutcome.STALE
            store.applyDeleted(itemId)
            synchronized(lock) { _state.value = _state.value.copy(data = store.peek()) }
            GearWriteOutcome.success("已删除")
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (!store.isCurrent(identity)) return GearWriteOutcome.STALE
            GearWriteOutcome.failure(error.message.orEmpty().ifEmpty { "删除失败" })
        } finally {
            releaseBusy()
        }
    }

    private fun tryAcquireBusy(): Boolean = synchronized(lock) {
        if (_state.value.isBusy) false else {
            _state.value = _state.value.copy(isBusy = true)
            true
        }
    }

    private fun releaseBusy() {
        synchronized(lock) {
            _state.value = _state.value.copy(isBusy = false)
        }
    }

    companion object {
        /** 供单元测试与亮/暗快照预填状态；不会触发真实网络请求。 */
        fun prefilled(
            session: SessionStore,
            store: GearStore,
            itemId: Long,
            data: GearMineResponse,
            justAdded: Boolean = false,
            refreshFailure: LoadFailure.Feedback? = null,
        ): GearItemModel {
            store.seedForPreview(data)
            return GearItemModel(
                session = session,
                store = store,
                itemId = itemId,
                initialState = GearItemState(
                    itemId = itemId,
                    data = data,
                    isInitialLoading = false,
                    justAdded = justAdded,
                    refreshFailure = refreshFailure,
                ),
                skipAutoLoad = true,
            )
        }
    }
}
