package com.neptine.mimir.ui.component

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirSpacing

/**
 * 功能：渲染一行"字段名 — 字段值"
 * 参数：key 字段名；value 字段值；modifier 修饰符；mono 值是否用等宽字体；
 *       valueColor 值颜色
 * 返回：无
 *
 * 值右对齐：Duet 的证据面板与元信息表都是"左灰字段名 / 右黑值"的账目形态，
 * 长值换行后仍贴右缘，读作一列数字而不是参差的段落。
 */
@Composable
fun KeyValueRow(
    key: String,
    value: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    valueColor: Color = LocalMimirColors.current.ink,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = MimirSpacing.sm),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = key,
            style = MaterialTheme.typography.bodyMedium,
            color = LocalMimirColors.current.bodyMuted,
            modifier = Modifier.weight(0.34f),
        )
        Text(
            text = value,
            style = if (mono) {
                MaterialTheme.typography.labelMedium
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier
                .weight(0.66f)
                .padding(start = MimirSpacing.sm),
        )
    }
}
