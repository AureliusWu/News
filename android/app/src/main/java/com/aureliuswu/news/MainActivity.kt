package com.aureliuswu.news

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val model = viewModel<ReaderViewModel> {
                ReaderViewModel(NewsRepository(EditionCache(application.filesDir)))
            }
            val state by model.state.collectAsStateWithLifecycle()
            val now by produceState(initialValue = Instant.now()) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (isActive) {
                        value = Instant.now()
                        delay(60_000)
                    }
                }
            }
            NewsTheme {
                NewsScreen(state.at(now), now, model::refresh, ::openOriginal)
            }
        }
    }

    private fun openOriginal(article: Article) {
        if (safeOriginalUrl(article.url)) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(article.url))
                .addCategory(Intent.CATEGORY_BROWSABLE)
            try {
                startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Some AOSP images and managed devices have no available browser.
            } catch (_: SecurityException) {
                // Local device policy can disallow outgoing intents.
            }
        }
        Toast.makeText(this, "无法打开原文，请检查浏览器或设备权限。", Toast.LENGTH_LONG).show()
    }
}
