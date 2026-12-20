package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.core.domain.Coordinate
import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.core.state.ResourceLoader
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking

/**
 * 球馆详情状态：公开读取（可选携带定位与登录态）+ 需登录的签到。
 *
 * 1:1 复刻 iOS `VenueDetailModel.swift`。
 */
class VenueDetailModel private constructor(
    private val session: SessionStore,
    val venueId: Long,
    val coordinate: Coordinate?,
    private val api: VenueApi,
    detailLoad: suspend () -> VenueDetailPayload,
) {
    constructor(
        session: SessionStore,
        venueId: Long,
        coordinate: Coordinate? = null,
        api: VenueApi = VenueApi(session),
    ) : this(
        session = session,
        venueId = venueId,
        coordinate = coordinate,
        api = api,
        detailLoad = { api.detail(id = venueId, coordinate = coordinate) },
    )

    enum class CheckinResult {
        SUCCESS,
        FAILED,
        REQUIRES_LOGIN,
        IGNORED,
    }

    data class UiState(
        val localCheckedIn: Boolean = false,
        val isCheckingIn: Boolean = false,
        val notice: String? = null,
    )

    val loader: ResourceLoader<VenueDetailPayload> = ResourceLoader(
        session = session,
        access = ResourceLoader.Access.ANYONE,
        load = detailLoad,
    )

    private val stateLock = Any()
    private var owner: SessionIdentity? = session.currentIdentity

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val localCheckedIn: Boolean get() = _state.value.localCheckedIn
    val isCheckingIn: Boolean get() = _state.value.isCheckingIn
    val notice: String? get() = _state.value.notice

    val venue: VenueInfo? get() = loader.value?.venue
    val recentCheckins: List<VenueRecentCheckin> get() = loader.value?.recentCheckins.orEmpty()
    val hasCheckedIn: Boolean get() = _state.value.localCheckedIn || (loader.value?.hasCheckedIn == true)

    suspend fun loadIfNeeded() {
        syncIdentity()
        loader.loadIfNeeded()
    }

    suspend fun refresh() {
        syncIdentity()
        loader.refresh()
    }

    suspend fun retry() {
        loader.retry()
    }

    /** 退出或切号后丢弃签到状态。 */
    fun syncIdentity() {
        val changed = synchronized(stateLock) {
            val current = session.currentIdentity
            if (current == owner) {
                false
            } else {
                owner = current
                _state.value = _state.value.copy(localCheckedIn = false)
                true
            }
        }
        if (changed) {
            loader.syncIdentity()
        }
    }

    suspend fun checkin(): CheckinResult {
        val requestOwner = synchronized(stateLock) {
            if (_state.value.isCheckingIn) return CheckinResult.IGNORED
            val currentIdentity = session.currentIdentity ?: return CheckinResult.REQUIRES_LOGIN
            if (hasCheckedIn) {
                _state.value = _state.value.copy(notice = "今日已签到")
                return CheckinResult.IGNORED
            }
            _state.value = _state.value.copy(isCheckingIn = true)
            currentIdentity
        }

        return try {
            api.checkin(venueId = venueId)
            val stillSameOwner = synchronized(stateLock) {
                if (session.currentIdentity != requestOwner) {
                    _state.value = _state.value.copy(isCheckingIn = false)
                    false
                } else {
                    _state.value = _state.value.copy(
                        localCheckedIn = true,
                        isCheckingIn = false,
                        notice = "签到成功！",
                    )
                    true
                }
            }
            if (!stillSameOwner) return CheckinResult.IGNORED
            loader.refresh()
            CheckinResult.SUCCESS
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(stateLock) {
                    _state.value = _state.value.copy(isCheckingIn = false)
                }
                throw error
            }
            val stillSameOwner = synchronized(stateLock) {
                if (session.currentIdentity != requestOwner) {
                    _state.value = _state.value.copy(isCheckingIn = false)
                    false
                } else {
                    val message = if (error is ApiError &&
                        error.kind == ApiError.Kind.BUSINESS &&
                        error.message.isNotEmpty()
                    ) {
                        error.message
                    } else {
                        "签到失败"
                    }
                    _state.value = _state.value.copy(
                        isCheckingIn = false,
                        notice = message,
                    )
                    true
                }
            }
            if (!stillSameOwner) CheckinResult.IGNORED else CheckinResult.FAILED
        }
    }

    fun clearNotice() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(notice = null)
        }
    }

    companion object {
        /** 供快照测试与预览直接注入稳定状态，无需发起网络请求。 */
        fun preloaded(
            session: SessionStore,
            payload: VenueDetailPayload,
            coordinate: Coordinate? = null,
            localCheckedIn: Boolean = false,
        ): VenueDetailModel = VenueDetailModel(
            session = session,
            venueId = payload.venue.id,
            coordinate = coordinate,
            api = VenueApi(session),
            detailLoad = { payload },
        ).apply {
            runBlocking { loadIfNeeded() }
            if (localCheckedIn) {
                _state.value = _state.value.copy(localCheckedIn = true)
            }
        }
    }
}
