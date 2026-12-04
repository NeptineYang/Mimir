package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing

/**
 * 功能：渲染筛选 chips（选中黑胶囊白字，未选灰胶囊黑字）
 * 参数：options 选项文案；selected 选中下标；onSelect 选中回调；modifier 修饰符
 * 返回：无
 *
 * 历史时间筛选与审计处置筛选共用；选项少，横向排布不换行。
 */
@Composable
fun FilterChips(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalMimirColors.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
    ) {
        options.forEachIndexed { index, label ->
            val active = index == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(MimirRadius.pill))
                    .background(if (active) colors.primary else colors.canvasSoft)
                    .clickable { onSelect(index) }
                    .height(MimirSpacing.buttonSm)
                    .padding(horizontal = MimirSpacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) colors.onDark else colors.ink,
                )
            }
        }
    }
}