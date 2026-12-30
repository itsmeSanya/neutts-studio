# NeuTTS Studio

Offline AI text-to-speech studio for Android, powered by the NeuTTS CPU engine.

## Current build

- App version: **0.1.0** (versionCode **1**)
- Package: `com.neutts.studio`
- Supported native ABI: `arm64-v8a`
- Minimum Android version: Android 7.0 (API 24)
- Target SDK: 35

## Features

- Offline speech generation using local NeuTTS models and voice files.
- Long-text generation in configurable chunks, assembled into one audio result.
- WAV and MP3 export, including selectable MP3 bitrate.
- CPU thread and chunk-size controls, with saved preferences.
- Custom voice creation from an audio recording and transcript.
- Voice bundle ZIP import/export.
- Shared Documents/NeuTTS Studio library for generated audio and created voices.
- History records, playback controls, seeking, rename, export, and deletion.
- File import validation and guarded ZIP extraction.
- Native synthesis cancellation support.\n- Manifest-driven model catalogue with device compatibility and asset integrity inspection.\n- Resumable HTTPS model downloads with mandatory pinned SHA-256 verification and atomic installation when verified catalogue metadata is available.

## Storage

- Model and working voice files are kept in app-private storage under `files/neutts-models`.
- User-facing files are saved under `Internal Storage/Documents/NeuTTS Studio/`.
- Generated audio is listed in History; the Files tab focuses on models, engine resources, and voices.

## Build

GitHub Actions builds the arm64-v8a NeuTTS engine AAR, then assembles and signs the Android APK. The APK workflow verifies the signing certificate before uploading the artifact.

## Release validation

A successful CI build verifies compilation, packaging, native library inclusion, and APK signing. It does not replace device testing. Native cancellation, low-storage recovery, long-session memory behaviour, and Android media-provider compatibility still require final on-device validation.
