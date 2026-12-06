package com.chiranth7.vaultx.ui.components

import android.annotation.SuppressLint
import android.os.Build
import android.view.ActionMode
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.SearchEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

val LocalDialogVisibilityCallback = staticCompositionLocalOf<((Int) -> Unit)?> { null }

internal fun applyNoPersonalizedLearningImeOptions(imeOptions: Int): Int =
    imeOptions or
        EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
        EditorInfo.IME_FLAG_NO_EXTRACT_UI

internal fun applyNoPersonalizedLearningImeFlags(outAttrs: EditorInfo) {
    outAttrs.imeOptions = applyNoPersonalizedLearningImeOptions(outAttrs.imeOptions)
}

@SuppressLint("InlinedApi")
internal fun isObscuredFlags(flags: Int, sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
    val fullObscured = (flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED) != 0
    val partialObscured = sdkInt >= Build.VERSION_CODES.Q &&
        (flags and MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED) != 0
    return fullObscured || partialObscured
}

internal fun isObscuredTouchEvent(ev: MotionEvent): Boolean = isObscuredFlags(ev.flags)

internal fun wrapPlatformTextInputRequestWithIncognito(
    request: PlatformTextInputMethodRequest
): PlatformTextInputMethodRequest = object : PlatformTextInputMethodRequest {
    override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
        val connection = request.createInputConnection(outAttributes)
        applyNoPersonalizedLearningImeFlags(outAttributes)
        return connection
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun WithIncognitoKeyboard(
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    if (!enabled) {
        content()
        return
    }
    val interceptor = remember {
        PlatformTextInputInterceptor { request, nextHandler ->
            nextHandler.startInputMethod(wrapPlatformTextInputRequestWithIncognito(request))
        }
    }
    InterceptPlatformTextInput(interceptor = interceptor, content = content)
}

internal fun applyWindowTapjackingGuards(
    window: Window,
    blockScreenshots: Boolean,
    onObscuredTouch: (() -> Unit)? = null
) {
    if (blockScreenshots) {
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
    } else {
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    window.decorView.filterTouchesWhenObscured = true
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        runCatching { window.setHideOverlayWindows(true) }
    }
    val existingCallback = window.callback
    if (existingCallback != null && existingCallback !is TapjackingWindowCallback) {
        window.callback = TapjackingWindowCallback(existingCallback, onObscuredTouch)
    }
}

private class TapjackingWindowCallback(
    private val delegate: Window.Callback,
    private val onObscuredTouch: (() -> Unit)?
) : Window.Callback {
    override fun dispatchTouchEvent(event: MotionEvent?): Boolean {
        if (event != null && isObscuredTouchEvent(event)) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                onObscuredTouch?.invoke()
            }
            return true
        }
        return delegate.dispatchTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean = delegate.dispatchKeyEvent(event)
    override fun dispatchKeyShortcutEvent(event: KeyEvent?): Boolean = delegate.dispatchKeyShortcutEvent(event)
    override fun dispatchTrackballEvent(event: MotionEvent?): Boolean = delegate.dispatchTrackballEvent(event)
    override fun dispatchGenericMotionEvent(event: MotionEvent?): Boolean = delegate.dispatchGenericMotionEvent(event)
    override fun dispatchPopulateAccessibilityEvent(event: AccessibilityEvent?): Boolean = delegate.dispatchPopulateAccessibilityEvent(event)
    override fun onCreatePanelView(featureId: Int): View? = delegate.onCreatePanelView(featureId)
    override fun onCreatePanelMenu(featureId: Int, menu: Menu): Boolean = delegate.onCreatePanelMenu(featureId, menu)
    override fun onPreparePanel(featureId: Int, view: View?, menu: Menu): Boolean = delegate.onPreparePanel(featureId, view, menu)
    override fun onMenuOpened(featureId: Int, menu: Menu): Boolean = delegate.onMenuOpened(featureId, menu)
    override fun onMenuItemSelected(featureId: Int, item: MenuItem): Boolean = delegate.onMenuItemSelected(featureId, item)
    override fun onWindowAttributesChanged(attrs: WindowManager.LayoutParams?) = delegate.onWindowAttributesChanged(attrs)
    override fun onContentChanged() = delegate.onContentChanged()
    override fun onWindowFocusChanged(hasFocus: Boolean) = delegate.onWindowFocusChanged(hasFocus)
    override fun onAttachedToWindow() = delegate.onAttachedToWindow()
    override fun onDetachedFromWindow() = delegate.onDetachedFromWindow()
    override fun onPanelClosed(featureId: Int, menu: Menu) = delegate.onPanelClosed(featureId, menu)
    override fun onSearchRequested(): Boolean = delegate.onSearchRequested()
    override fun onSearchRequested(searchEvent: SearchEvent?): Boolean = delegate.onSearchRequested(searchEvent)
    override fun onWindowStartingActionMode(callback: ActionMode.Callback?): ActionMode? = delegate.onWindowStartingActionMode(callback)
    override fun onWindowStartingActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? = delegate.onWindowStartingActionMode(callback, type)
    override fun onActionModeStarted(mode: ActionMode?) = delegate.onActionModeStarted(mode)
    override fun onActionModeFinished(mode: ActionMode?) = delegate.onActionModeFinished(mode)
}
