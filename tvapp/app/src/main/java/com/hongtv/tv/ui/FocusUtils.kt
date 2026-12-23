package com.hongtv.tv.ui

import android.util.Log
import android.view.View
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.delay

/**
 * 可靠请求焦点：
 * 页面刚进入组合时，FocusRequester 节点可能还没 attach 或首次布局尚未完成：
 *  - 太早调用 requestFocus() 会抛异常（被 runCatching 吞掉）；
 *  - 即使不抛异常也可能静默不生效（节点已在树上但还没完成首次布局）。
 * 固定 delay 单次请求在低端电视上经常失败，表现为进入页面后没有任何选择框，
 * 要多按几次方向键焦点才出现。这里先等首帧布局完成，再请求并在抛异常时重试。
 * 注意不能用 withFrameNanos 等帧：静态页面没有动画时 Compose 不会主动调度新帧，协程会一直挂起。
 *
 * Dialog 场景需传 view（Dialog 内容里的 `LocalView.current`）：Dialog 有独立窗口，
 * 窗口尚未获得焦点时 requestFocus 会被静默忽略，所以先等 hasWindowFocus() 再请求。
 */
suspend fun FocusRequester.requestFocusWhenReady(
    attempts: Int = 24,
    intervalMs: Long = 100L,
    view: View? = null
): Boolean {
    delay(180L)
    if (view != null) {
        // 等 Dialog 窗口真正获得焦点（最多约 1.5 秒），避免请求被系统忽略
        var guard = 0
        while (!view.hasWindowFocus() && guard < 30) {
            delay(50L)
            guard++
        }
        Log.i(
            "FocusUtil",
            "dialog view hasFocus=${view.hasWindowFocus()} guard=$guard attached=${view.isAttachedToWindow} token=${view.windowToken != null} class=${view::class.java.simpleName}"
        )
        delay(40L)
    }
    var lastErr = ""
    repeat(attempts) { i ->
        val r = runCatching { requestFocus() }
        if (r.isSuccess) {
            Log.i("FocusUtil", "requestFocus ok attempt=$i dialog=${view != null}")
            if (view != null) {
                // Dialog 独立窗口的焦点注册可能晚于首次请求：成功后补发两次，确保初始焦点框落下
                repeat(2) {
                    delay(220L)
                    runCatching { requestFocus() }
                }
            }
            return true
        }
        lastErr = r.exceptionOrNull()?.message ?: "?"
        delay(intervalMs)
    }
    Log.w("FocusUtil", "requestFocus failed attempts=$attempts err=$lastErr")
    return false
}
