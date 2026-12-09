package com.example.offlineobjectdetection.presentation.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.ui.theme.AccentBlue
import com.example.offlineobjectdetection.ui.theme.AccentCyan
import com.example.offlineobjectdetection.ui.theme.Navy600
import com.example.offlineobjectdetection.ui.theme.OfflineObjectDetectionTheme

/**
 * A large home-screen card: illustration, title, description and a primary action.
 *
 * @param accentColors gradient used for the illustration and the button.
 */
@Composable
fun FeatureCard(
    @DrawableRes icon: Int,
    title: String,
    description: String,
    actionText: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    accentColors: List<Color> = listOf(AccentBlue, AccentCyan),
) {
    Column(
        modifier = modifier
            .clip(CardShape)
            .background(CardGradient)
            .border(1.dp, Navy600.copy(alpha = 0.6f), CardShape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FeatureIllustration(icon = icon, colors = accentColors)
        Spacer(Modifier.height(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onAction,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = accentColors.first()),
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(8.dp))
            Text(text = actionText)
        }
    }
}

/**
 * A compact, fully clickable feature tile: gradient icon badge, title, one-line description
 * and an arrow. Used for secondary home features next to the hero card.
 */
@Composable
fun CompactFeatureCard(
    @DrawableRes icon: Int,
    title: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentColors: List<Color> = listOf(AccentBlue, AccentCyan),
) {
    Column(
        modifier = modifier
            .clip(CardShape)
            .background(CardGradient)
            .border(1.dp, Navy600.copy(alpha = 0.6f), CardShape)
            .clickable(onClick = onClick, role = Role.Button)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GradientIconBadge(icon = icon, size = 44.dp, colors = accentColors)
            Spacer(Modifier.weight(1f))
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Gradient badge with soft glow and scan-frame rings behind it. Purely decorative. */
@Composable
private fun FeatureIllustration(
    @DrawableRes icon: Int,
    colors: List<Color>,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp)
            .clip(MaterialTheme.shapes.large)
            .background(
                Brush.radialGradient(
                    listOf(colors.last().copy(alpha = 0.22f), Color.Transparent),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            listOf(44.dp, 60.dp).forEachIndexed { index, radius ->
                drawCircle(
                    color = colors.first().copy(alpha = 0.25f - index * 0.1f),
                    radius = radius.toPx(),
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }
        GradientIconBadge(icon = icon, size = 64.dp, colors = colors)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF060B1A)
@Composable
private fun FeatureCardPreview() {
    OfflineObjectDetectionTheme {
        FeatureCard(
            icon = R.drawable.ic_camera,
            title = "Live Object Detection",
            description = "Detect and identify objects in real time",
            actionText = "Open Camera",
            onAction = {},
            modifier = Modifier.padding(16.dp),
        )
    }
}
