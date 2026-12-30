# Android System TTS adapter

NeuTTS Studio can use the Android TextToSpeech provider as an additional engine.

## Privacy and offline behaviour

- The adapter enumerates installed Voice entries and selects only voices for which isNetworkConnectionRequired is false.
- It does not call a cloud endpoint, download model code, or fall back to a network-required voice.
- Voice files remain owned by the Android TTS provider. Their license and availability depend on the installed provider.
- If the selected language has no installed offline voice, generation stops with an actionable message rather than switching to an online voice.

## Supported language selector

English, Hindi, Bengali, Gujarati, Kannada, Malayalam, Marathi, Odia, Punjabi, Tamil and Telugu. The actual list of usable voices is device-dependent.

## Audio path

The provider synthesizes each requested text chunk to a temporary audio file. AudioFileDecoder decodes and resamples it to the studio's shared 24 kHz mono float-PCM format. The normal playback, WAV/MP3 export, history and cancellation pipeline is then reused.

## Installing voices

Use Audio → “Manage / install Android offline voice data”, or open Android Settings → Text-to-speech output. Download the desired language voice and ensure it is available offline before selecting this engine.
