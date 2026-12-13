package com.example.ui.reader

import androidx.compose.runtime.staticCompositionLocalOf

class VolumeKeyController {
    private var onNext: (() -> Unit)? = null
    private var onPrev: (() -> Unit)? = null
    private var resetZoomInterceptor: (() -> Boolean)? = null

    fun register(onNextPage: () -> Unit, onPrevPage: () -> Unit) {
        onNext = onNextPage
        onPrev = onPrevPage
    }

    fun unregister() {
        onNext = null
        onPrev = null
        resetZoomInterceptor = null
    }

    fun registerZoomResetInterceptor(interceptor: (() -> Boolean)?) {
        resetZoomInterceptor = interceptor
    }

    fun unregisterZoomResetInterceptor() {
        resetZoomInterceptor = null
    }

    val isActive: Boolean
        get() = onNext != null && onPrev != null

    fun dispatchNext(): Boolean {
        if (onNext == null) return false
        if (resetZoomInterceptor?.invoke() == true) {
            return true
        }
        val action = onNext ?: return false
        action()
        return true
    }

    fun dispatchPrev(): Boolean {
        if (onPrev == null) return false
        if (resetZoomInterceptor?.invoke() == true) {
            return true
        }
        val action = onPrev ?: return false
        action()
        return true
    }
}

val LocalVolumeKeyController = staticCompositionLocalOf { VolumeKeyController() }
