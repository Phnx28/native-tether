package app.tether.client.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.tether.client.R
import app.tether.core.PairingCode
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

class PairActivity : Activity() {
    private val camThread = HandlerThread("pair-camera").apply { start() }
    private val cam = Handler(camThread.looper)
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var preview: TextureView? = null
    @Volatile private var done = false
    private val qr = QRCodeReader()
    private val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true)

    private var hintText by mutableStateOf("")
    private var hintWarn by mutableStateOf(false)
    private var manualCode by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hintText = getString(R.string.pair_scan_hint)
        val cv = ComposeView(this).apply {
            installFallbackOwners()
            setContent {
                TetherCouiTheme { PairScreen() }
            }
        }
        setContentView(cv)
        fitSystemBars(cv)
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
        }
    }

    @Composable
    private fun PairScreen() {
        val muted = colorResource(R.color.muted)
        val warn = colorResource(R.color.warn)
        val text = colorResource(R.color.text)
        val accent = colorResource(R.color.accent)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorResource(R.color.background))
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            Spacer(modifier = Modifier.height(8.dp))
            CouiText(text = stringResource(R.string.pair_title), size = 24f, medium = true)
            Spacer(modifier = Modifier.height(6.dp))
            CouiText(text = hintText, size = 14f, color = if (hintWarn) warn else muted)
            Spacer(modifier = Modifier.height(4.dp))
            CouiText(text = stringResource(R.string.pair_guide), size = 13f, color = muted)
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(CouiCardShape)
                    .background(colorResource(R.color.surface)),
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        TextureView(ctx).also { tv ->
                            preview = tv
                            if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                startCamera()
                            }
                        }
                    },
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            CouiCard(paddingDp = 14) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (manualCode.isEmpty()) {
                        CouiText(text = stringResource(R.string.pair_manual_hint), size = 15f, color = muted)
                    }
                    BasicTextField(
                        value = manualCode,
                        onValueChange = { manualCode = it },
                        singleLine = true,
                        cursorBrush = SolidColor(accent),
                        textStyle = TextStyle(
                            fontFamily = BeVietnamPro,
                            fontSize = 15.sp,
                            color = text,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CouiPillButton(
                    text = stringResource(android.R.string.cancel),
                    modifier = Modifier.weight(1f),
                    onClick = { finish() },
                )
                CouiPillButton(
                    text = stringResource(R.string.pair),
                    primary = true,
                    modifier = Modifier.weight(1f),
                    onClick = { use(manualCode) },
                )
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startCamera()
        else {
            hintText = getString(R.string.pair_no_camera)
            hintWarn = false
        }
    }

    override fun onResume() {
        super.onResume()
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
    }

    override fun onPause() {
        stopCamera()
        super.onPause()
    }

    override fun onDestroy() {
        camThread.quitSafely()
        super.onDestroy()
    }

    private fun use(text: String) {
        val code = PairingCode.parse(text) ?: run {
            hintText = getString(R.string.pair_bad_code)
            hintWarn = true
            return
        }
        done = true
        app.pair(code)
        finish()
    }

    private fun startCamera() {
        if (device != null) return
        val tv = preview ?: return
        if (tv.isAvailable) openCamera()
        else tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(s: SurfaceTexture, w: Int, h: Int) = openCamera()
            override fun onSurfaceTextureSizeChanged(s: SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(s: SurfaceTexture) = true
            override fun onSurfaceTextureUpdated(s: SurfaceTexture) {}
        }
    }

    @SuppressLint("MissingPermission")
    private fun openCamera() {
        val tv = preview ?: return
        val cm = getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK }
            ?: cm.cameraIdList.firstOrNull() ?: return
        val map = cm.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
        val size = map.getOutputSizes(ImageFormat.YUV_420_888).filter { it.width <= 1280 }.maxByOrNull { it.width * it.height } ?: Size(640, 480)
        val r = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2)
        reader = r
        r.setOnImageAvailableListener({ ir ->
            val img = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                if (done) return@setOnImageAvailableListener
                val plane = img.planes[0]
                val buf = plane.buffer
                val data = ByteArray(buf.remaining()).also { buf.get(it) }
                val src = PlanarYUVLuminanceSource(data, plane.rowStride, img.height, 0, 0, img.width, img.height, false)
                val text = runCatching { qr.decode(BinaryBitmap(HybridBinarizer(src)), hints).text }.getOrNull()
                qr.reset()
                if (text != null && PairingCode.parse(text) != null) {
                    done = true
                    runOnUiThread { use(text) }
                }
            } finally {
                img.close()
            }
        }, cam)
        try {
            cm.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(d: CameraDevice) {
                    device = d
                    val st = tv.surfaceTexture ?: return
                    st.setDefaultBufferSize(size.width, size.height)
                    val surface = Surface(st)
                    @Suppress("DEPRECATION")
                    d.createCaptureSession(listOf(surface, r.surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(s: CameraCaptureSession) {
                            session = s
                            val req = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                addTarget(surface)
                                addTarget(r.surface)
                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                            }.build()
                            runCatching { s.setRepeatingRequest(req, null, cam) }
                        }
                        override fun onConfigureFailed(s: CameraCaptureSession) {
                            runOnUiThread { hintText = getString(R.string.pair_no_camera) }
                        }
                    }, cam)
                }
                override fun onDisconnected(d: CameraDevice) { d.close(); device = null }
                override fun onError(d: CameraDevice, error: Int) { d.close(); device = null }
            }, cam)
        } catch (_: Throwable) {
            hintText = getString(R.string.pair_no_camera)
        }
    }

    private fun stopCamera() {
        runCatching { session?.close() }; session = null
        runCatching { device?.close() }; device = null
        runCatching { reader?.close() }; reader = null
    }
}
