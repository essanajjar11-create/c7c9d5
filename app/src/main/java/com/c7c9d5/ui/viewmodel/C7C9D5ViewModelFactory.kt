package com.c7c9d5.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.c7c9d5.di.AppContainer

class C7C9D5ViewModelFactory(
    private val container: AppContainer,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(DashboardViewModel::class.java) ->
                DashboardViewModel(container) as T
            modelClass.isAssignableFrom(ProfilesViewModel::class.java) ->
                ProfilesViewModel(container) as T
            modelClass.isAssignableFrom(PairingViewModel::class.java) ->
                PairingViewModel(container) as T
            modelClass.isAssignableFrom(ReportsViewModel::class.java) ->
                ReportsViewModel(container) as T
            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
