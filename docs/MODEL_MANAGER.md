# Stage 2 — Model Manager

## Catalogue and compatibility
The model catalogue is derived from `EngineRegistry.availableManifests()`. Each profile exposes runtime ID, model version, licence metadata, languages, voice modes, ABI/API constraints, CPU and generation capabilities, and every required asset. The Files page inspects the installed assets and reports missing or invalid files.

## Integrity
The manager checks declared expected byte size and SHA-256 values. A missing asset is distinct from an invalid installed asset. Catalogue hashes are optional for inspection because the current NeuTTS profile has no audited hash values; they are mandatory for remote downloads.

## Downloads
`ModelManager.downloadAsset` supports HTTPS, HTTP Range resume, bounded timeouts, progress callbacks, cancellation, expected-size checks, mandatory SHA-256 verification, fsync, and atomic replacement with rollback. It refuses non-HTTPS URLs and refuses any download without a pinned 64-character SHA-256. This prevents an unverified link or mutable model repository from being treated as trusted.

## Installation and removal
Downloads are staged as hidden partial files and become visible only after validation. The manager exposes manifest-scoped asset removal. Existing app import workflows remain available and continue to validate file names and non-empty contents.

## Current catalogue limitation
NeuTTS model weights currently have no audited, pinned HTTPS URLs and SHA-256 values in the manifest. The manager therefore displays the requirements and local installation state but deliberately does not offer an unsafe one-tap download. Verified upstream metadata must be added per exact release before download is enabled. Runtime binaries and model weights are separate dependencies; this stage does not claim that a model can run merely because its files are GGUF.
