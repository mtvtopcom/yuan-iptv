package com.hongtv.tv.ui

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.hongtv.tv.AppViewModel
import com.hongtv.tv.data.AppSettings
import com.hongtv.tv.data.LogoResolver
import com.hongtv.tv.data.Subscription
import com.hongtv.tv.push.PushServer
import kotlinx.coroutines.delay

private data class ChoiceSpec(
    val title: String,
    val current: String,
    val options: List<Pair<String, String>>,
    val onSelect: (String) -> Unit
)

private data class Category(val id: String, val title: String, val subtitle: String)

private val categories = listOf(
    Category("sources", "订阅源与节目单", "直播源地址、节目单、刷新策略"),
    Category("play", "播放", "播放内核、画面比例、音量"),
    Category("channels", "选台与频道列表", "选台界面、频道卡片与节目显示"),
    Category("look", "外观", "主题、界面大小、启动页"),
    Category("control", "遥控与手势", "遥控器按键与换台规则")
)

@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var category by remember { mutableStateOf("sources") }
    var subPage by remember { mutableStateOf<String?>(null) }
    var choice by remember { mutableStateOf<ChoiceSpec?>(null) }
    var showAddSource by remember { mutableStateOf(false) }
    var editEpgUrl by remember { mutableStateOf(false) }
    var editLogoProvider by remember { mutableStateOf(false) }
    // 订阅源管理页
    if (subPage == "sources") {
        SourceManagerScreen(vm = vm, onBack = { subPage = null })
        return
    }

    BackHandler { onBack() }

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        firstFocus.requestFocusWhenReady(attempts = 30)
    }

    Row(modifier = Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 18.dp)) {
        // 左侧分类
        Column(modifier = Modifier.width(206.dp).fillMaxHeight().padding(top = 4.dp)) {
            Text("设置", fontSize = 23.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.height(12.dp))
            categories.forEachIndexed { index, cat ->
                SettingsNavItem(
                    text = cat.title,
                    selected = cat.id == category,
                    modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                    onFocused = { category = cat.id },
                    onClick = { category = cat.id }
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        // 右侧详情
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(22.dp))
                .background(colors.surface)
                .padding(horizontal = 22.dp, vertical = 18.dp)
        ) {
            val cat = categories.firstOrNull { it.id == category } ?: categories.first()
            Text(cat.title, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            Spacer(Modifier.height(3.dp))
            Text(cat.subtitle, fontSize = 12.sp, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (category) {
                    "sources" -> SourcesCategory(
                        vm = vm,
                        onOpenSources = { subPage = "sources" },
                        onChoice = { choice = it },
                        onEditEpg = { editEpgUrl = true }
                    )

                    "play" -> PlayCategory(vm, onChoice = { choice = it })
                    "channels" -> ChannelsCategory(
                        vm = vm,
                        onChoice = { choice = it },
                        onEditLogoProvider = { editLogoProvider = true }
                    )
                    "look" -> LookCategory(vm, onChoice = { choice = it })
                    "control" -> ControlCategory(vm, onChoice = { choice = it })
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    choice?.let { spec ->
        ChoiceDialog(
            title = spec.title,
            current = spec.current,
            options = spec.options,
            onDismiss = { choice = null },
            onSelect = { v ->
                spec.onSelect(v)
                choice = null
            }
        )
    }
    if (showAddSource) {
        AddSourceDialog(
            vm = vm,
            onDismiss = { showAddSource = false },
            onConfirm = { name, url ->
                showAddSource = false
                vm.addSubscription(name, url)
            }
        )
    }
    if (editEpgUrl) {
        SingleInputDialog(
            title = "节目单地址",
            subtitle = "填写 XMLTV 格式的 EPG 地址（.xml 或 .xml.gz），留空可关闭自动加载",
            placeholder = "https://example.com/epg.xml.gz",
            initial = vm.settings.epgUrl,
            confirmText = "保存",
            onDismiss = { editEpgUrl = false },
            onConfirm = { value ->
                editEpgUrl = false
                vm.updateSettings(vm.settings.copy(epgUrl = value.trim()))
            }
        )
    }
    if (editLogoProvider) {
        SingleInputDialog(
            title = "台标源地址",
            subtitle = "URL 模板，支持 {name}、{name|uppercase}、{name|lowercase} 占位符；留空恢复默认（个人 GitHub 仓库，Gitee 与上游自动备用）。异常地址会被忽略并回退到台名首字占位。",
            placeholder = LogoResolver.DEFAULT_PROVIDER,
            initial = vm.settings.logoProvider,
            confirmText = "保存",
            onDismiss = { editLogoProvider = false },
            onConfirm = { value ->
                editLogoProvider = false
                vm.updateSettings(
                    vm.settings.copy(logoProvider = value.trim().ifBlank { LogoResolver.DEFAULT_PROVIDER })
                )
            }
        )
    }
}

@Composable
private fun SourcesCategory(
    vm: AppViewModel,
    onOpenSources: () -> Unit,
    onChoice: (ChoiceSpec) -> Unit,
    onEditEpg: () -> Unit
) {
    val s = vm.settings
    SectionTitle("订阅源")
    ActionRow(
        title = "订阅源",
        desc = "添加或切换直播源，频道都从这里来",
        valueText = "${vm.subscriptions.size} 个 · 正在用：${vm.activeSubscription?.name ?: "无"}",
        onClick = onOpenSources
    )
    ChoiceRow(
        title = "订阅源多久更新一次",
        desc = "超过这个时间，下次打开应用时重新下载",
        valueText = when (s.refreshHours) {
            6 -> "6 h"
            24 -> "24 h"
            else -> "1 h"
        },
        onClick = {
            onChoice(
                ChoiceSpec(
                    title = "订阅源多久更新一次",
                    current = "${
                        when (s.refreshHours) {
                            6 -> "6 h"; 24 -> "24 h"; else -> "1 h"
                        }
                    }",
                    options = listOf("1" to "1 h", "6" to "6 h", "24" to "24 h"),
                    onSelect = { v -> vm.updateSettings(vm.settings.copy(refreshHours = v.toIntOrNull() ?: 1)) }
                )
            )
        }
    )
    SectionTitle("节目单")
    SwitchRow(
        title = "显示节目单",
        desc = "在频道旁显示正在播和接下来播的节目",
        checked = s.showEpg,
        onToggle = { vm.updateSettings(vm.settings.copy(showEpg = it)) }
    )
    ActionRow(
        title = "节目单地址",
        desc = "XMLTV 格式的 EPG 地址，保存后自动加载",
        valueText = if (s.epgUrl.isBlank()) "未设置" else s.epgUrl,
        onClick = onEditEpg
    )
    ActionRow(
        title = if (vm.epgLoading) "正在加载节目单…" else "刷新节目单",
        desc = "立即重新拉取节目单（${vm.epg.size} 个频道有节目数据）",
        valueText = if (vm.epgLoading) "加载中" else "立即刷新",
        onClick = { vm.refreshEpg() }
    )
}

@Composable
private fun PlayCategory(vm: AppViewModel, onChoice: (ChoiceSpec) -> Unit) {
    val s = vm.settings
    SectionTitle("播放")
    ChoiceRow(
        title = "播放内核",
        desc = "播不了或卡顿时，换一个内核试试（默认自动降级）",
        valueText = when (s.playerCore) {
            "MEDIA3" -> "仅 Media3"
            "IJK" -> "仅 IJK"
            else -> "自动（Media3 → IJK）"
        },
        onClick = {
            onChoice(
                ChoiceSpec(
                    title = "播放内核",
                    current = s.playerCore,
                    options = listOf("AUTO" to "自动（Media3 → IJK）", "MEDIA3" to "仅 Media3", "IJK" to "仅 IJK"),
                    onSelect = { v -> vm.updateSettings(vm.settings.copy(playerCore = v)) }
                )
            )
        }
    )
    ChoiceRow(
        title = "画面比例",
        desc = "画面被拉变形或有黑边时调整",
        valueText = when (s.aspectRatio) {
            "FILL" -> "全屏拉伸"
            "ZOOM" -> "裁剪铺满"
            "FIX_4_3" -> "4 : 3"
            "FIX_16_9" -> "16 : 9"
            else -> "原始比例"
        },
        onClick = {
            onChoice(
                ChoiceSpec(
                    title = "画面比例",
                    current = s.aspectRatio,
                    options = listOf(
                        "FIT" to "原始比例（保持比例）",
                        "FILL" to "全屏拉伸",
                        "ZOOM" to "裁剪（铺满并裁边）",
                        "FIX_4_3" to "4 : 3",
                        "FIX_16_9" to "16 : 9"
                    ),
                    onSelect = { v -> vm.updateSettings(vm.settings.copy(aspectRatio = v)) }
                )
            )
        }
    )
    SwitchRow(
        title = "换台时先黑屏",
        desc = "新画面出来前不显示上一个台的残影",
        checked = s.blackBeforeSwitch,
        onToggle = { vm.updateSettings(vm.settings.copy(blackBeforeSwitch = it)) }
    )
    SliderRow(
        title = "播放器音量",
        desc = "独立于系统音量，只影响本应用的播放声音（聚焦后左右键调节）",
        value = s.playerVolume,
        onChange = { v -> vm.updateSettings(vm.settings.copy(playerVolume = v, muted = if (v > 0f) false else vm.settings.muted)) }
    )
    SwitchRow(
        title = "静音",
        desc = "临时静音，不改变上面的音量数值",
        checked = s.muted,
        onToggle = { vm.updateSettings(vm.settings.copy(muted = it)) }
    )
}

@Composable
private fun ChannelsCategory(
    vm: AppViewModel,
    onChoice: (ChoiceSpec) -> Unit,
    onEditLogoProvider: () -> Unit
) {
    val s = vm.settings
    SectionTitle("选台与频道列表")
    SwitchRow(
        title = "显示订阅源列表",
        desc = "首页顶部显示当前订阅源，点击可快速切换",
        checked = s.showSourceList,
        onToggle = { vm.updateSettings(vm.settings.copy(showSourceList = it)) }
    )
    SwitchRow(
        title = "显示频道详情",
        desc = "在选台抽屉顶部显示当前频道与节目信息卡",
        checked = s.showChannelDetail,
        onToggle = { vm.updateSettings(vm.settings.copy(showChannelDetail = it)) }
    )
    SwitchRow(
        title = "节目单一直展开",
        desc = "选台时始终展开节目单信息，不自动收起",
        checked = s.epgAlwaysExpanded,
        onToggle = { vm.updateSettings(vm.settings.copy(epgAlwaysExpanded = it)) }
    )
    SwitchRow(
        title = "频道号和台标一起显示",
        desc = "在频道卡片和台标区同时显示频道号",
        checked = s.showNumberWithLogo,
        onToggle = { vm.updateSettings(vm.settings.copy(showNumberWithLogo = it)) }
    )
    ChoiceRow(
        title = "选台界面样式",
        desc = "选台抽屉中的频道列表密度",
        valueText = if (s.channelUiStyle == "COMPACT") "紧凑样式" else "经典样式",
        onClick = {
            onChoice(
                ChoiceSpec(
                    title = "选台界面样式",
                    current = s.channelUiStyle,
                    options = listOf("CLASSIC" to "经典样式", "COMPACT" to "紧凑样式"),
                    onSelect = { v -> vm.updateSettings(vm.settings.copy(channelUiStyle = v)) }
                )
            )
        }
    )
    SectionTitle("台标")
    SwitchRow(
        title = "显示台标",
        desc = "关闭后只显示台名首字占位色块，不加载网络图片",
        checked = s.showChannelLogo,
        onToggle = { vm.updateSettings(vm.settings.copy(showChannelLogo = it)) }
    )
    SwitchRow(
        title = "优先使用标准台标库",
        desc = "用内置别名表把台名归一（含 6000+ 冷门台名）后匹配台标库，失败再用订阅源自带的 tvg-logo",
        checked = s.logoOverride,
        onToggle = { vm.updateSettings(vm.settings.copy(logoOverride = it)) }
    )
    ActionRow(
        title = "台标源地址",
        desc = "支持 {name}、{name|uppercase}、{name|lowercase} 占位符",
        valueText = s.logoProvider,
        onClick = onEditLogoProvider
    )
    ActionRow(
        title = "恢复默认台标源",
        desc = "恢复为个人 GitHub 台标库（Gitee 备用）",
        valueText = "恢复",
        onClick = {
            vm.updateSettings(vm.settings.copy(logoProvider = LogoResolver.DEFAULT_PROVIDER))
            vm.say("已恢复默认台标源")
        }
    )
}

@Composable
private fun LookCategory(vm: AppViewModel, onChoice: (ChoiceSpec) -> Unit) {
    val s = vm.settings
    SectionTitle("外观")
    ChoiceRow(
        title = "深浅模式",
        desc = "浅色还原参考界面，深色适合暗光环境",
        valueText = when (s.themeMode) {
            "DARK" -> "深色"
            "SYSTEM" -> "跟随系统"
            else -> "浅色"
        },
        onClick = {
            onChoice(
                ChoiceSpec(
                    title = "深浅模式",
                    current = s.themeMode,
                    options = listOf("LIGHT" to "浅色", "DARK" to "深色", "SYSTEM" to "跟随系统"),
                    onSelect = { v -> vm.updateSettings(vm.settings.copy(themeMode = v)) }
                )
            )
        }
    )
    ChoiceRow(
        title = "界面大小",
        desc = "整体缩放界面元素，适配不同观看距离",
        valueText = when (s.uiScale) {
            "SMALL" -> "小"
            "LARGE" -> "大"
            else -> "标准"
        },
        onClick = {
            onChoice(
                ChoiceSpec(
                    title = "界面大小",
                    current = s.uiScale,
                    options = listOf("SMALL" to "小", "NORMAL" to "标准", "LARGE" to "大"),
                    onSelect = { v -> vm.updateSettings(vm.settings.copy(uiScale = v)) }
                )
            )
        }
    )
    ChoiceRow(
        title = "打开应用时进入",
        desc = "启动后直接进入首页或上次播放的频道",
        valueText = if (s.startupPage == "LIVE") "直播" else "首页",
        onClick = {
            onChoice(
                ChoiceSpec(
                    title = "打开应用时进入",
                    current = s.startupPage,
                    options = listOf("HOME" to "首页", "LIVE" to "直播"),
                    onSelect = { v -> vm.updateSettings(vm.settings.copy(startupPage = v)) }
                )
            )
        }
    )
    ActionRow(
        title = "语言",
        desc = "界面语言",
        valueText = "简体中文",
        onClick = { vm.say("当前版本仅提供简体中文") }
    )
}

@Composable
private fun ControlCategory(vm: AppViewModel, onChoice: (ChoiceSpec) -> Unit) {
    val s = vm.settings
    val keyOptions = listOf(
        "NEXT_CHANNEL" to "下一频道",
        "PREV_CHANNEL" to "上一频道",
        "NEXT_GROUP" to "下一分组",
        "PREV_GROUP" to "上一分组",
        "NEXT_LINE" to "下一个源",
        "PREV_LINE" to "上一个源",
        "TIME_REWIND" to "时移回看 · 后退15秒",
        "TIME_FORWARD" to "时移回看 · 前进15秒",
        "NONE" to "无操作"
    )
    fun label(v: String) = keyOptions.firstOrNull { it.first == v }?.second ?: "无操作"
    SectionTitle("遥控器按键（播放中）")
    ChoiceRow("上键", "播放时按遥控器上键", label(s.keyUp), onClick = {
        onChoice(ChoiceSpec("上键", s.keyUp, keyOptions) { v -> vm.updateSettings(vm.settings.copy(keyUp = v)) })
    })
    ChoiceRow("下键", "播放时按遥控器下键", label(s.keyDown), onClick = {
        onChoice(ChoiceSpec("下键", s.keyDown, keyOptions) { v -> vm.updateSettings(vm.settings.copy(keyDown = v)) })
    })
    ChoiceRow("左键", "播放时按遥控器左键", label(s.keyLeft), onClick = {
        onChoice(ChoiceSpec("左键", s.keyLeft, keyOptions) { v -> vm.updateSettings(vm.settings.copy(keyLeft = v)) })
    })
    ChoiceRow("右键", "播放时按遥控器右键", label(s.keyRight), onClick = {
        onChoice(ChoiceSpec("右键", s.keyRight, keyOptions) { v -> vm.updateSettings(vm.settings.copy(keyRight = v)) })
    })
    SectionTitle("换台规则")
    SwitchRow(
        title = "跨分组换台",
        desc = "关闭后只在当前分组里换台",
        checked = s.crossGroupSwitch,
        onToggle = { vm.updateSettings(vm.settings.copy(crossGroupSwitch = it)) }
    )
    SwitchRow(
        title = "到头后从另一端继续",
        desc = "在最后一个台再往下，回到第一个",
        checked = s.wrapAround,
        onToggle = { vm.updateSettings(vm.settings.copy(wrapAround = it)) }
    )
}

// ---------------- 订阅源管理 ----------------

@Composable
private fun SourceManagerScreen(vm: AppViewModel, onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    BackHandler { onBack() }
    var actionTarget by remember { mutableStateOf<Subscription?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    val addFocus = remember { FocusRequester() }
    LaunchedEffect(vm.subscriptions.size) {
        if (vm.subscriptions.isEmpty()) addFocus.requestFocusWhenReady(attempts = 30)
    }
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvPill("← 返回", onClick = onBack)
            Text("设置 / 订阅源与节目单 / 订阅源", fontSize = 14.sp, color = colors.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            if (vm.loading) {
                Text("正在刷新…", fontSize = 12.sp, color = colors.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("订阅源", fontSize = 22.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
            Spacer(Modifier.weight(1f))
            TvPill(
                "＋ 添加订阅源",
                onClick = { showAdd = true },
                primary = true,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        if (vm.subscriptions.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("还没有订阅源，点击右上角「添加订阅源」", fontSize = 15.sp, color = colors.onSurfaceVariant)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(vm.subscriptions, key = { _, s -> s.id }) { _, sub ->
                    val active = sub.id == vm.activeSubId
                    TvCard(
                        modifier = Modifier.fillMaxWidth(),
                        selected = active,
                        onClick = { actionTarget = sub },
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(sub.name, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
                                Spacer(Modifier.width(8.dp))
                                if (active) Badge("正在使用")
                                Spacer(Modifier.weight(1f))
                                Text(
                                    when {
                                        sub.url.startsWith("file://") -> "本地文件"
                                        sub.url.startsWith("https") -> "HTTPS"
                                        else -> "HTTP"
                                    },
                                    fontSize = 12.sp,
                                    color = colors.primary
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(sub.url, fontSize = 12.sp, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "分组：${sub.groupCount} · 频道：${sub.channelCount} · 更新：${
                                    if (sub.lastUpdated > 0) java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(sub.lastUpdated)) else "尚未更新"
                                }",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    actionTarget?.let { sub ->
        SourceActionDialog(
            vm = vm,
            sub = sub,
            onDismiss = { actionTarget = null },
            onDeleted = { actionTarget = null }
        )
    }
    if (showAdd) {
        AddSourceDialog(
            vm = vm,
            onDismiss = { showAdd = false },
            onConfirm = { name, url ->
                showAdd = false
                vm.addSubscription(name, url)
            }
        )
    }
}

@Composable
private fun SourceActionDialog(vm: AppViewModel, sub: Subscription, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var confirmingDelete by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        val dialogView = LocalView.current
        val initialFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            initialFocus.requestFocusWhenReady(attempts = 30, view = dialogView)
        }
        Column(
            modifier = Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(20.dp)
        ) {
            Text(sub.name, fontSize = 18.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            Spacer(Modifier.height(3.dp))
            Text(
                "分组 ${sub.groupCount} · 频道 ${sub.channelCount} 个",
                fontSize = 12.sp,
                color = colors.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                if (sub.id != vm.activeSubId) {
                    TvPill("设为当前并刷新", onClick = {
                        vm.setActiveSubscription(sub.id)
                        vm.refreshActive(true)
                        onDismiss()
                    }, primary = true, modifier = Modifier.fillMaxWidth().focusRequester(initialFocus))
                }
                TvPill("刷新此源", onClick = {
                    if (sub.id != vm.activeSubId) vm.setActiveSubscription(sub.id)
                    vm.refreshActive(true)
                    onDismiss()
                }, modifier = Modifier.fillMaxWidth().then(if (sub.id == vm.activeSubId) Modifier.focusRequester(initialFocus) else Modifier))
                TvPill(
                    if (confirmingDelete) "再点一次确认删除" else "删除订阅源",
                    onClick = {
                        if (!confirmingDelete) {
                            confirmingDelete = true
                        } else {
                            vm.removeSubscription(sub.id)
                            onDeleted()
                            vm.say("已删除「${sub.name}」")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                TvPill("返回", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

// ---------------- 通用设置组件 ----------------

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp, start = 2.dp)
    )
}

@Composable
private fun SettingsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onPreviewKey: ((KeyEvent) -> Boolean)? = null,
    content: @Composable RowScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(14.dp)
    var m = modifier
        .fillMaxWidth()
        .clip(shape)
        .background(if (focused) colors.surface else Color.Transparent)
        .border(
            width = if (focused) 2.dp else 0.5.dp,
            color = if (focused) colors.primary else colors.outlineVariant,
            shape = shape
        )
        .onFocusChanged { focused = it.isFocused }
    if (onPreviewKey != null) m = m.onPreviewKeyEvent(onPreviewKey)
    m = if (onClick != null) {
        m.clickable(interactionSource = interaction, indication = null, onClick = onClick)
    } else {
        m.focusable()
    }
    Row(
        modifier = m.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun RowTexts(title: String, desc: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier) {
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
        if (desc.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(desc, fontSize = 12.sp, color = colors.onSurfaceVariant, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun SwitchRow(title: String, desc: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    SettingsCard(onClick = { onToggle(!checked) }) {
        RowTexts(title, desc, Modifier.weight(1f))
        Spacer(Modifier.width(14.dp))
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(50))
                .background(if (checked) colors.primary else colors.outlineVariant)
                .padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .width(18.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (checked) colors.onPrimary else colors.surface)
            )
        }
    }
}

@Composable
private fun ChoiceRow(title: String, desc: String, valueText: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    SettingsCard(onClick = onClick) {
        RowTexts(title, desc, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(colors.primaryContainer.copy(alpha = 0.55f))
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                valueText,
                fontSize = 13.sp,
                color = colors.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ActionRow(title: String, desc: String, valueText: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    SettingsCard(onClick = onClick) {
        RowTexts(title, desc, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(
            valueText,
            fontSize = 13.sp,
            color = colors.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(220.dp)
        )
    }
}

@Composable
private fun SliderRow(title: String, desc: String, value: Float, onChange: (Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    SettingsCard(onPreviewKey = { e ->
        if (e.type != KeyEventType.KeyDown) return@SettingsCard false
        when (e.key) {
            Key.DirectionLeft -> {
                onChange(((value - 0.1f) * 10).toInt().coerceAtLeast(0) / 10f)
                true
            }
            Key.DirectionRight -> {
                onChange(((value + 0.1f) * 10).toInt().coerceAtMost(10) / 10f)
                true
            }
            else -> false
        }
    }) {
        RowTexts(title, desc, Modifier.weight(1f))
        Spacer(Modifier.width(14.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text("${(value * 100).toInt()}%", fontSize = 13.sp, color = colors.primary)
            Spacer(Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .width(150.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(colors.outlineVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(value.coerceIn(0f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(colors.primary)
                )
            }
        }
    }
}

@Composable
private fun SettingsNavItem(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(shape)
            .background(
                when {
                    selected -> colors.primary
                    focused -> colors.primaryContainer
                    else -> Color.Transparent
                }
            )
            .border(
                width = if (focused) 2.dp else 0.dp,
                // 选中项是蓝底：聚焦时用 onSurface 深/浅对比边（浅色主题深边、深色主题浅边），
                // 未选中用主色边，保证选中与未选中状态下焦点位置都清晰可见
                color = when {
                    !focused -> Color.Transparent
                    selected -> colors.onSurface
                    else -> colors.primary
                },
                shape = shape
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = text,
            color = when {
                selected -> colors.onPrimary
                focused -> colors.onPrimaryContainer
                else -> colors.onSurfaceVariant
            },
            fontSize = 14.sp,
            fontWeight = if (selected || focused) FontWeight.Medium else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
private fun ChoiceDialog(
    title: String,
    current: String,
    options: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss) {
        val dialogView = LocalView.current
        // Dialog 是独立窗口/组合，FocusRequester 必须在 Dialog 组合内创建才能绑定到弹窗内节点
        val firstFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            firstFocus.requestFocusWhenReady(attempts = 30, view = dialogView)
        }
        Column(
            modifier = Modifier
                .width(430.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(20.dp)
        ) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEachIndexed { index, (value, label) ->
                    TvCard(
                        modifier = (if (index == 0) Modifier.focusRequester(firstFocus) else Modifier).fillMaxWidth(),
                        selected = value == current,
                        onClick = { onSelect(value) },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                label,
                                fontSize = 14.sp,
                                color = if (value == current) colors.primary else colors.onSurface,
                                fontWeight = if (value == current) FontWeight.Medium else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (value == current) Text("✓", color = colors.primary, fontSize = 15.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            TvPill("取消", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}

private val URL_SHORTCUTS = listOf("https://", "http://", ".txt", ".m3u", ".m3u8")

@Composable
private fun AddSourceDialog(
    vm: AppViewModel,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var name by remember { mutableStateOf("") }
    // 用 TextFieldValue 保存光标位置：快捷输入键追加文本后光标停在末尾，继续输入不会插到前缀前面
    var urlField by remember { mutableStateOf(TextFieldValue("")) }
    var inputError by remember { mutableStateOf<String?>(null) }
    var qrMode by remember { mutableStateOf(false) }
    fun appendUrlToken(token: String) {
        val text = urlField.text + token
        urlField = TextFieldValue(text, selection = androidx.compose.ui.text.TextRange(text.length))
    }
    fun submit() {
        val cleanUrl = urlField.text.trim()
        if (cleanUrl.isBlank()) {
            inputError = "请填写直播源链接"
            return
        }
        if (!cleanUrl.startsWith("http://", ignoreCase = true) && !cleanUrl.startsWith("https://", ignoreCase = true)) {
            inputError = "链接需以 http:// 或 https:// 开头"
            return
        }
        inputError = null
        onConfirm(name.trim().ifBlank { "我的直播源" }, cleanUrl)
    }
    val kb = LocalSoftwareKeyboardController.current
    Dialog(onDismissRequest = onDismiss) {
        val dialogView = LocalView.current
        val nameFocus = remember { FocusRequester() }
        val urlFocus = remember { FocusRequester() }
        val qrFocus = remember { FocusRequester() }
        val firstChipFocus = remember { FocusRequester() }
        val cancelFocus = remember { FocusRequester() }
        val qrBackFocus = remember { FocusRequester() }
        var qrShown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            nameFocus.requestFocusWhenReady(attempts = 30, view = dialogView)
            runCatching { kb?.show() }
        }
        LaunchedEffect(qrMode) {
            if (qrMode) {
                qrShown = true
                runCatching { kb?.hide() }
                qrBackFocus.requestFocusWhenReady(attempts = 30, view = dialogView)
            } else if (qrShown) {
                nameFocus.requestFocusWhenReady(attempts = 30, view = dialogView)
                runCatching { kb?.show() }
            }
        }
        Column(
            modifier = Modifier
                .width(560.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(22.dp)
        ) {
            if (qrMode) {
                QrAddSourcePanel(
                    vm = vm,
                    backFocus = qrBackFocus,
                    onBackManual = { qrMode = false },
                    onCancel = onDismiss,
                    onPushed = { sub ->
                        vm.say("已添加「${sub.name}」")
                        onDismiss()
                    }
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("添加订阅源", fontSize = 19.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
                    Spacer(Modifier.weight(1f))
                    TvPill(
                        "手机扫码添加",
                        onClick = { qrMode = true },
                        modifier = Modifier
                            .focusRequester(qrFocus)
                            .focusProperties { down = nameFocus },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text("填写 M3U / M3U8 / TXT 等播放列表地址（支持 http/https）", fontSize = 12.sp, color = colors.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                FieldLabel("名称")
                InputField(
                    value = name,
                    onValueChange = { name = it; inputError = null },
                    placeholder = "例如：我的直播源",
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { e ->
                            if (e.type == KeyEventType.KeyDown) {
                                when (e.key) {
                                    Key.DirectionDown -> {
                                        // 遥控器下移直达快捷输入键（不经过链接输入框，避免系统输入法自动弹出挡住按钮）
                                        firstChipFocus.requestFocus()
                                        true
                                    }
                                    Key.DirectionUp -> {
                                        qrFocus.requestFocus()
                                        true
                                    }
                                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                        runCatching { kb?.show() }
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
                        .focusRequester(nameFocus),
                    imeAction = ImeAction.Next,
                    showKeyboardOnFocus = false
                )
                Spacer(Modifier.height(12.dp))
                FieldLabel("链接")
                UrlInputField(
                    value = urlField,
                    onValueChange = { urlField = it; inputError = null },
                    placeholder = "https://example.com/playlist.txt",
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { e ->
                            if (e.type == KeyEventType.KeyDown) {
                                when (e.key) {
                                    Key.DirectionDown -> {
                                        firstChipFocus.requestFocus()
                                        true
                                    }
                                    Key.DirectionUp -> {
                                        nameFocus.requestFocus()
                                        true
                                    }
                                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                        runCatching { kb?.show() }
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
                        .focusRequester(urlFocus),
                    imeAction = ImeAction.Done,
                    onDone = { submit() },
                    showKeyboardOnFocus = false
                )
                Spacer(Modifier.height(8.dp))
                // 快捷输入键：点击把文本直接追加到链接输入框，方便电视遥控器 / 手机输入
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    URL_SHORTCUTS.forEachIndexed { index, token ->
                        TvPill(
                            text = token,
                            onClick = {
                                appendUrlToken(token)
                                inputError = null
                            },
                            modifier = Modifier
                                .then(if (index == 0) Modifier.focusRequester(firstChipFocus) else Modifier)
                                .focusProperties {
                                    up = urlFocus
                                    down = cancelFocus
                                },
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp)
                        )
                    }
                }
                inputError?.let { err ->
                    Spacer(Modifier.height(8.dp))
                    Text(err, fontSize = 12.sp, color = colors.error)
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvPill(
                        "取消",
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(cancelFocus)
                            .focusProperties { up = firstChipFocus },
                    )
                    TvPill(
                        "添加",
                        onClick = { submit() },
                        primary = true,
                        modifier = Modifier.weight(1f).focusProperties { up = firstChipFocus }
                    )
                }
            }
        }
    }
}

/** 添加订阅源弹窗的扫码模式：电视起局域网推送页，手机扫码打开后提交直播源即自动入库 */
@Composable
private fun QrAddSourcePanel(
    vm: AppViewModel,
    backFocus: FocusRequester,
    onBackManual: () -> Unit,
    onCancel: () -> Unit,
    onPushed: (Subscription) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var serverUrl by remember { mutableStateOf<String?>(null) }
    var serverError by remember { mutableStateOf<String?>(null) }
    var visitIp by remember { mutableStateOf<String?>(null) }
    var tlsWarn by remember { mutableStateOf(false) }
    var accepted by remember { mutableStateOf<Subscription?>(null) }
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val server = PushServer(
            onPush = { payload ->
                main.post {
                    val sub = vm.addPushedSubscription(payload.name, payload.url, payload.content)
                    if (sub != null) {
                        accepted = sub
                        onPushed(sub)
                    }
                }
            },
            onVisit = { ip -> main.post { visitIp = ip } },
            onTls = { main.post { tlsWarn = true } }
        )
        try {
            val port = server.start()
            val ip = PushServer.findLanIp()
            serverUrl = "http://${ip ?: "127.0.0.1"}:$port"
        } catch (t: Throwable) {
            serverError = t.message ?: "无法启动局域网服务"
        }
        onDispose {
            main.removeCallbacksAndMessages(null)
            server.stop()
        }
    }
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "手机扫码添加订阅源",
            fontSize = 19.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "手机与电视连接同一 Wi-Fi，扫码打开后台页面，填写直播源地址或上传文件，推送后自动入库并设为当前源",
            fontSize = 12.sp,
            color = colors.onSurfaceVariant,
            lineHeight = 18.sp,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        val url = serverUrl
        if (url != null) {
            Box(
                modifier = Modifier
                    .size(196.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                QrCodeView(content = url, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(8.dp))
            Text(
                url,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        } else if (serverError != null) {
            Text("局域网服务启动失败", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = colors.error)
            Spacer(Modifier.height(4.dp))
            Text(serverError ?: "", fontSize = 12.sp, color = colors.onSurfaceVariant)
        } else {
            CircularProgressIndicator(color = colors.primary, strokeWidth = 3.dp, modifier = Modifier.size(26.dp))
            Spacer(Modifier.height(8.dp))
            Text("正在启动局域网服务…", fontSize = 13.sp, color = colors.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                accepted != null -> "已入库：${accepted?.name}"
                visitIp != null -> "已检测到手机访问（$visitIp），等待在手机上提交…"
                else -> "等待手机扫码提交…"
            },
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (visitIp != null) colors.primary else colors.onSurfaceVariant
        )
        if (tlsWarn) {
            Spacer(Modifier.height(6.dp))
            Text(
                "检测到手机用 https:// 访问，请在手机浏览器手动输入上方 http:// 地址",
                fontSize = 12.sp,
                color = colors.error,
                lineHeight = 17.sp
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvPill(
                "返回手动输入",
                onClick = onBackManual,
                modifier = Modifier.weight(1f).focusRequester(backFocus)
            )
            TvPill("取消", onClick = onCancel, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SingleInputDialog(
    title: String,
    subtitle: String,
    placeholder: String,
    initial: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var value by remember { mutableStateOf(initial) }
    val kb = LocalSoftwareKeyboardController.current
    Dialog(onDismissRequest = onDismiss) {
        val dialogView = LocalView.current
        val fieldFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            fieldFocus.requestFocusWhenReady(attempts = 30, view = dialogView)
            runCatching { kb?.show() }
        }
        Column(
            modifier = Modifier
                .width(600.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surface)
                .padding(22.dp)
        ) {
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, fontSize = 12.sp, color = colors.onSurfaceVariant, lineHeight = 18.sp)
            Spacer(Modifier.height(14.dp))
            InputField(
                value = value,
                onValueChange = { value = it },
                placeholder = placeholder,
                modifier = Modifier.fillMaxWidth().focusRequester(fieldFocus),
                imeAction = ImeAction.Done,
                onDone = { onConfirm(value) }
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvPill("取消", onClick = onDismiss, modifier = Modifier.weight(1f))
                TvPill(confirmText, onClick = { onConfirm(value) }, primary = true, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 5.dp, start = 2.dp)
    )
}

@Composable
private fun InputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Done,
    onDone: (() -> Unit)? = null,
    showKeyboardOnFocus: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        singleLine = true,
        textStyle = TextStyle(color = colors.onSurface, fontSize = 14.sp),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = imeAction, showKeyboardOnFocus = showKeyboardOnFocus),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) {
                    Text(placeholder, fontSize = 14.sp, color = colors.onSurfaceVariant, maxLines = 1)
                }
                inner()
            }
        }
    )
}

/** 与 InputField 样式一致，但用 TextFieldValue 控制光标位置（快捷输入键追加后光标保持在末尾） */
@Composable
private fun UrlInputField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Done,
    onDone: (() -> Unit)? = null,
    showKeyboardOnFocus: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        singleLine = true,
        textStyle = TextStyle(color = colors.onSurface, fontSize = 14.sp),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = imeAction, showKeyboardOnFocus = showKeyboardOnFocus),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.text.isEmpty()) {
                    Text(placeholder, fontSize = 14.sp, color = colors.onSurfaceVariant, maxLines = 1)
                }
                inner()
            }
        }
    )
}
