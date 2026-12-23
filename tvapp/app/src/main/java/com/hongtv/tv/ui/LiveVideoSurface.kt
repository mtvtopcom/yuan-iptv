package com.hongtv.tv.ui

import android.graphics.Color as AndroidColor
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.hongtv.tv.data.AppSettings
import com.hongtv.tv.player.LivePlayerController

/**
 * 直播视频画面：Media3(PlayerView) 优先，IJK(TextureView) 兜底。
 * 直播全屏页与首页“直播开始”小窗共用，保证两处画面比例/内核行为一致。
 */
@Composable
fun LiveVideoSurface(
    controller: LivePlayerController,
    settings: AppSettings,
    modifier: Modifier = Modifier
) {
    val m3 = controller.media3
    val ijk = controller.ijk
    if (m3 != null) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    keepScreenOn = true
                    setShutterBackgroundColor(AndroidColor.BLACK)
                }
            },
            update = { view ->
                view.player = m3
                view.resizeMode = when (settings.aspectRatio) {
                    "FILL", "FIX_4_3", "FIX_16_9" -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    "ZOOM" -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
            onRelease = { it.player = null }
        )
    } else if (ijk != null) {
        IjkVideoSurface(controller = controller, modifier = modifier)
    }
}

@Composable
private fun IjkVideoSurface(controller: LivePlayerController, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        controller.attachIjkSurface(Surface(st))
                    }

                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                    }

                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        controller.attachIjkSurface(null)
                        return true
                    }

                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                    }
                }
            }
        }
    )
}
