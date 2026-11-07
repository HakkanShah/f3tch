package com.f3tch.sources.actions

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import androidx.core.content.getSystemService
import com.f3tch.core.common.log.F3tchLog
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Device actions that are performed rather than navigated to.
 *
 * Everything in [SystemActionsSource] opens a Settings screen. These actually
 * do something, which is what people reach a search overlay for: the whole
 * point of the torch being here is not having to find the torch.
 *
 * ### What is not here, and why
 *
 * **Screen recording.** There is no public API. It requires MediaProjection,
 * which shows a system consent dialog on every single start — so a one-tap
 * tile for it would be a lie. Android's own quick-settings tile is privileged
 * in a way third-party apps are not.
 *
 * **Screenshot** lives on the accessibility service rather than here, because
 * `performGlobalAction` is a method on that service and only exists while it
 * is bound.
 */
@Singleton
class DeviceActions @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val cameraManager: CameraManager? = context.getSystemService()

    /** Id of a camera with a flash unit, or null when the device has none. */
    private val torchCameraId: String? by lazy {
        val manager = cameraManager ?: return@lazy null
        runCatching {
            manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.onFailure { F3tchLog.w(TAG, "could not enumerate cameras", it) }.getOrNull()
    }

    val hasTorch: Boolean get() = torchCameraId != null

    @Volatile
    private var torchOn: Boolean = false

    /**
     * Flips the torch and reports its new state, or null if it could not be
     * changed.
     *
     * The state is tracked here rather than read back because there is no
     * synchronous getter; `registerTorchCallback` is the only way to observe
     * it and it reports asynchronously. A stale value costs one wrong tap, so
     * it is not worth a callback's lifecycle for this.
     */
    fun toggleTorch(): Boolean? {
        val manager = cameraManager ?: return null
        val id = torchCameraId ?: return null
        val next = !torchOn
        return runCatching {
            manager.setTorchMode(id, next)
            torchOn = next
            next
        }.onFailure {
            // Thrown when the camera is in use by another app, which is a
            // normal thing for a torch tap to collide with.
            F3tchLog.w(TAG, "torch unavailable", it)
        }.getOrNull()
    }

    private companion object {
        const val TAG = "DeviceActions"
    }
}
