package cn.dianzaozao.zhuifen.features.vitalitychase

import cn.dianzaozao.zhuifen.core.network.ApiError
import cn.dianzaozao.zhuifen.core.network.QiniuUploader
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.session.SessionIdentity
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.profile.AvatarImageProcessing
import cn.dianzaozao.zhuifen.features.profile.SettingsProfileRules
import java.time.Instant

/**
 * 开台凭证图片上传器：复用七牛 `QiniuUploading` 与 `table_voucher` 场景上传凭证，
 * 1:1 复刻 `iOS/iOS/Features/VitalityChase/VoucherUploader.swift`。
 */
class VoucherUploader(
    private val session: SessionStore,
    private val uploader: QiniuUploading = QiniuUploader(),
    private val api: VitalityChaseApi = VitalityChaseApi(session),
    private val now: () -> Instant = Instant::now,
    private val imageEncoder: (ByteArray) -> ByteArray = ::defaultPrepareJpeg,
) {
    /** 压缩并逐张上传 1–3 张开台凭证截图至七牛 `table_voucher`，返回可提交的 CDN URL 列表。 */
    suspend fun uploadImages(
        rawImagesData: List<ByteArray>,
        identity: SessionIdentity,
        userId: Long,
    ): List<String> {
        val capped = rawImagesData.take(3)
        if (capped.isEmpty()) {
            throw ApiError(message = "请至少选择一张开台凭证截图", kind = ApiError.Kind.BUSINESS)
        }

        val urls = mutableListOf<String>()
        for ((index, rawData) in capped.withIndex()) {
            if (session.currentIdentity != identity) {
                throw ApiError(message = "登录状态已变更", kind = ApiError.Kind.UNAUTHORIZED)
            }
            val jpegData = imageEncoder(rawData)
            if (jpegData.isEmpty()) {
                throw ApiError(
                    message = "第 ${(index + 1).toString()} 张图片格式不支持",
                    kind = ApiError.Kind.BUSINESS,
                )
            }
            val tokenResp = api.fetchVoucherUploadToken(fileExt = "jpg")
            if (session.currentIdentity != identity) {
                throw ApiError(message = "登录状态已变更", kind = ApiError.Kind.UNAUTHORIZED)
            }
            val uploadToken = tokenResp.uploadToken.orEmpty()
            if (uploadToken.isEmpty()) {
                throw ApiError(
                    message = tokenResp.message ?: "获取上传凭证失败",
                    kind = ApiError.Kind.INVALID_RESPONSE,
                )
            }
            val fallbackKey = "table-vouchers/${userId.toString()}/${now().epochSecond.toString()}_${index.toString()}.jpg"
            val uploadKey = tokenResp.key?.takeIf { it.isNotEmpty() } ?: fallbackKey
            val uploadUrl = tokenResp.uploadUrl?.takeIf { it.isNotBlank() }
                ?: SettingsProfileRules.defaultQiniuUploadUrl

            val uploadedKey = uploader.upload(
                data = jpegData,
                uploadUrl = uploadUrl,
                token = uploadToken,
                key = uploadKey,
            )
            val resolvedUrl = SettingsProfileRules.normalizeQiniuUploadResult(
                domain = tokenResp.domain.orEmpty(),
                key = uploadedKey.ifEmpty { uploadKey },
            )
            if (resolvedUrl.isEmpty()) {
                throw ApiError(message = "凭证地址生成失败", kind = ApiError.Kind.INVALID_RESPONSE)
            }
            urls.add(resolvedUrl)
        }
        return urls
    }

    companion object {
        private fun defaultPrepareJpeg(rawData: ByteArray): ByteArray {
            if (rawData.isEmpty()) return rawData
            return runCatching { AvatarImageProcessing.jpegData(rawData) }.getOrNull() ?: rawData
        }
    }
}
