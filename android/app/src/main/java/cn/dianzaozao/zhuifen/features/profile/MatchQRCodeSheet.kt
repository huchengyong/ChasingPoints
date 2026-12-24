package cn.dianzaozao.zhuifen.features.profile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.platform.QrCodeGenerator
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.features.match.rules.OngoingMatchGuard
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 从匹配二维码内容（入口链接或 12 位短码）中提取可手动输入的 12 位匹配码，
 * 1:1 对齐 iOS `MatchScan.extractInviteCode` + `EntryLink.parse`。
 */
object MatchInviteCodeExtractor {
    private val ENTRY_LINK_REGEX = Regex(
        pattern = "^https://www\\.zhuifen\\.cn/go/?(?:\\?([^#]*))?(?:#.*)?$",
        option = RegexOption.IGNORE_CASE,
    )
    private val INVITE_CODE_REGEX = Regex("^[0-9A-Za-z]{12}$")

    fun extractInviteCode(rawValue: String): String? {
        val value = rawValue.trim()
        if (value.isEmpty()) return null

        val match = ENTRY_LINK_REGEX.matchEntire(value)
        if (match != null) {
            val query = match.groupValues.getOrElse(1) { "" }
            val params = readQuery(query)
            if (params.containsKey("j") && params.containsKey("m")) return null
            val code = params["j"] ?: return null
            return if (INVITE_CODE_REGEX.matches(code)) code else null
        }

        return if (INVITE_CODE_REGEX.matches(value)) value else null
    }

    private fun readQuery(query: String): Map<String, String> {
        val params = linkedMapOf<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = if (eq >= 0) pair.substring(0, eq) else pair
            if (params.containsKey(key)) continue
            params[key] = if (eq >= 0) pair.substring(eq + 1) else ""
        }
        return params
    }
}

/** 「出示我的匹配二维码」弹层的读取状态，1:1 复刻 iOS `MatchQRCodeModel`。 */
class MatchQRCodeModel(
    private val session: SessionStore,
    private val profileApi: ProfileApi = ProfileApi(session),
    private val qrEncoder: (String) -> Array<BooleanArray>? = {
        QrCodeGenerator.encodeMatrix(content = it, sizePx = 240)
    },
) {
    sealed interface Phase {
        data object Loading : Phase
        data object Failed : Phase
        /** 对手已扫码，正在确认页选择。 */
        data object Scanned : Phase
        class Ready(val matrix: Array<BooleanArray>) : Phase {
            val width: Int
                get() = matrix.firstOrNull()?.size ?: 0
            val height: Int
                get() = matrix.size

            override fun equals(other: Any?): Boolean =
                this === other || (other is Ready && matrix.contentDeepEquals(other.matrix))

            override fun hashCode(): Int = matrix.contentDeepHashCode()
        }
    }

    data class State(
        val phase: Phase = Phase.Loading,
        val qrcodeData: String = "",
    )

    private val stateLock = Any()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val phase: Phase
        get() = _state.value.phase

    val qrcodeData: String
        get() = _state.value.qrcodeData

    /** 从二维码链接中提取的 12 位匹配码，方便对方无法扫码时手动输入。 */
    val inviteCode: String?
        get() = MatchInviteCodeExtractor.extractInviteCode(_state.value.qrcodeData)

    private var requestToken: Int = 0
    private var inviteId: String = ""

    /**
     * 弹层可见期间监听占用推送。只认当前这张码，旧码的迟到消息直接忽略；
     * 每次续期都会重新计时，对手离开或失联后换一张新码。
     */
    suspend fun watchInviteStates(states: Flow<MatchInviteState>) {
        states.filter { isShowing(it.inviteId) }.collectLatest { state ->
            when (state.state) {
                "released" -> load()
                "locked" -> {
                    _state.update { it.copy(phase = Phase.Scanned) }
                    delay(state.expiresInSeconds * 1_000 + RELEASE_GRACE_MS)
                    if (isShowing(state.inviteId)) load()
                }
            }
        }
    }

    private fun isShowing(id: String): Boolean =
        synchronized(stateLock) { id.isNotEmpty() && id == inviteId }

    /** 读取二维码：弹层关闭或身份变化后到达的结果一律丢弃。 */
    suspend fun load() {
        val (token, requestOwner) = synchronized(stateLock) {
            requestToken += 1
            inviteId = ""
            _state.value = State(phase = Phase.Loading, qrcodeData = "")
            requestToken to session.currentIdentity
        }

        try {
            val code = profileApi.matchQRCode()
            val matrix = qrEncoder(code.qrcodeData)
            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != requestOwner) return
                if (matrix == null || matrix.isEmpty() || matrix[0].isEmpty()) {
                    _state.value = State(phase = Phase.Failed, qrcodeData = "")
                } else {
                    inviteId = code.inviteId.orEmpty()
                    _state.value = State(
                        phase = Phase.Ready(matrix = matrix),
                        qrcodeData = code.qrcodeData,
                    )
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            synchronized(stateLock) {
                if (token != requestToken || session.currentIdentity != requestOwner) return
                _state.value = State(phase = Phase.Failed, qrcodeData = "")
            }
        }
    }

    /** 关闭弹层：作废在途结果并清掉已生成的二维码。 */
    fun reset() {
        synchronized(stateLock) {
            requestToken += 1
            inviteId = ""
            _state.value = State(phase = Phase.Loading, qrcodeData = "")
        }
    }

    companion object {
        /** 多等几秒，避免续期推送稍有延迟就误判对手离开。 */
        private const val RELEASE_GRACE_MS: Long = 5_000L
    }
}

/**
 * 二维码弹窗开赛自动跳转追踪器，1:1 对齐 `b075125`（`uniapp/pages/user/index.vue`）：
 * - 打开弹窗时记录当时的 `initialMatchId`；
 * - 仅在弹窗可见且出现不同于 `initialMatchId` 的有效新对局 ID 时单次触发；
 * - 弹窗关闭或已触发后均不再重复触发。
 */
class MatchQRCodeAutoJoinTracker(
    initialMatchId: Long? = null,
) {
    private val initialId: Long = initialMatchId ?: 0L
    private var modalVisible: Boolean = true
    private var dispatched: Boolean = false

    fun onCurrentMatchChanged(currentMatchId: Long?): Long? {
        if (!modalVisible || dispatched) return null
        val targetMatchId = OngoingMatchGuard.resolveQrMatchStartMatchId(
            modalVisible = modalVisible,
            currentMatchId = currentMatchId,
            initialMatchId = initialId,
        ) ?: return null
        dispatched = true
        modalVisible = false
        return targetMatchId
    }

    fun onDismissed() {
        modalVisible = false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchQRCodeSheet(
    session: SessionStore,
    inviteStates: Flow<MatchInviteState>,
    onDismiss: () -> Unit,
    model: MatchQRCodeModel? = null,
    currentMatchId: Long? = null,
    onMatchStarted: ((Long) -> Unit)? = null,
) {
    val palette = LocalAppPalette.current
    val activeModel = remember(session, model) { model ?: MatchQRCodeModel(session = session) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val autoJoinTracker = remember(activeModel) {
        MatchQRCodeAutoJoinTracker(initialMatchId = currentMatchId)
    }
    val latestOnMatchStarted by rememberUpdatedState(onMatchStarted)

    LaunchedEffect(activeModel) {
        if (model == null) {
            activeModel.load()
        }
    }
    LaunchedEffect(activeModel, inviteStates) {
        activeModel.watchInviteStates(inviteStates)
    }
    LaunchedEffect(activeModel, currentMatchId) {
        val startedMatchId = autoJoinTracker.onCurrentMatchChanged(currentMatchId)
        if (startedMatchId != null) {
            activeModel.reset()
            latestOnMatchStarted?.invoke(startedMatchId)
        }
    }
    DisposableEffect(activeModel) {
        onDispose {
            autoJoinTracker.onDismissed()
            if (model == null) {
                activeModel.reset()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            autoJoinTracker.onDismissed()
            activeModel.reset()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = palette.card,
        contentColor = palette.textPrimary,
        dragHandle = null,
    ) {
        MatchQRCodeContent(
            model = activeModel,
            onClose = {
                autoJoinTracker.onDismissed()
                activeModel.reset()
                onDismiss()
            },
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

@Composable
private fun ReloadButton(title: String, onClick: () -> Unit) {
    val palette = LocalAppPalette.current
    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(palette.brandTint)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.brandStrong,
        )
    }
}

@Composable
fun MatchQRCodeContent(
    model: MatchQRCodeModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by model.state.collectAsState()
    var copied by remember { mutableStateOf(false) }

    val inviteCode = remember(state.qrcodeData) {
        MatchInviteCodeExtractor.extractInviteCode(state.qrcodeData)
    }
    val hasInviteCode = !inviteCode.isNullOrEmpty()
    val copyableCode = remember(state.qrcodeData, inviteCode) {
        if (!inviteCode.isNullOrEmpty()) {
            inviteCode
        } else {
            state.qrcodeData.trim().takeIf { it.isNotEmpty() }
        }
    }

    LaunchedEffect(state.qrcodeData) {
        copied = false
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.card)
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "出示我的匹配二维码",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                )
                Text(
                    text = "请让对手使用发起对局扫码或输入匹配码识别",
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                )
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onClose)
                    .semantics { contentDescription = "关闭" },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(palette.subtle, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 256.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.subtle)
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (val phase = state.phase) {
                MatchQRCodeModel.Phase.Loading -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            color = AppTheme.primary,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = "二维码生成中…",
                            fontSize = 13.sp,
                            color = palette.textSecondary,
                        )
                    }
                }
                MatchQRCodeModel.Phase.Failed -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "二维码加载失败",
                            fontSize = 13.sp,
                            color = palette.danger,
                        )
                        ReloadButton(title = "重试", onClick = { scope.launch { model.load() } })
                    }
                }
                MatchQRCodeModel.Phase.Scanned -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "已被扫描，等待对方选择",
                            fontSize = 13.sp,
                            color = palette.textPrimary,
                        )
                        ReloadButton(title = "换一个码", onClick = { scope.launch { model.load() } })
                    }
                }
                is MatchQRCodeModel.Phase.Ready -> {
                    // 二维码必须保持白底黑码，暗色主题下也一样，否则扫不出来。
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White)
                            .padding(8.dp)
                            .semantics { contentDescription = "我的匹配二维码" },
                        contentAlignment = Alignment.Center,
                    ) {
                        val qrBitmap = remember(state.qrcodeData) {
                            runCatching {
                                QrCodeGenerator.generateBitmap(state.qrcodeData, sizePx = 512)
                                    ?.asImageBitmap()
                            }.getOrNull()
                        }
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.None,
                                modifier = Modifier.size(240.dp),
                            )
                        } else {
                            QrMatrixCanvas(
                                matrix = phase.matrix,
                                modifier = Modifier.size(240.dp),
                            )
                        }
                    }
                }
            }
        }

        if (state.phase is MatchQRCodeModel.Phase.Ready && copyableCode != null) {
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.subtle)
                    .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (hasInviteCode) "匹配码" else "二维码内容",
                        fontSize = 11.sp,
                        color = palette.textMuted,
                    )
                    Text(
                        text = copyableCode,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(CircleShape)
                        .background(
                            if (copied) palette.success.copy(alpha = 0.14f) else palette.brandTint,
                        )
                        .clickable(role = Role.Button) {
                            copyToClipboard(context, copyableCode)
                            copied = true
                        }
                        .semantics {
                            contentDescription = if (hasInviteCode) "复制匹配码" else "复制二维码内容"
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (copied) "已复制" else "复制",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (copied) palette.success else palette.brandStrong,
                    )
                }
            }
        }
    }
}

@Composable
private fun QrMatrixCanvas(
    matrix: Array<BooleanArray>,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        drawRect(color = Color.White, topLeft = Offset.Zero, size = size)
        val rows = matrix.size
        val cols = matrix.firstOrNull()?.size ?: 0
        if (rows <= 0 || cols <= 0) return@Canvas
        val cellW = size.width / cols
        val cellH = size.height / rows
        for (y in 0 until rows) {
            val row = matrix[y]
            for (x in 0 until cols) {
                if (row[x]) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(x * cellW, y * cellH),
                        size = Size(cellW + 0.5f, cellH + 0.5f),
                    )
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    runCatching {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        manager?.setPrimaryClip(ClipData.newPlainText("match_code", text))
    }
}
