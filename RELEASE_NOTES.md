# NeuTTS Studio 0.1.0 — Development build notes

This is a consolidated development build. The app version and versionCode are intentionally unchanged.

## Included

- Offline speech generation across the NeuTTS, Tiny Voca Hindi, Supertonic 3 and Android System TTS engine adapters.
- Long-text chunking, cancellation, WAV and MP3 output.
- Custom voice creation and voice bundle import/export.
- Files and History library workflows.
- Safer model/voice imports, verified Supertonic model-pack installation and guarded ZIP extraction.
- Audio decoder memory and timeout safeguards.
- Native synthesis cancellation and generation cleanup.
- JVM unit tests for shared audio-buffer invariants and engine-manifest consistency.
- CI build, unit-test execution, signing verification, and APK artifact packaging.

## Still requires consolidated device validation

- Confirm all available engines generate speech on the target device; Android System TTS requires installed offline voice data.
- Cancel during active synthesis, then generate again.
- Repeated long generations and memory/thermal behaviour.
- Low-storage and interrupted-save recovery.
- Confirm History entries and shared files remain consistent after app restart.
- Confirm supported recording formats and WAV/MP3 playback on the target device.

No version number change is included in this build.
