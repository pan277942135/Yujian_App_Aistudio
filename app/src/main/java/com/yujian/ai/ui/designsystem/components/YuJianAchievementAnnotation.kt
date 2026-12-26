package com.yujian.ai.ui.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.mycatches.GrowthMark
import com.yujian.ai.ui.mycatches.GrowthMarkType

@Composable
fun YuJianAchievementAnnotation(annotation: GrowthMark, modifier: Modifier = Modifier) {
    val ink = when (annotation.type) {
        GrowthMarkType.CountMilestone -> Color(0xFF8A713A)
        GrowthMarkType.FirstSpecies -> Color(0xFF697E72)
        GrowthMarkType.Longest, GrowthMarkType.Heaviest -> Color(0xFF607D87)
    }
    val surface = when (annotation.type) {
        GrowthMarkType.CountMilestone -> Color(0xFFF1E8CF)
        GrowthMarkType.FirstSpecies -> Color(0xFFE6ECE7)
        GrowthMarkType.Longest, GrowthMarkType.Heaviest -> Color(0xFFE4ECEE)
    }
    Row(
        modifier = modifier
            .heightIn(min = 22.dp)
            .background(surface.copy(alpha = 0.78f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(annotation.text, color = ink.copy(alpha = 0.88f), fontSize = 11.sp, maxLines = 1)
    }
}

/**
 * R3 archive pill badge matching `visual/tokens.json`.
 * - CountMilestone: champagne gold fill `#FFEDBD`, deep amber ink `#80501C`, medal icon.
 * - FirstSpecies: mint fill `#CCF7E8`, deep teal ink `#134F48` (text-only pill when no audited
 *   species enamel asset exists; never substitutes a misleading generic fish icon).
 * - Longest / Heaviest: cool blue-gray pill.
 */
@Composable
fun YuJianArchiveGrowthBadge(annotation: GrowthMark, modifier: Modifier = Modifier) {
    val (fill, ink, iconTint) = when (annotation.type) {
        GrowthMarkType.CountMilestone -> Triple(
            Color(0xFFFFEDBD),
            Color(0xFF80501C),
            Color(0xFFA66A20),
        )
        GrowthMarkType.FirstSpecies -> Triple(
            Color(0xFFCCF7E8),
            Color(0xFF134F48),
            Color(0xFF134F48),
        )
        GrowthMarkType.Longest, GrowthMarkType.Heaviest -> Triple(
            Color(0xFFE1F0F4),
            Color(0xFF245963),
            Color(0xFF245963),
        )
    }
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .heightIn(min = 24.dp)
            .background(fill.copy(alpha = 0.94f), shape)
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.72f),
                shape = shape,
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (annotation.type == GrowthMarkType.CountMilestone) {
            Icon(
                imageVector = Icons.Rounded.WorkspacePremium,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = annotation.text,
            color = ink,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

