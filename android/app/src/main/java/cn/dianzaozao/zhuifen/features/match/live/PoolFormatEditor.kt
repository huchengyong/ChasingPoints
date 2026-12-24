package cn.dianzaozao.zhuifen.features.match.live

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.features.match.rules.PoolMatchFormat
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val WHEEL_ROW = 44.dp

/**
 * 中式八球与美式九球首局前修改赛制，占用拨盘的位置。
 * 对应小程序 `playing.vue` 的 `pool-format-editor` 与 iOS `LiveMatchView.poolFormatEditor`。
 */
@Composable
internal fun PoolFormatEditor(
    uiState: LiveMatchUiState,
    onSelectFormat: (String) -> Unit,
    onSelectTargetWins: (Int) -> Unit,
    onSave: () -> Unit,
) {
    val palette = LocalAppPalette.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(12.dp),
        cornerRadius = 14.dp,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(PoolMatchFormat.FREE to "自由局数", PoolMatchFormat.RACE_TO to "抢 N 局制").forEach { (format, title) ->
                    val active = uiState.draftMatchFormat == format
                    EditorButton(
                        text = title,
                        filled = active,
                        role = Role.RadioButton,
                        onClick = { onSelectFormat(format) },
                        modifier = Modifier.weight(1f).semantics { selected = active },
                    )
                }
            }
            if (uiState.draftMatchFormat == PoolMatchFormat.RACE_TO) {
                TargetWinsWheel(value = uiState.draftTargetWins, onValueChange = onSelectTargetWins)
            }
            Text(
                text = uiState.draftMatchFormatHint,
                fontSize = 13.sp,
                color = palette.textSecondary,
                textAlign = TextAlign.Center,
            )
            if (uiState.formatError.isNotEmpty()) {
                Text(
                    text = uiState.formatError,
                    fontSize = 13.sp,
                    color = palette.danger,
                    textAlign = TextAlign.Center,
                )
            }
            EditorButton(
                text = if (uiState.isFormatSaving) "保存中..." else "保存赛制",
                filled = true,
                enabled = !uiState.isFormatSaving,
                onClick = onSave,
            )
        }
    }
}

@Composable
private fun EditorButton(
    text: String,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.Button,
    enabled: Boolean = true,
) {
    val palette = LocalAppPalette.current
    Text(
        text = text,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = if (filled) AppTheme.onPrimary else palette.textSecondary,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (filled) AppTheme.primary else palette.subtle)
            .clickable(enabled = enabled, role = role, onClick = onClick)
            .wrapContentHeight(),
    )
}

/** 滚轮滚到头后不带动整个页面。 */
private object KeepScrollInWheel : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = available

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
}

/** 三行高的滚轮，停在中间的一行就是选中值；读屏把它当作可调节的数值。 */
@Composable
private fun TargetWinsWheel(value: Int, onValueChange: (Int) -> Unit) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val targets = PoolMatchFormat.targetOptions
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = targets.indexOf(value).coerceAtLeast(0))
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val halfRowPx = with(LocalDensity.current) { WHEEL_ROW.toPx() } / 2

    LaunchedEffect(listState, halfRowPx) {
        snapshotFlow {
            listState.firstVisibleItemIndex + if (listState.firstVisibleItemScrollOffset > halfRowPx) 1 else 0
        }.collect { latestOnValueChange(targets[it]) }
    }

    Box(modifier = Modifier.fillMaxWidth().height(WHEEL_ROW * 3), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(WHEEL_ROW)
                .background(palette.subtle, RoundedCornerShape(10.dp)),
        )
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = WHEEL_ROW),
            flingBehavior = rememberSnapFlingBehavior(listState),
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(KeepScrollInWheel)
                .clearAndSetSemantics {
                    contentDescription = "目标局数"
                    stateDescription = "抢 $value"
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = value.toFloat(),
                        range = targets.first().toFloat()..targets.last().toFloat(),
                        steps = targets.size - 2,
                    )
                    setProgress { target ->
                        scope.launch { listState.scrollToItem(targets.indexOf(target.roundToInt()).coerceAtLeast(0)) }
                        true
                    }
                },
        ) {
            items(targets) { target ->
                val active = target == value
                Text(
                    text = "抢 $target",
                    fontSize = if (active) 20.sp else 16.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) palette.textPrimary else palette.textMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().height(WHEEL_ROW).wrapContentHeight(),
                )
            }
        }
    }
}
