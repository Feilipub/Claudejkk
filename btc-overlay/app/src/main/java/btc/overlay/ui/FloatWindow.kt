package btc.overlay.ui

import android.view.View

/**
 * Contract between a floating window's content view and the overlay service. The service owns the
 * Android window (position, size, persistence); the view only says where the user grabs it.
 */
interface FloatWindow {
    /** Area that drags the window. */
    val handle: View
    /** Small corner control that resizes the window freely. Hidden by the view while [minimized]. */
    val grip: View
    /** The user tapped the minimise / restore control. */
    var onMinimize: (() -> Unit)?
    /** The user tapped the quick-size control (the service cycles compact → standard → expanded). */
    var onCycleSize: (() -> Unit)?
    /** true = show only the minimal pill; the service then sizes the window to wrap the content. */
    var minimized: Boolean
}
