# Stage 3 — Tiny Voca Hindi 5M engine integration

## Why this model first
The first additional runtime is RL10x/Tiny Voca Hindi 5M. It is a Hindi-only, 5.33M-parameter model with an approximately 7.44 MB Q8_0 GGUF, one built-in female voice, and eight speaking styles. Its upstream project provides a dedicated C++/ggml engine and Hindi Devanagari G2P/text normalization. The model card demonstrates CPU inference and long passages.

Upstream model: https://huggingface.co/RL10x/tiny-voca-hindi-5m
Pinned source revision: `e437154f411a62df5fdeb5e828d1003944ebba96`
Model weights: CC BY 4.0; trained on AI4Bharat Rasa (CC BY 4.0).
Engine source: Apache-2.0. ggml: MIT.

## Runtime boundary
Tiny Voca Hindi is not sent to the NeuTTS native API even though both model files use GGUF. The Android CMake build fetches the pinned Tiny Voca Hindi C++ source and ggml v0.29.0, builds a separate static engine and packages a dedicated JNI shared library. The model weights are not included in the APK.

## App workflow
- Select **Tiny Voca Hindi 5M • Hindi** in Audio Studio.
- Import `tts_hi_5m_q8_0.gguf` using the model import action.
- Choose one of eight styles: neutral, conv, happy, sad, anger, fear, surprise, disgust.
- Generate speech through the common `TtsEngine` / `AudioBuffer` contract. Shared chunking, playback, WAV/MP3 saving and History remain in the app layer.
- The model has one built-in female voice. It does not support user voice cloning or multiple speakers.

## Runtime behaviour
The C++ bridge loads the GGUF using `TtsModel::load`, normalizes Hindi text, phonemizes with the upstream `HindiG2P`, selects the model's style index, and returns 24 kHz mono float PCM. The model's current API is non-streaming; app-level text chunks keep output bounded. Cancellation is cooperative: the current native synthesis call completes before the bridge discards its result.

## Scope and limitations
- Hindi only. This adapter does not claim Bengali, Urdu, Tamil or the other Indic languages.
- One female voice; no voice cloning.
- No streaming or speed control.
- The GGUF must be imported separately; the APK contains runtime code and notices, not the model weights.
- The current model file has no audited pinned SHA-256 and URL in the catalogue, so the download manager intentionally does not enable one-tap download for it.
- The separate Tiny Voca Indic 30M sibling covers 14 languages but its C++ frontend dynamically loads eSpeak NG (GPL-3.0). It is deferred until its runtime, data files, and redistribution/licensing obligations are integrated and reviewed.

## Licensing notices
Apache-2.0 and ggml MIT license texts plus the Tiny Voca upstream NOTICE are included in app assets under `assets/third_party/`. The model-weight license and attribution are documented in the model manifest and the upstream model card.
