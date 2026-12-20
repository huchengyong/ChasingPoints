package cn.dianzaozao.zhuifen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.test.junit4.createComposeRule
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppDangerButton
import cn.dianzaozao.zhuifen.ui.components.AppPillButton
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.AppSecondaryButton
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.SectionHeader
import cn.dianzaozao.zhuifen.ui.components.StateMessageView
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = SNAPSHOT_DEVICE_QUALIFIERS)
class SharedUiSnapshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sharedButtonsAndCardsLightAndDarkSnapshots() {
        captureLightAndDarkSnapshots(composeRule, "SharedUi_ButtonsAndCards") {
            SharedUiShowcase()
        }
    }

    @Test
    fun sharedStateMessageViewLightAndDarkSnapshots() {
        captureLightAndDarkSnapshots(composeRule, "SharedUi_StateMessage") {
            StateMessageView(
                icon = Icons.Rounded.Lock,
                title = "登录后查看战绩与段位",
                detail = "登录即可同步历史对局、好友排行榜与常去球房记录",
                actionTitle = "立即登录",
                onAction = {},
            )
        }
    }

    @Composable
    private fun SharedUiShowcase() {
        val palette = LocalAppPalette.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionHeader(
                title = "最近对局",
                caption = "近 7 天",
                moreTitle = "更多",
                onMoreClick = {},
            )

            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "中式八球 · 排位赛",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = "排位分 1520 · 胜率 68%",
                        fontSize = 14.sp,
                        color = palette.textSecondary,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppPrimaryButton(text = "确认对局", onClick = {})
                AppPrimaryButton(text = "暂不可用", onClick = {}, enabled = false)
                AppSecondaryButton(text = "取消", onClick = {})
                AppDangerButton(text = "退出登录", onClick = {})
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppPillButton(text = "去看看", onClick = {})
                    AvatarView(avatar = "", userId = 3L, size = 40.dp)
                    AvatarView(avatar = "", userId = 12L, size = 40.dp)
                }
            }
        }
    }
}
