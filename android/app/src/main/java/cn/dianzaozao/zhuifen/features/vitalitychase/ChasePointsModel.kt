package cn.dianzaozao.zhuifen.features.vitalitychase

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 追分值账户、追分线、兑换档位与明细记录模型，1:1 复刻 `iOS/iOS/Features/VitalityChase/ChasePointsModel.swift`。
 */
class ChasePointsModel(
    private val session: SessionStore,
    private val api: VitalityChaseApi = VitalityChaseApi(session),
    initialState: State = State(),
) {
    data class State(
        val account: ChasePointsAccountResponse? = null,
        val tiers: List<ChaseRedeemTierItem> = emptyList(),
        val logs: List<ChasePointLogItem> = emptyList(),
        val logsTotal: Long = 0L,
        val redemptions: List<ChaseRedemptionItem> = emptyList(),
        val redemptionsTotal: Long = 0L,
        val isLoading: Boolean = false,
        val isLoadingRecords: Boolean = false,
        val isRedeeming: Boolean = false,
        val errorMessage: String? = null,
        val toastMessage: String? = null,
    ) {
        val hasMoreLogs: Boolean
            get() = logs.size.toLong() < logsTotal

        val hasMoreRedemptions: Boolean
            get() = redemptions.size.toLong() < redemptionsTotal

        fun canRedeem(tier: ChaseRedeemTierItem): Boolean {
            val acc = account ?: return false
            if (!tier.enabled || acc.frozen) return false
            return acc.availablePoints >= tier.pointsCost
        }
    }

    private val lock = Any()
    private val _state = MutableStateFlow(initialState)
    val state: StateFlow<State> = _state.asStateFlow()

    val account: ChasePointsAccountResponse?
        get() = _state.value.account

    val tiers: List<ChaseRedeemTierItem>
        get() = _state.value.tiers

    val logs: List<ChasePointLogItem>
        get() = _state.value.logs

    val logsTotal: Long
        get() = _state.value.logsTotal

    val redemptions: List<ChaseRedemptionItem>
        get() = _state.value.redemptions

    val redemptionsTotal: Long
        get() = _state.value.redemptionsTotal

    val isLoading: Boolean
        get() = _state.value.isLoading

    val isLoadingRecords: Boolean
        get() = _state.value.isLoadingRecords

    val isRedeeming: Boolean
        get() = _state.value.isRedeeming

    val errorMessage: String?
        get() = _state.value.errorMessage

    val toastMessage: String?
        get() = _state.value.toastMessage

    val hasMoreLogs: Boolean
        get() = _state.value.hasMoreLogs

    val hasMoreRedemptions: Boolean
        get() = _state.value.hasMoreRedemptions

    private var owner: SessionIdentity? = if (initialState.account != null) session.currentIdentity else null
    private var requestToken: Int = 0
    private var logsPage: Int = 1
    private var redemptionsPage: Int = 1

    fun canRedeem(tier: ChaseRedeemTierItem): Boolean = _state.value.canRedeem(tier)

    fun clearToast() {
        synchronized(lock) {
            if (_state.value.toastMessage != null) {
                _state.value = _state.value.copy(toastMessage = null)
            }
        }
    }

    suspend fun syncIdentityAndLoad() {
        val identity = session.currentIdentity
        if (identity == null) {
            synchronized(lock) { resetForSignedOutLocked() }
            return
        }
        synchronized(lock) {
            if (owner != identity) {
                resetStateLocked(identity)
            }
        }
        refresh()
    }

    suspend fun refresh() {
        val (identity, token) = synchronized(lock) {
            val id = session.currentIdentity
            if (id == null) {
                resetForSignedOutLocked()
                return
            }
            if (owner != id) {
                resetStateLocked(id)
            }
            requestToken += 1
            val t = requestToken
            _state.value = _state.value.copy(
                isLoading = _state.value.account == null,
                isLoadingRecords = true,
                errorMessage = null,
            )
            id to t
        }

        try {
            val loaded = coroutineScope {
                val accReq = async { api.fetchChasePointsAccount() }
                val tiersReq = async { api.fetchRedeemTiers() }
                val logsReq = async { api.fetchChasePointsLogs(page = 1, pageSize = 20) }
                val redReq = async { api.fetchRedemptions(page = 1, pageSize = 20) }
                LoadedBundle(
                    account = accReq.await(),
                    tiers = tiersReq.await(),
                    logs = logsReq.await(),
                    redemptions = redReq.await(),
                )
            }
            synchronized(lock) {
                if (token != requestToken || session.currentIdentity != identity) return
                logsPage = 1
                redemptionsPage = 1
                _state.value = _state.value.copy(
                    account = loaded.account,
                    tiers = loaded.tiers.tiers,
                    logs = loaded.logs.list,
                    logsTotal = loaded.logs.total,
                    redemptions = loaded.redemptions.list,
                    redemptionsTotal = loaded.redemptions.total,
                    isLoading = false,
                    isLoadingRecords = false,
                    errorMessage = null,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) throw error
            synchronized(lock) {
                if (token != requestToken || session.currentIdentity != identity) return
                if (error is ApiError && error.kind == ApiError.Kind.CANCELED) {
                    _state.value = _state.value.copy(isLoading = false, isLoadingRecords = false)
                    return
                }
                _state.value = _state.value.copy(
                    isLoading = false,
                    isLoadingRecords = false,
                    errorMessage = (error as? ApiError)?.message ?: "加载追分值失败",
                )
            }
        }
    }

    suspend fun loadMoreLogs() {
        val (identity, nextPage, token) = synchronized(lock) {
            val id = session.currentIdentity ?: return
            if (!_state.value.hasMoreLogs) return
            Triple(id, logsPage + 1, requestToken)
        }
        try {
            val resp = api.fetchChasePointsLogs(page = nextPage, pageSize = 20)
            synchronized(lock) {
                if (token != requestToken || session.currentIdentity != identity) return
                logsPage = nextPage
                _state.value = _state.value.copy(
                    logs = _state.value.logs + resp.list,
                    logsTotal = resp.total,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) throw error
            synchronized(lock) {
                if (token != requestToken || session.currentIdentity != identity) return
                _state.value = _state.value.copy(
                    toastMessage = (error as? ApiError)?.message ?: "加载明细失败",
                )
            }
        }
    }

    suspend fun loadMoreRedemptions() {
        val (identity, nextPage, token) = synchronized(lock) {
            val id = session.currentIdentity ?: return
            if (!_state.value.hasMoreRedemptions) return
            Triple(id, redemptionsPage + 1, requestToken)
        }
        try {
            val resp = api.fetchRedemptions(page = nextPage, pageSize = 20)
            synchronized(lock) {
                if (token != requestToken || session.currentIdentity != identity) return
                redemptionsPage = nextPage
                _state.value = _state.value.copy(
                    redemptions = _state.value.redemptions + resp.list,
                    redemptionsTotal = resp.total,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) throw error
            synchronized(lock) {
                if (token != requestToken || session.currentIdentity != identity) return
                _state.value = _state.value.copy(
                    toastMessage = (error as? ApiError)?.message ?: "加载记录失败",
                )
            }
        }
    }

    suspend fun redeem(tier: ChaseRedeemTierItem): Boolean {
        val identity = synchronized(lock) {
            if (_state.value.isRedeeming) return false
            val id = session.currentIdentity ?: return false
            _state.value = _state.value.copy(isRedeeming = true)
            id
        }
        var succeeded = false
        try {
            val resp = api.redeemChasePoints(
                RedeemChasePointsRequest(
                    tierCode = tier.code,
                    requestNo = VitalityChaseRules.buildRedeemRequestNo(tierCode = tier.code),
                ),
            )
            synchronized(lock) {
                if (session.currentIdentity != identity) return false
                _state.value = _state.value.copy(
                    isRedeeming = false,
                    toastMessage = resp.message.ifEmpty { null },
                )
                succeeded = resp.success
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(lock) { _state.value = _state.value.copy(isRedeeming = false) }
                throw error
            }
            synchronized(lock) {
                if (session.currentIdentity != identity) return false
                _state.value = _state.value.copy(
                    isRedeeming = false,
                    toastMessage = (error as? ApiError)?.message ?: "兑换失败",
                )
            }
            return false
        }
        if (succeeded) {
            refresh()
        }
        return succeeded
    }

    private fun resetForSignedOutLocked() {
        requestToken += 1
        resetStateLocked(null)
    }

    private fun resetStateLocked(nextOwner: SessionIdentity?) {
        owner = nextOwner
        logsPage = 1
        redemptionsPage = 1
        _state.value = State()
    }

    private data class LoadedBundle(
        val account: ChasePointsAccountResponse,
        val tiers: ChaseRedeemTiersResponse,
        val logs: ChasePointsLogsResponse,
        val redemptions: ChaseRedemptionsResponse,
    )
}
