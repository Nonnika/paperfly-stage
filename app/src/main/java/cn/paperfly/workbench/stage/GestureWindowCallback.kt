package cn.paperfly.workbench.stage

import android.view.ActionMode
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.SearchEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/** Gives modal windows the same edge input path while preserving every other window callback. */
internal class GestureWindowCallback(
    private val delegate: Window.Callback,
    private val gestures: StageBackGesture,
) : Window.Callback {
    override fun dispatchTouchEvent(e: MotionEvent): Boolean =
        gestures.dispatch(e) { delegate.dispatchTouchEvent(it) }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean = delegate.dispatchKeyEvent(e)
    override fun dispatchKeyShortcutEvent(e: KeyEvent): Boolean = delegate.dispatchKeyShortcutEvent(e)
    override fun dispatchTrackballEvent(e: MotionEvent): Boolean = delegate.dispatchTrackballEvent(e)
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean = delegate.dispatchGenericMotionEvent(e)
    override fun dispatchPopulateAccessibilityEvent(e: AccessibilityEvent): Boolean =
        delegate.dispatchPopulateAccessibilityEvent(e)

    override fun onCreatePanelView(id: Int): View? = delegate.onCreatePanelView(id)
    override fun onCreatePanelMenu(id: Int, menu: Menu): Boolean = delegate.onCreatePanelMenu(id, menu)
    override fun onPreparePanel(id: Int, view: View?, menu: Menu): Boolean = delegate.onPreparePanel(id, view, menu)
    override fun onMenuOpened(id: Int, menu: Menu): Boolean = delegate.onMenuOpened(id, menu)
    override fun onMenuItemSelected(id: Int, item: MenuItem): Boolean = delegate.onMenuItemSelected(id, item)
    override fun onWindowAttributesChanged(p: WindowManager.LayoutParams) = delegate.onWindowAttributesChanged(p)
    override fun onContentChanged() = delegate.onContentChanged()
    override fun onWindowFocusChanged(focused: Boolean) = delegate.onWindowFocusChanged(focused)
    override fun onAttachedToWindow() = delegate.onAttachedToWindow()
    override fun onDetachedFromWindow() = delegate.onDetachedFromWindow()
    override fun onPanelClosed(id: Int, menu: Menu) = delegate.onPanelClosed(id, menu)
    override fun onSearchRequested(): Boolean = delegate.onSearchRequested()
    override fun onSearchRequested(event: SearchEvent?): Boolean =
        if (event == null) delegate.onSearchRequested() else delegate.onSearchRequested(event)

    override fun onWindowStartingActionMode(callback: ActionMode.Callback?): ActionMode? =
        delegate.onWindowStartingActionMode(callback)

    override fun onWindowStartingActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? =
        delegate.onWindowStartingActionMode(callback, type)

    override fun onActionModeStarted(mode: ActionMode) = delegate.onActionModeStarted(mode)
    override fun onActionModeFinished(mode: ActionMode) = delegate.onActionModeFinished(mode)
    override fun onProvideKeyboardShortcuts(groups: MutableList<KeyboardShortcutGroup>, menu: Menu?, device: Int) =
        delegate.onProvideKeyboardShortcuts(groups, menu, device)

    override fun onPointerCaptureChanged(captured: Boolean) = delegate.onPointerCaptureChanged(captured)
}
