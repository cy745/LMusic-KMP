package com.lalilu.probe

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.compose.sdl.nativeComposeWindow
import com.lalilu.probe.resources.Res
import com.lalilu.probe.resources.arrows_arrow_down_box_fill
import com.lalilu.probe.resources.arrows_arrow_left_line
import com.lalilu.probe.resources.media_music_2_line
import com.lalilu.probe.resources.media_play_fill
import com.lalilu.probe.resources.system_settings_3_line
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private val Bg = Color(0xFF141414)
private val Panel = Color(0xFF1C1C1C)
private val Accent = Color(0xFF1C6E70)
private val TextMain = Color(0xFFEDEDED)
private val TextDim = Color(0xFF9A9A9A)

/**
 * 探针窗口：照着主工程首页的结构搭一个最小版。
 * 目的不是还原界面，而是让 native 侧跑起同等量级的布局 / 文本 / Skia 绘制，
 * 好和 JVM 版的启动耗时、内存做对比。
 */
fun main() {
    // SQLDelight 冒烟测试：验证 native-driver 的 mingwX64 制品能真的跑起来
    println("[sqldelight] " + runDatabaseSmokeTest())
    runProbeWindow()
}

private fun runProbeWindow() = nativeComposeWindow(title = "LMusic · native probe", width = 1920, height = 1080) {
    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel)) {
        Surface(modifier = Modifier.fillMaxSize(), color = Bg) {
            Row(Modifier.fillMaxSize()) {
                Sidebar()
                Content()
            }
        }
    }
}

@Composable
private fun Sidebar() {
    Column(
        modifier = Modifier
            .width(240.dp)
            .fillMaxHeight()
            .background(Panel)
            .padding(horizontal = 16.dp, vertical = 24.dp)
    ) {
        SectionLabel("Discover")
        NavItem("首页", Res.drawable.arrows_arrow_left_line, selected = true)
        NavItem("专辑", Res.drawable.media_music_2_line)
        NavItem("歌手", Res.drawable.media_play_fill)

        Spacer(Modifier.height(24.dp))
        SectionLabel("Library")
        NavItem("历史记录", Res.drawable.system_settings_3_line)
        NavItem("日志", Res.drawable.arrows_arrow_down_box_fill)
        NavItem("媒体源", Res.drawable.media_music_2_line)
        NavItem("设置", Res.drawable.system_settings_3_line)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = TextDim,
        fontSize = 12.sp,
        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp)
    )
}

@Composable
private fun NavItem(text: String, icon: DrawableResource, selected: Boolean = false) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(if (selected) Accent else Color.Transparent, RoundedCornerShape(22.dp)),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp)
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = if (selected) TextMain else TextDim,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(text, color = if (selected) TextMain else TextDim, fontSize = 15.sp)
        }
    }
}

@Composable
private fun Content() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 40.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        Text(
            "每日推荐",
            color = TextMain,
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold
        )

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(4) { index ->
                CoverCard(index)
            }
        }

        Text(
            "最近添加",
            color = TextMain,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold
        )
        Text("还没有歌曲，添加媒体源后在这里出现", color = TextDim, fontSize = 15.sp)

        Text(
            "最近播放",
            color = TextMain,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.weight(1f))

        // 底部迷你播放条，和主工程一样常驻
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .background(Panel, RoundedCornerShape(12.dp))
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(48.dp).background(Color(0xFF2A2A2A), RoundedCornerShape(8.dp)))
            Spacer(Modifier.width(16.dp))
            Column {
                Text("Unknown", color = TextMain, fontSize = 14.sp)
                Text("Unknown", color = TextDim, fontSize = 12.sp)
            }
            Spacer(Modifier.weight(1f))
            Text("00:00 / 00:00", color = TextDim, fontSize = 12.sp)
        }
    }
}

@Composable
private fun CoverCard(index: Int) {
    Column {
        Box(
            Modifier
                .size(160.dp)
                .background(Color(0xFF222222), RoundedCornerShape(8.dp))
        ) {
            Text(
                text = "0${index + 1}",
                color = TextDim,
                fontSize = 28.sp,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        Spacer(Modifier.height(10.dp))
        Text("每日歌单 ${index + 1}", color = TextMain, fontSize = 14.sp)
    }
}
