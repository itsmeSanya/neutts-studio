# Universal TTS Engine Architecture — Stage 1

## Goal

Keep the existing NeuTTS experience working while making the application independent of any one TTS runtime. Future models may use unrelated runtimes (native C++, ONNX Runtime, GGUF-based runtimes, or another backend). A model file extension does not identify a compatible runtime.

## Layer boundaries

1. **Studio UI and workflows** — text entry, voice selection, chunking, progress, playback, export, Files and History.
2. **Engine-neutral contract** — `TtsEngine`, `SpeechRequest`, `EngineSessionRequest`, `AudioBuffer`, and optional capabilities.
3. **Engine adapters** — one adapter per actual runtime/API family. Adapters own model/session lifecycle and translate native output into `AudioBuffer`.
4. **Model manifests and registry** — model identity, runtime identity, language and capability declarations, required files, ABI/API constraints, sample rate and licensing metadata.
5. **Shared audio and library services** — continue to own playback, WAV/MP3 export, persistence and History. They must not depend on a specific engine.

## Engine lifecycle

- Create an adapter by stable model ID through `EngineRegistry`.
- Open it with a model directory, a logical voice ID, an optional engine-neutral voice asset reference, language and CPU thread count.
- Submit text using `SpeechRequest`.
- Return normalized interleaved float PCM with an explicit sample rate and channel count.
- Forward cancellation to the active backend.
- Always close the session in a `finally` block.

A backend that cannot provide a declared feature must report it as unsupported. The UI must not expose a control as functional merely because another model supports it.

## Model manifest requirements

Each model profile records:

- Stable ID, display name, model version and runtime ID.
- License identifier and audited upstream source references.
- Supported languages and voice/style/cloning/speed/streaming/cancellation capabilities.
- Every required asset, its role, whether synthesis or voice creation needs it, expected size, pinned SHA-256 and download URL when verified.
- Supported Android ABIs, minimum Android API, CPU support and expected audio sample rate.
- Runtime dependencies and model-specific preparation requirements (documented with the adapter/profile as they are implemented).

Hashes and download URLs are deliberately not fabricated. They must be checked against the exact upstream release before a downloader is allowed to use them.

## Current engine profiles

### NeuTTS

- Runtime: `neutts-native`, backed by the existing NeuTTS AAR and JNI library.
- English synthesis, .mtv voice references and optional custom voice creation.
- Existing backbone, decoder and voice encoder GGUF files plus bundled `neutts-data`.

### Tiny Voca Hindi 5M

- Runtime: `tiny-voca-ggml`, a separate upstream ggml v0.29.0 implementation with its own JNI bridge.
- Hindi only, one built-in female voice, eight styles, 24 kHz mono output.
- Requires `tts_hi_5m_q8_0.gguf`, imported separately; no weights are bundled in the APK.
- Does not support cloning, streaming or speed control. See `docs/TINY_VOCA_HINDI.md` for source pin, licensing and limitations.

### Supertonic 3\n\n- Runtime: `sherpa-onnx` v2.0.4 / ONNX Runtime CPU backend.\n- Supertonic 3 int8 model: 31 languages, 10 preset speaker IDs, 24 kHz mono, speed control.\n- Seven ONNX/config/tokenizer/voice assets are downloaded from the official release archive after SHA-256 verification, then extracted transactionally.\n- Model weights use OpenRAIL-M; runtime uses Apache-2.0. See `docs/SUPERTONIC_ONNX.md`.\n- The current adapter uses the runtime callback for cooperative cancellation but returns complete audio buffers to the shared Studio pipeline.\n\n## Legacy NeuTTS profile details

- Runtime: `neutts-native`, backed by the existing NeuTTS AAR and JNI library.
- Assets: backbone, decoder and voice encoder GGUF files, plus the existing bundled `neutts-data` resources.
- ABI: arm64-v8a; Android API 24+.
- Audio contract: mono float PCM at 24 kHz.
- Current app voice workflow: .mtv voice file and transcript.
- The app continues using the existing local import/storage flow. The shared session contract uses a logical voice ID and optional asset reference; only the NeuTTS adapter interprets that reference as an .mtv file plus transcript. No downloader or model migration is introduced in Stage 1.

## Compatibility and correctness

- GGUF is a container format, not a universal inference API. Two GGUF models may require completely different tokenizer, graph, phonemizer, vocoder or native runtime implementations.
- Runtime license, model-weight license and auxiliary dependency licenses must be reviewed separately.
- Model file size alone is not enough to decide compatibility. ABI, peak memory, CPU latency, sample rate, quantization, dependencies and cancellation support also matter.
- Generation output must pass through the common audio contract before reaching the existing playback/export/history pipeline.

## Stage 1 scope

Included: shared contracts, initial NeuTTS manifest, registry/factory, NeuTTS adapter, generation and custom voice workflow routing through the adapter, and this architecture record.

Not included: model downloads, model switching UI, new runtime binaries, new TTS model weights, or claims that Hindi is supported by NeuTTS. Those belong to later stages after each model/runtime is audited.
