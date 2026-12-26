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
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var status: TextView
    private lateinit var scanButton: Button
    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private var scanning = false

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
        }
        status = TextView(this).apply {
            text = "Camera is off. Tap Scan when you're ready."
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(4, 16, 4, 16)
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
        root.addView(previewView, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = 20; bottomMargin = 10 })
        root.addView(status)
        root.addView(scanButton)
        setContentView(root)
    }

    private fun startScanner() {
        if (scanning) return
        scanning = true
        scanButton.text = "STOP SCAN"
        status.text = "Starting camera…"
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val options = ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
                .enableClassification()
                .build()
            val detector = ObjectDetection.getClient(options)
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(cameraExecutor) { proxy ->
                val mediaImage = proxy.image
                if (mediaImage == null) { proxy.close(); return@setAnalyzer }
                val image = InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
                detector.process(image)
                    .addOnSuccessListener { objects ->
                        val summary = if (objects.isEmpty()) "Scanning… no objects detected yet." else
                            objects.take(5).mapIndexed { index, obj ->
                                val label = obj.labels.firstOrNull()?.text ?: "Object"
                                "${index + 1}. $label"
                            }.joinToString("\n")
                        runOnUiThread { if (scanning) status.text = summary }
                    }
                    .addOnFailureListener { error ->
                        runOnUiThread { if (scanning) status.text = "Detection issue: ${error.localizedMessage ?: "try again"}" }
                    }
                    .addOnCompleteListener { proxy.close() }
            }
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                status.text = "Live scan active. Point the camera at an object."
            } catch (e: Exception) {
                scanning = false
                scanButton.text = "START SCAN"
                status.text = "Could not start camera: ${e.localizedMessage}"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun stopScanner() {
        scanning = false
        ProcessCameraProvider.getInstance(this).addListener({
            ProcessCameraProvider.getInstance(this).get().unbindAll()
        }, ContextCompat.getMainExecutor(this))
        scanButton.text = "START SCAN"
        status.text = "Scan stopped. Camera is off."
        previewView.bitmap?.recycle()
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
    }
}
