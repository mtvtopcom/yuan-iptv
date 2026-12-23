package com.hongtv.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun DisclaimerScreen(onAccept: () -> Unit, onExit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val agreeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        agreeFocus.requestFocusWhenReady()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(horizontal = 70.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("使用须知", fontSize = 26.sp, fontWeight = FontWeight.Medium, color = colors.onBackground)
        Spacer(Modifier.height(24.dp))
        Column(modifier = Modifier.width(660.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "欢迎使用源直播TV，请在使用前仔细阅读以下内容：",
                fontSize = 14.sp,
                color = colors.onSurface,
                fontWeight = FontWeight.Medium
            )
            val lines = listOf(
                "1. 本软件仅供学习交流使用，禁止用于任何商业用途，您不得二次编辑和修改本软件。",
                "2. 本软件不提供任何直播内容，所有直播内容均来自网络。",
                "3. 本软件完全基于您个人意愿使用，您应该对自己的使用行为和所有结果承担全部责任。",
                "4. 如果本软件存在侵犯您的合法权益的情况，请及时与作者联系，作者将会及时删除有关内容。"
            )
            lines.forEach { line ->
                Text(line, fontSize = 13.sp, color = colors.onSurfaceVariant, lineHeight = 22.sp)
            }
            Text(
                "如您继续使用本软件即代表您已完全理解并同意上述内容。",
                fontSize = 13.sp,
                color = colors.onSurface,
                lineHeight = 22.sp
            )
        }
        Spacer(Modifier.height(34.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TvPill(
                text = "已阅读并同意",
                onClick = onAccept,
                primary = true,
                modifier = Modifier.focusRequester(agreeFocus),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 26.dp, vertical = 12.dp)
            )
            TvPill(
                text = "退出应用",
                onClick = onExit,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 26.dp, vertical = 12.dp)
            )
        }
    }
}
