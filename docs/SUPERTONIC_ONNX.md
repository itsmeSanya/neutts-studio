# Stage 4 — Sherpa-ONNX runtime and Supertonic 3

## Runtime family
This stage adds Sherpa-ONNX v2.0.4 as an independent Android runtime adapter. The library is distributed under Apache-2.0 and uses ONNX Runtime for local CPU inference. It is not routed through NeuTTS or the Tiny Voca ggml runtime.

## First model
Supertonic 3 int8, release archive dated 2026-05-11:
- 31 languages: English, Hindi, Korean, Japanese, Arabic, Bulgarian, Czech, Danish, German, Greek, Spanish, Estonian, Finnish, French, Croatian, Hungarian, Indonesian, Italian, Lithuanian, Latvian, Dutch, Polish, Portuguese, Romanian, Russian, Slovak, Slovenian, Swedish, Turkish, Ukrainian and Vietnamese.
- 10 preset speaker IDs.
- 24 kHz mono audio, CPU inference, generation speed control.
- Model license: OpenRAIL-M. The user must comply with its use-based restrictions; the app displays an acceptance notice before first generation.
- Runtime license: Apache-2.0.

Official Sherpa-ONNX model archive:
`sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2`
URL: https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2
Size: 128,774,318 bytes
SHA-256: `82fa96f91c4ef8abaae3a14a3f4153facf88bed821d1f7331cec2700f432c427`

The archive is downloaded only after explicit user action. It is checked against the pinned size and SHA-256 before installation. Extraction accepts only the seven expected regular files, rejects unsafe paths and duplicates, caps expanded size, stages all files, and rolls back on installation failure. The downloaded archive is removed after successful installation.

## App workflow
1. Open Files → Model catalogue.
2. Tap Download & install on the Supertonic 3 pack card.
3. Wait for the verified archive to download and install.
4. In Audio Studio select Supertonic 3, choose a language, one of ten speakers and a generation speed.
5. Generate offline. Audio uses the shared playback, History, WAV and MP3 path.

## Limitations
- Preset voices only; this adapter does not create custom voice embeddings.
- The app receives the complete generated audio buffer; the native callback is used for cooperative cancellation, not live playback streaming.
- Supertonic 3 is a distinct model with OpenRAIL-M restrictions. It is not a permissive Apache-licensed model.
- Device synthesis speed and memory usage still require the final consolidated on-device test.
