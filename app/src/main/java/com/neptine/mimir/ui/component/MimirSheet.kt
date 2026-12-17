package com.neptine.mimir.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirSpacing

/**
 * 功能：统一底部 Sheet 容器（所有表单弹层的宿主）
 * 参数：onDismiss 关闭回调；modifier 修饰符；content 内容（自带滚动与 imePadding）
 * 返回：无
 *
 * 白底 + 顶部 20dp 圆角 + 灰色拖拽柄；skipPartiallyExpanded 让表单一次展全。
 * Sheet 是独立 Dialog 窗口，页面侧不要再叠 statusBarsPadding。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MimirSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalMimirColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        containerColor = colors.surface,
        contentColor = colors.ink,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.pressed) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 固定高度 + 内部滚动：ModalBottomSheet 的内容高度默认 wrapContent，
                // 键盘弹出后只是把底部裁掉、滚不出保存按钮（2026-12-08 实测）。
                // 给定高度后 imePadding 才能真正缩短可视区，键盘期间仍能滚到底部按钮。
                .fillMaxHeight(0.92f)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MimirSpacing.lg)
                .padding(bottom = MimirSpacing.xxl),
            content = content,
        )
    }
}