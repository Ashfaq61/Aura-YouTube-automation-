# MoneyPrinterTurbo Docker Integration (MIT License)
# Upstream repository: https://github.com/harry0703/MoneyPrinterTurbo

AURA AI connects to MoneyPrinterTurbo over HTTP/HTTPS FastAPI endpoints (`/api/v1/*`) —
never executing unbundled Python binaries directly inside the Android APK.

## Quick Setup
1. Copy `config.example.toml` to `config.toml` and populate only the provider keys you use (never commit secrets).
2. Export secrets in your host environment or `.env` (not tracked by Git):
   - `AURA_COMPANION_TOKEN` (Bearer token for AURA Android -> AURA Companion API)
   - `MONEYPRINTER_API_KEY` (Matches `[app].api_key` if enabled in MoneyPrinterTurbo)
   - `PEXELS_API_KEY` / `PIXABAY_API_KEY` (Stock footage search)
   - Optional paid LLM keys (`GEMINI_API_KEY`, `OPENAI_API_KEY`, `DEEPSEEK_API_KEY`, `QWEN_API_KEY`, `MOONSHOT_API_KEY`) or local `OLLAMA_BASE_URL`
3. Start the stack:
   ```bash
   cd backend
   docker compose up -d
   ```
4. In the AURA Android app (**AI Video Factory** -> **MoneyPrinterTurbo Server**), configure:
   - Emulator URL: `http://10.0.2.2:8080` (direct) or `http://10.0.2.2:8787` (companion proxy)
   - Physical LAN / HTTPS reverse proxy URL + API Key (`x-api-key`)

## Key Supported Endpoints
- `GET /ping` — Health probe
- `POST /api/v1/scripts` — AI Script generation
- `POST /api/v1/terms` — Stock search keyword extraction
- `POST /api/v1/videos` — Async video assembly (9:16, 16:9, 1:1, Edge TTS, subtitles, BGM)
- `GET /api/v1/tasks/{task_id}` — Poll render progress & output MP4 URLs
- `GET /api/v1/musics` — List server BGM tracks
