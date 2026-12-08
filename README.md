# Camera Spot NXT

**Tagline:** `jaggu_11`

A native Android camera app built with Kotlin and CameraX.

## Features
- Rear and front camera preview
- Photo capture saved to Pictures/CameraSpot
- Video recording saved to Movies/CameraSpot
- Flash/torch toggle
- 1x, 2x and 4x zoom presets
- Google ML Kit Document Scanner with PDF and JPEG export
- Gallery hand-off

## Build
Run `gradle assembleDebug` with JDK 17 and Android SDK 36.

The document scanner is delivered by Google Play services and may need a network connection the first time it is opened.

## Permissions
Camera permission is required for preview and capture. Microphone permission is optional and enables recorded video audio.
