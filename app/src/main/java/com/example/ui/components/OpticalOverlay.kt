package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.domain.BoundingBox2D
import com.example.domain.RecognizedObject
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.OpticCyan
import com.example.ui.theme.OpticLime
import kotlin.math.roundToInt

@Composable
fun OpticalOverlay(
    objects: List<RecognizedObject>,
    selectedIndex: Int,
    isScanning: Boolean,
    frameAspectRatio: Float,
    isFitCenter: Boolean,
    onSelectObject: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "optic_scan")
    val scanSweepProgress by infiniteTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_sweep"
    )
    val reticlePulse by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "reticle_pulse"
    )

    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val canvasWidthPx = with(density) { maxWidth.toPx() }
        val canvasHeightPx = with(density) { maxHeight.toPx() }

        val contentRect = computeMappedContentRect(
            viewWidth = canvasWidthPx,
            viewHeight = canvasHeightPx,
            frameAspectRatio = frameAspectRatio,
            isFitCenter = isFitCenter
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subtle center framing reticle when no boxes are drawn
            if (objects.none { it.box != null }) {
                val centerX = size.width / 2f
                val centerY = size.height * 0.44f
                val reticleHalf = minOf(size.width, size.height) * 0.22f
                val bracketLen = 28.dp.toPx()
                val reticleColor = OpticCyan.copy(alpha = if (isScanning) reticlePulse else 0.45f)
                drawCornerBrackets(
                    rect = Rect(
                        left = centerX - reticleHalf,
                        top = centerY - reticleHalf,
                        right = centerX + reticleHalf,
                        bottom = centerY + reticleHalf
                    ),
                    color = reticleColor,
                    strokeWidth = 2.5.dp.toPx(),
                    bracketLength = bracketLen
                )
            }

            // Animated horizontal optical sweep while scanning
            if (isScanning) {
                val sweepY = size.height * scanSweepProgress
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            OpticCyan.copy(alpha = 0.85f),
                            OpticLime.copy(alpha = 0.9f),
                            OpticCyan.copy(alpha = 0.85f),
                            Color.Transparent
                        )
                    ),
                    start = Offset(0f, sweepY),
                    end = Offset(size.width, sweepY),
                    strokeWidth = 2.5.dp.toPx()
                )
            }

            // Bounding boxes for detected objects
            objects.forEachIndexed { index, obj ->
                val box = obj.box ?: return@forEachIndexed
                val mapped = mapNormalizedBox(box, contentRect)
                val isSelected = index == selectedIndex
                val boxColor = if (isSelected) OpticLime else OpticCyan

                if (isSelected) {
                    drawRect(
                        color = OpticLime.copy(alpha = 0.08f),
                        topLeft = Offset(mapped.left, mapped.top),
                        size = Size(mapped.width, mapped.height)
                    )
                }

                drawRect(
                    color = boxColor.copy(alpha = if (isSelected) 0.45f else 0.25f),
                    topLeft = Offset(mapped.left, mapped.top),
                    size = Size(mapped.width, mapped.height),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = if (isSelected) 1.5.dp.toPx() else 1.dp.toPx()
                    )
                )

                drawCornerBrackets(
                    rect = mapped,
                    color = boxColor,
                    strokeWidth = if (isSelected) 3.5.dp.toPx() else 2.2.dp.toPx(),
                    bracketLength = minOf(22.dp.toPx(), mapped.width * 0.28f, mapped.height * 0.28f)
                )
            }
        }

        // Floating clickable object label pills anchored near bounding boxes
        objects.forEachIndexed { index, obj ->
            val box = obj.box ?: return@forEachIndexed
            val mapped = mapNormalizedBox(box, contentRect)
            val isSelected = index == selectedIndex
            val accentColor = if (isSelected) OpticLime else OpticCyan

            val labelOffsetX = mapped.left
                .coerceIn(16f, (canvasWidthPx - with(density) { 180.dp.toPx() }).coerceAtLeast(16f))
                .roundToInt()
            val labelOffsetY = (mapped.top - with(density) { 36.dp.toPx() })
                .coerceIn(with(density) { 80.dp.toPx() }, (canvasHeightPx - with(density) { 220.dp.toPx() }).coerceAtLeast(80f))
                .roundToInt()

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .offset { IntOffset(labelOffsetX, labelOffsetY) }
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianBg.copy(alpha = if (isSelected) 0.92f else 0.78f))
                    .border(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = accentColor,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable { onSelectObject(index) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("detected_box_pill_$index")
            ) {
                Text(
                    text = obj.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${obj.confidence}%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCornerBrackets(
    rect: Rect,
    color: Color,
    strokeWidth: Float,
    bracketLength: Float
) {
    val l = rect.left
    val t = rect.top
    val r = rect.right
    val b = rect.bottom
    val len = bracketLength.coerceAtLeast(8f)

    // Top-left
    drawLine(color, Offset(l, t), Offset(l + len, t), strokeWidth, StrokeCap.Round)
    drawLine(color, Offset(l, t), Offset(l, t + len), strokeWidth, StrokeCap.Round)
    // Top-right
    drawLine(color, Offset(r, t), Offset(r - len, t), strokeWidth, StrokeCap.Round)
    drawLine(color, Offset(r, t), Offset(r, t + len), strokeWidth, StrokeCap.Round)
    // Bottom-left
    drawLine(color, Offset(l, b), Offset(l + len, b), strokeWidth, StrokeCap.Round)
    drawLine(color, Offset(l, b), Offset(l, b - len), strokeWidth, StrokeCap.Round)
    // Bottom-right
    drawLine(color, Offset(r, b), Offset(r - len, b), strokeWidth, StrokeCap.Round)
    drawLine(color, Offset(r, b), Offset(r, b - len), strokeWidth, StrokeCap.Round)
}

private fun computeMappedContentRect(
    viewWidth: Float,
    viewHeight: Float,
    frameAspectRatio: Float,
    isFitCenter: Boolean
): Rect {
    if (viewWidth <= 0f || viewHeight <= 0f || frameAspectRatio <= 0f) {
        return Rect(0f, 0f, viewWidth, viewHeight)
    }
    val viewAspect = viewWidth / viewHeight
    val useWidthBound = if (isFitCenter) viewAspect < frameAspectRatio else viewAspect > frameAspectRatio

    return if (useWidthBound) {
        val scaledHeight = viewWidth / frameAspectRatio
        val top = (viewHeight - scaledHeight) / 2f
        Rect(0f, top, viewWidth, top + scaledHeight)
    } else {
        val scaledWidth = viewHeight * frameAspectRatio
        val left = (viewWidth - scaledWidth) / 2f
        Rect(left, 0f, left + scaledWidth, viewHeight)
    }
}

private fun mapNormalizedBox(box: BoundingBox2D, contentRect: Rect): Rect {
    val left = contentRect.left + box.xMin * contentRect.width
    val top = contentRect.top + box.yMin * contentRect.height
    val right = contentRect.left + box.xMax * contentRect.width
    val bottom = contentRect.top + box.yMax * contentRect.height
    return Rect(left, top, right, bottom)
}
