package app.pumpkindroid.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 当前是否铺了背景媒体；为真时卡片与导航栏会带一点透明，让背景透出来。 */
val LocalBackdrop = staticCompositionLocalOf { false }

@Composable
fun AppBackground(
    imageUri: String?,
    videoUri: String?,
    scrimAlpha: Float,
    fallback: Color,
) {
    Box(Modifier.fillMaxSize().background(fallback)) {
        when {
            videoUri != null -> VideoBackdrop(videoUri)
            imageUri != null -> ImageBackdrop(imageUri)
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

@Composable
private fun ImageBackdrop(uri: String) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, uri) {
        value = withContext(Dispatchers.IO) { loadScaledBitmap(context, Uri.parse(uri)) }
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

/** 先读尺寸再按 2 的幂降采样，避免直接解码一张 4000 万像素的照片把手机内存打爆。 */
private fun loadScaledBitmap(context: Context, uri: Uri): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    var sample = 1
    val maxEdge = 1600
    while (bounds.outWidth / sample > maxEdge || bounds.outHeight / sample > maxEdge) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    }
}.getOrNull()
