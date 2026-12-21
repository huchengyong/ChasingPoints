package cn.dianzaozao.zhuifen.features.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 昵称编辑页：1:1 复刻 iOS `NicknameEditView.swift`。
 * 只保存草稿，成功回写共享会话后返回；取消、失败或身份变化时不改动新身份的共享资料。
 */
@Composable
fun NicknameEditScreen(
    session: SessionStore,
    toast: ToastCenter,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    val user by session.user.collectAsState()
    val identity by session.identity.collectAsState()

    val ownerIdentity = remember(session) { session.currentIdentity }
    var draft by remember(session) { mutableStateOf(session.user.value?.nickname.orEmpty()) }
    var isSaving by remember(session) { mutableStateOf(false) }
    var errorMessage by remember(session) { mutableStateOf<String?>(null) }

    // 退出、切号或会话失效后关闭旧身份的编辑状态。
    LaunchedEffect(identity, ownerIdentity) {
        if (ownerIdentity != null && identity != ownerIdentity) {
            onBack()
        }
    }

    val validationMessage = SessionStore.nicknameValidationMessage(draft)
    val isUnchanged = SessionStore.normalizedNickname(draft) == user?.nickname
    val canSave = validationMessage == null && !isUnchanged && !isSaving && ownerIdentity != null

    fun submit() {
        val currentOwner = ownerIdentity ?: return
        if (!canSave) return
        focusManager.clearFocus()
        scope.launch {
            isSaving = true
            errorMessage = null
            try {
                session.updateNickname(draft)
                if (session.currentIdentity == currentOwner) {
                    toast.show("昵称已更新")
                    onBack()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                // 迟到结果属于旧身份时不向当前页面展示。
                if (session.currentIdentity == currentOwner) {
                    errorMessage = error.message.orEmpty().ifBlank { "保存失败，请重试" }
                }
            } finally {
                isSaving = false
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        ProfileTopBar(title = "编辑昵称", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            Text(
                text = "昵称",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = palette.textPrimary,
            )

            Spacer(modifier = Modifier.height(10.dp))

            val inputShape = RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(inputShape)
                    .background(palette.subtle)
                    .border(
                        width = 1.dp,
                        color = if (validationMessage == null) palette.border else palette.danger,
                        shape = inputShape,
                    )
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = draft,
                    onValueChange = {
                        draft = it
                        errorMessage = null
                    },
                    enabled = !isSaving,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = palette.textPrimary,
                        fontSize = 16.sp,
                    ),
                    cursorBrush = SolidColor(AppTheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { innerTextField ->
                        if (draft.isEmpty()) {
                            Text(
                                text = "请输入昵称",
                                fontSize = 16.sp,
                                color = palette.textMuted,
                            )
                        }
                        innerTextField()
                    },
                )
            }

            if (validationMessage != null) {
                Text(
                    text = validationMessage,
                    fontSize = 12.sp,
                    color = palette.danger,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AppTheme.primary)
                    .alpha(if (canSave) 1f else 0.55f)
                    .clickable(enabled = canSave, role = Role.Button, onClick = ::submit),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isSaving) "保存中…" else "保存",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppTheme.onPrimary,
                )
            }

            if (!errorMessage.isNullOrEmpty()) {
                Text(
                    text = errorMessage.orEmpty(),
                    fontSize = 13.sp,
                    color = palette.danger,
                    modifier = Modifier
                        .padding(top = 14.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}
