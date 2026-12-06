package com.pickle.dynamicisland.island

import android.content.Context
import android.content.res.Configuration
import android.widget.FrameLayout
import android.view.MotionEvent

/**
 * Root view of the overlay window. It exists to catch [MotionEvent.ACTION_OUTSIDE], which the
 * window manager delivers when FLAG_WATCH_OUTSIDE_TOUCH is set and the user taps anywhere else on
 * the screen: that is the "tap outside to close the card" gesture.
 *
 * It also relays configuration changes, because an accessibility overlay's Service never receives
 * them and rotation has to be noticed somehow.
 */
class IslandRootView(context: Context) : FrameLayout(context) {

    var onOutsideTouch: (() -> Unit)? = null
    var onConfigChanged: (() -> Unit)? = null

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        onConfigChanged?.invoke()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_OUTSIDE) {
            onOutsideTouch?.invoke()
            return false
        }
        return super.dispatchTouchEvent(ev)
    }
}
