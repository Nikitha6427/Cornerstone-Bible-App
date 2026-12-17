package com.cornerstone.bible.core.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cornerstone.bible.core.designsystem.theme.LocalCornerstoneColors

@Composable
fun EditorialDivider(
    modifier: Modifier = Modifier,
) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 0.75.dp,
        color = LocalCornerstoneColors.current.editorialRule,
    )
}

@Composable
fun EditorialSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = LocalCornerstoneColors.current.goldAccent,
            modifier = Modifier.semantics { heading() },
        )
        if (actionLabel != null && onActionClick != null) {
            TextButton(onClick = onActionClick) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
fun EditorialEmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CornerstoneMark(
            size = 44.dp,
            strokeColor = LocalCornerstoneColors.current.goldAccent.copy(alpha = 0.75f),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onActionClick != null) {
            Spacer(Modifier.height(16.dp))
            TextButton(onClick = onActionClick) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * Original minimal geometric emblem combining a cornerstone architectural block,
 * an open Bible silhouette, and a subtle central cross.
 */
@Composable
fun CornerstoneMark(
    size: Dp = 36.dp,
    strokeColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.055f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Outer architectural cornerstone diamond/arch
        val stone = Path().apply {
            moveTo(w * 0.50f, h * 0.08f)
            lineTo(w * 0.88f, h * 0.30f)
            lineTo(w * 0.88f, h * 0.76f)
            lineTo(w * 0.50f, h * 0.92f)
            lineTo(w * 0.12f, h * 0.76f)
            lineTo(w * 0.12f, h * 0.30f)
            close()
        }
        drawPath(stone, color = strokeColor, style = stroke)

        // Open Bible pages resting inside the cornerstone
        val pages = Path().apply {
            moveTo(w * 0.24f, h * 0.68f)
            quadraticTo(w * 0.37f, h * 0.60f, w * 0.50f, h * 0.72f)
            quadraticTo(w * 0.63f, h * 0.60f, w * 0.76f, h * 0.68f)
        }
        drawPath(pages, color = strokeColor, style = stroke)

        // Subtle Christian cross rising from the spine
        drawLine(
            color = strokeColor,
            start = Offset(w * 0.50f, h * 0.24f),
            end = Offset(w * 0.50f, h * 0.62f),
            strokeWidth = w * 0.055f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = strokeColor,
            start = Offset(w * 0.38f, h * 0.36f),
            end = Offset(w * 0.62f, h * 0.36f),
            strokeWidth = w * 0.055f,
            cap = StrokeCap.Round,
        )
    }
}
