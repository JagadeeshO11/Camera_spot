# Camera Spot NXT 3.0

A native Android camera app built with Kotlin and CameraX, redesigned around a cleaner, viewfinder-first shooting workflow.

## Camera experience
- Full-screen live viewfinder with compact translucent controls and a minimal capture deck
- Dedicated Photo, Video, Pro and Scan modes
- Tap-to-focus and metering with a visible focus indicator
- Exposure compensation slider with direct plus/minus adjustment
- Quick zoom presets with device zoom-range clamping
- Flash Auto/On/Off/Torch, timer, composition grid and front/rear switching
- Haptic shutter feedback and capture confirmation animation
- Detail/Balanced Camera2 processing profiles when the active camera advertises those request keys
- Hardware-gated HDR and Night scene modes. These options appear as active only when the selected camera exposes the corresponding Camera2 scene mode; otherwise CameraSpot reports that the mode is unavailable.
- Pro controls for manual ISO, shutter time and focus distance when the camera exposes the required manual-sensor capabilities
- Video recording, barcode analysis and Google ML Kit document scanning with PDF/JPEG export

## Camera compatibility and image quality

CameraSpot uses CameraX and Camera2 interop. Sensor-level controls and scene modes are capability-checked against the active lens. CameraSpot does not simulate unsupported HDR, Night, manual exposure or lens switching. Final image quality still depends on the phone's sensor, optics, ISP and camera HAL. The Boltt Ace 5G must be tested on-device to confirm which advanced modes its camera exposes.

This release is an Android camera redesign, not a port of Apple's proprietary computational-photography pipeline. Features such as multi-frame Deep Fusion, Photonic Engine processing and Apple's sensor-shift stabilization cannot be reproduced by a third-party app without equivalent hardware and vendor-level access.

## Build
Use JDK 17 and Android SDK 36. The release workflow builds an ARM64 APK and checks 16 KB APK/ELF alignment before retaining the artifact.

The document scanner is delivered by Google Play services and may need a network connection the first time it is opened.

## Permissions
Camera permission is required for preview and capture. Microphone permission is optional and enables recorded video audio.
