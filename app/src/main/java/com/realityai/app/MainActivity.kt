package com.realityai.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var scanButton: Button
    private lateinit var switchCameraButton: Button
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private var scanning = false
    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var cameraProvider: ProcessCameraProvider? = null
    private var detector: ObjectDetector? = null
    private var labeler: ImageLabeler? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startScanner() else status.text = "Camera permission is needed to scan."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 13, 24)
        window.navigationBarColor = Color.rgb(8, 13, 24)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 24, 22, 20)
            setBackgroundColor(Color.rgb(8, 13, 24))
        }
        val heading = TextView(this).apply {
            text = "REALITY AI"
            textSize = 27f
            setTextColor(Color.rgb(85, 230, 208))
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "See the world. Understand more."
            textSize = 14f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
        }
        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        status = TextView(this).apply {
            text = "Camera is off. Tap Scan when you're ready."
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(4, 16, 4, 12)
        }
        switchCameraButton = Button(this).apply {
            text = "SWITCH TO FRONT CAMERA"
            visibility = android.view.View.GONE
            setOnClickListener { switchCamera() }
        }
        scanButton = Button(this).apply {
            text = "START SCAN"
            setOnClickListener {
                if (scanning) stopScanner()
                else if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startScanner()
                else permissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }

        root.addView(heading)
        root.addView(subtitle)
        root.addView(previewView, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = 20; bottomMargin = 8 })
        root.addView(switchCameraButton)
        root.addView(status)
        root.addView(scanButton)
        setContentView(root)
    }

    private fun startScanner() {
        if (scanning) return
        scanning = true
        lensFacing = CameraSelector.LENS_FACING_BACK
        scanButton.text = "STOP SCAN"
        switchCameraButton.visibility = android.view.View.VISIBLE
        updateSwitchButton()
        status.text = "Starting main camera…"

        val options = ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()
        detector?.close()
        labeler?.close()
        detector = ObjectDetection.getClient(options)
        labeler = ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.55f).build())

        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            if (!scanning || isFinishing || isDestroyed) return@addListener
            cameraProvider = providerFuture.get()
            bindSelectedCamera()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindSelectedCamera() {
        val provider = cameraProvider ?: return
        if (!scanning) return

        val selector = if (lensFacing == CameraSelector.LENS_FACING_BACK)
            CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA

        if (!provider.hasCamera(selector)) {
            status.text = if (lensFacing == CameraSelector.LENS_FACING_FRONT)
                "Front camera is not available on this device."
            else "Main camera is not available on this device."
            return
        }

        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()

        analysis.setAnalyzer(cameraExecutor) { proxy ->
            val mediaImage = proxy.image
            if (mediaImage == null) {
                proxy.close()
                return@setAnalyzer
            }
            val activeDetector = detector
            val activeLabeler = labeler
            if (activeDetector == null || activeLabeler == null || !scanning) {
                proxy.close()
                return@setAnalyzer
            }
            val image = InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
            val objectTask = activeDetector.process(image)
            val labelTask = activeLabeler.process(image)
            Tasks.whenAllComplete(objectTask, labelTask).addOnCompleteListener {
                val objects = if (objectTask.isSuccessful) objectTask.result ?: emptyList() else emptyList()
                val labels = if (labelTask.isSuccessful) labelTask.result ?: emptyList() else emptyList()
                val summary = buildString {
                    append("Objects detected: ${objects.size}")
                    if (objects.isNotEmpty()) {
                        append("\\n\\nTracked objects:")
                        objects.take(6).forEachIndexed { index, obj ->
                            val category = obj.labels.firstOrNull()?.text ?: "Unclassified object"
                            append("\\n${index + 1}. $category")
                        }
                    }
                    if (labels.isNotEmpty()) {
                        append("\\n\\nRecognized in camera view:")
                        labels.sortedByDescending { it.confidence }.take(6).forEach { label ->
                            append("\\n• ${label.text} — ${(label.confidence * 100).toInt()}%")
                        }
                    }
                    if (objects.isEmpty() && labels.isEmpty()) append("\\nPoint the camera at an object in good light.")
                }
                runOnUiThread { if (scanning) status.text = summary }
                proxy.close()
            }
        }

        try {
            provider.unbindAll()
            provider.bindToLifecycle(this, selector, preview, analysis)
            updateSwitchButton()
            status.text = if (lensFacing == CameraSelector.LENS_FACING_BACK)
                "Main camera active. Live scan is running."
            else "Front camera active. Live scan is running."
        } catch (e: Exception) {
            status.text = "Could not switch camera: ${e.localizedMessage ?: "please try again"}"
        }
    }

    private fun switchCamera() {
        if (!scanning) return
        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK)
            CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
        status.text = "Switching camera…"
        bindSelectedCamera()
    }

    private fun updateSwitchButton() {
        switchCameraButton.text = if (lensFacing == CameraSelector.LENS_FACING_BACK)
            "SWITCH TO FRONT CAMERA" else "SWITCH TO MAIN CAMERA"
    }

    private fun stopScanner() {
        scanning = false
        cameraProvider?.unbindAll()
        detector?.close()
        detector = null
        labeler?.close()
        labeler = null
        scanButton.text = "START SCAN"
        switchCameraButton.visibility = android.view.View.GONE
        status.text = "Scan stopped. Camera is off."
    }

    override fun onPause() {
        if (scanning) stopScanner()
        super.onPause()
    }

    override fun onDestroy() {
        cameraProvider?.unbindAll()
        detector?.close()
        labeler?.close()
        cameraExecutor.shutdown()
        super.onDestroy()
    }
}
