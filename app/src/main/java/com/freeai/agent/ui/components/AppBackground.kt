package com.freeai.agent.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.freeai.agent.data.model.BackgroundPreset
import java.io.File

@Composable
fun AppBackgroundLayer(
    preset: BackgroundPreset,
    customImagePath: String?,
    dimAlpha: Float,
    modifier: Modifier = Modifier
) {
    val isDarkSurface = MaterialTheme.colorScheme.background.red < 0.5f

    Box(modifier = modifier.fillMaxSize()) {
        when (preset) {
            BackgroundPreset.CUSTOM_IMAGE -> {
                val bitmap = remember(customImagePath) {
                    if (!customImagePath.isNullOrBlank() && File(customImagePath).exists()) {
                        try {
                            BitmapFactory.decodeFile(customImagePath)?.asImageBitmap()
                        } catch (_: Exception) {
                            null
                        }
                    } else {
                        null
                    }
                }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = dimAlpha.coerceIn(0.1f, 0.88f)))
                    )
                } else {
                    AuroraGradientBackground(isDarkSurface)
                }
            }

            BackgroundPreset.AURORA_MIDNIGHT -> AuroraGradientBackground(isDarkSurface)

            BackgroundPreset.CYBER_GRID -> CyberGridBackground(isDarkSurface)

            BackgroundPreset.EMERALD_NEBULA -> {
                val colors = if (isDarkSurface) {
                    listOf(Color(0xFF041418), Color(0xFF07252B), Color(0xFF0B1120))
                } else {
                    listOf(Color(0xFFECFDF5), Color(0xFFF0FDFA), Color(0xFFF8FAFC))
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(colors))
                )
            }

            BackgroundPreset.ROYAL_VELVET -> {
                val colors = if (isDarkSurface) {
                    listOf(Color(0xFF140B2D), Color(0xFF1E1342), Color(0xFF0B1120))
                } else {
                    listOf(Color(0xFFF5F3FF), Color(0xFFEDE9FE), Color(0xFFF8FAFC))
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(colors))
                )
            }

            BackgroundPreset.CLEAN_MINIMAL -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                )
            }
        }
    }
}

@Composable
private fun AuroraGradientBackground(isDarkSurface: Boolean) {
    val bgColors = if (isDarkSurface) {
        listOf(Color(0xFF071226), Color(0xFF0F1B35), Color(0xFF090E1A))
    } else {
        listOf(Color(0xFFE0F2FE), Color(0xFFF1F5F9), Color(0xFFF8FAFC))
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(bgColors))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF38BDF8).copy(alpha = if (isDarkSurface) 0.16f else 0.12f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.15f, size.height * 0.12f),
                    radius = size.width * 0.7f
                ),
                radius = size.width * 0.7f,
                center = Offset(size.width * 0.15f, size.height * 0.12f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFA78BFA).copy(alpha = if (isDarkSurface) 0.14f else 0.10f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.88f, size.height * 0.78f),
                    radius = size.width * 0.75f
                ),
                radius = size.width * 0.75f,
                center = Offset(size.width * 0.88f, size.height * 0.78f)
            )
        }
    }
}

@Composable
private fun CyberGridBackground(isDarkSurface: Boolean) {
    val base = if (isDarkSurface) Color(0xFF070C17) else Color(0xFFF1F5F9)
    val lineColor = if (isDarkSurface) {
        Color(0xFF38BDF8).copy(alpha = 0.08f)
    } else {
        Color(0xFF0284C7).copy(alpha = 0.08f)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(base)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 64f
            var x = 0f
            while (x < size.width) {
                drawLine(
                    color = lineColor,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 1f
                )
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(
                    color = lineColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
                y += step
            }
        }
    }
}
