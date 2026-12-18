import SwiftUI

struct VitalityChaseRulesView: View {
    @Environment(\.colorScheme) private var colorScheme
    private var palette: AppPalette { AppTheme.palette(for: colorScheme) }

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                ForEach(VitalityChaseRules.ruleSections) { section in
                    VStack(alignment: .leading, spacing: 8) {
                        Text(section.title)
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(palette.brandStrong)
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
