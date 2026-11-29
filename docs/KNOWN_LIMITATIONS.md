# Known Limitations & Honest Engineering Boundaries

1. **On-Device Heavy Video Diffusion Models (Wan 2.2 / LTX Video / HunyuanVideo)**:
   Multi-billion-parameter video diffusion models require desktop/cloud GPUs (16GB–80GB VRAM) and cannot run natively on mobile CPU/NPU. AURA queries Hugging Face Inference availability and falls back cleanly to verified **Nano Banana 2.1 AI visual scenes + Pexels stock + on-device MediaCodec H.264 rendering** or a connected desktop companion endpoint (`backend/server.js`).
2. **FFmpeg & Remotion**:
   Remotion requires Node.js/Chromium on desktop; mobile rendering in AURA executes natively via Android `TextToSpeech` + `MediaCodec` (`video/avc`) + `MediaMuxer` without bundling bloated GPL/LGPL native binaries into the APK.
3. **YouTube Channel Creation & Phone Verification**:
   The YouTube Data API v3 does not expose an endpoint to create a brand-new YouTube channel or bypass Google phone verification. AURA automates niche discovery, branding artwork, metadata, playlists, resumable video upload, thumbnails, and comments on authenticated channels, while guiding the user to complete manual Google account verification where required.
4. **Google Play Store Policy Compliance**:
   AURA requests zero broad media storage permissions (`READ_EXTERNAL_STORAGE` / `READ_MEDIA_*`), uses SAF `CreateDocument`/`OpenDocument` for backups, uses Android AccessibilityService strictly for transparent user-initiated screen assistance with Pause & Emergency Stop, and enforces zero fake engagement or sub4sub automation.
5. **Quota Limits**:
   Standard YouTube Data API v3 projects start at 10,000 units/day (~1,600 units per video upload). AURA tracks estimated quota locally and pauses uploads when nearing limits.
6. **GitHub Repository Push & Remote GitHub Actions Execution**:
   This AI Studio build container is not initialized as a user git checkout and does not store your GitHub personal access token. Both `.github/workflows/build-apk.yml` and `.github/workflows/release-apk.yml` are configured and validated, and the local Debug APK (`app/build/outputs/apk/debug/app-debug.apk`, 32 MB) has been built and verified locally. Use **Push to GitHub** in the AI Studio menu (or connect a GitHub PAT in **Screen 21 — GitHub CI & APK** after pushing) to trigger remote GitHub Actions builds and signed releases.
