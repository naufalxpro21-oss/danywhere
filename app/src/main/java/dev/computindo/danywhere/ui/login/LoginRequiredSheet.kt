package dev.computindo.danywhere.ui.login

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.LockPerson
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.computindo.danywhere.ui.components.AuroraButton
import dev.computindo.danywhere.ui.components.FlatPanel
import dev.computindo.danywhere.ui.components.GlassSheet
import dev.computindo.danywhere.ui.theme.DanywhereColors
import dev.computindo.danywhere.ui.theme.MonoSmallStyle

@Composable
fun LoginRequiredSheet(
    sourceUrl: String,
    hazeState: HazeState,
    onLoginClick: () -> Unit,
    onDismiss: () -> Unit,
    onOpenInBrowser: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    GlassSheet(hazeState = hazeState, modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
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

            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(DanywhereColors.Error.copy(alpha = 0.16f))
                    .border(1.dp, DanywhereColors.Error.copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.LockPerson,
                    contentDescription = null,
                    tint = DanywhereColors.Error,
                    modifier = Modifier.size(30.dp),
                )
            }

            Text(
                text = "Butuh login buat ambil konten ini",
                style = MaterialTheme.typography.headlineMedium,
                color = DanywhereColors.OnBackground,
                textAlign = TextAlign.Center,
            )

            Text(
                text = "Kontennya private atau dibatasi usia. Login dulu lewat browser di dalam Danywhere biar bisa diakses.",
                style = MaterialTheme.typography.bodyMedium,
                color = DanywhereColors.OnSurface.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
            )

            FlatPanel(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LinkOff,
                        contentDescription = null,
                        tint = DanywhereColors.Error,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = sourceUrl,
                        style = MonoSmallStyle,
                        color = DanywhereColors.OnSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            AuroraButton(
                label = "Login sekarang",
                icon = Icons.Rounded.Login,
                onClick = onLoginClick,
                modifier = Modifier.fillMaxWidth(),
            )

            if (onOpenInBrowser != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(DanywhereColors.AuroraCyan.copy(alpha = 0.12f))
                        .border(1.dp, DanywhereColors.AuroraCyan.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenInBrowser)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = null,
                        tint = DanywhereColors.AuroraCyan,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Buka di Browser",
                        style = MaterialTheme.typography.labelLarge,
                        color = DanywhereColors.AuroraCyan,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Batal",
                    style = MaterialTheme.typography.labelLarge,
                    color = DanywhereColors.OnSurface,
                )
            }
        }
    }
}
