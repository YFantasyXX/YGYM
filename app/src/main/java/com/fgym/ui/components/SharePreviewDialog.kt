package com.fgym.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.fgym.ui.theme.LocalCardRadius
import com.fgym.ui.theme.Spacing
import java.io.File
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 分享预览：先把生成的卡片给用户看一眼，确认后再调起系统分享面板。
 *
 * 以前点「分享」直接弹系统面板，用户看不到卡片长什么样，也不知道有没有生成成功；
 * 想改文案只能发出去再回来重点。现在分成「生成 → 预览 → 分享」两步，
 * 图不满意可以直接关掉重来。
 *
 * 图片来自已写好的 PNG 文件（不是 Compose 截图），用 [BitmapFactory] 解码后
 * 直接 [asImageBitmap] 显示——项目没有 coil/glide，不引图片库也能显示本地文件。
 * decode 只在 [file] 变化时做一次并 remember，不随重组重复解码。
 */
@Composable
fun SharePreviewDialog(
    file: File,
    /** 点「分享」：宿主调用 ShareCard.share(context, file) */
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    /** 卡片标题，显示在图片上方 */
    title: String = "分享卡片",
) {
    val bitmap = remember(file.path) {
        runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull()?.asImageBitmap()
    }

    AppDialog(
        onDismissRequest = onDismiss,
        title = title,
        // 图片是竖版 900×1200，用全宽对话框给它足够空间，
        // 否则平台默认宽度会把图缩成一条，字都看不清
        fullWidth = true,
    ) {
        if (bitmap == null) {
            Text(
                text = "图片生成失败，请重试",
                style = MiuixTheme.textStyles.paragraph,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(vertical = 24.dp),
            )
        } else {
            Image(
                bitmap = bitmap,
                contentDescription = "分享卡片预览",
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    // 卡片 900×1200 = 3:4，限高避免小屏上顶掉按钮
                    .heightIn(max = 460.dp)
                    .clip(RoundedCornerShape(LocalCardRadius.current - Spacing.XS)),
                contentScale = ContentScale.Fit,
            )
        }

        Spacer(Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.M),
        ) {
            GlassButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
                subtle = true,
            ) {
                Text("关闭", style = MiuixTheme.textStyles.button)
            }
            GlassButton(
                onClick = onShare,
                modifier = Modifier.weight(1f),
                enabled = bitmap != null,
            ) {
                Text("分享", style = MiuixTheme.textStyles.button)
            }
        }
    }
}
