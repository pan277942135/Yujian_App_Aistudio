package com.yujian.ai.ui.designsystem.glass

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.yujian.ai.ui.designsystem.radius.YuJianRadius

enum class YuJianGlassLevel {
    Light,
    Medium,
    Strong,
}

@Composable
fun MistGlass(
    modifier: Modifier = Modifier,
    level: YuJianGlassLevel = YuJianGlassLevel.Medium,
    shape: Shape = YuJianRadius.glassCard,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val containerColor = when (level) {
        YuJianGlassLevel.Light -> Color.White.copy(alpha = 0.56f)
        YuJianGlassLevel.Medium -> Color.White.copy(alpha = 0.74f)
        YuJianGlassLevel.Strong -> Color.White.copy(alpha = 0.88f)
    }
    val borderColor = when (level) {
        YuJianGlassLevel.Light -> Color.White.copy(alpha = 0.52f)
        YuJianGlassLevel.Medium -> Color.White.copy(alpha = 0.72f)
        YuJianGlassLevel.Strong -> Color.White.copy(alpha = 0.88f)
    }
    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.dp,
    ) {
        Box(modifier = Modifier.padding(contentPadding), content = content)
    }
}
