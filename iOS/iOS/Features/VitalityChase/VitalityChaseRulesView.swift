import SwiftUI

struct VitalityChaseRulesView: View {
    @Environment(\.colorScheme) private var colorScheme
    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                VStack(alignment: .leading, spacing: 6) {
                    Text("三套独立指标，各有分工")
                        .font(.system(size: 17, weight: .bold))
                        .foregroundStyle(AppTheme.primary)
                    Text("排位分衡量竞技实力、活力值控制每日排位资格、追分值对应可兑换会员天数的商业激励，互不替代。")
                        .font(.system(size: 13))
                        .foregroundStyle(Color.white.opacity(0.88))
                        .lineSpacing(4)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .background(
                    LinearGradient(
                        colors: palette.heroColors,
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    ),
                    in: RoundedRectangle(cornerRadius: 16)
                )

                ForEach(VitalityChaseRules.ruleSections) { section in
                    VStack(alignment: .leading, spacing: 8) {
                        Text(section.title)
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(palette.brandStrong)
                        Text(section.summary)
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(palette.textPrimary)
                        VStack(alignment: .leading, spacing: 6) {
                            ForEach(Array(section.items.enumerated()), id: \.offset) { _, line in
                                HStack(alignment: .top, spacing: 6) {
                                    Text("•")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundStyle(palette.brandStrong)
                                    Text(line)
                                        .font(.system(size: 13))
                                        .foregroundStyle(palette.textSecondary)
                                        .lineSpacing(3)
                                }
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .appCard()
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
        }
        .background(palette.page.ignoresSafeArea())
        .navigationTitle("活力与追分说明")
        .navigationBarTitleDisplayMode(.inline)
    }
}
