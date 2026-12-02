package com.cinecam.pro

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.hardware.camera2.params.MeteringRectangle
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import android.view.Surface
import android.view.TextureView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class CameraController(
    private val context: Context,
    private val textureView: TextureView,
    private val onStatus: (String) -> Unit
) {
    private val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val executor = Executors.newSingleThreadExecutor()
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var previewRequest: CaptureRequest.Builder? = null
    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null
    private var characteristics: CameraCharacteristics? = null
    private var selectedId: String? = null
    private var useRaw = false
    var iso: Int = 400
    var exposureNs: Long = 10_000_000L
    var manualExposure: Boolean = false

    @SuppressLint("MissingPermission")
    fun open(cameraId: String? = null) {
        val ids = manager.cameraIdList
        if (ids.isEmpty()) { onStatus("Không tìm thấy camera"); return }
        selectedId = cameraId ?: ids.firstOrNull { id ->
            manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
                CameraCharacteristics.LENS_FACING_BACK
        } ?: ids.first()
        val id = selectedId!!
        characteristics = manager.getCameraCharacteristics(id)
        val caps = characteristics!!.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
        useRaw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
        if (!textureView.isAvailable) {
            textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) = openDevice(id)
                override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) {}
                override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture) = true
                override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) {}
            }
        } else openDevice(id)
    }

    @SuppressLint("MissingPermission")
    private fun openDevice(id: String) {
        try {
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) { device = camera; startPreview() }
                override fun onDisconnected(camera: CameraDevice) { camera.close(); device = null; onStatus("Camera disconnected") }
                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close(); device = null; onStatus("Camera error: $error")
                }
            }, null)
        } catch (e: Exception) { onStatus("Không mở được camera: ${e.message}") }
    }

    private fun startPreview() {
        val cam = device ?: return
        val st = textureView.surfaceTexture ?: return
        val map = characteristics?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val previewSize = choosePreviewSize(map?.getOutputSizes(SurfaceTextureClass), textureView.width, textureView.height)
        st.setDefaultBufferSize(previewSize.width, previewSize.height)
        val previewSurface = Surface(st)
        val outputs = mutableListOf(previewSurface)

        val jpegSize = map?.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width.toLong() * it.height } ?: Size(1920, 1080)
        jpegReader = ImageReader.newInstance(jpegSize.width, jpegSize.height, ImageFormat.JPEG, 2).also { reader ->
            reader.setOnImageAvailableListener({ r -> r.acquireNextImage()?.use { saveJpeg(it) } }, executor)
            outputs.add(reader.surface)
        }
        if (useRaw) {
            val rawSize = map?.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width.toLong() * it.height } ?: Size(1920, 1080)
            rawReader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 2).also { reader ->
                reader.setOnImageAvailableListener({ r -> r.acquireNextImage()?.use { saveDng(it) } }, executor)
                outputs.add(reader.surface)
            }
        }

        try {
            previewRequest = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(previewSurface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            }
            cam.createCaptureSession(outputs, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    session = s
                    try { s.setRepeatingRequest(previewRequest!!.build(), null, null) }
                    catch (e: Exception) { onStatus("Preview error: ${e.message}") }
                    onStatus("Preview sẵn sàng · RAW ${if (useRaw) "có" else "không hỗ trợ"}")
                }
                override fun onConfigureFailed(s: CameraCaptureSession) { onStatus("Không cấu hình được camera session") }
            }, null)
        } catch (e: Exception) { onStatus("Camera session lỗi: ${e.message}") }
    }

    // The preview-size selection uses the first supported preview size as a safe fallback.
    private fun choosePreviewSize(sizes: Array<Size>?, w: Int, h: Int): Size =
        sizes?.minByOrNull { kotlin.math.abs(it.width.toLong() * h - it.height.toLong() * w) } ?: Size(1280, 720)

    fun capture(raw: Boolean) {
        val cam = device ?: return
        val s = session ?: return
        try {
            val builder = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                jpegReader?.surface?.let { addTarget(it) }
                if (raw && useRaw) rawReader?.surface?.let { addTarget(it) }
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                if (manualExposure && characteristics?.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                        ?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) == true) {
                    set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                    val isoRange = characteristics?.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                    val expRange = characteristics?.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                    set(CaptureRequest.SENSOR_SENSITIVITY, isoRange?.let { iso.coerceIn(it.lower, it.upper) } ?: iso)
                    set(CaptureRequest.SENSOR_EXPOSURE_TIME, expRange?.let { exposureNs.coerceIn(it.lower, it.upper) } ?: exposureNs)
                }
            }
            s.capture(builder.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    // Starter implementation: retain the most recent result for DNG metadata.
                    // Production version must pair RAW and result by SENSOR_TIMESTAMP.
                    lastCaptureResult = result
                }
                override fun onCaptureFailed(session: CameraCaptureSession, request: CaptureRequest, failure: CaptureFailure) {
                    onStatus("Chụp thất bại: ${failure.reason}")
                }
            }, null)
            onStatus(if (raw && useRaw) "Đang chụp JPEG + RAW/DNG…" else "Đang chụp JPEG…")
        } catch (e: Exception) { onStatus("Không chụp được: ${e.message}") }
    }

    private fun saveJpeg(image: Image) {
        try {
            val bytes = image.planes[0].buffer.let { b -> ByteArray(b.remaining()).also { b.get(it) } }
            val name = fileName("CINECAM", "jpg")
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/CINECAM")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            uri?.let { context.contentResolver.openOutputStream(it)?.use { out -> out.write(bytes) } }
            onStatus("Đã lưu JPEG: $name")
        } catch (e: Exception) { onStatus("Lưu JPEG lỗi: ${e.message}") }
    }

    private fun saveDng(image: Image) {
        val cam = device ?: return
        try {
            val chars = characteristics ?: return
            val result = lastCaptureResult
            if (result == null) {
                onStatus("RAW đã nhận nhưng thiếu metadata capture; chưa thể tạo DNG")
                return
            }
            val name = fileName("CINECAM", "dng")
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "DCIM/CINECAM")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            uri?.let {
                context.contentResolver.openOutputStream(it)?.use { out ->
                    DngCreator(chars, result).use { creator -> creator.writeImage(out, image) }
                }
            }
            onStatus("Đã lưu RAW/DNG: $name")
        } catch (e: Exception) { onStatus("Lưu DNG lỗi: ${e.message}") }
    }

    private var lastCaptureResult: TotalCaptureResult? = null

    private fun fileName(prefix: String, ext: String) =
        "${prefix}_${SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())}.$ext"

    fun close() {
        try { session?.close(); session = null; device?.close(); device = null
            jpegReader?.close(); jpegReader = null; rawReader?.close(); rawReader = null
        } catch (_: Exception) {}
    }

    companion object {
        // Avoid a hard dependency on a particular preview output size.
        private val SurfaceTextureClass = android.graphics.SurfaceTexture::class.java
    }
}
