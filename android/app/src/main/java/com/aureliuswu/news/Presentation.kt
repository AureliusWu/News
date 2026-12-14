package com.aureliuswu.news

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val light = lightColorScheme(
    primary = Color(0xFF006F79),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE2F3F2),
    onPrimaryContainer = Color(0xFF064E55),
    surface = Color(0xFFFCFDFD),
    onSurface = Color(0xFF143443),
    surfaceVariant = Color(0xFFF0F5F7),
    onSurfaceVariant = Color(0xFF526A75),
    outlineVariant = Color(0xFFD8E3E7),
    errorContainer = Color(0xFFFFF2D9),
    onErrorContainer = Color(0xFF75480F),
)

private val dark = darkColorScheme(
    primary = Color(0xFF80DBDA),
    onPrimary = Color(0xFF00373B),
    primaryContainer = Color(0xFF12484F),
    onPrimaryContainer = Color(0xFFB4F0F0),
    surface = Color(0xFF102128),
    onSurface = Color(0xFFE3EFF3),
    surfaceVariant = Color(0xFF1A313B),
    onSurfaceVariant = Color(0xFFACC4CF),
    outlineVariant = Color(0xFF344C55),
    errorContainer = Color(0xFF442F13),
    onErrorContainer = Color(0xFFF9D99D),
)

@Composable
internal fun NewsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, content = content)
}

private val fullTime = DateTimeFormatter.ofPattern("MM月dd日 HH:mm O", Locale.SIMPLIFIED_CHINESE)
private val storyTime = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.SIMPLIFIED_CHINESE)
internal fun Instant.formatLocal(full: Boolean = false): String =
    (if (full) fullTime else storyTime).format(atZone(ZoneId.systemDefault()))

private val regions = mapOf(
    "world" to "国际", "china" to "中国", "us" to "美国", "japan" to "日本",
    "europe" to "欧洲", "asia" to "亚洲", "middle-east" to "中东", "africa" to "非洲",
    "oceania" to "大洋洲", "americas" to "美洲",
)
private val languages = mapOf(
    "zh" to "中文", "zh-cn" to "简体中文", "zh-hans" to "简体中文",
    "zh-tw" to "繁体中文", "zh-hant" to "繁体中文", "en" to "英语", "ja" to "日语",
    "de" to "德语", "fr" to "法语", "es" to "西班牙语", "ar" to "阿拉伯语",
    "ru" to "俄语", "pt" to "葡萄牙语", "ko" to "韩语",
)
internal val categories = mapOf(
    "" to "最新", "world" to "国际", "business" to "财经", "technology" to "科技", "science" to "科学",
)

internal fun categoryName(code: String) = categories[code.lowercase()] ?: code
internal fun regionName(code: String) = regions[code.lowercase()] ?: code
internal fun languageName(code: String) = languages[code.lowercase()] ?: code

internal fun Problem.explain(): String = when (this) {
    Problem.OFFLINE -> "刷新失败，请检查网络或稍后重试。"
    Problem.INVALID -> "快照未通过校验，请稍后重试。"
    Problem.EXPIRED -> "快照已超过 72 小时，请联网刷新。"
    Problem.OLDER -> "收到较旧版本，已保留原有快照。"
    Problem.EMPTY -> "这次快照没有报道，请稍后重试。"
    Problem.NOT_SAVED -> "离线保存失败，本次仍可阅读。"
}
