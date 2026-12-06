package com.chiranth7.vaultx.qrscanner

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.graphics.toColorInt
import com.chiranth7.vaultx.R
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.chiranth7.vaultx.VaultXApplication
import com.chiranth7.vaultx.ui.components.isObscuredTouchEvent
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class QrScannerActivity : AppCompatActivity() {
  private lateinit var previewView: PreviewView
  private lateinit var torchBtn: ScannerCircleIconButton
  private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
  private val found = AtomicBoolean(false)
  private var camera: Camera? = null
  private var torchEnabled = false

  private val qrReader = QRCodeReader()
  private val decodeHints: Map<DecodeHintType, Any> = mapOf(
    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    DecodeHintType.TRY_HARDER to true
  )

  private val requestPermissionLauncher =
    registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        startCamera()
      } else {
        val permanentlyDenied = !ActivityCompat.shouldShowRequestPermissionRationale(
          this,
          Manifest.permission.CAMERA
        )
        finishWithError(
          if (permanentlyDenied) ERROR_CAMERA_PERMANENTLY_DENIED else "CAMERA_PERMISSION_DENIED"
        )
      }
    }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    if (intent.getBooleanExtra(EXTRA_FLAG_SECURE, true)) {
      window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      setRecentsScreenshotEnabled(false)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      runCatching { window.setHideOverlayWindows(true) }
    }

    val root = FrameLayout(this).apply {
      filterTouchesWhenObscured = true
      setBackgroundColor(Color.BLACK)
      layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
      )
    }

    previewView = PreviewView(this).apply {
      implementationMode = PreviewView.ImplementationMode.COMPATIBLE
      layoutParams = FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT
      )
    }
    root.addView(previewView)

    val overlay = ViewfinderOverlayView(this).apply {
      layoutParams = FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT
      )
    }
    root.addView(overlay)

    val topBar = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      val padH = dp(16)
      val padV = dp(12)
      setPadding(padH, padV, padH, padV)
      layoutParams = FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.WRAP_CONTENT,
        Gravity.TOP
      )
    }

    val btnSize = dp(48)
    val closeBtn = ScannerCircleIconButton(this, kind = ScannerIconKind.CLOSE).apply {
      contentDescription = "Cancel"
      layoutParams = LinearLayout.LayoutParams(btnSize, btnSize)
      setOnClickListener {
        setResult(Activity.RESULT_CANCELED)
        finish()
      }
    }

    val titleView = TextView(this).apply {
      text = getString(R.string.qr_scanner_title)
      setTextColor(Color.WHITE)
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
      typeface = Typeface.DEFAULT_BOLD
      gravity = Gravity.CENTER
      layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    torchBtn = ScannerCircleIconButton(this, kind = ScannerIconKind.FLASH).apply {
      contentDescription = "Toggle Flash"
      layoutParams = LinearLayout.LayoutParams(btnSize, btnSize)
      visibility = View.INVISIBLE
      setOnClickListener {
        val cam = camera ?: return@setOnClickListener
        if (cam.cameraInfo.hasFlashUnit()) {
          torchEnabled = !torchEnabled
          cam.cameraControl.enableTorch(torchEnabled)
          setActive(torchEnabled)
          contentDescription = if (torchEnabled) "Flash On" else "Flash Off"
        }
      }
    }

    topBar.addView(closeBtn)
    topBar.addView(titleView)
    topBar.addView(torchBtn)
    root.addView(topBar)

    val hintView = TextView(this).apply {
      text = getString(R.string.qr_scanner_hint)
      setTextColor("#E5E7EB".toColorInt())
      setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
      gravity = Gravity.CENTER
      setPadding(dp(24), dp(16), dp(24), dp(48))
      layoutParams = FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.WRAP_CONTENT,
        Gravity.BOTTOM
      )
    }
    root.addView(hintView)

    ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
      val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
      topBar.setPadding(dp(16), bars.top + dp(12), dp(16), dp(12))
      hintView.setPadding(dp(24), dp(16), dp(24), bars.bottom + dp(40))
      insets
    }

    setContentView(root)

    if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
      startCamera()
    } else {
      requestPermissionLauncher.launch(Manifest.permission.CAMERA)
    }
  }

  private fun startCamera() {
    val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
    cameraProviderFuture.addListener({
      if (isFinishing || isDestroyed) return@addListener
      try {
        val cameraProvider = cameraProviderFuture.get()
        if (isFinishing || isDestroyed) return@addListener
        val preview = Preview.Builder().build().also {
          it.setSurfaceProvider(previewView.surfaceProvider)
        }

        val imageAnalysis = ImageAnalysis.Builder()
          .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
          .build()
          .also { analysis ->
            analysis.setAnalyzer(analysisExecutor) { imageProxy ->
              analyzeFrame(imageProxy)
            }
          }

        cameraProvider.unbindAll()
        val boundCamera = cameraProvider.bindToLifecycle(
          this,
          CameraSelector.DEFAULT_BACK_CAMERA,
          preview,
          imageAnalysis
        )
        camera = boundCamera
        if (boundCamera.cameraInfo.hasFlashUnit()) {
          torchBtn.visibility = View.VISIBLE
        }
      } catch (e: Exception) {
        if (!isFinishing && !isDestroyed) {
          finishWithError(e.message ?: "Unable to start camera.")
        }
      }
    }, ContextCompat.getMainExecutor(this))
  }

  private fun analyzeFrame(imageProxy: ImageProxy) {
    try {
      if (found.get()) return
      val plane = imageProxy.planes.firstOrNull() ?: return
      val buffer = plane.buffer
      val remaining = buffer.remaining()
      val rowStride = plane.rowStride
      val width = imageProxy.width
      val height = imageProxy.height
      if (width <= 0 || height <= 0 || rowStride < width) return

      val bytes = ByteArray(maxOf(remaining, rowStride * height))
      buffer.get(bytes, 0, remaining)

      val source = PlanarYUVLuminanceSource(
        bytes,
        rowStride,
        height,
        0,
        0,
        width,
        height,
        false
      )

      val decoded = decodeSource(source) ?: decodeSource(source.invert())
      if (decoded != null && found.compareAndSet(false, true)) {
        runOnUiThread {
          val data = Intent().putExtra(EXTRA_QR_RESULT, decoded)
          setResult(Activity.RESULT_OK, data)
          finish()
        }
      }
    } finally {
      imageProxy.close()
    }
  }

  private fun decodeSource(source: com.google.zxing.LuminanceSource): String? {
    return try {
      val bitmap = BinaryBitmap(HybridBinarizer(source))
      qrReader.decode(bitmap, decodeHints).text
    } catch (_: NotFoundException) {
      null
    } catch (_: Exception) {
      null
    } finally {
      qrReader.reset()
    }
  }

  private fun finishWithError(error: String) {
    val data = Intent().putExtra(EXTRA_QR_ERROR, error)
    setResult(Activity.RESULT_CANCELED, data)
    finish()
  }

  override fun onUserInteraction() {
    super.onUserInteraction()
    (application as? VaultXApplication)?.onActiveUserInteraction()
  }

  override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
    if (ev != null && isObscuredTouchEvent(ev)) {
      return false
    }
    return super.dispatchTouchEvent(ev)
  }

  override fun onDestroy() {
    super.onDestroy()
    analysisExecutor.shutdown()
  }

  private fun dp(value: Int): Int {
    return TypedValue.applyDimension(
      TypedValue.COMPLEX_UNIT_DIP,
      value.toFloat(),
      resources.displayMetrics
    ).toInt()
  }

  companion object {
    const val EXTRA_QR_RESULT = "qr_result"
    const val EXTRA_QR_ERROR = "qr_error"
    const val EXTRA_FLAG_SECURE = "flag_secure"
    const val ERROR_CAMERA_PERMANENTLY_DENIED = "CAMERA_PERMISSION_PERMANENTLY_DENIED"
  }
}

private enum class ScannerIconKind { CLOSE, FLASH }

private class ScannerCircleIconButton @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
  defStyleAttr: Int = 0,
  private val kind: ScannerIconKind = ScannerIconKind.CLOSE
) : View(context, attrs, defStyleAttr) {
  private var active = false
  private val dpScale = resources.displayMetrics.density
  private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.argb(135, 18, 22, 30)
  }
  private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = 1.2f * dpScale
    color = Color.argb(65, 255, 255, 255)
  }
  private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeCap = Paint.Cap.ROUND
    strokeJoin = Paint.Join.ROUND
    strokeWidth = 2.6f * dpScale
    color = Color.WHITE
  }
  private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = "#FBBF24".toColorInt()
  }
  private val flashPath = Path()

  init {
    isClickable = true
    isFocusable = true
  }

  fun setActive(isOn: Boolean) {
    active = isOn
    bgPaint.color = if (isOn) Color.argb(72, 251, 191, 36) else Color.argb(135, 18, 22, 30)
    rimPaint.color = if (isOn) Color.argb(170, 251, 191, 36) else Color.argb(65, 255, 255, 255)
    invalidate()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val cx = width / 2f
    val cy = height / 2f
    val radius = minOf(width, height) / 2f - 1.5f * dpScale
    canvas.drawCircle(cx, cy, radius, bgPaint)
    canvas.drawCircle(cx, cy, radius, rimPaint)

    when (kind) {
      ScannerIconKind.CLOSE -> {
        val arm = 8.5f * dpScale
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = 2.6f * dpScale
        canvas.drawLine(cx - arm, cy - arm, cx + arm, cy + arm, strokePaint)
        canvas.drawLine(cx + arm, cy - arm, cx - arm, cy + arm, strokePaint)
      }
      ScannerIconKind.FLASH -> {
        val s = dpScale
        flashPath.reset()
        flashPath.moveTo(cx + 1.8f * s, cy - 10.5f * s)
        flashPath.lineTo(cx - 7.5f * s, cy + 1.0f * s)
        flashPath.lineTo(cx - 0.6f * s, cy + 1.0f * s)
        flashPath.lineTo(cx - 2.2f * s, cy + 10.5f * s)
        flashPath.lineTo(cx + 7.5f * s, cy - 1.0f * s)
        flashPath.lineTo(cx + 0.6f * s, cy - 1.0f * s)
        flashPath.close()

        if (active) {
          canvas.drawPath(flashPath, fillPaint)
          strokePaint.color = "#FBBF24".toColorInt()
          strokePaint.strokeWidth = 1.6f * s
          canvas.drawPath(flashPath, strokePaint)
        } else {
          strokePaint.color = Color.WHITE
          strokePaint.strokeWidth = 2.1f * s
          canvas.drawPath(flashPath, strokePaint)
        }
      }
    }
  }
}

private class ViewfinderOverlayView(context: Context) : View(context) {
  private val scrimPaint = Paint().apply {
    color = Color.argb(165, 0, 0, 0)
  }
  private val clearPaint = Paint().apply {
    xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    isAntiAlias = true
  }
  private val borderPaint = Paint().apply {
    color = "#3B82F6".toColorInt()
    style = Paint.Style.STROKE
    strokeWidth = 6f
    isAntiAlias = true
  }
  private val boxRect = RectF()

  init {
    setLayerType(LAYER_TYPE_SOFTWARE, null)
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)

    val size = minOf(width, height) * 0.66f
    val left = (width - size) / 2f
    val top = (height - size) / 2f
    val radius = 36f
    boxRect.set(left, top, left + size, top + size)

    canvas.drawRoundRect(boxRect, radius, radius, clearPaint)
    canvas.drawRoundRect(boxRect, radius, radius, borderPaint)
  }
}
