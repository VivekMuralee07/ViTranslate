package com.vitranslate.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.vitranslate.AppContainer
import com.vitranslate.ViTranslateApp

@Composable
fun appContainer(): AppContainer =
    (LocalContext.current.applicationContext as ViTranslateApp).container

/** viewModel() with a constructor that takes the app's dependencies. */
@Composable
inline fun <reified VM : ViewModel> containerViewModel(
    key: String? = null,
    crossinline create: (AppContainer) -> VM,
): VM {
    val container = appContainer()
    return viewModel(key = key, factory = viewModelFactory { initializer { create(container) } })
}
