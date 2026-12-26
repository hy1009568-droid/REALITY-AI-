# REALITY AI

An Android visual-intelligence starter app.

## Current implementation
- Camera starts only after the user taps **START SCAN** and grants camera permission.
- On-device ML Kit object detection in stream mode.
- Live preview and detected object labels.
- Latest-frame analysis to avoid building up a camera-frame queue.
- GitHub Actions workflow builds a debug APK on pushes to main and manual workflow dispatch.

## Build
Requires JDK 17, Android SDK platform 35 and Gradle 8.9.

```bash
gradle assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Privacy
Camera access is requested only after the user starts scanning. This starter does not upload camera frames to a cloud service.

## Planned, not yet implemented
Cloud multimodal Q&A, OCR interface, voice interaction, scan history, AR measurement, bounding-box overlays and release signing. These must be implemented and tested before describing them as available.
