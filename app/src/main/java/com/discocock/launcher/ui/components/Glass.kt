package com.discocock.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.discocock.launcher.ui.theme.DiscoInk
import com.discocock.launcher.ui.theme.DiscoInkDeep
import com.discocock.launcher.ui.theme.DiscoInkSoft
import com.discocock.launcher.ui.theme.DiscoOnSurface
import com.discocock.launcher.ui.theme.DiscoOnSurfaceMuted
import com.discocock.launcher.ui.theme.DiscoViolet

/** Default corner radius for glass surfaces. */
val GlassShape: Shape = RoundedCornerShape(22.dp)
val GlassShapeSmall: Shape = RoundedCornerShape(16.dp)
val OnAccent = Color(0xFF0B0D14)

/**
 * Full-screen backdrop: deep midnight gradient with two soft accent glows.
 * Pure draw-time gradients — no blur passes, no bitmaps, no recomposition.
 */
@Composable
fun DiscoBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val violet = DiscoViolet
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(DiscoInk, DiscoInkSoft, DiscoInkDeep)))
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.10f, size.height * 0.02f),
                        radius = size.width * 0.55f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(violet.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.98f, size.height * 0.95f),
                        radius = size.width * 0.55f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.05f), Color.Transparent),
                        center = Offset(size.width * 0.55f, -size.height * 0.10f),
                        radius = size.width * 0.50f,
                    ),
                )
            },
        content = content,
    )
}

/** Translucent frosted fill + light top-edge border — the "disco glass" surface. */
@Composable
fun Modifier.glass(shape: Shape = GlassShape, strength: Float = 1f): Modifier {
    val border = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.20f * strength), Color.White.copy(alpha = 0.04f)),
    )
    val fill = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.075f * strength), Color.White.copy(alpha = 0.022f * strength)),
    )
    return this.clip(shape).background(fill).border(1.dp, border, shape)
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Shape = GlassShape,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val base = if (onClick != null) {
        modifier.glass(shape).clickable(onClick = onClick)
    } else {
        modifier.glass(shape)
    }
    Column(base.padding(contentPadding), content = content)
}

/** Primary call-to-action: accent → violet gradient pill with dark text. */
@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 46.dp,
) {
    val accent = MaterialTheme.colorScheme.primary
    val brush = if (enabled) {
        Brush.horizontalGradient(listOf(accent, DiscoViolet))
    } else {
        Brush.horizontalGradient(listOf(Color(0xFF2A3046), Color(0xFF2A3046)))
    }
    val contentColor = if (enabled) OnAccent else Color(0xFF6B7388)
    Box(
        modifier
            .height(height)
            .clip(GlassShapeSmall)
            .background(brush)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = contentColor)
            }
            Text(
                text,
                color = contentColor,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/** Secondary action: glass surface with a soft outline. */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 46.dp,
) {
    Row(
        modifier
            .height(height)
            .glass(GlassShapeSmall)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val tint = if (enabled) DiscoOnSurface else Color(0xFF6B7388)
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint)
        }
        Text(
            text,
            color = tint,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
fun GlassChip(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(50)
    val bg = if (selected) {
        Brush.horizontalGradient(listOf(accent.copy(alpha = 0.38f), DiscoViolet.copy(alpha = 0.26f)))
    } else {
        Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.03f)))
    }
    val borderColor = if (selected) accent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.10f)
    var m = modifier.clip(shape).background(bg).border(1.dp, borderColor, shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Text(
        text,
        modifier = m.padding(horizontal = 14.dp, vertical = 7.dp),
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) Color.White else DiscoOnSurfaceMuted,
        maxLines = 1,
    )
}

/** Uppercase, letter-spaced section eyebrow. */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier,
        style = MaterialTheme.typography.labelSmall.copy(
            letterSpacing = 1.6.sp,
            fontWeight = FontWeight.SemiBold,
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** Small horizontal divider line for glass cards. */
@Composable
fun GlassDivider(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(
                Brush.horizontalGradient(
                    listOf(Color.White.copy(alpha = 0.02f), Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.02f)),
                ),
            ),
    )
}
