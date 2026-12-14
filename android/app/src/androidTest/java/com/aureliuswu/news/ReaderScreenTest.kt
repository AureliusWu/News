package com.aureliuswu.news

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderScreenTest {
    @get:Rule val ui = createComposeRule()
    private val now = Instant.parse("2026-12-14T02:00:00Z")
    private val story = Article(
        1, "示例报道", "中文摘要", "https://example.org/1",
        "Newsroom", "china", "zh", "science", now.minusSeconds(8000),
    )
    private val edition = Edition(
        now.minusSeconds(7500), 34, 38,
        listOf(story, story.copy(id = 2, title = "Second headline", language = "en")),
    )

    @Test fun staleFallbackOpensASummaryAndOriginalAndSupportsSearch() {
        var opened = ""
        var refreshes = 0
        ui.setContent {
            NewsTheme {
                NewsScreen(
                    ReadingState(edition, fromDisk = true, problem = Problem.OFFLINE),
                    now, { refreshes++ }, { opened = it.url },
                )
            }
        }
        ui.onNodeWithText("离线缓存", substring = true).assertIsDisplayed()
        ui.onNodeWithText("更新延迟", substring = true).assertIsDisplayed()
        ui.onNodeWithContentDescription("刷新").performClick()
        ui.runOnIdle { assertEquals(1, refreshes) }
        ui.onNodeWithText("只看中文").performClick()
        ui.onNodeWithText("中文 · 1 条报道").assertIsDisplayed()
        ui.onNodeWithText("示例报道").performClick()
        ui.onNodeWithText("原文链接", substring = true).assertIsDisplayed()
        ui.onNodeWithText("关闭").performClick()
        ui.onAllNodesWithText("阅读原文")[0].performClick()
        ui.runOnIdle { assertEquals(story.url, opened) }
        ui.onNodeWithContentDescription("搜索").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("absent")
        ui.onNodeWithText("没有找到相关新闻").assertExists()
        ui.onNodeWithText("取消").performClick()
        ui.onNodeWithText("清除筛选").performClick()
        ui.onNodeWithText("2 条报道").assertExists()
    }

    @Test fun coldStartCanRetryWithoutACachedEdition() {
        var retries = 0
        ui.setContent {
            NewsTheme { NewsScreen(ReadingState(problem = Problem.OFFLINE), now, { retries++ }, {}) }
        }
        ui.onNodeWithText("重试").performClick()
        ui.runOnIdle { assertEquals(1, retries) }
    }
}
