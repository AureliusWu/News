package com.aureliuswu.news

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import kotlinx.coroutines.launch

private val filterSaver = listSaver<Filters, String>(
    save = { listOf(it.query, it.category, it.language, it.region, it.publisher) },
    restore = { Filters(it[0], it[1], it[2], it[3], it[4]) },
)

@Composable
internal fun NewsScreen(
    state: ReadingState,
    now: Instant,
    onRefresh: () -> Unit,
    onOpen: (Article) -> Unit,
) {
    val edition = state.edition
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var filters by rememberSaveable(stateSaver = filterSaver) { mutableStateOf(Filters()) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    val rows = remember(edition, filters) { filters.applyTo(edition?.articles.orEmpty()) }
    val active = listOf(filters.language, filters.publisher, filters.region).count { it.isNotEmpty() }
    fun toTop() { scope.launch { scroll.scrollToItem(0) } }
    fun change(next: Filters) {
        filters = next
        toTop()
    }
    fun closeSearch() {
        searching = false
        change(filters.copy(query = ""))
    }
    BackHandler(searching && !showFilters && selected == null) { closeSearch() }

    Surface(Modifier.fillMaxSize()) {
        Box(
            Modifier.safeDrawingPadding().imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(Modifier.widthIn(max = 740.dp).fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (searching) {
                        SearchField(
                            value = filters.query,
                            modifier = Modifier.weight(1f),
                            onChange = { change(filters.copy(query = it.take(160))) },
                        )
                        TextButton(onClick = ::closeSearch) { Text("取消") }
                    } else {
                        Row(
                            Modifier.weight(1f).clickable(onClickLabel = "回到顶部", onClick = ::toTop),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(painterResource(R.drawable.ic_brand), null, Modifier.size(38.dp))
                            Spacer(Modifier.width(9.dp))
                            Column {
                                Text(
                                    stringResource(R.string.app_name), fontSize = 21.sp,
                                    fontWeight = FontWeight.Bold, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "GLOBAL NEWS", fontSize = 10.sp, lineHeight = 14.sp,
                                    letterSpacing = 1.8.sp, color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        IconButton(onClick = { searching = true }) {
                            Icon(painterResource(R.drawable.ic_search), "搜索")
                        }
                        IconButton(onClick = onRefresh, enabled = !state.refreshing) {
                            if (state.refreshing) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(painterResource(R.drawable.ic_refresh), "刷新")
                            }
                        }
                    }
                }
                HorizontalDivider()
                if (edition == null) {
                    Unavailable(state, onRefresh)
                } else {
                    LazyColumn(state = scroll, modifier = Modifier.fillMaxSize()) {
                        item(key = "edition") {
                            EditionStatus(edition, state, now)
                            Row(
                                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    for ((key, label) in categories) {
                                        FilterChip(
                                            selected = filters.category == key,
                                            onClick = { change(filters.copy(category = key)) },
                                            label = { Text(label) },
                                        )
                                    }
                                }
                                TextButton(onClick = { showFilters = true }) {
                                    Icon(painterResource(R.drawable.ic_filter), null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (active > 0) "筛选 $active" else "筛选")
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val details = listOf(
                                    languageName(filters.language), regionName(filters.region), filters.publisher,
                                ).filter { it.isNotEmpty() }.joinToString(" · ")
                                val prefix = if (details.isBlank()) "" else "$details · "
                                Text(
                                    "$prefix${rows.size} 条报道", modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (filters != Filters()) {
                                    TextButton(onClick = { change(Filters()) }) { Text("清除筛选") }
                                } else if (edition.articles.any { it.language == "zh" }) {
                                    TextButton(onClick = { change(filters.copy(language = "zh")) }) {
                                        Text("只看中文")
                                    }
                                }
                            }
                            HorizontalDivider()
                        }
                        if (rows.isEmpty()) {
                            item(key = "empty") {
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 48.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text("没有找到相关新闻", style = MaterialTheme.typography.titleMedium)
                                    Text("试试其他关键词，或清除筛选条件。", Modifier.padding(top = 8.dp))
                                }
                            }
                        }
                        itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
                            ArticleRow(row, index == 0, { selected = row.id }, { onOpen(row) })
                            HorizontalDivider(Modifier.padding(horizontal = 20.dp))
                        }
                        if (rows.isNotEmpty()) {
                            item(key = "end") {
                                Text(
                                    "仅展示本次快照。报道版权归原媒体所有。",
                                    Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (showFilters) {
                        FiltersDialog(
                            edition.articles, filters, onDismiss = { showFilters = false },
                            onApply = { change(it); showFilters = false },
                        )
                    }
                    val articleId = selected
                    if (articleId != null) {
                        val article = edition.articles.firstOrNull { it.id == articleId }
                        if (article != null) {
                            StoryDialog(article, { selected = null }, { onOpen(article) })
                        } else {
                            LaunchedEffect(articleId) { selected = null }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(value: String, modifier: Modifier, onChange: (String) -> Unit) {
    val requester = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value, onChange, modifier.focusRequester(requester), singleLine = true,
        placeholder = { Text("搜索标题或来源") },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
    LaunchedEffect(Unit) { requester.requestFocus() }
}

@Composable
private fun EditionStatus(edition: Edition, state: ReadingState, now: Instant) {
    val delayed = edition.isDelayed(now)
    val warn = delayed || state.problem != null
    val palette = MaterialTheme.colorScheme
    val label = when {
        state.fromDisk -> "离线缓存"
        state.problem != null && state.problem != Problem.NOT_SAVED -> "上次快照"
        else -> "定时快照"
    }
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(12.dp),
        color = if (warn) palette.errorContainer else palette.primaryContainer,
        contentColor = if (warn) palette.onErrorContainer else palette.onPrimaryContainer,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                "$label · ${edition.generatedAt.formatLocal(full = true)}",
                fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            )
            val status = if (delayed) "更新延迟，已超过 2 小时" else "非实时"
            Text(
                "$status · 可用来源 ${edition.healthy}/${edition.configured}",
                Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodySmall,
            )
            if (state.problem != null && !state.refreshing) {
                Text(state.problem.explain(), Modifier.padding(top = 4.dp), fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Unavailable(state: ReadingState, retry: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (state.refreshing) {
                CircularProgressIndicator()
                Text("正在加载新闻快照")
            } else {
                Text("暂时无法加载新闻", style = MaterialTheme.typography.titleLarge)
                Text((state.problem ?: Problem.OFFLINE).explain())
                Button(onClick = retry) { Text("重试") }
            }
        }
    }
}

@Composable
private fun ArticleRow(article: Article, lead: Boolean, onDetails: () -> Unit, onOpen: () -> Unit) {
    val ink = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clickable(onClickLabel = "查看报道摘要", onClick = onDetails)
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                article.publisher, Modifier.weight(1f).padding(end = 8.dp), color = ink.primary,
                fontWeight = FontWeight.Bold, fontSize = 13.sp,
            )
            Text(article.publishedAt.formatLocal(), color = ink.onSurfaceVariant, fontSize = 12.sp)
        }
        Text(
            article.title, Modifier.padding(top = 8.dp).semantics { heading() },
            fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
            fontSize = if (lead) 23.sp else 19.sp, lineHeight = if (lead) 31.sp else 27.sp,
        )
        article.summary?.let {
            Text(
                it, Modifier.padding(top = 8.dp), color = ink.onSurfaceVariant,
                fontSize = 14.sp, lineHeight = 22.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                listOf(categoryName(article.category), regionName(article.region), languageName(article.language))
                    .filter(String::isNotBlank).distinct().joinToString(" · "),
                Modifier.weight(1f), fontSize = 12.sp, color = ink.onSurfaceVariant,
            )
            TextButton(onClick = onOpen) {
                Text("阅读原文")
                Icon(painterResource(R.drawable.ic_original), null, Modifier.size(17.dp))
            }
        }
    }
}
