package com.neptine.mimir.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.neptine.mimir.core.contract.PreferenceCategory
import com.neptine.mimir.ui.appLabelOf
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.viewmodel.PreferenceDraft
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 功能：偏好编辑底部 Sheet（类别 / 标题 / 内容 / 结构化值 / 主体场景 / 应用作用域）
 * 参数：draft 草稿；error 错误提示；onChange 字段变更；onSave 保存；onCancel 取消；
 *       onDelete 删除（仅已有偏好；新建时传 null）
 * 返回：无
 *
 * 记忆页与历史页共用：前者维护长期偏好，后者把一次成功任务预填成"记为偏好"。
 * 类别用循环切换 chips：只有五类，点一下比展开菜单快。
 */
@Composable
fun PreferenceEditorSheet(
    draft: PreferenceDraft,
    error: String?,
    onChange: (PreferenceDraft) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    var pickingScope by remember { mutableStateOf(false) }
    val scopeLabel = remember(draft.scope) {
        if (draft.scope.isBlank()) "" else appLabelOf(context, draft.scope)
    }

    MimirSheet(onDismiss = onCancel) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (draft.id == null) "新建偏好".t() else "记为偏好".t(),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            if (onDelete != null) {
                Text(
                    text = "删除".t(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.error,
                    modifier = Modifier
                        .clickable(onClick = onDelete)
                        .padding(MimirSpacing.xs),
                )
            }
        }
        Column(
            modifier = Modifier.padding(top = MimirSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MimirSpacing.md),
        ) {
            Column {
                SheetLabel(text = "类别".t())
                Row(horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm)) {
                    PillButton(
                        text = draft.category.label(),
                        onClick = { onChange(draft.copy(category = draft.category.next())) },
                        kind = PillKind.Secondary,
                        height = MimirSpacing.buttonSm,
                    )
                    Text(
                        text = "点一下切换".t(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
            }
            SheetField(
                label = "标题".t(),
                value = draft.title,
                onValueChange = { onChange(draft.copy(title = it)) },
                placeholder = "看视频优先用 B 站".t(),
                singleLine = true,
            )
            SheetField(
                label = "内容".t(),
                value = draft.content,
                onValueChange = { onChange(draft.copy(content = it)) },
                placeholder = "看视频时优先打开 B 站，不要用抖音".t(),
            )
            SheetField(
                label = "结构化值".t(),
                value = draft.value,
                onValueChange = { onChange(draft.copy(value = it)) },
                placeholder = "{\"email\":\"me@acme.cn\"}",
                singleLine = true,
                mono = true,
            )
            SheetField(
                label = "主体 / 场景".t(),
                value = draft.subject,
                onValueChange = { onChange(draft.copy(subject = it)) },
                placeholder = "公司 / 妈妈 / VIDEO".t(),
                singleLine = true,
            )
            Column {
                SheetLabel(text = "应用作用域".t())
                Row(horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm)) {
                    PillButton(
                        text = "全部应用".t(),
                        onClick = { onChange(draft.copy(scope = "")) },
                        kind = if (draft.scope.isBlank()) PillKind.Primary else PillKind.Secondary,
                        height = MimirSpacing.buttonSm,
                    )
                    if (draft.scope.isNotBlank()) {
                        PillButton(
                            text = scopeLabel,
                            onClick = { pickingScope = true },
                            kind = PillKind.Secondary,
                            height = MimirSpacing.buttonSm,
                        )
                    }
                    PillButton(
                        text = "+ 选择".t(),
                        onClick = { pickingScope = true },
                        kind = PillKind.Secondary,
                        height = MimirSpacing.buttonSm,
                    )
                }
            }
            if (error != null) {
                MimirBanner(kind = BannerKind.Error, text = error)
            }
            PillButton(
                text = "保存偏好".t(),
                onClick = onSave,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (pickingScope) {
        AppPickerSheet(
            selected = draft.scope,
            onPick = {
                onChange(draft.copy(scope = it))
                pickingScope = false
            },
            onDismiss = { pickingScope = false },
        )
    }
}

/**
 * 功能：偏好类别的中文标签
 * 参数：无（扩展函数）
 * 返回：界面与 prompt 共用的短标签
 */
@Composable
fun PreferenceCategory.label(): String = when (this) {
    PreferenceCategory.PLATFORM -> "平台".t()
    PreferenceCategory.MERCHANT -> "常点".t()
    PreferenceCategory.TONE -> "语气".t()
    PreferenceCategory.ORDER_STYLE -> "点餐方式".t()
    PreferenceCategory.GENERAL -> "经验".t()
}

/**
 * 功能：在五类偏好之间循环
 * 参数：无（扩展函数）
 * 返回：下一个类别
 */
fun PreferenceCategory.next(): PreferenceCategory {
    val all = PreferenceCategory.entries
    return all[(all.indexOf(this) + 1) % all.size]
}