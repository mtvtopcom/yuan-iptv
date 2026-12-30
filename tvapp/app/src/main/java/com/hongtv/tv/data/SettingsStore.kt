package com.hongtv.tv.data

import android.content.SharedPreferences

data class AppSettings(
    // 播放
    val playerCore: String = "AUTO",          // AUTO | MEDIA3 | IJK
    val ijkSoftDecode: Boolean = false,        // true = IJK 软解（关闭 mediacodec）
    val aspectRatio: String = "FIT",           // FIT | FILL | ZOOM | FIX_4_3 | FIX_16_9
    val blackBeforeSwitch: Boolean = true,
    val playerVolume: Float = 1f,              // 0f..1f
    val muted: Boolean = false,
    /** 缓冲模式：AUTO=自动检测弱线并升级 | NORMAL=标准快速起播 | WEAK=大缓冲 | VERY_WEAK=最大缓冲 */
    val bufferMode: String = "AUTO",
    // 选台与频道列表
    val channelUiStyle: String = "CLASSIC",    // CLASSIC | COMPACT
    val showSourceList: Boolean = true,
    val showChannelDetail: Boolean = true,
    val epgAlwaysExpanded: Boolean = false,
    val showNumberWithLogo: Boolean = true,
    val showChannelLogo: Boolean = true,
    val logoOverride: Boolean = true,
    val logoProvider: String = LogoResolver.DEFAULT_PROVIDER,
    // 外观
    val themeMode: String = "LIGHT",           // LIGHT | DARK | SYSTEM
    val uiScale: String = "NORMAL",            // SMALL | NORMAL | LARGE
    val startupPage: String = "HOME",          // HOME | LIVE
    val showLiveClock: Boolean = false,        // 播放中右上角屏显时间
    val autoStartOnBoot: Boolean = false,      // 开机自启
    // 遥控与手势
    val keyUp: String = "NEXT_CHANNEL",
    val keyDown: String = "PREV_CHANNEL",
    val keyLeft: String = "PREV_LINE",
    val keyRight: String = "NEXT_LINE",
    val reverseChannelSwitch: Boolean = false, // 换台反转（上下键方向互换）
    val crossGroupSwitch: Boolean = true,
    val wrapAround: Boolean = true,
    // 订阅源与节目单
    val showEpg: Boolean = true,
    val epgUrl: String = "",
    val refreshHours: Int = 1
) {
    val isDark: Boolean get() = themeMode == "DARK"
}

object SettingsStore {
    private const val PREF = "tvapp"
    private val KEY_NAMES = listOf(
        "playerCore", "ijkSoftDecode", "aspectRatio", "blackBeforeSwitch", "playerVolume", "muted", "bufferMode",
        "channelUiStyle", "showSourceList", "showChannelDetail", "epgAlwaysExpanded", "showNumberWithLogo",
        "showChannelLogo", "logoOverride", "logoProvider",
        "themeMode", "uiScale", "startupPage", "showLiveClock", "autoStartOnBoot",
        "keyUp", "keyDown", "keyLeft", "keyRight", "reverseChannelSwitch", "crossGroupSwitch", "wrapAround",
        "showEpg", "epgUrl", "refreshHours"
    )

    fun load(prefs: SharedPreferences): AppSettings {
        val d = AppSettings()
        var kLeft = prefs.getString("keyLeft", d.keyLeft) ?: d.keyLeft
        var kRight = prefs.getString("keyRight", d.keyRight) ?: d.keyRight
        // v2：旧默认左右键是切分组，曾迁移为时移回看
        if (!prefs.getBoolean("keyLayoutV2", false)) {
            if (kLeft == "PREV_GROUP") kLeft = "TIME_REWIND"
            if (kRight == "NEXT_GROUP") kRight = "TIME_FORWARD"
            prefs.edit()
                .putBoolean("keyLayoutV2", true)
                .putString("keyLeft", kLeft)
                .putString("keyRight", kRight)
                .apply()
        }
        // v3：左右键默认改为切换上一个源/下一个源（旧的默认时移映射迁移为新默认，其他自定义值不动）
        if (!prefs.getBoolean("keyLayoutV3", false)) {
            if (kLeft == "TIME_REWIND" || kLeft == "PREV_GROUP") kLeft = "PREV_LINE"
            if (kRight == "TIME_FORWARD" || kRight == "NEXT_GROUP") kRight = "NEXT_LINE"
            prefs.edit()
                .putBoolean("keyLayoutV3", true)
                .putString("keyLeft", kLeft)
                .putString("keyRight", kRight)
                .apply()
        }
        return AppSettings(
            playerCore = prefs.getString("playerCore", d.playerCore) ?: d.playerCore,
            ijkSoftDecode = prefs.getBoolean("ijkSoftDecode", d.ijkSoftDecode),
            aspectRatio = prefs.getString("aspectRatio", d.aspectRatio) ?: d.aspectRatio,
            blackBeforeSwitch = prefs.getBoolean("blackBeforeSwitch", d.blackBeforeSwitch),
            playerVolume = prefs.getFloat("playerVolume", d.playerVolume),
            muted = prefs.getBoolean("muted", d.muted),
            bufferMode = prefs.getString("bufferMode", d.bufferMode) ?: d.bufferMode,
            channelUiStyle = prefs.getString("channelUiStyle", d.channelUiStyle) ?: d.channelUiStyle,
            showSourceList = prefs.getBoolean("showSourceList", d.showSourceList),
            showChannelDetail = prefs.getBoolean("showChannelDetail", d.showChannelDetail),
            epgAlwaysExpanded = prefs.getBoolean("epgAlwaysExpanded", d.epgAlwaysExpanded),
            showNumberWithLogo = prefs.getBoolean("showNumberWithLogo", d.showNumberWithLogo),
            showChannelLogo = prefs.getBoolean("showChannelLogo", d.showChannelLogo),
            logoOverride = prefs.getBoolean("logoOverride", d.logoOverride),
            logoProvider = LogoResolver.normalizeConfiguredProvider(prefs.getString("logoProvider", d.logoProvider) ?: d.logoProvider),
            themeMode = prefs.getString("themeMode", d.themeMode) ?: d.themeMode,
            uiScale = prefs.getString("uiScale", d.uiScale) ?: d.uiScale,
            startupPage = prefs.getString("startupPage", d.startupPage) ?: d.startupPage,
            showLiveClock = prefs.getBoolean("showLiveClock", d.showLiveClock),
            autoStartOnBoot = prefs.getBoolean("autoStartOnBoot", d.autoStartOnBoot),
            keyUp = prefs.getString("keyUp", d.keyUp) ?: d.keyUp,
            keyDown = prefs.getString("keyDown", d.keyDown) ?: d.keyDown,
            keyLeft = kLeft,
            keyRight = kRight,
            reverseChannelSwitch = prefs.getBoolean("reverseChannelSwitch", d.reverseChannelSwitch),
            crossGroupSwitch = prefs.getBoolean("crossGroupSwitch", d.crossGroupSwitch),
            wrapAround = prefs.getBoolean("wrapAround", d.wrapAround),
            showEpg = prefs.getBoolean("showEpg", d.showEpg),
            epgUrl = prefs.getString("epgUrl", d.epgUrl) ?: d.epgUrl,
            refreshHours = prefs.getInt("refreshHours", d.refreshHours)
        )
    }

    fun save(prefs: SharedPreferences, s: AppSettings) {
        prefs.edit().apply {
            putString("playerCore", s.playerCore)
            putBoolean("ijkSoftDecode", s.ijkSoftDecode)
            putString("aspectRatio", s.aspectRatio)
            putBoolean("blackBeforeSwitch", s.blackBeforeSwitch)
            putFloat("playerVolume", s.playerVolume)
            putBoolean("muted", s.muted)
            putString("bufferMode", s.bufferMode)
            putString("channelUiStyle", s.channelUiStyle)
            putBoolean("showSourceList", s.showSourceList)
            putBoolean("showChannelDetail", s.showChannelDetail)
            putBoolean("epgAlwaysExpanded", s.epgAlwaysExpanded)
            putBoolean("showNumberWithLogo", s.showNumberWithLogo)
            putBoolean("showChannelLogo", s.showChannelLogo)
            putBoolean("logoOverride", s.logoOverride)
            putString("logoProvider", s.logoProvider)
            putString("themeMode", s.themeMode)
            putString("uiScale", s.uiScale)
            putString("startupPage", s.startupPage)
            putBoolean("showLiveClock", s.showLiveClock)
            putBoolean("autoStartOnBoot", s.autoStartOnBoot)
            putString("keyUp", s.keyUp)
            putString("keyDown", s.keyDown)
            putString("keyLeft", s.keyLeft)
            putString("keyRight", s.keyRight)
            putBoolean("reverseChannelSwitch", s.reverseChannelSwitch)
            putBoolean("crossGroupSwitch", s.crossGroupSwitch)
            putBoolean("wrapAround", s.wrapAround)
            putBoolean("showEpg", s.showEpg)
            putString("epgUrl", s.epgUrl)
            putInt("refreshHours", s.refreshHours)
        }.apply()
    }
}
