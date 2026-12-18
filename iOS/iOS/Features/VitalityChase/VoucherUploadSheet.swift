import PhotosUI
import SwiftUI

struct VoucherUploadSheet: View {
    @EnvironmentObject private var toast: ToastCenter
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var colorScheme

    let session: SessionStore
    let matchId: Int64
    let onSubmitted: () -> Void

    @State private var reusableList: [ReusableVoucherItem] = []
    @State private var loadingReusable = false
    @State private var selectedItems: [PhotosPickerItem] = []
    @State private var selectedImagesData: [Data] = []
    @State private var venueName = ""
    @State private var orderNo = ""
    @State private var submitting = false
    @State private var inlineErrorMessage: String?
    @StateObject private var sheetToast = ToastCenter()

    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let inlineErrorMessage {
                        HStack(alignment: .top, spacing: 8) {
                            Image(systemName: "exclamationmark.triangle.fill")
                                .foregroundStyle(AppTheme.danger)
                                .font(.system(size: 14))
                            Text(inlineErrorMessage)
                                .font(.system(size: 13))
                                .foregroundStyle(AppTheme.danger)
                                .fixedSize(horizontal: false, vertical: true)
                            Spacer(minLength: 0)
                        }
                        .padding(12)
                        .background(AppTheme.danger.opacity(0.12), in: RoundedRectangle(cornerRadius: 10))
                    }

                    Text("上传真实球馆付费开台订单截图（1–3 张），审核通过后即可兑换会员天数。")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .lineSpacing(3)

                    if loadingReusable {
                        ProgressView("查找可复用凭证…")
                            .frame(maxWidth: .infinity, alignment: .center)
                    } else if !reusableList.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("同场馆 6 小时内可复用凭证（点击直接关联）")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundStyle(palette.textPrimary)
                            ForEach(reusableList) { item in
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(item.venueName.isEmpty ? "球馆开台订单" : item.venueName)
                                            .font(.system(size: 14, weight: .semibold))
                                            .foregroundStyle(palette.textPrimary)
                                        Text("\(item.orderNo.isEmpty ? "凭证 #\(String(item.id))" : "订单号 \(item.orderNo)") · \(item.status == "approved" ? "已通过" : "待审核")")
                                            .font(.system(size: 12))
                                            .foregroundStyle(palette.textSecondary)
                                    }
                                    Spacer()
                                    Button("直接关联") {
                                        Task { await reuse(item) }
                                    }
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundStyle(palette.brandStrong)
                                    .disabled(submitting)
                                }
                                .padding(10)
                                .background(palette.subtle, in: RoundedRectangle(cornerRadius: 10))
                            }
                        }
                        .appCard()
                    }

                    VStack(alignment: .leading, spacing: 10) {
                        HStack {
                            Text("上传新截图 (\(String(selectedImagesData.count))/3)")
                                .font(.system(size: 14, weight: .bold))
                                .foregroundStyle(palette.textPrimary)
                            Spacer()
                            PhotosPicker(
                                selection: $selectedItems,
                                maxSelectionCount: 3,
                                matching: .images
                            ) {
                                Text("选择图片")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundStyle(palette.brandStrong)
                            }
                        }

                        if !selectedImagesData.isEmpty {
                            HStack(spacing: 10) {
                                ForEach(Array(selectedImagesData.enumerated()), id: \.offset) { idx, data in
                                    ZStack(alignment: .topTrailing) {
                                        if let uiImage = UIImage(data: data) {
                                            Image(uiImage: uiImage)
                                                .resizable()
                                                .scaledToFill()
                                                .frame(width: 78, height: 78)
                                                .clipShape(RoundedRectangle(cornerRadius: 10))
                                        }
                                        Button {
                                            selectedImagesData.remove(at: idx)
                                        } label: {
                                            Image(systemName: "xmark.circle.fill")
                                                .foregroundStyle(.white, .black.opacity(0.6))
                                        }
                                        .accessibilityLabel("删除图片")
                                        .offset(x: 4, y: -4)
                                    }
                                }
                            }
                        }

                        TextField("球馆名称（选填）", text: $venueName)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.textPrimary)
                            .padding(.horizontal, 12)
                            .frame(height: 44)
                            .background(palette.subtle, in: RoundedRectangle(cornerRadius: 12))
                            .overlay {
                                RoundedRectangle(cornerRadius: 12).stroke(palette.border, lineWidth: 1)
                            }
                        TextField("订单号（选填，便于加快审核）", text: $orderNo)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.textPrimary)
                            .padding(.horizontal, 12)
                            .frame(height: 44)
                            .background(palette.subtle, in: RoundedRectangle(cornerRadius: 12))
                            .overlay {
                                RoundedRectangle(cornerRadius: 12).stroke(palette.border, lineWidth: 1)
                            }
                    }
                    .appCard()

                    Button {
                        Task { await submitNewVoucher() }
                    } label: {
                        Text(submitting ? "提交中..." : "提交审核")
                    }
                    .buttonStyle(.appPrimary)
                    .disabled(submitting || selectedImagesData.isEmpty)
                }
                .padding(16)
            }
            .background(palette.page.ignoresSafeArea())
            .navigationTitle("上传开台凭证")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
            .task { await loadReusable() }
            .onChange(of: selectedItems) { _, newItems in
                Task { await loadPickedImages(newItems) }
            }
            .toastOverlay(sheetToast)
        }
    }

    private func loadReusable() async {
        loadingReusable = true
        defer { loadingReusable = false }
        let api = VitalityChaseAPI(session: session)
        let trimmedVenue = venueName.trimmingCharacters(in: .whitespacesAndNewlines)
        reusableList = (try? await api.fetchReusableVouchers(
            matchId: matchId,
            venueName: trimmedVenue.isEmpty ? nil : trimmedVenue
        ).list) ?? []
    }

    private func loadPickedImages(_ items: [PhotosPickerItem]) async {
        var loaded: [Data] = []
        for item in items.prefix(3) {
            if let data = try? await item.loadTransferable(type: Data.self) {
                loaded.append(data)
            }
        }
        selectedImagesData = loaded
    }

    private func reuse(_ item: ReusableVoucherItem) async {
        guard !submitting else { return }
        inlineErrorMessage = nil
        submitting = true
        defer { submitting = false }
        do {
            let api = VitalityChaseAPI(session: session)
            let trimmedVenue = venueName.trimmingCharacters(in: .whitespacesAndNewlines)
            let resp = try await api.submitVoucher(
                SubmitChaseVoucherRequest(
                    matchId: matchId,
                    reuseVoucherId: item.id,
                    venueId: nil,
                    venueName: trimmedVenue.isEmpty ? nil : trimmedVenue,
                    orderNo: nil,
                    orderStartAt: nil,
                    orderEndAt: nil,
                    imageUrls: nil
                )
            )
            if resp.success {
                toast.show(resp.message)
                onSubmitted()
                dismiss()
            } else {
                inlineErrorMessage = resp.message
                sheetToast.show(resp.message)
            }
        } catch {
            let msg = (error as? APIError)?.message ?? "复用凭证失败"
            inlineErrorMessage = msg
            sheetToast.show(msg)
        }
    }

    private func submitNewVoucher() async {
        guard !submitting, !selectedImagesData.isEmpty,
              let identity = session.identity, let user = session.user else { return }
        inlineErrorMessage = nil
        submitting = true
        defer { submitting = false }
        do {
            let urls = try await VoucherUploader(session: session).uploadImages(
                selectedImagesData,
                identity: identity,
                userId: user.id
            )
            let api = VitalityChaseAPI(session: session)
            let trimmedVenue = venueName.trimmingCharacters(in: .whitespacesAndNewlines)
            let trimmedOrder = orderNo.trimmingCharacters(in: .whitespacesAndNewlines)
            let resp = try await api.submitVoucher(
                SubmitChaseVoucherRequest(
                    matchId: matchId,
                    reuseVoucherId: nil,
                    venueId: nil,
                    venueName: trimmedVenue.isEmpty ? nil : trimmedVenue,
                    orderNo: trimmedOrder.isEmpty ? nil : trimmedOrder,
                    orderStartAt: nil,
                    orderEndAt: nil,
                    imageUrls: urls
                )
            )
            if resp.success {
                toast.show(resp.message)
                onSubmitted()
                dismiss()
            } else {
                inlineErrorMessage = resp.message
                sheetToast.show(resp.message)
            }
        } catch {
            let msg = (error as? APIError)?.message ?? "上传失败，请重试"
            inlineErrorMessage = msg
            sheetToast.show(msg)
        }
    }
}
