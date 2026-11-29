# API Setup Guide (Provider-Independent Model Vault)

AURA AI stores all optional external API keys inside **Android Keystore AES-256-GCM (`CryptoVault`)** on-device. Keys are never written to Firestore or exported in Workspace JSON backups.

## 1. Built-in Zero-Key Capabilities
- **Firebase AI Logic (Gemini Text & Nano Banana 2.1 Image Generation)**: Works immediately after Google Sign-In + App Check without pasting any Gemini API key.
- **On-Device Voice & MP4 Engine**: Android `TextToSpeech` + `MediaCodec` H.264 / `MediaMuxer`.
- **Public Trend & Open-Source Feeds**: Google Trends RSS, Google News RSS, Reddit JSON, GitHub REST API, and Hugging Face Hub API work without keys (or higher rate limits with an optional GitHub/HF token).

## 2. Optional Provider Keys (Configurable in Screen 15 — API Key & Model Vault)
- **OpenRouter**: `https://openrouter.ai/api/v1` (models such as `deepseek/deepseek-chat-v3`, `qwen/qwen-2.5-72b-instruct`).
- **DeepSeek**: `https://api.deepseek.com` (`deepseek-chat`).
- **Hugging Face Inference**: `https://router.huggingface.co/hf-inference` (for Wan 2.2, LTX-Video, HunyuanVideo, FLUX, Kokoro TTS endpoints when available).
- **Ollama (Self-Hosted)**: `http://127.0.0.1:11434` (local model execution, no API key required).
- **Pexels Stock Footage**: `https://api.pexels.com` (official stock B-roll retrieval).
- **OpenAI-Compatible Endpoint**: Any custom local or cloud OpenAI-schema endpoint.
