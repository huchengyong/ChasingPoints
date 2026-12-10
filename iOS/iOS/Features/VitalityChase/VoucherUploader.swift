import Foundation
import UIKit

@MainActor
struct VoucherUploader {
    private let api: VitalityChaseAPI
    private let uploader: AvatarUploading
    private let now: () -> Date

    init(
        session: SessionStore,
        uploader: AvatarUploading? = nil,
        now: @escaping () -> Date = Date.init
    ) {
        self.api = VitalityChaseAPI(session: session)
        self.uploader = uploader ?? QiniuAvatarUploader()
        self.now = now
    }

    /// 压缩并逐张上传 1–3 张开台凭证截图至七牛 `table_voucher`，返回可提交的 CDN URL 列表。
    func uploadImages(_ rawImagesData: [Data], identity: SessionIdentity, userId: Int64) async throws -> [String] {
        let capped = Array(rawImagesData.prefix(3))
        guard !capped.isEmpty else {
            throw APIError(message: "请至少选择一张开台凭证截图", kind: .business)
        }

        var urls: [String] = []
        for (index, rawData) in capped.enumerated() {
            let jpegData = Self.prepareJPEG(from: rawData)
            guard !jpegData.isEmpty else {
                throw APIError(message: "第 \(String(index + 1)) 张图片格式不支持", kind: .business)
            }
            let tokenResp = try await api.fetchVoucherUploadToken(fileExt: "jpg")
            guard let uploadToken = tokenResp.uploadToken, !uploadToken.isEmpty else {
                throw APIError(message: tokenResp.message ?? "获取上传凭证失败", kind: .invalidResponse)
            }
            let fallbackKey = "table-vouchers/\(String(userId))/\(String(Int64(now().timeIntervalSince1970)))_\(String(index)).jpg"
            let uploadKey = (tokenResp.key?.isEmpty == false) ? tokenResp.key! : fallbackKey
            let uploadURL = URL(string: tokenResp.uploadUrl ?? "")
                ?? URL(string: SettingsProfileRules.defaultQiniuUploadURL)!
            let uploadedKey = try await uploader.upload(jpegData, to: uploadURL, token: uploadToken, key: uploadKey)
            let url = SettingsProfileRules.normalizeQiniuUploadResult(
                domain: tokenResp.domain ?? "",
                key: uploadedKey.isEmpty ? uploadKey : uploadedKey
            )
            guard !url.isEmpty else {
                throw APIError(message: "凭证地址生成失败", kind: .invalidResponse)
            }
            urls.append(url)
        }
        _ = identity
        return urls
    }

    private static func prepareJPEG(from data: Data) -> Data {
        guard let image = UIImage(data: data) else { return data }
        return AvatarImageProcessing.jpegData(from: data) ?? image.jpegData(compressionQuality: 0.85) ?? data
    }
}
