package cn.dianzaozao.zhuifen.features.help

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.dianzaozao.zhuifen.core.session.SessionStore
import cn.dianzaozao.zhuifen.ui.components.AppCard
import cn.dianzaozao.zhuifen.ui.components.AppPrimaryButton
import cn.dianzaozao.zhuifen.ui.components.ToastCenter
import cn.dianzaozao.zhuifen.ui.theme.LocalAppPalette
import kotlinx.coroutines.launch

/** 帮助、投诉与举报，对应小程序 `subPages/help/feedback.vue` 与 iOS `FeedbackView.swift`。 */
@Composable
fun FeedbackScreen(
    session: SessionStore,
    toast: ToastCenter,
    initialCategory: FeedbackCategory = FeedbackCategory.FEEDBACK,
    initialContent: String? = null,
    target: FeedbackTarget? = null,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    model: FeedbackModel? = null,
    modifier: Modifier = Modifier,
) {
    val palette = LocalAppPalette.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val resolvedModel = remember(model, session, initialCategory, initialContent, target) {
        model ?: FeedbackModel(
            session = session,
            initialCategory = initialCategory,
            initialContent = initialContent,
            target = target,
        )
    }
    val state by resolvedModel.state.collectAsState()
    var categoryExpanded by remember { mutableStateOf(false) }

    // 保留 onOpenLogin 参数以遵循页面导出契约（当前反馈页支持访客直接提交）。
    @Suppress("UNUSED_EXPRESSION")
    onOpenLogin

    val fieldShape = RoundedCornerShape(10.dp)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.page)
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.card)
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = palette.textPrimary,
                    )
                }
                Text(
                    text = "帮助、投诉与举报",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            HorizontalDivider(thickness = 1.dp, color = palette.border)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .background(palette.subtle)
                    .padding(13.dp),
            ) {
                Text(
                    text = "涉及账号、内容或线下纠纷时，请尽量补充对象、时间和证据线索。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = palette.textSecondary,
                )
            }

            AppCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FeedbackFieldLabel(text = "提交类型")

                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clip(fieldShape)
                                .background(palette.subtle)
                                .border(width = 1.dp, color = palette.border, shape = fieldShape)
                                .clickable(
                                    enabled = !state.isSubmitting,
                                    role = Role.DropdownList,
                                    onClick = { categoryExpanded = true },
                                )
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = state.category.label,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = palette.textMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        DropdownMenu(
                            expanded = categoryExpanded,
                            onDismissRequest = { categoryExpanded = false },
                            containerColor = palette.card,
                        ) {
                            FeedbackCategory.entries.forEach { category ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = category.label,
                                            fontSize = 14.sp,
                                            color = if (category == state.category) {
                                                palette.brandStrong
                                            } else {
                                                palette.textPrimary
                                            },
                                            fontWeight = if (category == state.category) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            },
                                        )
                                    },
                                    onClick = {
                                        resolvedModel.selectCategory(category)
                                        categoryExpanded = false
                                    },
                                )
                            }
                        }
                    }

                    FeedbackFieldLabel(text = "投诉举报或反馈内容")

                    BasicTextField(
                        value = state.content,
                        onValueChange = resolvedModel::updateContent,
                        enabled = !state.isSubmitting,
                        textStyle = TextStyle(
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = palette.textPrimary,
                        ),
                        cursorBrush = SolidColor(palette.brandStrong),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 144.dp)
                            .clip(fieldShape)
                            .background(palette.subtle)
                            .border(width = 1.dp, color = palette.border, shape = fieldShape)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        decorationBox = { innerTextField ->
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (state.content.isEmpty()) {
                                    Text(
                                        text = "请详细描述您遇到的问题、投诉或举报事项...",
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        color = palette.textMuted,
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )

                    Text(
                        text = "${state.content.length}/${FeedbackRules.MAX_CONTENT_LENGTH}",
                        fontSize = 11.sp,
                        color = palette.textMuted,
                        modifier = Modifier.align(Alignment.End),
                    )

                    FeedbackFieldLabel(text = "联系方式 (选填)")

                    BasicTextField(
                        value = state.contact,
                        onValueChange = resolvedModel::updateContact,
                        enabled = !state.isSubmitting,
                        singleLine = true,
                        textStyle = TextStyle(
                            fontSize = 14.sp,
                            color = palette.textPrimary,
                        ),
                        cursorBrush = SolidColor(palette.brandStrong),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(fieldShape)
                            .background(palette.subtle)
                            .border(width = 1.dp, color = palette.border, shape = fieldShape)
                            .padding(horizontal = 12.dp),
                        decorationBox = { innerTextField ->
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (state.contact.isEmpty()) {
                                    Text(
                                        text = "手机号或邮箱，便于处理人员联系您",
                                        fontSize = 14.sp,
                                        color = palette.textMuted,
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.page)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            AppPrimaryButton(
                text = if (state.isSubmitting) "提交中..." else "提交",
                enabled = state.canSubmit,
                onClick = {
                    focusManager.clearFocus()
                    scope.launch {
                        when (val outcome = resolvedModel.submit()) {
                            FeedbackModel.Outcome.Success -> {
                                toast.show("提交成功")
                                onBack()
                            }
                            is FeedbackModel.Outcome.Validation -> toast.show(outcome.message)
                            is FeedbackModel.Outcome.Failure -> toast.show(outcome.message)
                            FeedbackModel.Outcome.Discarded -> Unit
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun FeedbackFieldLabel(text: String) {
    val palette = LocalAppPalette.current
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = palette.textPrimary,
        modifier = Modifier.padding(top = 2.dp),
    )
}
