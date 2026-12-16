package com.example.ui.reader

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Direct handle into [ReaderViewport]'s unified [turnPage] flow so hardware volume buttons
 * trigger the exact same animated double-buffered page turn as finger swipes and edge taps
 * without mutating state or triggering recomposition in [ReaderScreen].
 */
@Stable
class PageTurnHandle {
    internal var onTurnPage: ((Int) -> Unit)? = null

    fun turnPage(direction: Int) {
        onTurnPage?.invoke(direction)
    }
}

/**
 * Direct handle into [VerticalScrollReaderViewport] so hardware volume buttons
 * smoothly scroll up (-1) and down (+1) in Vertical Scroll mode instead of turning pages.
 */
@Stable
class VerticalScrollHandle {
    internal var onScroll: ((Int) -> Unit)? = null

    fun scroll(direction: Int) {
        onScroll?.invoke(direction)
    }
}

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
