package com.chery.eq7.launcher.cam

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.view.Surface
import android.view.TextureView
import androidx.core.content.ContextCompat
import java.io.File

/**
 * Real Camera2 preview controller for circular turn-signal blind-spot cameras.
 * Does NOT generate fake video — reports exact hardware/permission status.
 */
class SideCameraController(
    private val context: Context,
    private val onStatus: (String) -> Unit
) {
    private val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null

    fun listCameraIds(): List<String> = runCatching { manager.cameraIdList.toList() }.getOrDefault(emptyList())

    fun probeV4l2Nodes(): List<String> = runCatching {
        File("/dev").listFiles { f -> f.name.startsWith("video") }
            ?.map { it.absolutePath }
            ?.sorted()
            ?: emptyList()
    }.getOrDefault(emptyList())

    fun hasPermission(): Boolean = ContextCompat.checkSelfPermission(
        context, android.Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun startPreview(textureView: TextureView, preferredId: String?) {
        stop()
        if (!hasPermission()) {
            onStatus("Camera permission required")
            return
        }
        val ids = listCameraIds()
        if (ids.isEmpty()) {
            val nodes = probeV4l2Nodes()
            onStatus(
                if (nodes.isEmpty()) "No Camera2/V4L2 feed detected"
                else "Camera2 empty; V4L2 nodes: ${nodes.joinToString(", ")}"
            )
            return
        }
        val targetId = if (preferredId != null && ids.contains(preferredId)) preferredId else ids.first()

        val openBlock = { st: SurfaceTexture ->
            try {
                manager.openCamera(targetId, object : CameraDevice.StateCallback() {
                    override fun onOpened(cam: CameraDevice) {
                        device = cam
                        createSession(cam, st, targetId)
                    }

                    override fun onDisconnected(cam: CameraDevice) {
                        stop()
                        onStatus("Camera $targetId disconnected")
                    }

                    override fun onError(cam: CameraDevice, error: Int) {
                        stop()
                        onStatus("Camera $targetId error ($error)")
                    }
                }, null)
            } catch (t: Throwable) {
                onStatus("Camera open failed: ${t.message}")
            }
        }

        if (textureView.isAvailable && textureView.surfaceTexture != null) {
            openBlock(textureView.surfaceTexture!!)
        } else {
            textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                    openBlock(st)
                }
                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                    stop()
                    return true
                }
                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
            }
        }
    }

    private fun createSession(cam: CameraDevice, st: SurfaceTexture, id: String) {
        try {
            st.setDefaultBufferSize(640, 480)
            val surface = Surface(st)
            val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(surface)
                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
            }
            @Suppress("DEPRECATION")
            cam.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    session = s
                    runCatching { s.setRepeatingRequest(req.build(), null, null) }
                    onStatus("LIVE • Camera $id")
                }

                override fun onConfigureFailed(s: CameraCaptureSession) {
                    onStatus("Camera $id session failed")
                }
            }, null)
        } catch (t: Throwable) {
            onStatus("Session error: ${t.message}")
        }
    }

    fun stop() {
        runCatching { session?.close() }
        session = null
        runCatching { device?.close() }
        device = null
    }
}
