# Camera Spot NXT

**Tagline:** `jaggu_11`

A native Android camera app built with Kotlin and CameraX.

## Features
- Rear and front camera preview
- Photo capture saved to Pictures/CameraSpot
- Video recording saved to Movies/CameraSpot
- Flash/torch modes: Auto, On, Off and Torch
- Pro mode with Camera2 manual ISO, shutter speed and manual focus when exposed by the device
- Camera hardware capability detection; unsupported manual controls are clearly disabled
- Camera-HAL photo profiles: Detail and Balanced, applied only when the device advertises the relevant Camera2 request keys
- Tap-to-focus, exposure compensation, focus ring, composition grid and timer
- 1x, 2x and 4x zoom presets
- Google ML Kit Document Scanner with PDF and JPEG export
- Gallery hand-off

## Pro mode compatibility

Manual ISO and shutter speed require the camera to expose the Camera2 `MANUAL_SENSOR` capability. Manual focus requires a supported minimum focus distance. CameraSpot reads these capabilities at runtime and does not advertise unavailable controls as working. The Boltt Ace must be tested on-device to confirm which controls its camera HAL exposes.

## Build
Run `gradle assembleDebug` with JDK 17 and Android SDK 36.

The document scanner is delivered by Google Play services and may need a network connection the first time it is opened.

## Permissions
Camera permission is required for preview and capture. Microphone permission is optional and enables recorded video audio.
