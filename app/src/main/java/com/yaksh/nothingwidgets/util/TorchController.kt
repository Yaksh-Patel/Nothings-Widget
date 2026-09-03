package com.yaksh.nothingwidgets.util

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.HandlerThread
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Drives the flash unit through [CameraManager.setTorchMode], which needs **no CAMERA
 * permission** and does not open the camera device.
 *
 * The awkward part is reading state: there is no "is the torch on" getter. The only way to
 * learn it is to register a [CameraManager.TorchCallback], which fires
 * `onTorchModeChanged` immediately on registration with the current value. [readState]
 * wraps that into a blocking call for background use; [com.yaksh.nothingwidgets.service.WidgetSensorService]
 * keeps a long-lived callback registered when live sync is on, so the widget also follows
 * the Quick Settings tile.
 */
object TorchController {

    /** Result of a toggle attempt, so callers can tell "off" from "could not". */
    sealed interface ToggleResult {
        data class Changed(val isOn: Boolean) : ToggleResult
        data object NoFlashUnit : ToggleResult
        /** The camera is in use by another app, or disabled by device policy. */
        data object Unavailable : ToggleResult
    }

    @Volatile
    private var cachedCameraId: String? = null

    @Volatile
    private var cameraIdResolved = false

    /**
     * The first back-facing camera with a flash unit, falling back to any camera with one.
     * Resolved once — the camera list does not change for the life of the process.
     */
    fun torchCameraId(context: Context): String? {
        if (cameraIdResolved) return cachedCameraId

        val manager = context.getSystemService(CameraManager::class.java)
        val id = try {
            val withFlash = manager.cameraIdList.filter { cameraId ->
                manager.getCameraCharacteristics(cameraId)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            withFlash.firstOrNull { cameraId ->
                manager.getCameraCharacteristics(cameraId)
                    .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: withFlash.firstOrNull()
        } catch (_: CameraAccessException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

        cachedCameraId = id
        cameraIdResolved = true
        return id
    }

    fun hasTorch(context: Context): Boolean = torchCameraId(context) != null

    /**
     * Current torch state, or null if it could not be determined in [timeoutMs].
     *
     * **Blocks — never call from the main thread.** The callback is delivered on a private
     * handler thread, so this does not depend on the caller's looper.
     */
    fun readState(context: Context, timeoutMs: Long = 500L): Boolean? {
        val cameraId = torchCameraId(context) ?: return null
        val manager = context.getSystemService(CameraManager::class.java)

        val thread = HandlerThread("TorchStateThread").apply { start() }
        return try {
            val latch = CountDownLatch(1)
            var state: Boolean? = null
            val callback = object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(id: String, enabled: Boolean) {
                    if (id == cameraId) {
                        state = enabled
                        latch.countDown()
                    }
                }

                override fun onTorchModeUnavailable(id: String) {
                    if (id == cameraId) latch.countDown()
                }
            }

            manager.registerTorchCallback(callback, Handler(thread.looper))
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
            manager.unregisterTorchCallback(callback)
            state
        } catch (_: CameraAccessException) {
            null
        } finally {
            thread.quitSafely()
        }
    }

    /**
     * Flips the torch. [fallbackState] is used when the live state cannot be read, so a tap
     * still does something sensible.
     *
     * **Blocks — background only.**
     */
    fun toggle(context: Context, fallbackState: Boolean): ToggleResult {
        val cameraId = torchCameraId(context) ?: return ToggleResult.NoFlashUnit
        val manager = context.getSystemService(CameraManager::class.java)
        val target = !(readState(context) ?: fallbackState)

        return try {
            manager.setTorchMode(cameraId, target)
            ToggleResult.Changed(target)
        } catch (_: CameraAccessException) {
            // Camera in use by another app, or disabled by policy. Report the real state
            // rather than an optimistic one.
            ToggleResult.Unavailable
        } catch (_: IllegalArgumentException) {
            ToggleResult.Unavailable
        }
    }
}
