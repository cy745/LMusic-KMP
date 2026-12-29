package com.lalilu.lmusic.settings

import com.lalilu.animateThemeColor
import com.lalilu.themeBackground
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lalilu.RemixIcon
import com.lalilu.common.settings.SettingsGroup
import com.lalilu.common.settings.settingsGroup
import com.lalilu.component.scrollbar.ScrollbarLazyColumn
import com.lalilu.extensions.PassThroughHelper
import com.lalilu.krouter.annotation.Destination
import com.lalilu.navigation.*
import org.koin.core.annotation.Factory
import org.koin.core.annotation.Named

internal const val REPOSITORY = "https://github.com/cy745/LMusic-KMP"

internal enum class UpdateStep(
    val heading: String, val detail: String, val action: String?
) {
    Idle("检查更新", "获取最新发布版本", "检查更新"),
    Checking("正在检查更新", "正在获取最新发布信息", null),
    Offered("发现新版本", "包含适用于此设备的更新", "下载更新"),
    OtherPlatforms("其他平台有更新", "此设备无需更新", "再次检查"),
    Preparing("正在下载更新", "正在下载新版本", "取消下载"),
    Cancelled("已取消下载", "未安装新版本，可以继续使用当前版本", "重新下载"),
    Verified("更新已就绪", "下载完成，安装时将重启播放器，歌单会保留", "安装并重启"),
    PackageReady("更新已就绪", "请在系统安装界面确认更新", "安装更新"),
    OpenFailed("无法打开安装包", "已保留下载的安装包，可重新打开或手动安装", "重新打开"),
    InstallPermission("需要安装权限", "请允许 LMusic 安装应用，返回后点击安装更新", "安装更新"),
    OpeningInstaller("正在打开安装包", "请按系统提示完成安装", null),
    Installing("正在安装更新", "播放器即将重启，完成后会显示新版本", null),
    Current("已是最新版本", "当前已是最新发布版本", "再次检查"),
    Done("已更新到新版本", "新版本已安装，可以继续使用播放器", "检查更新"),
    Blocked("已跳过异常版本", "此版本无法安装，请前往 GitHub 查看后续版本", "再次检查"),
    CheckFailed("检查更新失败", "无法获取发布信息，请检查网络后重试", "重试"),
    Failed("更新未完成", "下载或安装没有完成，已保留当前版本，请重试", "重试");

    val busy get() = action == null || this == Preparing
    val error get() = this == Failed || this == CheckFailed || this == OpenFailed
    val canOpenPackage get() = this == PackageReady || this == OpenFailed
    val canDownload get() = this == Offered || this == Cancelled || this == Failed
}

internal enum class UpdateIntent { Primary, Recheck, GitHub }

internal fun releaseStep(installed: Int, release: AppRelease, blocked: (Int) -> Boolean): UpdateStep = when {
    release.build <= installed -> UpdateStep.Current
    release.lastAffectedBuild <= installed -> UpdateStep.OtherPlatforms
    blocked(release.build) -> UpdateStep.Blocked
    else -> UpdateStep.Offered
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    if (bytes < 1048576) return "${bytes / 1024} KB"
    val n = bytes * 10 / 1048576
    return "${n / 10}.${n % 10} MB"
}

private fun formatDate(date: String): String {
    val (year, month, day) = date.split("-").map { it.toInt() }
    return "$year 年 $month 月 $day 日"
}

internal fun displayedRelease(step: UpdateStep, installed: AppRelease?, candidate: AppRelease?): AppRelease? =
    when (step) {
        UpdateStep.OtherPlatforms, UpdateStep.Offered, UpdateStep.Preparing, UpdateStep.Cancelled, UpdateStep.Verified,
        UpdateStep.PackageReady, UpdateStep.OpenFailed, UpdateStep.InstallPermission,
        UpdateStep.OpeningInstaller, UpdateStep.Installing, UpdateStep.Failed ->
            candidate?.takeIf { it.build > (installed?.build ?: 0) } ?: installed
        else -> installed
    }

// Animations are keyed by the release object itself, not only by its version number.
private fun releaseKey(release: AppRelease?): Any? = release ?: "no-release"

// The window owns the operation. Navigating away must not discard a verified download.
internal object UpdateUi {
    var installed by mutableStateOf<AppRelease?>(null)
    var candidate by mutableStateOf<AppRelease?>(null)
    var step by mutableStateOf(UpdateStep.Idle)
    var percent by mutableIntStateOf(0)
    var next by mutableStateOf<((UpdateIntent) -> Unit)?>(null)
    var source by mutableStateOf("")
    var cancel by mutableStateOf<(() -> Unit)?>(null)
}

@Factory
@Named("settings_player_update")
fun provideUpdateSettings(): SettingsGroup = settingsGroup(
    key = "player_update",
    order = 4,
    title = { if (UpdateUi.installed != null) "应用更新" else null },
) {
    if (UpdateUi.installed != null) click(
        key = "player_update.check",
        title = { "检查更新" },
        summary = {
            UpdateUi.candidate?.let {
                if (UpdateUi.step == UpdateStep.OtherPlatforms) "其他平台有更新 · ${it.version}"
                else "发现新版本 ${it.version}"
            } ?: "LMusic · ${UpdateUi.installed?.version}"
        },
        onClick = { AppRouter.route("/settings/update").jump() },
    )
}

@Destination("/settings/update")
data object UpdateSettingsScreen : Screen, ScreenInfoFactory {
    @Composable
    override fun provideScreenInfo() = remember {
        ScreenInfo(title = { "检查更新" }, icon = RemixIcon.System.refreshLine)
    }

    @Composable
    override fun Content() {
        val colors = MaterialTheme.colorScheme
        val bars = WindowInsets.navigationBars.asPaddingValues()
        val bottom = PassThroughHelper.getValue("SmartBarHeight", default = { bars.calculateBottomPadding() })
        BoxWithConstraints(Modifier.fillMaxSize().themeBackground(colors.background)) {
            val short = maxHeight < 665.dp
            val narrow = maxWidth < 550.dp
            val gutter = if (narrow) 16.dp else 24.dp
            val top = when {
                short -> 32.dp
                narrow -> 36.dp
                maxHeight > 800.dp -> 56.dp
                else -> 48.dp
            }
            val limit = if (maxHeight >= 850.dp && maxWidth >= 1200.dp) 648.dp else 576.dp
            ScrollbarLazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(gutter, top, gutter, bottom() + 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    val step = UpdateUi.step
                    val installed = UpdateUi.installed
                    val offered = UpdateUi.candidate
                    val shown = displayedRelease(step, installed, offered)
                    val available = step != UpdateStep.Checking && step != UpdateStep.Installing && step != UpdateStep.OpeningInstaller &&
                        UpdateUi.next != null
                    val cancelling = step == UpdateStep.Preparing && UpdateUi.cancel != null
                    Column(Modifier.widthIn(max = limit).fillMaxWidth()) {
                        UpdateHeader(step)
                        Spacer(Modifier.height(if (short) 20.dp else 32.dp))
                        ReleaseCard(step, installed, shown, available, cancelling)
                        if ((step.canDownload || step.canOpenPackage || step == UpdateStep.InstallPermission) && available) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { UpdateUi.next?.invoke(UpdateIntent.Recheck) }) { Text("再次检查") }
                                if (step.canDownload && shown?.cloudflare != null) {
                                    TextButton(onClick = { UpdateUi.next?.invoke(UpdateIntent.GitHub) }) {
                                        Text("通过 GitHub 下载")
                                    }
                                }
                            }
                        }
                        AnimatedContent(shown, contentKey = ::releaseKey, transitionSpec = {
                            (fadeIn(tween(270, 75)) + slideInVertically(tween(320, 65)) { it / 24 })
                                .togetherWith(fadeOut(tween(90)))
                        }) { release -> ReleaseNotes(release, narrow, short) }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateHeader(step: UpdateStep) {
    val colors = MaterialTheme.colorScheme
    val lastUpdate = remember { selectionTime() }
    var linkFailed by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(step, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            transitionSpec = {
                (fadeIn(tween(220)) + slideInVertically(tween(300)) { it / 4 })
                    .togetherWith(fadeOut(tween(90)))
            }) {
            Text(it.heading, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Black,
                color = if (it.error) colors.error else colors.onBackground)
        }
        Spacer(Modifier.width(8.dp))
        FilledTonalButton(onClick = { linkFailed = !openRepository() },
            modifier = Modifier.heightIn(min = 32.dp), contentPadding = PaddingValues(12.dp, 6.dp)) {
            Text("GitHub", fontSize = 12.sp, lineHeight = 16.sp)
            Spacer(Modifier.width(6.dp))
            ActionGlyph(null, Modifier.size(12.dp))
        }
    }
    Crossfade(step, animationSpec = tween(230)) {
        val showTime = it == UpdateStep.Idle || it == UpdateStep.Current || it == UpdateStep.Done
        Text(when {
            showTime && lastUpdate != null -> "上次更新  $lastUpdate"
            it == UpdateStep.Offered && UpdateUi.candidate?.let { r -> r.lastAffectedBuild < r.build } == true ->
                "包含此前未安装的更新，下方仅列出本次发布的变化"
            it == UpdateStep.Preparing -> "正在从 ${UpdateUi.source} 下载新版本"
            else -> it.detail
        },
            fontSize = 12.sp, lineHeight = 18.sp, color = colors.onBackground.copy(alpha = .63f))
    }
    if (linkFailed) androidx.compose.foundation.text.selection.SelectionContainer {
        Text(REPOSITORY, fontSize = 12.sp, color = animateThemeColor(colors.primary).value)
    }
}

@Composable
private fun ReleaseCard(
    step: UpdateStep,
    installed: AppRelease?,
    shown: AppRelease?,
    available: Boolean,
    cancelling: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val dark = colors.background.luminance() < .45f
    val background = animateThemeColor(colors.background)
    val foreground = animateThemeColor(colors.onBackground)
    val glow = Color(0xffff8366).copy(alpha = if (dark) .35f else .2f)
    BoxWithConstraints(Modifier.fillMaxWidth().clip(shape)
        .drawBehind {
            drawRect(lerp(background.value, foreground.value, .085f))
            drawRect(Brush.radialGradient(listOf(glow, glow.copy(alpha = 0f)),
                Offset(size.width * .12f, size.height * .48f), size.width * .34f))
            drawRect(Brush.radialGradient(listOf(Color(0x36ef5b79), Color.Transparent),
                Offset(size.width * .62f, 0f), size.width * .34f))
            drawRect(Brush.radialGradient(listOf(glow.copy(alpha = .15f), Color.Transparent),
                Offset(size.width, size.height * 1.6f), size.width * .48f))
        }.border(1.dp, colors.onBackground.copy(alpha = .09f), shape)
        .animateContentSize(tween(260))) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val compact = maxWidth < 510.dp * scale
        val stacked = maxWidth < 342.dp * scale
        val side = when {
            stacked -> 46.dp
            compact -> 50.dp
            else -> 68.dp
        }
        val busy = step.busy
        val pad = if (compact) 16.dp else 24.dp
        Column(Modifier.padding(horizontal = pad, vertical = if (stacked) 16.dp else 0.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = when {
                stacked -> 0.dp
                compact -> 112.dp
                else -> 128.dp
            }), verticalAlignment = Alignment.CenterVertically) {
                UpdateArtwork(side, busy, shown?.build ?: 0)
                Spacer(Modifier.width(if (compact) 12.dp else 18.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Crossfade(shown, animationSpec = tween(230)) { release ->
                        ReleaseTitle(release, installed, compact)
                    }
                }
                if (!stacked) {
                    Spacer(Modifier.width(6.dp))
                    UpdateAction(step, compact, false, available, cancelling)
                }
            }
            if (stacked) {
                Spacer(Modifier.height(14.dp))
                UpdateAction(step, true, true, available, cancelling)
            }
            AnimatedVisibility(step == UpdateStep.Preparing) { PreparationProgress() }
        }
    }
}

@Composable
private fun ReleaseTitle(release: AppRelease?, installed: AppRelease?, compact: Boolean) {
    val colors = MaterialTheme.colorScheme
    val isCandidate = release != null && release.build != installed?.build
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        AnimatedContent(release, contentKey = ::releaseKey, transitionSpec = {
            slideIntoContainer(if ((targetState?.build ?: 0) > (initialState?.build ?: 0)) AnimatedContentTransitionScope.SlideDirection.Up
                else AnimatedContentTransitionScope.SlideDirection.Down, tween(380))
                .togetherWith(fadeOut(tween(140)))
        }) { current ->
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (current == null) {
                    Spacer(Modifier.size(0.dp))
                } else {
                    val applicable = current.lastAffectedBuild > (installed?.build ?: 0)
                    Text(when {
                        !isCandidate -> "LMusic  ·  当前版本"
                        !applicable -> "LMusic  ·  最新发布"
                        else -> "LMusic  ·  可用更新"
                    },
                        fontWeight = FontWeight.SemiBold, fontSize = if (compact) 12.sp else 14.sp,
                        lineHeight = 19.sp, color = colors.onBackground)
                    Text(current.version, fontSize = if (compact) 19.sp else 25.sp,
                        lineHeight = if (compact) 24.sp else 31.sp, fontWeight = FontWeight.Black,
                        color = colors.onBackground)
                    val date = current.date.takeIf { it.isNotBlank() }?.let(::formatDate)
                    val size = current.size.takeIf { it > 0L }?.let { formatSize(it) }
                    if (date != null) Text("$date 发布", fontSize = if (compact) 11.sp else 12.sp,
                        lineHeight = 16.sp, color = colors.onBackground.copy(alpha = .78f))
                    if (size != null && applicable) {
                        Text("安装包 $size", fontSize = if (compact) 11.sp else 12.sp,
                            lineHeight = 16.sp, color = colors.onBackground.copy(alpha = .78f))
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateAction(
    step: UpdateStep,
    compact: Boolean,
    stacked: Boolean,
    available: Boolean,
    cancelling: Boolean,
) {
    val width = if (stacked) Modifier.fillMaxWidth() else Modifier
    AnimatedContent(step, modifier = width, contentAlignment = Alignment.Center, transitionSpec = {
        (fadeIn(tween(180, 90)) + scaleIn(tween(220, 65), .92f))
            .togetherWith(fadeOut(tween(90)))
    }) { state ->
        val cancel = state == UpdateStep.Preparing
        if (state.action == null) {
            CircularProgressIndicator(modifier = Modifier.padding(10.dp).size(20.dp), strokeWidth = 2.dp)
        } else {
            val enabled = if (cancel) cancelling else actionReady(state, available, cancelling)
            Button(
                onClick = {
                    // An outgoing button must never trigger the next stage during a transition.
                    if (state == UpdateUi.step) {
                        if (cancel) UpdateUi.cancel?.invoke() else UpdateUi.next?.invoke(UpdateIntent.Primary)
                    }
                },
                enabled = enabled,
                modifier = width.heightIn(min = if (compact) 32.dp else 40.dp),
                colors = if (cancel) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors(),
                contentPadding = PaddingValues(if (compact) 12.dp else 18.dp, if (compact) 7.dp else 10.dp)
            ) {
                if (!compact && !cancel) {
                    ActionGlyph(state, Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                }
                Text(state.action, fontSize = if (compact) 12.sp else 14.sp, lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

internal fun actionReady(step: UpdateStep, available: Boolean, canCancel: Boolean): Boolean =
    (step == UpdateStep.Preparing && canCancel) ||
        (step != UpdateStep.Preparing && step != UpdateStep.Checking && step != UpdateStep.Installing && step != UpdateStep.OpeningInstaller && available)

@Composable
private fun PreparationProgress() {
    val percent = UpdateUi.percent
    val fraction by animateFloatAsState(percent / 100f, tween(130, easing = LinearEasing))
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.weight(1f).height(4.dp))
        Text("$percent%", modifier = Modifier.padding(start = 10.dp), color = animateThemeColor(MaterialTheme.colorScheme.primary).value,
            fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

// Notes describe the actual candidate (when newer) or the installed release.
@Composable
private fun ReleaseNotes(release: AppRelease?, narrow: Boolean, short: Boolean) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .45f
    val spacing = when {
        short -> 18.dp
        narrow -> 24.dp
        else -> 36.dp
    }
    if (release == null) return
    val features = release.features.filter { it.isNotBlank() }
    val changes = release.changes.filter { it.isNotBlank() }
    val fixes = release.fixes.filter { it.isNotBlank() }
    if (release.summary == null && features.isEmpty() && changes.isEmpty() && fixes.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = spacing), verticalArrangement = Arrangement.spacedBy(spacing)) {
        release.summary?.let {
            Text(it, fontSize = if (narrow || short) 14.sp else 16.sp, lineHeight = 24.sp,
                color = MaterialTheme.colorScheme.onBackground)
        }
        if (features.isNotEmpty()) NoteGroup("新功能", if (dark) Color(0xffffbb90) else Color(0xff934700), narrow, short, features)
        if (changes.isNotEmpty()) NoteGroup("调整", if (dark) Color(0xffcbb9ff) else Color(0xff6140a2), narrow, short, changes)
        if (fixes.isNotEmpty()) NoteGroup("问题修复", if (dark) Color(0xff92dec4) else Color(0xff00664e), narrow, short, fixes)
    }
}

@Composable
private fun NoteGroup(title: String, accent: Color, narrow: Boolean, short: Boolean, items: List<String>) {
    val ink = MaterialTheme.colorScheme.onBackground
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = if (narrow) 16.sp else 19.sp, lineHeight = 25.sp,
                fontWeight = FontWeight.Black, color = ink)
            Text(items.size.toString(), color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                lineHeight = 16.sp, modifier = Modifier.padding(start = 9.dp)
                    .background(accent.copy(alpha = .13f), RoundedCornerShape(7.dp)).padding(7.dp, 2.dp))
        }
        Spacer(Modifier.height(if (short) 6.dp else 10.dp))
        items.forEach { item ->
            Row(Modifier.padding(vertical = if (short) 2.dp else 5.dp)) {
                Box(Modifier.padding(start = 2.dp, top = 9.dp, end = 12.dp)
                    .size(10.dp, 3.dp).background(accent, RoundedCornerShape(2.dp)))
                Text(item, fontSize = if (narrow || short) 13.sp else 14.sp, lineHeight = 22.sp,
                    color = ink.copy(alpha = .82f))
            }
        }
    }
}
