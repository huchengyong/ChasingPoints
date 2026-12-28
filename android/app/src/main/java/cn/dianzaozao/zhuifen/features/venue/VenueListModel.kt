package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.platform.LocationError
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.LoadFailure
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 附近 / 全部球馆列表状态：定位失败时自动降级到全部球馆。
 *
 * 1:1 复刻 iOS `VenueListModel.swift`。
 */
class VenueListModel(
    private val session: SessionStore,
    private val location: LocationProviding,
    private val api: VenueApi = VenueApi(session),
) {
    enum class Mode(val title: String) {
        NEARBY("附近"),
        LIST("全部"),
    }

    enum class LocationStatus {
        IDLE,
        LOCATED,
        DENIED,
        UNAVAILABLE,
    }

    sealed interface Phase {
        data object Idle : Phase
        data object Loading : Phase
        data object Loaded : Phase
        data object Empty : Phase
        data class Failed(val failure: LoadFailure) : Phase
    }

    data class LocationBanner(
        val text: String,
        val actionTitle: String,
    )

    data class UiState(
        val mode: Mode = Mode.NEARBY,
        val items: List<VenueInfo> = emptyList(),
        val phase: Phase = Phase.Idle,
        val locationStatus: LocationStatus = LocationStatus.IDLE,
        val isRefreshing: Boolean = false,
        val isLoadingMore: Boolean = false,
        val refreshError: String? = null,
        val loadMoreError: String? = null,
        val hasMore: Boolean = false,
        val coordinate: Coordinate? = null,
    ) {
        val locationTitle: String
            get() = when (locationStatus) {
                LocationStatus.IDLE -> "定位中…"
                LocationStatus.DENIED -> "定位未开启"
                LocationStatus.UNAVAILABLE -> "定位失败"
                LocationStatus.LOCATED -> "当前位置"
            }

        val locationDetail: String
            get() = when (locationStatus) {
                LocationStatus.IDLE, LocationStatus.DENIED, LocationStatus.UNAVAILABLE -> ""
                LocationStatus.LOCATED -> when (mode) {
                    Mode.NEARBY -> if (phase == Phase.Loaded && items.isNotEmpty()) {
                        "10 公里内 · ${items.size} 家"
                    } else {
                        "10 公里内"
                    }
                    Mode.LIST -> "按距离排序"
                }
            }

        val locationBanner: LocationBanner?
            get() {
                if (mode != Mode.LIST) return null
                return when (locationStatus) {
                    LocationStatus.DENIED -> LocationBanner("开启定位后可查看附近球馆", "去开启")
                    LocationStatus.UNAVAILABLE -> LocationBanner("重新定位后可查看附近球馆", "重试")
                    LocationStatus.IDLE, LocationStatus.LOCATED -> null
                }
            }

        val emptyTitle: String
            get() = if (mode == Mode.NEARBY) "10 公里内暂无球馆" else "暂无球馆数据"

        val emptyDetail: String
            get() = if (mode == Mode.NEARBY) "" else "审核通过后会展示给附近球友"
    }

    private enum class FetchKind {
        FIRST,
        REFRESH,
        MORE,
    }

    private val stateLock = Any()
    private var page: Int = 1
    private var total: Int = 0
    private var owner: SessionIdentity? = session.currentIdentity
    private var requestToken: Int = 0
    private var isLocating: Boolean = false

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val mode: Mode get() = _state.value.mode
    val items: List<VenueInfo> get() = _state.value.items
    val phase: Phase get() = _state.value.phase
    val locationStatus: LocationStatus get() = _state.value.locationStatus
    val isRefreshing: Boolean get() = _state.value.isRefreshing
    val isLoadingMore: Boolean get() = _state.value.isLoadingMore
    val refreshError: String? get() = _state.value.refreshError
    val loadMoreError: String? get() = _state.value.loadMoreError
    val hasMore: Boolean get() = _state.value.hasMore
    val currentCoordinate: Coordinate? get() = _state.value.coordinate
    val locationTitle: String get() = _state.value.locationTitle
    val locationDetail: String get() = _state.value.locationDetail
    val locationBanner: LocationBanner? get() = _state.value.locationBanner
    val emptyTitle: String get() = _state.value.emptyTitle
    val emptyDetail: String get() = _state.value.emptyDetail

    /** 身份变化时清空列表；定位结果与访问者无关，保留。 */
    fun syncIdentity() {
        synchronized(stateLock) {
            syncIdentityLocked()
        }
    }

    suspend fun loadIfNeeded() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            _state.value.phase == Phase.Idle
        }
        if (!shouldFetch) return
        fetch(FetchKind.REFRESH)
    }

    suspend fun refresh() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            !isBusyLocked()
        }
        if (!shouldFetch) return
        fetch(FetchKind.REFRESH)
    }

    suspend fun retry() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            !isBusyLocked()
        }
        if (!shouldFetch) return
        fetch(FetchKind.REFRESH)
    }

    suspend fun loadMore() {
        val shouldFetch = synchronized(stateLock) {
            syncIdentityLocked()
            val current = _state.value
            current.mode == Mode.LIST && current.hasMore && !isBusyLocked()
        }
        if (!shouldFetch) return
        fetch(FetchKind.MORE)
    }

    suspend fun switchMode(newMode: Mode) {
        val shouldFetch = synchronized(stateLock) {
            if (_state.value.mode == newMode) {
                false
            } else {
                requestToken += 1
                total = 0
                page = 1
                _state.value = _state.value.copy(
                    mode = newMode,
                    items = emptyList(),
                    hasMore = false,
                    phase = Phase.Idle,
                    isRefreshing = false,
                    isLoadingMore = false,
                    refreshError = null,
                    loadMoreError = null,
                )
                true
            }
        }
        if (!shouldFetch) return
        fetch(FetchKind.REFRESH)
    }

    /** 点击定位栏：重新取位置并更新文案；若从无定位变为已定位且当前处于全部列表，切回附近。 */
    suspend fun requestCurrentLocation() {
        val wasLocated = synchronized(stateLock) {
            val located = _state.value.locationStatus == LocationStatus.LOCATED
            // 取位置可能要几秒，先显示「定位中」，避免刚授权还提示「去开启」。
            if (!located) _state.value = _state.value.copy(locationStatus = LocationStatus.IDLE)
            located
        }
        resolveLocation()
        val shouldSwitch = synchronized(stateLock) {
            !wasLocated &&
                _state.value.locationStatus == LocationStatus.LOCATED &&
                _state.value.mode == Mode.LIST
        }
        if (shouldSwitch) {
            switchMode(Mode.NEARBY)
        }
    }

    /** 从系统设置返回前台后静默复查定位权限，恢复后自动切回附近球馆。 */
    suspend fun handleForegroundReturn() {
        val shouldCheck = synchronized(stateLock) { _state.value.locationStatus == LocationStatus.DENIED }
        if (!shouldCheck) return
        resolveLocation()
        val shouldSwitch = synchronized(stateLock) {
            _state.value.locationStatus == LocationStatus.LOCATED &&
                _state.value.mode == Mode.LIST
        }
        if (shouldSwitch) {
            switchMode(Mode.NEARBY)
        }
    }

    private fun isBusyLocked(): Boolean {
        val current = _state.value
        return current.phase == Phase.Loading || current.isRefreshing || current.isLoadingMore
    }

    private data class FetchContext(
        val token: Int,
        val requestOwner: SessionIdentity?,
        val requestedPage: Int,
        val needsLocation: Boolean,
    )

    private suspend fun fetch(kind: FetchKind) {
        val ctx = synchronized(stateLock) {
            requestToken += 1
            val token = requestToken
            val requestOwner = session.currentIdentity
            val requestedPage = if (kind == FetchKind.MORE) page + 1 else 1
            val current = _state.value
            _state.value = when (kind) {
                FetchKind.FIRST, FetchKind.REFRESH -> if (current.items.isEmpty()) {
                    current.copy(phase = Phase.Loading, refreshError = null, loadMoreError = null)
                } else {
                    current.copy(isRefreshing = true, refreshError = null, loadMoreError = null)
                }
                FetchKind.MORE -> current.copy(isLoadingMore = true, refreshError = null, loadMoreError = null)
            }
            val needsLocation = current.mode == Mode.NEARBY && current.coordinate == null
            FetchContext(token, requestOwner, requestedPage, needsLocation)
        }

        try {
            if (ctx.needsLocation) {
                resolveLocation()
                val stillCurrent = synchronized(stateLock) { ctx.token == requestToken }
                if (!stillCurrent) return
            }

            val (activeMode, activeCoord) = synchronized(stateLock) {
                _state.value.mode to _state.value.coordinate
            }
            val result = if (activeMode == Mode.NEARBY && activeCoord != null) {
                api.nearby(activeCoord)
            } else {
                api.list(page = ctx.requestedPage, coordinate = activeCoord)
            }

            synchronized(stateLock) {
                if (ctx.token != requestToken || session.currentIdentity != ctx.requestOwner) return
                val current = _state.value
                val updatedItems = when (kind) {
                    FetchKind.FIRST, FetchKind.REFRESH -> result.items
                    FetchKind.MORE -> current.items + result.items
                }
                page = ctx.requestedPage
                total = result.total
                // 附近接口一次返回全部结果，不再分页。
                val more = current.mode == Mode.LIST && updatedItems.size < total
                _state.value = current.copy(
                    items = updatedItems,
                    hasMore = more,
                    phase = if (updatedItems.isEmpty()) Phase.Empty else Phase.Loaded,
                    isRefreshing = false,
                    isLoadingMore = false,
                )
            }
        } catch (error: Throwable) {
            synchronized(stateLock) {
                if (ctx.token != requestToken || session.currentIdentity != ctx.requestOwner) return
                val current = _state.value
                if (isCancellation(error)) {
                    _state.value = current.copy(
                        isRefreshing = false,
                        isLoadingMore = false,
                        phase = if (kind != FetchKind.MORE && current.items.isEmpty()) Phase.Idle else current.phase,
                    )
                } else {
                    val message = error.message.orEmpty().ifEmpty { "加载失败" }
                    _state.value = when (kind) {
                        FetchKind.FIRST, FetchKind.REFRESH -> if (current.items.isEmpty()) {
                            current.copy(
                                isRefreshing = false,
                                isLoadingMore = false,
                                phase = Phase.Failed(LoadFailure(error)),
                            )
                        } else {
                            current.copy(
                                isRefreshing = false,
                                isLoadingMore = false,
                                refreshError = message,
                            )
                        }
                        FetchKind.MORE -> current.copy(
                            isRefreshing = false,
                            isLoadingMore = false,
                            loadMoreError = message,
                        )
                    }
                }
            }
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
        }
    }

    /** 取当前位置；失败时切换为全部球馆。 */
    private suspend fun resolveLocation() {
        val acquired = synchronized(stateLock) {
            if (isLocating) {
                false
            } else {
                isLocating = true
                true
            }
        }
        if (!acquired) return

        try {
            val coord = location.currentLocation()
            synchronized(stateLock) {
                _state.value = _state.value.copy(
                    coordinate = coord,
                    locationStatus = LocationStatus.LOCATED,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                throw error
            }
            val denied = error is LocationError.Denied
            synchronized(stateLock) {
                val current = _state.value
                _state.value = current.copy(
                    locationStatus = if (denied) LocationStatus.DENIED else LocationStatus.UNAVAILABLE,
                    mode = if (current.mode == Mode.NEARBY) Mode.LIST else current.mode,
                )
            }
        } finally {
            synchronized(stateLock) {
                isLocating = false
            }
        }
    }

    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        requestToken += 1
        total = 0
        page = 1
        _state.value = _state.value.copy(
            items = emptyList(),
            hasMore = false,
            phase = Phase.Idle,
            isRefreshing = false,
            isLoadingMore = false,
            refreshError = null,
            loadMoreError = null,
        )
    }

    private fun isCancellation(error: Throwable): Boolean {
        if (error is ApiError && error.kind == ApiError.Kind.CANCELED) return true
        return error is CancellationException
    }

    companion object {
        /** 供快照测试与预览直接注入稳定状态，无需触发定位或网络请求。 */
        fun preloaded(
            session: SessionStore,
            location: LocationProviding,
            mode: Mode = Mode.NEARBY,
            items: List<VenueInfo> = emptyList(),
            phase: Phase = if (items.isEmpty()) Phase.Empty else Phase.Loaded,
            locationStatus: LocationStatus = LocationStatus.LOCATED,
            coordinate: Coordinate? = null,
            hasMore: Boolean = false,
            refreshError: String? = null,
            loadMoreError: String? = null,
        ): VenueListModel = VenueListModel(
            session = session,
            location = location,
        ).apply {
            _state.value = UiState(
                mode = mode,
                items = items,
                phase = phase,
                locationStatus = locationStatus,
                hasMore = hasMore,
                coordinate = coordinate,
                refreshError = refreshError,
                loadMoreError = loadMoreError,
            )
        }
    }
}
