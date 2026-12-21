package cn.dianzaozao.zhuifen.features.vitalitychase

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette

/**
 * 活力与追分规则说明页，1:1 复刻 `iOS/iOS/Features/VitalityChase/VitalityChaseRulesView.swift`。
 */
@Composable
fun VitalityChaseRulesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .navigationBarsPadding(),
    ) {
        VitalityTopBar(title = "活力与追分说明", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VitalityChaseRules.ruleSections.forEach { section ->
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = section.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.brandStrong,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            section.items.forEach { line ->
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "•",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.brandStrong,
                                    )
                                    Text(
                                        text = line,
                                        fontSize = 13.sp,
                                        lineHeight = 20.sp,
                                        color = palette.textSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
