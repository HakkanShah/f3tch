package com.f3tch.feature.overlay.internal

import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * Makes a `WindowManager`-added view able to host Compose.
 *
 * ### Why this class has to exist
 *
 * Compose refuses to compose in a view tree with no `LifecycleOwner`: the
 * `Recomposer` is tied to one, and `rememberSaveable`, `LaunchedEffect` and
 * every `ViewModel` lookup walk the view tree looking for owners that an
 * `Activity` would have provided. A view added directly through
 * `WindowManager.addView` from a `Service` has none of them, and the failure
 * mode is an immediate crash on first composition — `ViewTreeLifecycleOwner
 * not found`.
 *
 * So the host supplies all three owners itself and attaches them to the root
 * view. This is the piece that is usually missing from "floating Compose
 * window" attempts.
 *
 * ### Lifecycle mapping
 *
 * The host's lifecycle is driven manually to mirror what the window is doing:
 *
 *  * `CREATED` once the saved-state registry is restored — required before the
 *    registry can be used at all;
 *  * `STARTED` while the window is attached but not interactive;
 *  * `RESUMED` while the panel is visible and taking input.
 *
 * Dropping back to `STARTED` on hide (rather than `DESTROYED`) is deliberate:
 * it keeps the composition alive, so reopening the panel is a layout pass
 * rather than a fresh composition.
 */
internal class OverlayWindowHost : LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    private var attachedRoot: View? = null

    /** Attaches the owners to [root]. Call before the view reaches a window. */
    fun attachTo(root: View) {
        if (attachedRoot === root) return
        savedStateController.performRestore(null)
        root.setViewTreeLifecycleOwner(this)
        root.setViewTreeViewModelStoreOwner(this)
        root.setViewTreeSavedStateRegistryOwner(this)
        attachedRoot = root
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    fun onWindowAttached() {
        lifecycleRegistry.currentState = Lifecycle.State.STARTED
    }

    fun onInteractive() {
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    fun onHidden() {
        // STARTED, not CREATED: composition survives, so the next open is cheap.
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            lifecycleRegistry.currentState = Lifecycle.State.STARTED
        }
    }

    fun destroy() {
        if (lifecycleRegistry.currentState != Lifecycle.State.INITIALIZED) {
            lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        }
        viewModelStore.clear()
        attachedRoot = null
    }
}
