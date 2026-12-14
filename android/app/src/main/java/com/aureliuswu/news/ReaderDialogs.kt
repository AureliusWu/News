package com.aureliuswu.news

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.net.URI

@Composable
internal fun StoryDialog(article: Article, onDismiss: () -> Unit, onOpen: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(article.publisher, color = MaterialTheme.colorScheme.primary)
                Text(article.title, style = MaterialTheme.typography.titleLarge)
                Text("原文发布：${article.publishedAt.formatLocal(full = true)}")
                Text(article.summary ?: "此来源没有提供摘要。")
                Text(
                    "原文链接：${URI(article.url).host}\n原文需联网，版权归原发布媒体所有。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { Button(onClick = onOpen) { Text("阅读原文") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
internal fun FiltersDialog(
    articles: List<Article>,
    current: Filters,
    onDismiss: () -> Unit,
    onApply: (Filters) -> Unit,
) {
    var draft by remember(current) { mutableStateOf(current) }
    val languages = remember(articles) { articles.map { it.language }.distinct().sorted() }
    val regions = remember(articles) { articles.map { it.region }.distinct().sorted() }
    val publishers = remember(articles) { articles.map { it.publisher }.distinct().sorted() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("筛选新闻") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Choices("语言", languages, draft.language, ::languageName) { draft = draft.copy(language = it) }
                Choices("地区", regions, draft.region, ::regionName) { draft = draft.copy(region = it) }
                Choices("来源", publishers, draft.publisher, { it }) { draft = draft.copy(publisher = it) }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(draft) }) {
                Text("查看 ${draft.applyTo(articles).size} 条")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(
    title: String,
    codes: List<String>,
    current: String,
    label: (String) -> String,
    onPick: (String) -> Unit,
) {
    Text(title, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (code in listOf("") + codes.filter(String::isNotBlank)) {
            FilterChip(
                selected = current == code,
                onClick = { onPick(if (code == current) "" else code) },
                label = { Text(if (code.isEmpty()) "全部$title" else label(code)) },
            )
        }
    }
}
