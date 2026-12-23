package com.hongtv.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 播放设置「开机自启」：开机广播后若开关开启则拉起应用 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences("tvapp", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("autoStartOnBoot", false)) return
        try {
            val i = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        } catch (_: Throwable) {
        }
    }
}
