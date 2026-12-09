package com.example.ui.reader

import androidx.compose.runtime.staticCompositionLocalOf

class VolumeKeyController {
    private var onNext: (() -> Unit)? = null
    private var onPrev: (() -> Unit)? = null

    fun register(onNextPage: () -> Unit, onPrevPage: () -> Unit) {
        onNext = onNextPage
        onPrev = onPrevPage
    }

    fun unregister() {
        onNext = null
        onPrev = null
    }

    val isActive: Boolean
        get() = onNext != null && onPrev != null

    fun dispatchNext(): Boolean {
        val action = onNext ?: return false
        action()
        return true
    }

    fun dispatchPrev(): Boolean {
        val action = onPrev ?: return false
        action()
        return true
    }
}

val LocalVolumeKeyController = staticCompositionLocalOf { VolumeKeyController() }
