package com.example.scanpro.scanner.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.scanpro.data.DocumentRepository
import com.example.scanpro.data.DocumentSummary
import com.example.scanpro.scanner.FolderSuggestion
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * W5-B: the newest documents' folder, title and kind, read once when a review first opens, so [FolderSuggestion] can
 * offer a folder for the new scan. Read only: nothing is saved or created here.
 */
@HiltViewModel
class FolderSuggestionViewModel internal constructor(private val read: suspend () -> List<DocumentSummary>) : ViewModel() {
    @Inject constructor(library: DocumentRepository) : this({ library.loadOtherSummaries(excludeId = "", limit = LIMIT) })

    private val _samples = MutableStateFlow<List<FolderSuggestion.Sample>>(emptyList())
    val samples: StateFlow<List<FolderSuggestion.Sample>> = _samples.asStateFlow()
    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        viewModelScope.launch {
            _samples.value = runCatching { read() }.getOrDefault(emptyList())
                .map { FolderSuggestion.Sample(it.folderName, it.title, it.scanMode) }
        }
    }

    internal companion object {
        /** How many of the newest documents are looked at. */
        const val LIMIT = 300
    }
}
