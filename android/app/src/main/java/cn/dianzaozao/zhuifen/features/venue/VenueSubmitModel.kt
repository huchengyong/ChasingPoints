package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.platform.LocationError
import cn.dianzaozao.zhuifen.core.platform.LocationProviding
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueRewardStatus
import cn.dianzaozao.zhuifen.features.profile.ProfileApi
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 添加球馆表单状态：地区选项按 `parent_id` 懒加载并缓存，提交时只允许到店定位。
 *
 * 1:1 复刻 iOS `VenueSubmitModel.swift`。
 */
class VenueSubmitModel(
    private val session: SessionStore,
    private val api: VenueApi = VenueApi(session),
    private val location: LocationProviding? = null,
    private val rewardStatusLoader: suspend () -> FavoriteVenueRewardStatus? = {
        try {
            ProfileApi(session).overview().availableFavoriteVenueReward
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    },
) {
    sealed interface SubmitDialog {
        data object ConfirmInVenue : SubmitDialog
        data class InaccurateLocation(val errorMeters: Int) : SubmitDialog
    }

    data class UiState(
        val form: VenueSubmitForm = VenueSubmitForm(),
        val columns: List<List<VenueAreaOption>> = INITIAL_COLUMNS,
        val columnIndexes: List<Int> = listOf(0, 0, 0),
        val isLoadingAreas: Boolean = false,
        val isAreaReady: Boolean = false,
        val showValidation: Boolean = false,
        val isSubmitting: Boolean = false,
        val notice: String? = null,
        val didSubmit: Boolean = false,
        val rewardStatus: FavoriteVenueRewardStatus? = null,
        val activeDialog: SubmitDialog? = null,
    ) {
        val intro: VenueSubmitIntro
            get() = VenueSubmitRules.resolveIntro(rewardStatus)

        val isNameValid: Boolean
            get() = form.name.trim().isNotEmpty()

        val isRegionValid: Boolean
            get() = form.regionText.trim().isNotEmpty()

        val isAddressValid: Boolean
            get() = form.address.trim().isNotEmpty()

        val missingRequiredLabels: List<String>
            get() = buildList {
                if (!isNameValid) add("球馆名称")
                if (!isRegionValid) add("地区")
                if (!isAddressValid) add("详细地址")
            }

        val barCopy: VenueSubmitBarCopy
            get() = VenueSubmitRules.resolveBarCopy(
                missingRequiredLabels = missingRequiredLabels,
                rewardStatus = rewardStatus,
            )

        val regionPlaceholder: String
            get() = if (isLoadingAreas && !isAreaReady) "地区加载中..." else "请选择省 / 市 / 区"
    }

    private val stateLock = Any()
    private val areaCache = HashMap<Long, List<VenueAreaOption>>()
    private var hydrateToken: Int = 0
    private var didLoad: Boolean = false
    private var owner: SessionIdentity? = session.currentIdentity

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val form: VenueSubmitForm get() = _state.value.form
    val columns: List<List<VenueAreaOption>> get() = _state.value.columns
    val columnIndexes: List<Int> get() = _state.value.columnIndexes
    val isLoadingAreas: Boolean get() = _state.value.isLoadingAreas
    val isAreaReady: Boolean get() = _state.value.isAreaReady
    val showValidation: Boolean get() = _state.value.showValidation
    val isSubmitting: Boolean get() = _state.value.isSubmitting
    val notice: String? get() = _state.value.notice
    val didSubmit: Boolean get() = _state.value.didSubmit
    val rewardStatus: FavoriteVenueRewardStatus? get() = _state.value.rewardStatus
    val activeDialog: SubmitDialog? get() = _state.value.activeDialog
    val intro: VenueSubmitIntro get() = _state.value.intro
    val barCopy: VenueSubmitBarCopy get() = _state.value.barCopy
    val regionPlaceholder: String get() = _state.value.regionPlaceholder
    val isNameValid: Boolean get() = _state.value.isNameValid
    val isRegionValid: Boolean get() = _state.value.isRegionValid
    val isAddressValid: Boolean get() = _state.value.isAddressValid
    val missingRequiredLabels: List<String> get() = _state.value.missingRequiredLabels

    fun updateName(value: String) {
        synchronized(stateLock) {
            val clamped = if (value.length > MAX_NAME_LENGTH) value.take(MAX_NAME_LENGTH) else value
            _state.value = _state.value.copy(form = _state.value.form.copy(name = clamped))
        }
    }

    fun updateAddress(value: String) {
        synchronized(stateLock) {
            val clamped = if (value.length > MAX_ADDRESS_LENGTH) value.take(MAX_ADDRESS_LENGTH) else value
            _state.value = _state.value.copy(form = _state.value.form.copy(address = clamped))
        }
    }

    fun updateForm(transform: (VenueSubmitForm) -> VenueSubmitForm) {
        synchronized(stateLock) {
            _state.value = _state.value.copy(form = transform(_state.value.form))
        }
    }

    suspend fun loadIfNeeded() {
        val shouldLoad = synchronized(stateLock) {
            syncIdentityLocked()
            if (didLoad) {
                false
            } else {
                didLoad = true
                true
            }
        }
        if (!shouldLoad) return
        val requestOwner = synchronized(stateLock) { owner }
        hydrateAreaColumns(indexes = listOf(0, 0, 0))
        val status = rewardStatusLoader()
        synchronized(stateLock) {
            if (session.currentIdentity == requestOwner) {
                _state.value = _state.value.copy(rewardStatus = status)
            }
        }
    }

    fun syncIdentity() {
        synchronized(stateLock) {
            syncIdentityLocked()
        }
    }

    /** 逐列选择后重新加载下级地区；与小程序 `columnchange` 一致。 */
    suspend fun selectAreaColumn(column: Int, index: Int) {
        val next = synchronized(stateLock) {
            if (column !in 0..2) return
            val updated = _state.value.columnIndexes.toMutableList()
            updated[column] = index
            if (column == 0) {
                updated[1] = 0
                updated[2] = 0
            }
            if (column == 1) {
                updated[2] = 0
            }
            // 先更新选中位置，避免网络加载期间选择看起来没反应。
            _state.value = _state.value.copy(columnIndexes = updated)
            updated.toList()
        }
        hydrateAreaColumns(indexes = next)
    }

    /** 确认地区选择；缺少城市时提示并保持原选择。 */
    suspend fun confirmAreaSelection(): Boolean {
        val indexes = synchronized(stateLock) { _state.value.columnIndexes }
        hydrateAreaColumns(indexes = indexes)
        return synchronized(stateLock) {
            val selection = VenueSubmitRules.regionSelection(currentAreaPathLocked())
            if (selection.city.isEmpty()) {
                _state.value = _state.value.copy(notice = "请选择完整地区")
                return@synchronized false
            }
            val updatedForm = _state.value.form.copy(
                regionText = selection.regionText,
                areaIds = selection.areaIds,
                city = selection.city,
                district = selection.district,
            )
            _state.value = _state.value.copy(form = updatedForm)
            true
        }
    }

    /** 按小程序顺序返回第一条校验错误；全部通过返回 null。 */
    fun validate(): String? = synchronized(stateLock) {
        validateLocked()
    }

    /** 点「添加球馆」时先校验必填项和登录态，再弹窗确认用户在店内。 */
    fun requestSubmit() {
        synchronized(stateLock) {
            if (_state.value.isSubmitting) return
            val validationError = validateLocked()
            if (validationError != null) {
                _state.value = _state.value.copy(notice = validationError)
                return
            }
            if (session.currentIdentity == null) {
                _state.value = _state.value.copy(notice = "请先登录")
                return
            }
            _state.value = _state.value.copy(activeDialog = SubmitDialog.ConfirmInVenue)
        }
    }

    /** 用户确认在店内并授予位置权限后，获取高精度位置并以 `on_site: true` 提交。 */
    suspend fun confirmInVenueAndSubmit() {
        val requestOwner = synchronized(stateLock) {
            val current = _state.value
            if (current.isSubmitting) return
            val validationError = validateLocked()
            if (validationError != null) {
                _state.value = _state.value.copy(activeDialog = null, notice = validationError)
                return
            }
            val identity = session.currentIdentity
            if (identity == null) {
                _state.value = _state.value.copy(activeDialog = null, notice = "请先登录")
                return
            }
            _state.value = _state.value.copy(activeDialog = null, isSubmitting = true)
            identity
        }

        val fix = try {
            val provider = location ?: throw LocationError.Unavailable
            val result = provider.preciseLocation()
            val sameOwner = synchronized(stateLock) {
                if (session.currentIdentity != requestOwner) {
                    _state.value = _state.value.copy(isSubmitting = false)
                    false
                } else {
                    true
                }
            }
            if (!sameOwner) return
            result
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(stateLock) {
                    _state.value = _state.value.copy(isSubmitting = false)
                }
                throw error
            }
            synchronized(stateLock) {
                if (session.currentIdentity != requestOwner) {
                    _state.value = _state.value.copy(isSubmitting = false)
                } else {
                    val message = if (error is LocationError.Denied) {
                        "位置信息权限未开启，无法添加球馆，请到设置中打开后重试。"
                    } else {
                        "定位失败，请检查手机定位是否开启"
                    }
                    _state.value = _state.value.copy(
                        isSubmitting = false,
                        notice = message,
                    )
                }
            }
            return
        }

        if (fix.accuracyMeters > VenueSubmitRules.MAX_VENUE_LOCATION_ERROR_METERS) {
            synchronized(stateLock) {
                if (session.currentIdentity != requestOwner) {
                    _state.value = _state.value.copy(isSubmitting = false)
                } else {
                    _state.value = _state.value.copy(
                        isSubmitting = false,
                        activeDialog = SubmitDialog.InaccurateLocation(
                            errorMeters = fix.accuracyMeters.roundToInt(),
                        ),
                    )
                }
            }
            return
        }

        val payload = synchronized(stateLock) {
            VenueSubmitRules.payload(_state.value.form, onSiteLocation = fix.coordinate)
        }

        try {
            val result = api.create(payload)
            synchronized(stateLock) {
                if (session.currentIdentity != requestOwner) {
                    _state.value = _state.value.copy(isSubmitting = false)
                    return
                }
                _state.value = _state.value.copy(
                    isSubmitting = false,
                    didSubmit = true,
                    notice = result.message.ifEmpty { "已提交，待审核" },
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(stateLock) {
                    _state.value = _state.value.copy(isSubmitting = false)
                }
                throw error
            }
            synchronized(stateLock) {
                if (session.currentIdentity != requestOwner) {
                    _state.value = _state.value.copy(isSubmitting = false)
                    return
                }
                val message = if (error is ApiError &&
                    error.kind == ApiError.Kind.BUSINESS &&
                    error.message.isNotEmpty()
                ) {
                    error.message
                } else {
                    "提交失败，请稍后重试"
                }
                _state.value = _state.value.copy(
                    isSubmitting = false,
                    notice = message,
                )
            }
        }
    }

    fun dismissDialog() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(activeDialog = null)
        }
    }

    fun clearNotice() {
        synchronized(stateLock) {
            _state.value = _state.value.copy(notice = null)
        }
    }

    private fun validateLocked(): String? {
        _state.value = _state.value.copy(showValidation = true)
        val current = _state.value
        if (!current.isNameValid) return "请输入球馆名称"
        if (!current.isRegionValid) return "请选择地区"
        if (!current.isAddressValid) return "请输入详细地址"
        return null
    }

    private fun currentAreaPathLocked(): List<VenueAreaOption> =
        _state.value.columnIndexes.mapIndexedNotNull { column, index ->
            val options = _state.value.columns.getOrNull(column) ?: return@mapIndexedNotNull null
            options.getOrNull(index)
        }.filter { it.areaId > 0L }

    private suspend fun hydrateAreaColumns(indexes: List<Int>) {
        val token = synchronized(stateLock) {
            hydrateToken += 1
            _state.value = _state.value.copy(isLoadingAreas = true)
            hydrateToken
        }

        try {
            val provinces = areaOptions(parentId = 0L)
            val provinceIndex = clamp(indexes.getOrElse(0) { 0 }, provinces)
            val provinceId = provinces[provinceIndex].areaId

            val cities = if (provinceId > 0L) {
                areaOptions(parentId = provinceId)
            } else {
                listOf(VenueAreaOption.placeholder("请选择城市"))
            }
            val cityIndex = clamp(indexes.getOrElse(1) { 0 }, cities)
            val cityId = cities[cityIndex].areaId

            val districts = if (cityId > 0L) {
                areaOptions(parentId = cityId)
            } else {
                listOf(VenueAreaOption.placeholder("请选择区域"))
            }
            val districtIndex = clamp(indexes.getOrElse(2) { 0 }, districts)

            synchronized(stateLock) {
                if (token != hydrateToken) return
                _state.value = _state.value.copy(
                    columns = listOf(provinces, cities, districts),
                    columnIndexes = listOf(provinceIndex, cityIndex, districtIndex),
                    isLoadingAreas = false,
                    isAreaReady = provinces.any { it.areaId > 0L },
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException && !coroutineContext.isActive) {
                synchronized(stateLock) {
                    if (token == hydrateToken) {
                        _state.value = _state.value.copy(isLoadingAreas = false)
                    }
                }
                throw error
            }
            synchronized(stateLock) {
                if (token != hydrateToken) return
                _state.value = _state.value.copy(
                    columns = listOf(
                        listOf(VenueAreaOption.placeholder("加载失败")),
                        listOf(VenueAreaOption.placeholder("暂无数据")),
                        listOf(VenueAreaOption.placeholder("暂无数据")),
                    ),
                    columnIndexes = listOf(0, 0, 0),
                    isLoadingAreas = false,
                    isAreaReady = false,
                    notice = "地区数据加载失败",
                )
            }
        }
    }

    private suspend fun areaOptions(parentId: Long): List<VenueAreaOption> {
        synchronized(stateLock) {
            areaCache[parentId]?.let { return it }
        }
        val response = api.areas(parentId = parentId)
        val normalized = normalize(
            list = response,
            emptyLabel = if (parentId == 0L) "暂无地区数据" else "暂无下级地区",
        )
        synchronized(stateLock) {
            areaCache[parentId] = normalized
        }
        return normalized
    }

    private fun normalize(list: List<VenueAreaOption>, emptyLabel: String): List<VenueAreaOption> {
        val normalized = list
            .map {
                VenueAreaOption(
                    areaId = if (it.areaId > 0L) it.areaId else 0L,
                    parentId = if (it.parentId > 0L) it.parentId else 0L,
                    name = it.name.trim(),
                )
            }
            .filter { it.areaId > 0L && it.name.isNotEmpty() }
        return normalized.ifEmpty { listOf(VenueAreaOption.placeholder(emptyLabel)) }
    }

    private fun clamp(index: Int, options: List<VenueAreaOption>): Int {
        if (options.isEmpty()) return 0
        return index.coerceIn(0, options.size - 1)
    }

    private fun syncIdentityLocked() {
        val current = session.currentIdentity
        if (current == owner) return
        owner = current
        didLoad = false
        areaCache.clear()
        _state.value = UiState()
    }

    companion object {
        const val MAX_NAME_LENGTH: Int = 50
        const val MAX_ADDRESS_LENGTH: Int = 100

        private val INITIAL_COLUMNS: List<List<VenueAreaOption>> = listOf(
            listOf(VenueAreaOption.placeholder("地区加载中...")),
            listOf(VenueAreaOption.placeholder("请选择城市")),
            listOf(VenueAreaOption.placeholder("请选择区域")),
        )

        /** 供快照测试与预览直接注入稳定状态，无需发起网络请求。 */
        fun preloaded(
            session: SessionStore,
            form: VenueSubmitForm = VenueSubmitForm(),
            rewardStatus: FavoriteVenueRewardStatus? = null,
            columns: List<List<VenueAreaOption>> = INITIAL_COLUMNS,
            columnIndexes: List<Int> = listOf(0, 0, 0),
            isAreaReady: Boolean = true,
            showValidation: Boolean = false,
            location: LocationProviding? = null,
        ): VenueSubmitModel = VenueSubmitModel(
            session = session,
            location = location,
            rewardStatusLoader = { rewardStatus },
        ).apply {
            didLoad = true
            _state.value = UiState(
                form = form,
                columns = columns,
                columnIndexes = columnIndexes,
                isAreaReady = isAreaReady,
                showValidation = showValidation,
                rewardStatus = rewardStatus,
            )
        }
    }
}
