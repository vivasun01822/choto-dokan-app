package com.chotodokan.app.ui.common

import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.chotodokan.app.AppContainer
import com.chotodokan.app.ChotoDokanApp

/** Builds a [ViewModelProvider.Factory] from a lambda (ADR-03, no DI framework). */
inline fun <reified VM : ViewModel> viewModelFactory(
    crossinline create: () -> VM,
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(VM::class.java)) {
            "Unknown ViewModel class ${modelClass.name}"
        }
        @Suppress("UNCHECKED_CAST")
        return create() as T
    }
}

/** The app-wide [AppContainer], reachable from any fragment. */
val Fragment.appContainer: AppContainer
    get() = (requireActivity().application as ChotoDokanApp).container
