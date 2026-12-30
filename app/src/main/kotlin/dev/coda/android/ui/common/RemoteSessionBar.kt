package dev.coda.android.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.coda.android.session.RemoteSessionState
import dev.coda.android.ui.theme.StormSurface
import dev.coda.android.ui.theme.StormText1
import dev.coda.android.ui.theme.StormText2

private val CyanGlow = Color(0xFF7DCFFF)
private val PurpleGlow = Color(0xFFBB9AF7)
private val GreenDot = Color(0xFF9ECE6A)
private val AmberDot = Color(0xFFE0AF68)

/**
 * Compact Spotify Connect-style remote control + session handoff pill shown when
 * another CodaPulse device owns the active Terminal Hub session.
 */
@Composable
fun RemoteSessionBar(
    remote: RemoteSessionState,
    claiming: Boolean,
    onPrev: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onClaimHere: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StormSurface.copy(alpha = 0.96f))
            .border(1.dp, CyanGlow.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (remote.isPlaying) GreenDot else AmberDot)
        )

        Column(Modifier.weight(1f)) {
            Text(
                text = "Playing on ${remote.activeDeviceName}",
                color = CyanGlow,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!remote.title.isNullOrBlank()) {
                val subtitle = buildString {
                    append(remote.title)
                    if (!remote.artist.isNullOrBlank()) append(" · ${remote.artist}")
                }
                Text(
                    text = subtitle,
                    color = StormText2,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        IconButton(onClick = onPrev, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous", tint = StormText1, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onToggle, modifier = Modifier.size(32.dp)) {
            Icon(
                if (remote.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (remote.isPlaying) "Pause" else "Play",
                tint = CyanGlow,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = onNext, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = StormText1, modifier = Modifier.size(18.dp))
        }

        FilledTonalButton(
            onClick = onClaimHere,
            enabled = !claiming,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = PurpleGlow,
                contentColor = Color(0xFF1A1B26),
            ),
            modifier = Modifier.height(30.dp),
        ) {
            Text(
                text = if (claiming) "..." else "Play here",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}
