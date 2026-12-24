package com.hongtv.tv.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.hongtv.tv.player.LivePlayerController

fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/**
 * 应用进入后台（HOME / 切到电视系统界面 / 熄屏）时暂停当前控制器，回到前台后恢复，
 * 避免退出到电视界面后仍播放直播声音；同时不影响后台期间 5 分钟最近观看计时（不计时）。
 */
@Composable
fun PlaybackLifecycleEffect(controller: LivePlayerController) {
    val context = LocalContext.current
    val owner = context.findActivity() as? LifecycleOwner ?: return
    DisposableEffect(owner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> controller.pauseForBackground()
                Lifecycle.Event.ON_START -> controller.resumeAfterBackground()
                else -> {}
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}

/** 退出应用：先静音并释放全部播放控制器，再关闭 Activity 并移除任务栈，避免残留实例继续播放。 */
fun exitAppToHome(activity: Activity?) {
    runCatching { LivePlayerController.releaseAll() }
    try {
        activity?.finishAndRemoveTask()
    } catch (_: Throwable) {
        activity?.finish()
    }
}
