package com.chotodokan.app.ui.common

import androidx.fragment.app.Fragment
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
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

/**
 * Like [viewModelFactory], for ViewModels that keep state across process death. The
 * [SavedStateHandle] also holds the screen's navigation arguments.
 */
inline fun <reified VM : ViewModel> savedStateViewModelFactory(
    crossinline create: (SavedStateHandle) -> VM,
): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        require(modelClass.isAssignableFrom(VM::class.java)) {
            "Unknown ViewModel class ${modelClass.name}"
        }
        @Suppress("UNCHECKED_CAST")
        return create(extras.createSavedStateHandle()) as T
    }
}

/** The app-wide [AppContainer], reachable from any fragment. */
val Fragment.appContainer: AppContainer
    get() = (requireActivity().application as ChotoDokanApp).container
