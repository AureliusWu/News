package com.aureliuswu.news

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ReaderViewModel(
    private val repository: NewsRepository,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val current = MutableStateFlow(ReadingState())
    val state = current.asStateFlow()

    init { refresh() }

    fun refresh() {
        if (current.value.refreshing) return
        current.value = current.value.copy(refreshing = true)
        viewModelScope.launch {
            if (current.value.edition == null) {
                current.value = withContext(io) { repository.cached() }.copy(refreshing = true)
            }
            val previous = current.value
            current.value = withContext(io) { repository.refresh(previous) }
        }
    }
}
