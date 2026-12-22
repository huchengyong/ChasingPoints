package cn.dianzaozao.zhuifen.core.domain

import kotlinx.serialization.Serializable

/**
 * 装备目录与用户装备接口模型，字段与 `backend/chasing_points.api` 的 gear 模块一致。
 * 标了 optional 的标量用可空类型；服务端始终返回的数组按非空解码。
 */
@Serializable
data class GearBrandInfo(
    val id: Long,
    val name: String = "",
)

/** 目录型号。长度、重量、皮头直径为 0 或缺失均表示品牌未提供。 */
@Serializable
data class GearProductInfo(
    val id: Long,
    val category: String = "",
    val brandId: Long = 0L,
    val brandName: String = "",
    val name: String = "",
    val house: Boolean = false,
    val cueStyle: String? = null,
    val roles: List<String> = emptyList(),
    val lengthMm: Int? = null,
    val weightG: Int? = null,
    val tipDiameterMm: Double? = null,
    val imagePath: String? = null,
)

/** 用户装备。展示字段由服务端按查看者组装。 */
@Serializable
data class GearItemInfo(
    val id: Long,
    val category: String = "",
    val status: Int = 1,
    val unlisted: Boolean = false,
    val house: Boolean = false,
    val brandName: String = "",
    val modelName: String = "",
    val cueStyle: String? = null,
    val roles: List<String> = emptyList(),
    val product: GearProductInfo? = null,
    val tipProduct: GearProductInfo? = null,
    val chalkProduct: GearProductInfo? = null,
    val createdAt: String = "",
)

/** 主力设置：gameType 1=斯诺克 2=九球追分 3=中式八球 4=美式九球；slot 为 cue / break。 */
@Serializable
data class GearDefaultInfo(
    val gameType: Int,
    val slot: String,
    val itemId: Long,
)

@Serializable
data class GearBrandsResponse(
    val success: Boolean = true,
    val message: String = "",
    val list: List<GearBrandInfo> = emptyList(),
)

@Serializable
data class GearProductsResponse(
    val success: Boolean = true,
    val message: String = "",
    val total: Long = 0L,
    val list: List<GearProductInfo> = emptyList(),
)

@Serializable
data class GearMineResponse(
    val success: Boolean = true,
    val message: String = "",
    val maxItems: Int = 30,
    val items: List<GearItemInfo> = emptyList(),
    val defaults: List<GearDefaultInfo> = emptyList(),
)

@Serializable
data class GearItemResponse(
    val success: Boolean = true,
    val message: String = "",
    val item: GearItemInfo? = null,
)

@Serializable
data class GearUserResponse(
    val success: Boolean = true,
    val message: String = "",
    val reason: String? = null,
    val items: List<GearItemInfo> = emptyList(),
    val defaults: List<GearDefaultInfo> = emptyList(),
)

/** 一方选手的本场用杆。 */
@Serializable
data class GearMatchSide(
    val userId: Long = 0L,
    val recorded: Boolean = false,
    val source: String? = null,
    val cue: GearItemInfo? = null,
    val tipProduct: GearProductInfo? = null,
    val chalkProduct: GearProductInfo? = null,
    val breakCue: GearItemInfo? = null,
)

/** `GetGearMatchResp`：本场用杆视图，`editable` 与 `editDeadline` 决定能否修改。 */
@Serializable
data class GearMatchResponse(
    val success: Boolean = true,
    val message: String = "",
    val reason: String? = null,
    val matchId: Long? = null,
    val gameType: Int? = null,
    val supportsBreak: Boolean? = null,
    val me: GearMatchSide? = null,
    val hasOpponent: Boolean? = null,
    val opponent: GearMatchSide? = null,
    val editable: Boolean? = null,
    val editDeadline: String? = null,
)

/** 登记、删除、设主力共用的成功响应。 */
@Serializable
data class GearCommonResponse(
    val success: Boolean = true,
    val message: String = "",
)

/** 登记装备：productId > 0 选目录型号，否则登记未收录型号。 */
@Serializable
data class GearCreateRequest(
    val category: String,
    val productId: Long? = null,
    val brandId: Long? = null,
    val brandName: String? = null,
    val modelName: String? = null,
    val cueStyle: String? = null,
    val roles: List<String>? = null,
    val tipProductId: Long? = null,
    val chalkProductId: Long? = null,
)

/** 修改装备：status 为 null 表示不改状态；updateTip / updateChalk 为 true 时才改对应子属性，product id 为 0 表示清空。 */
@Serializable
data class GearUpdateRequest(
    val itemId: Long,
    val status: Int? = null,
    val updateTip: Boolean? = null,
    val tipProductId: Long? = null,
    val updateChalk: Boolean? = null,
    val chalkProductId: Long? = null,
)

@Serializable
data class GearDeleteRequest(
    val itemId: Long,
)

@Serializable
data class GearSetDefaultRequest(
    val gameType: Int,
    val slot: String,
    val itemId: Long,
)

/** `UpdateGearMatchReq`：四项都为 0 表示清空本场记录。 */
@Serializable
data class GearMatchPayload(
    val matchId: Long,
    val cueItemId: Long,
    val tipProductId: Long,
    val chalkProductId: Long,
    val breakItemId: Long,
)
