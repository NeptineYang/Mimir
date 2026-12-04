package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing

/**
 * 功能：渲染 Sheet 表单字段的小灰标签
 * 参数：text 标签文案；modifier 修饰符
 * 返回：无
 */
@Composable
fun SheetLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = LocalMimirColors.current.bodyMuted,
        modifier = modifier.padding(bottom = MimirSpacing.xs),
    )
}

/**
 * 功能：渲染 Sheet 表单输入框（灰底圆角 8、无描边、标签在框外上方）
 * 参数：label 字段标签；value 当前值；onValueChange 变更回调；modifier 修饰符；
 *       placeholder 占位文案；singleLine 是否单行；mono 是否等宽字体；password 是否掩码
 * 返回：无
 *
 * 聚焦态靠黑色光标与按压底色区分，不加彩色描边：Duet 的表单没有焦点色。
 */
@Composable
fun SheetField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = false,
    mono: Boolean = false,
    password: Boolean = false,
) {
    val colors = LocalMimirColors.current
    val textStyle: TextStyle = if (mono) {
        MaterialTheme.typography.labelMedium
    } else {
        MaterialTheme.typography.bodyMedium
    }
    Column(modifier = modifier.fillMaxWidth()) {
        SheetLabel(text = label)
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            textStyle = textStyle.copy(color = colors.ink),
            placeholder = {
                Text(text = placeholder, style = textStyle, color = colors.muted)
            },
            singleLine = singleLine,
            visualTransformation = if (password) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            shape = RoundedCornerShape(MimirRadius.input),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = colors.canvasSoft,
                unfocusedContainerColor = colors.canvasSoft,
                disabledContainerColor = colors.canvasSoft,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                cursorColor = colors.ink,
            ),
        )
    }
}

/**
 * 功能：渲染 Duet 开关（开=黑轨白 thumb，关=灰轨白 thumb）
 * 参数：checked 是否开启；onCheckedChange 变更回调；modifier 修饰符；enabled 是否可用
 * 返回：无
 */
@Composable
fun MimirSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LocalMimirColors.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.onDark,
            checkedTrackColor = colors.primary,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = colors.onDark,
            uncheckedTrackColor = colors.pressed,
            uncheckedBorderColor = Color.Transparent,
            disabledCheckedThumbColor = colors.muted,
            disabledCheckedTrackColor = colors.canvasSoft,
            disabledUncheckedThumbColor = colors.muted,
            disabledUncheckedTrackColor = colors.canvasSoft,
        ),
    )
}

/**
 * 功能：渲染灰底值盒（偏好值 / 配方锚点一类只读或弱编辑内容）
 * 参数：text 内容；modifier 修饰符；mono 是否等宽
 * 返回：无
 */
@Composable
fun ValueBox(text: String, modifier: Modifier = Modifier, mono: Boolean = false) {
    val colors = LocalMimirColors.current
    Text(
        text = text,
        style = if (mono) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
        color = colors.bodyMuted,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MimirRadius.input))
            .background(colors.canvasSoft)
            .padding(horizontal = MimirSpacing.md, vertical = MimirSpacing.sm + 2.dp),
    )
}