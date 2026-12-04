package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirSpacing

/**
 * 功能：渲染列表分页条（圆形上一页 / 第 x / y 页 / 圆形黑下一页）
 * 参数：page 当前页（从 0 开始）；pageCount 总页数；onPrev 上一页；onNext 下一页；modifier 修饰符
 * 返回：无
 *
 * 只有一页时不占版面。页码从 1 开始展示，内部仍用 0 基。
 * 下一页是黑圆白箭头（主操作），上一页是灰圆（弱操作），禁用态降灰。
 */
@Composable
fun Pager(
    page: Int,
    pageCount: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (pageCount <= 1) return
    val colors = LocalMimirColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = MimirSpacing.lg),
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.lg, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(colors.canvasSoft)
                .clickable(enabled = page > 0, onClick = onPrev),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MimirIcons.ChevronLeft,
                contentDescription = "上一页",
                tint = if (page > 0) colors.ink else colors.muted,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = "${page + 1} / $pageCount",
            style = MaterialTheme.typography.labelMedium,
            color = colors.ink,
        )
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (page < pageCount - 1) colors.primary else colors.canvasSoft)
                .clickable(enabled = page < pageCount - 1, onClick = onNext),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MimirIcons.ChevronRight,
                contentDescription = "下一页",
                tint = if (page < pageCount - 1) colors.onDark else colors.muted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}