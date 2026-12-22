package com.example.scanpro.feature.tools.kept

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Hands the [store] of unfinished work to the Tools tab. */
@HiltViewModel
class KeptWorkViewModel @Inject constructor(val store: KeptWorkStore) : ViewModel()
