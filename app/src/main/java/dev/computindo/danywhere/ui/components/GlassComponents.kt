package dev.computindo.danywhere.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeDefaults
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.computindo.danywhere.ui.theme.DanywhereColors

/**
 * Static upper aurora glow field per PRD rules (no continuous animation).
 */
@Composable
fun StaticAuroraBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = DanywhereColors.Background)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    DanywhereColors.AuroraViolet.copy(alpha = 0.36f),
                    DanywhereColors.AuroraViolet.copy(alpha = 0.08f),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.18f, size.height * 0.08f),
                radius = size.width * 0.85f,
            ),
            radius = size.width * 0.85f,
            center = Offset(size.width * 0.18f, size.height * 0.08f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    DanywhereColors.AuroraCyan.copy(alpha = 0.28f),
                    DanywhereColors.AuroraCyan.copy(alpha = 0.06f),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.85f, size.height * 0.14f),
                radius = size.width * 0.72f,
            ),
            radius = size.width * 0.72f,
            center = Offset(size.width * 0.85f, size.height * 0.14f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    DanywhereColors.AuroraEmerald.copy(alpha = 0.18f),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.50f, size.height * 0.28f),
                radius = size.width * 0.65f,
            ),
            radius = size.width * 0.65f,
            center = Offset(size.width * 0.50f, size.height * 0.28f),
        )
    }
}

/**
 * Selective liquid glass container (ONLY for Home input card).
 */
@Composable
fun GlassCard(
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .clip(shape)
            .hazeEffect(
                state = hazeState,
                style = HazeDefaults.style(
                    backgroundColor = DanywhereColors.SurfaceGlass.copy(alpha = 0.68f),
                    blurRadius = 24.dp,
                ),
            )
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.08f),
                        DanywhereColors.SurfaceGlass.copy(alpha = 0.62f),
                    ),
                ),
            )
            .border(width = 1.dp, color = Color.White.copy(alpha = 0.15f), shape = shape)
            .padding(20.dp),
        content = content,
    )
}

/**
 * Selective liquid glass bottom sheet container.
 */
@Composable
fun GlassSheet(
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .hazeEffect(
                state = hazeState,
                style = HazeDefaults.style(
                    backgroundColor = DanywhereColors.SurfaceGlass.copy(alpha = 0.78f),
                    blurRadius = 28.dp,
                ),
            )
            .background(DanywhereColors.SurfaceGlass.copy(alpha = 0.72f))
            .border(width = 1.dp, color = Color.White.copy(alpha = 0.15f), shape = shape)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(40.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.28f)),
        )
        Spacer(modifier = Modifier.height(16.dp))
        content()
    }
}

/**
 * Flat semi-transparent panel with ZERO blur (for list items, chips, secondary cards).
 */
@Composable
fun FlatPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    borderColor: Color = Color.White.copy(alpha = 0.06f),
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(DanywhereColors.Surface.copy(alpha = 0.80f))
            .border(width = 1.dp, color = borderColor, shape = shape),
        content = content,
    )
}

data class NavTabItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

/**
 * Floating selective liquid glass bottom navigation bar.
 */
@Composable
fun GlassNavBar(
    items: List<NavTabItem>,
    selectedRoute: String,
    hazeState: HazeState,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .clip(shape)
            .hazeEffect(
                state = hazeState,
                style = HazeDefaults.style(
                    backgroundColor = DanywhereColors.SurfaceGlass.copy(alpha = 0.78f),
                    blurRadius = 28.dp,
                ),
            )
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.10f),
                        Color(0xFF0A0B14).copy(alpha = 0.88f),
                    ),
                ),
            )
            .border(width = 1.dp, color = Color.White.copy(alpha = 0.18f), shape = shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEach { item ->
            val selected = item.route == selectedRoute
            val pillShape = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 52.dp)
                    .clip(pillShape)
                    .background(
                        if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                    )
                    .clickable { onSelect(item.route) }
                    .padding(vertical = 8.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = if (selected) DanywhereColors.AuroraCyan else DanywhereColors.OnSurface.copy(alpha = 0.75f),
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) DanywhereColors.OnSurface else DanywhereColors.OnSurface.copy(alpha = 0.75f),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun AuroraButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(
                        DanywhereColors.AuroraViolet.copy(alpha = if (enabled) 1f else 0.4f),
                        DanywhereColors.AuroraCyan.copy(alpha = if (enabled) 1f else 0.4f),
                        DanywhereColors.AuroraEmerald.copy(alpha = if (enabled) 1f else 0.4f),
                    ),
                ),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = DanywhereColors.OnAuroraViolet,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = DanywhereColors.OnAuroraViolet,
            maxLines = 1,
        )
    }
}
