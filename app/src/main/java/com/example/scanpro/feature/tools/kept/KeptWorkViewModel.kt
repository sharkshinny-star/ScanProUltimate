package com.example.scanpro.feature.tools.kept

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.scanpro.core.security.FolderLock
import com.example.scanpro.data.DocumentLibrary
import com.example.scanpro.data.DocumentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.ExperimentalCoroutinesApi

/** Hands the [store] of unfinished work to the Tools tab, and [shown]: what its card may show of it. */
@HiltViewModel
class KeptWorkViewModel @Inject constructor(
    val store: KeptWorkStore, repository: DocumentRepository, library: DocumentLibrary, folderLock: FolderLock
) : ViewModel() {
    /** [KeptWorkStore.items], those named after a scan in a closed locked folder marked as private; empty until that is known. */
    @OptIn(ExperimentalCoroutinesApi::class)
    internal val shown: StateFlow<List<KeptWork>> =
        combine(store.items, folderLock.hidden, library.overview, library.trash) { items, hidden, _, trash -> Triple(items, hidden, trash) }
            .mapLatest { (items, hidden, trash) ->
                if (items.isEmpty() || hidden.isEmpty()) return@mapLatest items
                val names = PrivateNames.of(repository.loadOtherSummaries("", Int.MAX_VALUE) + trash, hidden)
                items.map { if (names.gives(it.name)) it.copy(isPrivate = true) else it }
            }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
}
