package com.f3tch.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.f3tch.core.designsystem.icon.AppIconLoader
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * ViewModel wrapper for the in-app search screen.
 *
 * Thin by design: all the behaviour is in [SearchController], which the
 * overlay also uses. This exists only to tie a controller's lifetime to
 * `viewModelScope` so the in-app screen survives configuration changes.
 */
@HiltViewModel
class SearchViewModel @Inject constructor(
    factory: SearchControllerFactory,
    val iconLoader: AppIconLoader,
) : ViewModel() {

    val controller: SearchController = factory.create(viewModelScope)
}
