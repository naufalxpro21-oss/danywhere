package dev.computindo.danywhere.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.computindo.danywhere.ui.components.AuroraButton
import dev.computindo.danywhere.ui.components.GlassSheet
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle

@Composable
fun ManualInputSheet(
    hazeState: HazeState,
    onProcess: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var inputText by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current

    GlassSheet(hazeState = hazeState, modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Input manual",
                        style = MaterialTheme.typography.headlineMedium,
                        color = DanywhereColors.OnBackground,
                    )
                    Text(
                        text = "Buat stream M3U8, MP4, atau perintah cURL dari DevTools",
                        style = MaterialTheme.typography.bodySmall,
                        color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Tutup",
                        tint = DanywhereColors.OnSurface,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Tempel URL atau cURL",
                    style = MaterialTheme.typography.labelSmall,
                    color = DanywhereColors.OnSurface.copy(alpha = 0.9f),
                )
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(10.dp))
                        .clickable {
                            clipboard.getText()?.text?.let { inputText = it }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = null,
                        tint = DanywhereColors.AuroraCyan,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "Tempel",
                        style = MaterialTheme.typography.labelSmall,
                        color = DanywhereColors.AuroraCyan,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 220.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(DanywhereColors.Surface.copy(alpha = 0.90f))
                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
            ) {
                if (inputText.isEmpty()) {
                    Text(
                        text = "https://cdn-hls.example.com/playlist.m3u8\natau\ncurl 'https://...' -H 'Cookie: ...'",
                        style = MonoSmallStyle,
                        color = DanywhereColors.OnSurfaceMuted,
                    )
                }
                BasicTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    textStyle = MonoSmallStyle.copy(color = DanywhereColors.OnSurface),
                    cursorBrush = SolidColor(DanywhereColors.AuroraCyan),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            AuroraButton(
                label = "Proses",
                icon = Icons.Rounded.Bolt,
                enabled = inputText.isNotBlank(),
                onClick = { onProcess(inputText) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
