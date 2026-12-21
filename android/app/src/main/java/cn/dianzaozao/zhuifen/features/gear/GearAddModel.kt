package cn.dianzaozao.zhuifen.features.gear

import cn.dianzaozao.zhuifen.core.domain.GearBrandInfo
import cn.dianzaozao.zhuifen.core.domain.GearCreateRequest
import cn.dianzaozao.zhuifen.core.domain.GearItemInfo
import cn.dianzaozao.zhuifen.core.domain.GearProductInfo
import cn.dianzaozao.zhuifen.core.session.SessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GearAddState(
    val category: GearCategory = GearCategory.CUE,
    val brands: List<GearBrandInfo> = emptyList(),
    val brandId: Long = 0L,
    val keyword: String = "",
    val houseProduct: GearProductInfo? = null,
    val products: List<GearProductInfo> = emptyList(),
    val listLoading: Boolean = false,
    val listError: String? = null,
    val hasMore: Boolean = false,
    val showUnlisted: Boolean = false,
    val submitting: Boolean = false,
    val form: GearUnlistedForm = GearUnlistedForm(category = category.rawValue),
) {
    val categoryLabel: String get() = category.label
    val houseHint: String get() = if (category == GearCategory.CHALK) "用球房的巧克也能记录" else "用球房的公杆打球也能记录"
    val worksWithHouse: Boolean get() = category == GearCategory.CUE || category == GearCategory.CHALK
}

/**
 * 添加装备 / 选择皮头与巧克：目录筛选、分页与登记。
 * 1:1 复刻 iOS `GearAddModel.swift`。
 */
class GearAddModel(
    private val session: SessionStore,
    private val store: GearStore,
    requestedCategory: String?,
    val isPick: Boolean,
    val pickToken: String?,
    private val api: GearApi = GearApi(session),
    initialState: GearAddState? = null,
    private val skipAutoLoad: Boolean = false,
) {
    sealed interface CreateOutcome {
        data class Created(val itemId: Long?) : CreateOutcome
        data class Failed(val message: String) : CreateOutcome
    }

    private val lock = Any()
    private val initialCategory: GearCategory = resolveInitialCategory(requestedCategory, isPick)

    private val _state = MutableStateFlow(
        initialState ?: GearAddState(
            category = initialCategory,
            form = GearUnlistedForm(category = initialCategory.rawValue),
        ),
    )
    val state: StateFlow<GearAddState> = _state.asStateFlow()

    private var queryVersion: Int = 0
    private var page: Int = 1

    val category: GearCategory get() = _state.value.category
    val categoryLabel: String get() = _state.value.categoryLabel
    val houseHint: String get() = _state.value.houseHint
    val worksWithHouse: Boolean get() = _state.value.worksWithHouse
    val brands: List<GearBrandInfo> get() = _state.value.brands
    val brandId: Long get() = _state.value.brandId
    val keyword: String get() = _state.value.keyword
    val houseProduct: GearProductInfo? get() = _state.value.houseProduct
    val products: List<GearProductInfo> get() = _state.value.products
    val listLoading: Boolean get() = _state.value.listLoading
    val listError: String? get() = _state.value.listError
    val hasMore: Boolean get() = _state.value.hasMore
    val showUnlisted: Boolean get() = _state.value.showUnlisted
    val submitting: Boolean get() = _state.value.submitting
    val form: GearUnlistedForm get() = _state.value.form

    suspend fun start() {
        if (skipAutoLoad) return
        resetAndLoadCategory(_state.value.category)
    }

    suspend fun switchCategory(value: GearCategory) {
        if (value == _state.value.category) return
        resetAndLoadCategory(value)
    }

    suspend fun selectBrand(id: Long) {
        val version = synchronized(lock) {
            if (id == _state.value.brandId) return
            queryVersion += 1
            page = 1
            _state.value = _state.value.copy(
                brandId = id,
                hasMore = false,
                products = emptyList(),
                listError = null,
            )
            queryVersion
        }
        loadProducts(append = false, version = version)
    }

    fun updateKeywordText(text: String) {
        synchronized(lock) {
            if (text == _state.value.keyword) return
            _state.value = _state.value.copy(keyword = text)
        }
    }

    suspend fun applyKeyword() {
        val version = synchronized(lock) {
            queryVersion += 1
            page = 1
            _state.value = _state.value.copy(
                hasMore = false,
                products = emptyList(),
                listError = null,
            )
            queryVersion
        }
        loadProducts(append = false, version = version)
    }

    suspend fun clearKeyword() {
        val hadKeyword = synchronized(lock) {
            if (_state.value.keyword.isEmpty()) false else {
                _state.value = _state.value.copy(keyword = "")
                true
            }
        }
        if (hadKeyword) {
            applyKeyword()
        }
    }

    fun toggleUnlisted() {
        synchronized(lock) {
            _state.value = _state.value.copy(showUnlisted = !_state.value.showUnlisted)
        }
    }

    fun chooseFormBrand(id: Long) {
        synchronized(lock) {
            val currentForm = _state.value.form
            _state.value = _state.value.copy(
                form = currentForm.copy(
                    brandId = id,
                    brandName = if (id != 0L) "" else currentForm.brandName,
                ),
            )
        }
    }

    fun updateFormBrandName(name: String) {
        synchronized(lock) {
            _state.value = _state.value.copy(form = _state.value.form.copy(brandName = name))
        }
    }

    fun updateFormModelName(name: String) {
        synchronized(lock) {
            _state.value = _state.value.copy(form = _state.value.form.copy(modelName = name))
        }
    }

    fun chooseCueStyle(value: String) {
        synchronized(lock) {
            _state.value = _state.value.copy(form = _state.value.form.copy(cueStyle = value))
        }
    }

    fun chooseRole(value: String) {
        synchronized(lock) {
            val nextRoles = GearFormRules.toggleRole(_state.value.form.roles, value)
            _state.value = _state.value.copy(form = _state.value.form.copy(roles = nextRoles))
        }
    }

    suspend fun loadMore() {
        val version = synchronized(lock) {
            val current = _state.value
            if (current.listLoading || (!current.hasMore && current.listError == null)) return
            queryVersion
        }
        loadProducts(append = true, version = version)
    }

    private suspend fun resetAndLoadCategory(targetCategory: GearCategory) {
        val version = synchronized(lock) {
            queryVersion += 1
            page = 1
            _state.value = GearAddState(
                category = targetCategory,
                form = GearUnlistedForm(category = targetCategory.rawValue),
            )
            queryVersion
        }

        coroutineScope {
            val brandsJob = async { loadBrands(version = version, targetCategory = targetCategory) }
            val houseJob = async { loadHouse(version = version, targetCategory = targetCategory) }
            val productsJob = async { loadProducts(append = false, version = version) }
            brandsJob.await()
            houseJob.await()
            productsJob.await()
        }
    }

    private suspend fun loadBrands(version: Int, targetCategory: GearCategory) {
        val identity = session.currentIdentity
        try {
            val list = api.brands(category = targetCategory)
            synchronized(lock) {
                if (version != queryVersion || identity != session.currentIdentity) return
                _state.value = _state.value.copy(brands = list)
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            synchronized(lock) {
                if (version != queryVersion || identity != session.currentIdentity) return
                // 品牌筛选只是辅助：读取失败不影响直接搜索与浏览型号。
                _state.value = _state.value.copy(brands = emptyList())
            }
        }
    }

    private suspend fun loadHouse(version: Int, targetCategory: GearCategory) {
        val supportsHouse = targetCategory == GearCategory.CUE || targetCategory == GearCategory.CHALK
        if (!supportsHouse) {
            synchronized(lock) {
                if (version == queryVersion) {
                    _state.value = _state.value.copy(houseProduct = null)
                }
            }
            return
        }
        val identity = session.currentIdentity
        try {
            val response = api.products(
                category = targetCategory,
                house = true,
                page = 1,
                pageSize = 1,
            )
            synchronized(lock) {
                if (version != queryVersion || identity != session.currentIdentity) return
                _state.value = _state.value.copy(houseProduct = response.list.firstOrNull())
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            synchronized(lock) {
                if (version != queryVersion || identity != session.currentIdentity) return
                _state.value = _state.value.copy(houseProduct = null)
            }
        }
    }

    private suspend fun loadProducts(append: Boolean, version: Int) {
        val identity = session.currentIdentity
        val query = synchronized(lock) {
            val current = _state.value
            val nextPage = if (append) page + 1 else 1
            _state.value = current.copy(listLoading = true, listError = null)
            ProductQuery(
                category = current.category,
                brandId = current.brandId,
                keyword = current.keyword,
                nextPage = nextPage,
            )
        }

        try {
            val response = api.products(
                category = query.category,
                brandId = query.brandId,
                keyword = query.keyword,
                page = query.nextPage,
            )
            synchronized(lock) {
                if (version != queryVersion || identity != session.currentIdentity) return
                val current = _state.value
                // 没有关键词或品牌筛选时不重复展示球房公用条目。
                val showHouseInList = current.keyword.trim().isNotEmpty() || current.brandId > 0L
                val filtered = response.list.filter { !it.house || showHouseInList }
                page = query.nextPage
                _state.value = current.copy(
                    products = if (append) current.products + filtered else filtered,
                    hasMore = response.total > query.nextPage.toLong() * GearApi.PAGE_SIZE.toLong(),
                    listLoading = false,
                    listError = null,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException) {
                synchronized(lock) {
                    if (version == queryVersion) {
                        _state.value = _state.value.copy(listLoading = false)
                    }
                }
                throw error
            }
            synchronized(lock) {
                if (version != queryVersion || identity != session.currentIdentity) return
                val current = _state.value
                _state.value = current.copy(
                    listLoading = false,
                    listError = error.message.orEmpty().ifEmpty { "加载失败" },
                    products = if (!append) emptyList() else current.products,
                )
            }
        }
    }

    suspend fun create(from: GearProductInfo): CreateOutcome? {
        val identity = session.currentIdentity ?: return null
        val targetCategory = synchronized(lock) {
            if (_state.value.submitting) return null
            _state.value = _state.value.copy(submitting = true)
            _state.value.category
        }
        return try {
            val item = api.create(
                GearCreateRequest(
                    category = targetCategory.rawValue,
                    productId = from.id,
                ),
            )
            if (session.currentIdentity != identity) return null
            finishCreate(item, fallback = "添加失败，请重试")
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (session.currentIdentity != identity) return null
            CreateOutcome.Failed(error.message.orEmpty().ifEmpty { "添加失败，请重试" })
        } finally {
            synchronized(lock) {
                _state.value = _state.value.copy(submitting = false)
            }
        }
    }

    suspend fun submitUnlisted(): CreateOutcome? {
        val identity = session.currentIdentity ?: return null
        val currentForm = synchronized(lock) {
            if (_state.value.submitting) return null
            _state.value.form
        }
        val request = when (val result = GearFormRules.buildUnlistedPayload(currentForm)) {
            is GearFormResult.Failure -> return CreateOutcome.Failed(result.message)
            is GearFormResult.Success -> GearCreateRequest(
                category = result.payload.category,
                brandId = result.payload.brandId,
                brandName = result.payload.brandName,
                modelName = result.payload.modelName,
                cueStyle = result.payload.cueStyle,
                roles = result.payload.roles,
            )
        }

        synchronized(lock) {
            if (_state.value.submitting) return null
            _state.value = _state.value.copy(submitting = true)
        }
        return try {
            val item = api.create(request)
            if (session.currentIdentity != identity) return null
            finishCreate(item, fallback = "登记失败，请重试")
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            if (session.currentIdentity != identity) return null
            CreateOutcome.Failed(error.message.orEmpty().ifEmpty { "登记失败，请重试" })
        } finally {
            synchronized(lock) {
                _state.value = _state.value.copy(submitting = false)
            }
        }
    }

    private fun finishCreate(item: GearItemInfo?, fallback: String): CreateOutcome {
        if (item == null) return CreateOutcome.Failed(fallback)
        store.applyCreated(item)
        store.markJustAdded(item.id)
        return CreateOutcome.Created(item.id)
    }

    private data class ProductQuery(
        val category: GearCategory,
        val brandId: Long,
        val keyword: String,
        val nextPage: Int,
    )

    companion object {
        const val SEARCH_DEBOUNCE_MS: Long = 350L

        private fun resolveInitialCategory(requestedCategory: String?, isPick: Boolean): GearCategory {
            val allowed = if (isPick) {
                listOf(GearCategory.TIP, GearCategory.CHALK)
            } else {
                listOf(GearCategory.CUE, GearCategory.BREAK_JUMP)
            }
            val parsed = GearCategory.fromRawValue(requestedCategory)
            return if (parsed != null && allowed.contains(parsed)) parsed else allowed.first()
        }

        /** 供单元测试与亮/暗快照预填状态；不会触发真实网络请求。 */
        fun prefilled(
            session: SessionStore,
            store: GearStore,
            category: GearCategory = GearCategory.CUE,
            isPick: Boolean = false,
            pickToken: String? = null,
            brands: List<GearBrandInfo> = emptyList(),
            brandId: Long = 0L,
            keyword: String = "",
            houseProduct: GearProductInfo? = null,
            products: List<GearProductInfo> = emptyList(),
            hasMore: Boolean = false,
            showUnlisted: Boolean = false,
            form: GearUnlistedForm = GearUnlistedForm(category = category.rawValue),
        ): GearAddModel = GearAddModel(
            session = session,
            store = store,
            requestedCategory = category.rawValue,
            isPick = isPick,
            pickToken = pickToken,
            initialState = GearAddState(
                category = category,
                brands = brands,
                brandId = brandId,
                keyword = keyword,
                houseProduct = houseProduct,
                products = products,
                hasMore = hasMore,
                showUnlisted = showUnlisted,
                form = form,
            ),
            skipAutoLoad = true,
        )
    }
}
