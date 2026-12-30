# NeuTTS Studio

Offline multi-engine AI text-to-speech studio for Android, powered by NeuTTS, Tiny Voca Hindi and Sherpa-ONNX runtimes.

## Current build

- App version: **0.1.0** (versionCode **1**)
- Package: `com.neutts.studio`
- Supported native ABI: `arm64-v8a`
- Minimum Android version: Android 7.0 (API 24)
- Target SDK: 35

## Features

- Offline speech generation using local NeuTTS, Tiny Voca Hindi or Supertonic 3 model files, plus installed Android system TTS voices.
- Independent runtime adapters: NeuTTS (English, voice cloning), Tiny Voca Hindi 5M (Hindi, eight styles), Sherpa-ONNX Supertonic 3 (31 languages, 10 preset speakers, speed control), and Android System TTS (device-installed offline voices).
- Long-text generation in configurable chunks, assembled into one audio result.
- WAV and MP3 export, including selectable MP3 bitrate.
- CPU thread and chunk-size controls, with saved preferences.
- Custom voice creation from an audio recording and transcript.
- Voice bundle ZIP import/export.
- Shared Documents/NeuTTS Studio library for generated audio and created voices.
- History records, playback controls, seeking, rename, export, and deletion.
- File import validation and guarded ZIP extraction.
- Native synthesis cancellation support.
- Separate GGML v0.29 CPU runtime for Tiny Voca Hindi; GGUF model weights are imported separately and are not bundled in the APK.
- Separate Sherpa-ONNX v2.0.4 / ONNX Runtime CPU backend for Supertonic 3; its model pack is downloaded separately and is not bundled in the APK.
- Manifest-driven model catalogue with device compatibility and asset integrity inspection.
- Supertonic 3 verified model-pack download and safe bzip2/tar extraction with rollback.
- Resumable HTTPS model downloads with mandatory pinned SHA-256 verification and atomic installation when verified catalogue metadata is available.

## Android system TTS

- Uses the Android TTS provider already installed on the device. Only voices marked as not requiring a network connection are eligible; the app does not silently fall back to network synthesis.
- Voice data is installed and licensed by the device TTS provider. Use the Audio tab’s “Manage / install Android offline voice data” action, or Android Settings → Text-to-speech output.
- Language availability varies by device and provider. The app reports when an offline voice for the selected language is not installed.

## Model licensing

- Supertonic 3 model weights use OpenRAIL-M, which includes use-based restrictions. The app requests acknowledgement before first use. The runtime is Apache-2.0.
- See `THIRD_PARTY_NOTICES.md` and `docs/SUPERTONIC_ONNX.md`.

## Storage

- Model and working voice files are kept in app-private storage under `files/neutts-models`.
- User-facing files are saved under `Internal Storage/Documents/NeuTTS Studio/`.
- Generated audio is listed in History; the Files tab focuses on models, engine resources, and voices.

## Build

GitHub Actions builds the arm64-v8a NeuTTS engine AAR, then assembles and signs the Android APK. The APK workflow verifies the signing certificate before uploading the artifact.

## Release validation

A successful CI build verifies compilation, packaging, native library inclusion, and APK signing. It does not replace device testing. Native cancellation, low-storage recovery, long-session memory behaviour, and Android media-provider compatibility still require final on-device validation.
