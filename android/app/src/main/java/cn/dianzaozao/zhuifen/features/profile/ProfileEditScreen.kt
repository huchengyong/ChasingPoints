package cn.dianzaozao.zhuifen.features.profile

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.network.QiniuUploading
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AvatarView
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.AppTheme
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 编辑资料页，1:1 复刻 iOS `ProfileEditView.swift` 与小程序 `subPages/user/editProfile`。
 * 通过 Android `PickVisualMedia` 选图，经 [AvatarImageProcessing] 压缩后由 [AvatarUploadModel] 上传七牛并回写会话。
 */
@Composable
fun ProfileEditScreen(
    session: SessionStore,
    uploader: QiniuUploading,
    toast: ToastCenter,
    onOpenEditNickname: () -> Unit,
    onBack: () -> Unit,
    avatarModel: AvatarUploadModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val activeModel = remember(session, uploader, avatarModel) {
        avatarModel ?: AvatarUploadModel(session = session, uploader = uploader)
    }
    val user by session.user.collectAsState()
    val isUploading by activeModel.isUploading.collectAsState()

    val nickname = user?.nickname.orEmpty().trim().ifEmpty { "用户" }
    val phoneText = SettingsProfileRules.formatSettingsPhone(user?.phone.orEmpty()).ifEmpty { "未绑定" }

    val registryOwner = LocalActivityResultRegistryOwner.current
    val onPickAvatar: () -> Unit = if (registryOwner != null) {
        val launcher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia(),
            onResult = { uri ->
                if (uri == null) return@rememberLauncherForActivityResult
                scope.launch {
                    val bytes = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        }.getOrNull()
                    }
                    if (bytes == null || bytes.isEmpty()) {
                        toast.show("头像上传失败")
                        return@launch
                    }
                    val message = activeModel.upload(bytes)
                    if (message != null) {
                        toast.show(message)
                    }
                }
            },
        )
        val launchPicker: () -> Unit = {
            launcher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        }
        launchPicker
    } else {
        {}
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page),
    ) {
        ProfileTopBar(title = "编辑资料", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .alpha(if (isUploading) 0.6f else 1f)
                        .clickable(
                            enabled = !isUploading,
                            role = Role.Button,
                            onClick = onPickAvatar,
                        )
                        .semantics { contentDescription = "更换头像" },
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    AvatarView(
                        avatar = user?.avatar.orEmpty(),
                        userId = user?.id ?: 0L,
                        size = 96.dp,
                    )

                    Box(
                        modifier = Modifier
                            .offset(x = 2.dp, y = 2.dp)
                            .size(30.dp)
                            .background(AppTheme.primary, CircleShape)
                            .border(2.dp, palette.card, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            tint = AppTheme.onPrimary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }

                if (isUploading) {
                    Text(
                        text = "上传中...",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                    )
                }
            }

            AppCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(0.dp),
            ) {
                ProfileInfoRow(
                    label = "昵称",
                    value = nickname,
                    showsChevron = true,
                    onClick = onOpenEditNickname,
                )
                HorizontalDivider(
                    thickness = 1.dp,
                    color = palette.border,
                    modifier = Modifier.padding(start = 14.dp),
                )
                ProfileInfoRow(
                    label = "手机号",
                    value = phoneText,
                    showsChevron = false,
                    onClick = null,
                )
            }
        }
    }
}

@Composable
private fun ProfileInfoRow(
    label: String,
    value: String,
    showsChevron: Boolean,
    onClick: (() -> Unit)?,
) {
    val palette = LocalAppPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 54.dp)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            color = palette.textPrimary,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = value,
            fontSize = 15.sp,
            color = if (value == "未绑定") palette.textMuted else palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (showsChevron) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
