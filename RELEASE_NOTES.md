# NeuTTS Studio 0.1.0 — Development build notes

This is a consolidated development build. The app version and versionCode are intentionally unchanged.

## Included

- Offline CPU speech generation and long-text chunking.
- WAV and MP3 output with selectable MP3 bitrate.
- Custom voice creation and voice bundle import/export.
- Files and History library workflows.
- Safer model/voice imports and ZIP validation.
- Audio decoder memory and timeout safeguards.
- Native streaming synthesis cancellation.
- Improved generation cleanup and safeguards against oversized audio buffers.
- CI build, signing verification, and APK artifact packaging.

## Still requires device validation

- Cancel during an active native synthesis section, then generate again.
- Cancel while the engine is opening.
- Repeated long generations and memory/thermal behaviour.
- Low-storage and interrupted-save recovery.
- Confirm History entries and shared files remain consistent after app restart.
- Confirm supported recording formats on the target Android device.

No version number change is included in this build.
