package cn.dianzaozao.zhuifen.features.venue

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.profile.FavoriteVenueRewardStatus
import cn.dianzaozao.zhuifen.features.profile.ProfileApi
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

/**
 * 添加球馆表单状态：地区选项按 `parent_id` 懒加载并缓存，规则来自 [VenueSubmitRules]。
 *
 * 1:1 复刻 iOS `VenueSubmitModel.swift`。
 */
class VenueSubmitModel(
    private val session: SessionStore,
    private val api: VenueApi = VenueApi(session),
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
        val isResolvingLocationRegion: Boolean = false,
        val regionAutoFillSource: String = "",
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

        val locationFieldHint: String
            get() = when {
                isResolvingLocationRegion -> "正在识别所选位置的省市区..."
                form.location != null && !isRegionValid -> "已记录地图位置，未能自动匹配地区，请手动选择地区。"
                else -> ""
            }

        val regionFieldHint: String
            get() = ""
    }

    private val stateLock = Any()
    private val areaCache = HashMap<Long, List<VenueAreaOption>>()
    private var hydrateToken: Int = 0
    private var regionFillToken: Int = 0
    private var autoFilledName: String = ""
    private var autoFilledAddress: String = ""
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
    val isResolvingLocationRegion: Boolean get() = _state.value.isResolvingLocationRegion
    val regionAutoFillSource: String get() = _state.value.regionAutoFillSource
    val intro: VenueSubmitIntro get() = _state.value.intro
    val barCopy: VenueSubmitBarCopy get() = _state.value.barCopy
    val regionPlaceholder: String get() = _state.value.regionPlaceholder
    val isNameValid: Boolean get() = _state.value.isNameValid
    val isRegionValid: Boolean get() = _state.value.isRegionValid
    val isAddressValid: Boolean get() = _state.value.isAddressValid
    val locationFieldHint: String get() = _state.value.locationFieldHint
    val regionFieldHint: String get() = _state.value.regionFieldHint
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
        val indexes = synchronized(stateLock) {
            regionFillToken += 1
            _state.value = _state.value.copy(isResolvingLocationRegion = false)
            _state.value.columnIndexes
        }
        hydrateAreaColumns(indexes = indexes)
        return synchronized(stateLock) {
            val selection = VenueSubmitRules.regionSelection(currentAreaPathLocked())
            if (selection.city.isEmpty()) {
                _state.value = _state.value.copy(notice = "请选择完整地区")
                return@synchronized false
            }
            var updatedForm = _state.value.form.copy(
                regionText = selection.regionText,
                areaIds = selection.areaIds,
                city = selection.city,
                district = selection.district,
            )
            val location = updatedForm.location
            if (location != null &&
                VenueSubmitRules.shouldAutoFillValue(
                    current = updatedForm.address,
                    lastAutoFilled = autoFilledAddress,
                )
            ) {
                val regionNames = selection.regionText.split(" ").filter { it.isNotEmpty() }
                val nextAddress = VenueSubmitRules
                    .resolvePickedDetailAddress(location, regionNames = regionNames)
                    .take(MAX_ADDRESS_LENGTH)
                if (nextAddress.isNotEmpty()) {
                    updatedForm = updatedForm.copy(address = nextAddress)
                    autoFilledAddress = nextAddress
                }
            }
            _state.value = _state.value.copy(
                form = updatedForm,
                regionAutoFillSource = "",
            )
            true
        }
    }

    suspend fun applyPickedLocation(raw: PickedLocation) {
        val picked = VenueSubmitRules.normalizePickedLocation(
            latitude = raw.latitude,
            longitude = raw.longitude,
            name = raw.name,
            address = raw.address,
        )
        if (picked == null) {
            synchronized(stateLock) {
                _state.value = _state.value.copy(notice = "没有获取到位置，请重新选点")
            }
            return
        }

        val (token, requestOwner) = synchronized(stateLock) {
            regionFillToken += 1
            val currentToken = regionFillToken
            val currentOwner = session.currentIdentity
            var updatedForm = _state.value.form.copy(location = picked)
            val nextName = picked.name.take(MAX_NAME_LENGTH)
            if (nextName.isNotEmpty() &&
                VenueSubmitRules.shouldAutoFillValue(
                    current = updatedForm.name,
                    lastAutoFilled = autoFilledName,
                )
            ) {
                updatedForm = updatedForm.copy(name = nextName)
                autoFilledName = nextName
            }
            _state.value = _state.value.copy(
                form = updatedForm,
                isResolvingLocationRegion = true,
            )
            currentToken to currentOwner
        }

        fun isCurrentLocked(): Boolean =
            token == regionFillToken && session.currentIdentity == requestOwner

        try {
            val resolved = VenueSubmitRules.resolveLocationRegion(
                address = picked.address,
                latitude = picked.latitude,
                longitude = picked.longitude,
                loadOptions = { parentId -> areaOptions(parentId) },
                reverseGeocode = if (requestOwner == null) {
                    null
                } else {
                    { coord ->
                        try {
                            api.reverseRegion(coord)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        }
                    }
                },
            )

            val stillValid = synchronized(stateLock) { isCurrentLocked() }
            if (!stillValid) return

            var matchedPrefixes: List<String> = emptyList()
            if (resolved != null) {
                matchedPrefixes = resolved.matchedPrefixes
                hydrateAreaColumns(indexes = resolved.indexes)
                synchronized(stateLock) {
                    if (!isCurrentLocked()) return
                    if (_state.value.columnIndexes == resolved.indexes) {
                        val selection = VenueSubmitRules.regionSelection(currentAreaPathLocked())
                        if (selection.city.isNotEmpty()) {
                            _state.value = _state.value.copy(
                                form = _state.value.form.copy(
                                    regionText = selection.regionText,
                                    areaIds = selection.areaIds,
                                    city = selection.city,
                                    district = selection.district,
                                ),
                                regionAutoFillSource = "picked-location",
                            )
                        }
                    }
                }
            }

            synchronized(stateLock) {
                if (!isCurrentLocked()) return
                val currentForm = _state.value.form
                val regionNames = currentForm.regionText.split(" ").filter { it.isNotEmpty() }
                val nextAddress = VenueSubmitRules.resolvePickedDetailAddress(
                    picked = picked,
                    regionNames = regionNames,
                    extraPrefixes = matchedPrefixes,
                ).take(MAX_ADDRESS_LENGTH)
                if (nextAddress.isNotEmpty() &&
                    VenueSubmitRules.shouldAutoFillValue(
                        current = currentForm.address,
                        lastAutoFilled = autoFilledAddress,
                    )
                ) {
                    _state.value = _state.value.copy(
                        form = currentForm.copy(address = nextAddress),
                    )
                    autoFilledAddress = nextAddress
                }
            }
        } finally {
            synchronized(stateLock) {
                if (token == regionFillToken) {
                    _state.value = _state.value.copy(isResolvingLocationRegion = false)
                }
            }
        }
    }

    fun clearLocation() {
        synchronized(stateLock) {
            if (_state.value.isSubmitting) return
            regionFillToken += 1
            val current = _state.value
            _state.value = current.copy(
                isResolvingLocationRegion = false,
                form = current.form.copy(location = null),
                regionAutoFillSource = if (current.regionAutoFillSource == "picked-location") {
                    ""
                } else {
                    current.regionAutoFillSource
                },
            )
        }
    }

    /** 按小程序顺序返回第一条校验错误；全部通过返回 null。 */
    fun validate(): String? = synchronized(stateLock) {
        validateLocked()
    }

    suspend fun submit() {
        val (requestOwner, payload) = synchronized(stateLock) {
            val current = _state.value
            if (current.isSubmitting) return
            if (current.isResolvingLocationRegion) {
                _state.value = current.copy(notice = "正在识别位置地区，请稍候")
                return
            }
            val validationError = validateLocked()
            if (validationError != null) {
                _state.value = _state.value.copy(notice = validationError)
                return
            }
            val identity = session.currentIdentity
            if (identity == null) {
                _state.value = _state.value.copy(notice = "请先登录")
                return
            }
            _state.value = _state.value.copy(isSubmitting = true)
            identity to VenueSubmitRules.payload(_state.value.form)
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
                    notice = result.message.ifEmpty { "已提交，审核通过后会展示给附近球友" },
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

    private fun currentAreaPathLocked(): List<VenueAreaOption> {
        val current = _state.value
        return current.columnIndexes.mapIndexedNotNull { column, index ->
            val col = current.columns.getOrNull(column) ?: return@mapIndexedNotNull null
            col.getOrNull(index)
        }.filter { it.areaId > 0L }
    }

    private suspend fun hydrateAreaColumns(indexes: List<Int>) {
        val token = synchronized(stateLock) {
            hydrateToken += 1
            _state.value = _state.value.copy(isLoadingAreas = true)
            hydrateToken
        }

        try {
            val provinces = areaOptions(parentId = 0L)
            val provinceIndex = clamp(indexes.getOrElse(0) { 0 }, provinces)
            val province = provinces[provinceIndex]

            val cities = if (province.areaId > 0L) {
                areaOptions(parentId = province.areaId)
            } else {
                listOf(VenueAreaOption.placeholder("请选择城市"))
            }
            val cityIndex = clamp(indexes.getOrElse(1) { 0 }, cities)
            val city = cities[cityIndex]

            val districts = if (city.areaId > 0L) {
                areaOptions(parentId = city.areaId)
            } else {
                listOf(VenueAreaOption.placeholder("请选择区域"))
            }
            val districtIndex = clamp(indexes.getOrElse(2) { 0 }, districts)

            synchronized(stateLock) {
                if (token != hydrateToken) return
                _state.value = _state.value.copy(
                    columns = listOf(provinces, cities, districts),
                    columnIndexes = listOf(provinceIndex, cityIndex, districtIndex),
                    isAreaReady = provinces.any { it.areaId > 0L },
                    isLoadingAreas = false,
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
                    isAreaReady = false,
                    isLoadingAreas = false,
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
        regionFillToken += 1
        autoFilledName = ""
        autoFilledAddress = ""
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
        ): VenueSubmitModel = VenueSubmitModel(
            session = session,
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
