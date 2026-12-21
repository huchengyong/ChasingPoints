package cn.dianzaozao.zhuifen.features.profile

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.network.ApiQuery
import cn.dianzaozao.zhuifen.core.session.SessionStore

/** 「我的」页与头像上传的接口入口，全部经由 [SessionStore.authorizedRequest]。 */
class ProfileApi(
    private val session: SessionStore,
) {
    suspend fun overview(): UserOverview =
        session.authorizedRequest("/api/user/overview")

    suspend fun rankInfos(): RankInfoMap {
        val response: RankInfosResponse = session.authorizedRequest("/api/rank/infos")
        return response.map
    }

    suspend fun matchQRCode(): MatchQRCode {
        val response: MatchQRCode = session.authorizedRequest("/api/match/qrcode")
        if (response.qrcodeData.isEmpty()) {
            throw ApiError(
                message = "二维码加载失败",
                kind = ApiError.Kind.INVALID_RESPONSE,
            )
        }
        return response
    }

    suspend fun uploadToken(fileExt: String = ".jpg"): QiniuUploadTokenResponse {
        val path = ApiQuery.path("/api/user/upload-token", mapOf("file_ext" to fileExt))
        return session.authorizedRequest(path)
    }
}
