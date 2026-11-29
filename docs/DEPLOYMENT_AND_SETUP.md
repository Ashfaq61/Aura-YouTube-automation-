# AURA AI V7.0 — Deployment, Cloud Backend & Rollback Guide

## 1. Android Application (`com.aistudio.auraai.ytkmpq`)
- **Database Preservation**: Room DB v1 -> v2 uses non-destructive `MIGRATION_1_2` (`AuraLocalDb.kt`), adding `channel_schedules` and `tool_upgrade_history` without dropping existing user configurations, checkpoints, or analytics snapshots.
- **Cloud Data & Secrets**: User channels, trends, scripts, productions, agent tasks, conversations, comments, discovered tools, and audit logs persist in Cloud Firestore (`ai-studio-android-auraaiyo-ef3a7b91-abcf-440e-a2c5-cead940615eb`). API keys and OAuth tokens are stored exclusively in Android Keystore AES-256-GCM (`CryptoVault`).
- **Build & CI**: Run `gradle :app:assembleDebug` locally or push to `main` to trigger `.github/workflows/android-build.yml` and `.github/workflows/release.yml`.

## 2. 24/7 Cloud Backend (`/backend/`)
Runs continuously even when the mobile phone is powered off.
- **Quick Start (Standalone Node 20+)**:
  ```bash
  cd backend
  PORT=8787 AURA_COMPANION_TOKEN=your_secret node server.js &
  WORKER_POLL_MS=5000 node worker.js
  ```
- **Production Stack (Docker Compose with PostgreSQL 16 + Redis 7 + FFmpeg)**:
  ```bash
  cd backend
  POSTGRES_PASSWORD=strong_password AURA_COMPANION_TOKEN=your_secret docker compose up -d --build
  ```
- **Connecting from Android App**: Open **Screen 19 (Diagnostics & Cloud Backend)**, enter your server URL (e.g. `https://your-worker.domain` or `http://10.0.2.2:8787` on emulator) and Bearer token, and tap **Save & Connect**.

## 3. Rollback Instructions
1. **Tool/Model Integrations**: Open **Screen 14 (Tool Marketplace)** and toggle off any enabled integration. AURA logs both `APPLIED` and `ROLLED_BACK` entries in `tool_upgrade_history` and Firestore `audit_logs`.
2. **Workspace Config Rollback**: Open **Screen 20 (Security & Backup)** and restore any previously exported SAF JSON snapshot (`aura_ai_backup.json`).
3. **Emergency Stop**: Tap the red **Stop** button in the top bar or Overview screen to immediately halt all Android `AccessibilityService` runs, on-device workflows, and backend worker queues (`POST /api/emergency-stop`).
4. **APK / Backend Version Rollback**: Re-install a previous GitHub Release APK artifact or run `git checkout <prior-tag> && docker compose up -d --build` for the backend.
