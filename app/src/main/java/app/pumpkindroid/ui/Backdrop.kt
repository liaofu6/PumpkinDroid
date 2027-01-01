package app.pumpkindroid.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 当前是否铺了背景媒体；为真时卡片与导航栏会带一点透明，让背景透出来。 */
val LocalBackdrop = staticCompositionLocalOf { false }

/** 液态玻璃模式；卡片使用更透的底色与高光描边。 */
val LocalGlass = staticCompositionLocalOf { false }

@Composable
fun AppBackground(
    imageUri: String?,
    videoUri: String?,
    scrimAlpha: Float,
    fallback: Color,
    glass: Boolean,
    accent: Color,
    dark: Boolean,
) {
    Box(Modifier.fillMaxSize().background(fallback)) {
        if (imageUri == null && videoUri == null) {
            EndfieldPattern(accent, dark)
        }
        if (glass && imageUri == null && videoUri == null) {
            GlassBlobs(accent, dark)
        }
        when {
            videoUri != null -> VideoBackdrop(videoUri)
            imageUri != null -> ImageBackdrop(imageUri, glass)
        }
        if (videoUri != null || imageUri != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(fallback.copy(alpha = scrimAlpha.coerceIn(0f, 0.95f)))
            )
        }
    }
}

/** 终末地式工业底纹：细网格 + 大圆环 + 角落斜纹，纯线条不抢内容。 */
@Composable
private fun EndfieldPattern(accent: Color, dark: Boolean) {
    Canvas(Modifier.fillMaxSize()) {
        val grid = if (dark) Color.White.copy(alpha = 0.045f) else Color(0xFF1A1C1E).copy(alpha = 0.06f)
        val step = 28.dp.toPx()
        var x = 0f
        while (x < size.width) {
            drawLine(grid, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            x += step
        }
        var y = 0f
        while (y < size.height) {
            drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            y += step
        }
        val ring = accent.copy(alpha = if (dark) 0.18f else 0.22f)
        val c1 = Offset(size.width * 0.94f, size.height * 0.06f)
        drawCircle(ring, radius = size.width * 0.44f, center = c1, style = Stroke(1.5.dp.toPx()))
        drawCircle(ring.copy(alpha = ring.alpha * 0.55f), radius = size.width * 0.30f, center = c1, style = Stroke(1.dp.toPx()))
        val c2 = Offset(size.width * 0.04f, size.height * 0.92f)
        drawCircle(ring, radius = size.width * 0.26f, center = c2, style = Stroke(1.2.dp.toPx()))
        // 右下角斜向警示条
        val stripe = accent.copy(alpha = if (dark) 0.35f else 0.4f)
        val baseX = size.width - 74.dp.toPx()
        val baseY = size.height - 22.dp.toPx()
        for (i in 0..5) {
            val dx = baseX + i * 12.dp.toPx()
            drawLine(
                stripe,
                Offset(dx, baseY + 12.dp.toPx()),
                Offset(dx + 12.dp.toPx(), baseY),
                strokeWidth = 3.dp.toPx(),
            )
        }
    }
}

/** 液态玻璃需要“背后有东西”，没设置壁纸时用几团柔和的色斑当底。 */
@Composable
private fun GlassBlobs(accent: Color, dark: Boolean) {
    Canvas(Modifier.fillMaxSize()) {
        val spots = listOf(
            Triple(0.12f, 0.10f, 0.62f),
            Triple(0.92f, 0.24f, 0.48f),
            Triple(0.72f, 0.82f, 0.66f),
            Triple(0.06f, 0.78f, 0.42f),
        )
        spots.forEachIndexed { index, (fx, fy, fr) ->
            val radius = size.minDimension * fr
            val center = Offset(size.width * fx, size.height * fy)
            val tint = if (index % 2 == 0) {
                accent.copy(alpha = if (dark) 0.34f else 0.30f)
            } else {
                Color.White.copy(alpha = if (dark) 0.10f else 0.55f)
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tint, tint.copy(alpha = 0f)),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
    }
}

@Composable
private fun ImageBackdrop(uri: String, glass: Boolean) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, uri, glass) {
        value = withContext(Dispatchers.IO) { loadScaledBitmap(context, Uri.parse(uri), glass) }
    }
    bitmap?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun VideoBackdrop(uri: String) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            VideoView(ctx).apply {
                setVideoURI(Uri.parse(uri))
                setOnPreparedListener { player ->
                    player.isLooping = true
                    player.setVolume(0f, 0f)
                    start()
                }
            }
        },
    )
}

/**
 * 先读尺寸再按 2 的幂降采样，避免直接解码一张 4000 万像素的照片把手机内存打爆。
 * 液态玻璃模式下额外降到小图并做模糊，放大后就是磨砂玻璃后面的背景。
 */
private fun loadScaledBitmap(context: Context, uri: Uri, glass: Boolean): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    val maxEdge = if (glass) 360 else 1600
    var sample = 1
    while (bounds.outWidth / sample > maxEdge || bounds.outHeight / sample > maxEdge) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return@runCatching null
    if (!glass) return@runCatching decoded
    boxBlur(decoded, radius = 3, passes = 2)
}.getOrNull()

/** 可分离的滑动窗口均值模糊，跑在几百像素的小图上，代价很低。 */
private fun boxBlur(source: Bitmap, radius: Int, passes: Int): Bitmap {
    val width = source.width
    val height = source.height
    if (width < 3 || height < 3 || radius <= 0) return source
    var pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    repeat(passes) {
        pixels = blurRows(pixels, width, height, radius)
        pixels = blurColumns(pixels, width, height, radius)
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

private fun blurRows(src: IntArray, width: Int, height: Int, radius: Int): IntArray {
    val result = IntArray(width * height)
    val div = radius * 2 + 1
    for (y in 0 until height) {
        val row = y * width
        var alpha = 0
        var red = 0
        var green = 0
        var blue = 0
        for (x in -radius..radius) {
            val pixel = src[row + x.coerceIn(0, width - 1)]
            alpha += (pixel ushr 24) and 0xFF
            red += (pixel shr 16) and 0xFF
            green += (pixel shr 8) and 0xFF
            blue += pixel and 0xFF
        }
        for (x in 0 until width) {
            result[row + x] = ((alpha / div) shl 24) or ((red / div) shl 16) or
                ((green / div) shl 8) or (blue / div)
            val remove = src[row + (x - radius).coerceIn(0, width - 1)]
            val add = src[row + (x + radius + 1).coerceIn(0, width - 1)]
            alpha += ((add ushr 24) and 0xFF) - ((remove ushr 24) and 0xFF)
            red += ((add shr 16) and 0xFF) - ((remove shr 16) and 0xFF)
            green += ((add shr 8) and 0xFF) - ((remove shr 8) and 0xFF)
            blue += (add and 0xFF) - (remove and 0xFF)
        }
    }
    return result
}

private fun blurColumns(src: IntArray, width: Int, height: Int, radius: Int): IntArray {
    val result = IntArray(width * height)
    val div = radius * 2 + 1
    for (x in 0 until width) {
        var alpha = 0
        var red = 0
        var green = 0
        var blue = 0
        for (y in -radius..radius) {
            val pixel = src[y.coerceIn(0, height - 1) * width + x]
            alpha += (pixel ushr 24) and 0xFF
            red += (pixel shr 16) and 0xFF
            green += (pixel shr 8) and 0xFF
            blue += pixel and 0xFF
        }
        for (y in 0 until height) {
            result[y * width + x] = ((alpha / div) shl 24) or ((red / div) shl 16) or
                ((green / div) shl 8) or (blue / div)
            val remove = src[(y - radius).coerceIn(0, height - 1) * width + x]
            val add = src[(y + radius + 1).coerceIn(0, height - 1) * width + x]
            alpha += ((add ushr 24) and 0xFF) - ((remove ushr 24) and 0xFF)
            red += ((add shr 16) and 0xFF) - ((remove shr 16) and 0xFF)
            green += ((add shr 8) and 0xFF) - ((remove shr 8) and 0xFF)
            blue += (add and 0xFF) - (remove and 0xFF)
        }
    }
    return result
}
