# Yemen Mobile Bridge — Android MVP

Arabic RTL starter app for local network diagnostics on Android. It reports device/OS, active transport, carrier name/code and Android-reported data/voice network types; it can open APN/network settings and share a diagnostic report.

## Build
Open this folder in Android Studio (AGP 8.7.3, compile SDK 35) or push to a GitHub repository and run the included GitHub Actions workflow. The workflow creates a debug APK artifact.

## Important limits
- Android does not expose definitive IMS/VoLTE registration details to ordinary third-party apps on all devices.
- APN write access and radio/modem configuration are restricted. This MVP does not silently modify carrier settings, force IMS registration, or flash modem firmware.
- The bridge/backend and authenticated ChatGPT relay are not implemented in this starter. Do not embed a private API key in the APK.
