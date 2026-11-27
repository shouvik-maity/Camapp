package com.yourapp.hiddencam.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider

fun <T : ViewModel> viewModelFactory(create: () -> T): ViewModelProvider.Factory =
    object : ViewModelProvider.Factory {
        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM {
            val instance = create()
            require(modelClass.isAssignableFrom(instance::class.java))
            @Suppress("UNCHECKED_CAST")
            return instance as VM
        }
    }
